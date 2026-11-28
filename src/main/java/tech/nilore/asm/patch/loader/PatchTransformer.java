package tech.nilore.asm.patch.loader;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Local;
import tech.nilore.asm.patch.annotation.ModifyLocals;
import tech.nilore.asm.patch.annotation.Overwrite;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.Slice;
import tech.nilore.asm.patch.annotation.Transform;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.asm.patch.runtime.ILocals;
import tech.nilore.asm.patch.runtime.InvocationImpl;
import tech.nilore.asm.patch.runtime.Locals;
import tech.nilore.asm.patch.runtime.MethodWrapper;

/**
 * Applies every handler of a {@code @Patch} class to a target {@link ClassNode}.
 *
 * <p>Supported primitives:</p>
 * <ul>
 *     <li>{@link Inject} at {@link At.Type#HEAD}, {@link At.Type#TAIL} and the two invoke anchors</li>
 *     <li>{@link Overwrite}</li>
 *     <li>{@link WrapInvoke} — the replacement for Mixin {@code @Redirect} / {@code @ModifyArg} /
 *         {@code @ModifyExpressionValue}</li>
 *     <li>{@link ModifyLocals} — the replacement for Mixin {@code @ModifyVariable}</li>
 *     <li>{@link Transform} — raw {@link MethodNode} access for anything else</li>
 * </ul>
 *
 * <p>Every emitted sequence is built so that the operand stack is empty (or exactly the value the
 * following instruction expects) at both the fall-through and the {@code cancel()} edge; the
 * surrounding method therefore keeps its original frames apart from the recomputed ones.</p>
 */
public final class PatchTransformer {
    private static final Logger LOGGER = LoggerFactory.getLogger("Nilore/PatchTransformer");
    private static final String CALLBACK_INFO = Type.getInternalName(CallbackInfo.class);
    private static final String CALLBACK_INFO_DESC = Type.getDescriptor(CallbackInfo.class);
    private static final String ILOCALS = Type.getInternalName(ILocals.class);
    private static final String LOCALS = Type.getInternalName(Locals.class);
    private static final String METHOD_WRAPPER = Type.getInternalName(MethodWrapper.class);
    private static final String METHOD_WRAPPER_DESC = Type.getDescriptor(MethodWrapper.class);
    private static final String INVOCATION_IMPL = Type.getInternalName(InvocationImpl.class);
    private static final String INVOCATION_IMPL_DESC = Type.getDescriptor(InvocationImpl.class);

    private PatchTransformer() {
    }

    /**
     * Applies all handlers of {@code patchClass} to {@code target}.
     *
     * @return the number of handler applications performed
     * @throws IllegalArgumentException when a handler signature does not match its target
     */
    public static int apply(Class<?> patchClass, ClassNode target) {
        return apply(patchClass, target, null);
    }

    /**
     * Applies all handlers of {@code patchClass} to {@code target}, recording the outcome per
     * handler in {@code report} when one is supplied.
     */
    public static int apply(Class<?> patchClass, ClassNode target, PatchReport report) {
        Patch patch = patchClass.getAnnotation(Patch.class);
        if (patch == null) {
            throw new IllegalArgumentException(patchClass.getName() + " is not annotated with @Patch");
        }
        String owner = targetOwner(patch);
        if (!owner.equals(target.name)) {
            LOGGER.warn("Patch {} declares target {} but is being applied to {}",
                    patchClass.getName(), owner, target.name);
        }
        List<Handler> handlers = collectHandlers(patchClass);
        if (handlers.isEmpty()) {
            LOGGER.warn("Patch {} has no handler methods", patchClass.getName());
            return 0;
        }

        // Ordinals must be counted against the untouched method body: the first @WrapInvoke of a
        // method removes the instruction it wrapped, which would otherwise shift the index every
        // later handler sees. Snapshot the original instruction list once per method and track which
        // nodes a previous handler already consumed.
        Map<MethodNode, List<AbstractInsnNode>> snapshots = new java.util.IdentityHashMap<>();
        for (MethodNode candidate : target.methods) {
            List<AbstractInsnNode> original = new ArrayList<>();
            for (AbstractInsnNode insn : candidate.instructions) {
                original.add(insn);
            }
            snapshots.put(candidate, original);
        }
        java.util.Set<AbstractInsnNode> consumed =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

        handlers.sort(java.util.Comparator.comparing(handler -> handler.method().getName()));

        int applied = 0;
        for (Handler handler : handlers) {
            List<MethodNode> matches = new ArrayList<>();
            for (MethodNode candidate : target.methods) {
                if (!candidate.name.equals(handler.name)) {
                    continue;
                }
                if (!handler.desc.isEmpty() && !handler.desc.equals(candidate.desc)) {
                    continue;
                }
                matches.add(candidate);
            }
            if (matches.isEmpty()) {
                LOGGER.warn("Patch {}#{} targets {}{} which does not exist on {} — handler skipped",
                        patchClass.getSimpleName(), handler.method.getName(),
                        handler.name, handler.desc, target.name);
                if (report != null) {
                    report.recordSkipped(patchClass.getSimpleName() + '#' + handler.method.getName()
                            + " -> " + handler.name + handler.desc);
                }
                continue;
            }
            for (MethodNode match : matches) {
                applyOne(match, handler, snapshots.get(match), consumed);
                applied++;
                if (report != null) {
                    report.recordApplied(patchClass.getSimpleName() + '#' + handler.method.getName()
                            + " -> " + match.name + match.desc);
                }
            }
        }
        return applied;
    }

    /** JVM internal name of the class a patch targets. */
    public static String targetOwner(Class<?> patchClass) {
        Patch patch = patchClass.getAnnotation(Patch.class);
        if (patch == null) {
            throw new IllegalArgumentException(patchClass.getName() + " is not annotated with @Patch");
        }
        return targetOwner(patch);
    }

    private static String targetOwner(Patch patch) {
        if (!patch.className().isEmpty()) {
            return patch.className().replace('.', '/');
        }
        return Type.getInternalName(patch.value());
    }

    // ==================================================================================
    // handler collection
    // ==================================================================================

    private record Handler(Method method, String name, String desc) {
        Inject inject() {
            return method.getAnnotation(Inject.class);
        }

        boolean isInject() {
            return method.isAnnotationPresent(Inject.class);
        }

        boolean isOverwrite() {
            return method.isAnnotationPresent(Overwrite.class);
        }

        boolean isWrapInvoke() {
            return method.isAnnotationPresent(WrapInvoke.class);
        }

        boolean isModifyLocals() {
            return method.isAnnotationPresent(ModifyLocals.class);
        }

        boolean isTransform() {
            return method.isAnnotationPresent(Transform.class);
        }
    }

    private static List<Handler> collectHandlers(Class<?> patchClass) {
        List<Handler> handlers = new ArrayList<>();
        for (Method method : patchClass.getDeclaredMethods()) {
            String name;
            String desc;
            if (method.isAnnotationPresent(Inject.class)) {
                Inject inject = method.getAnnotation(Inject.class);
                name = inject.method();
                desc = inject.desc();
            } else if (method.isAnnotationPresent(Overwrite.class)) {
                Overwrite overwrite = method.getAnnotation(Overwrite.class);
                name = overwrite.method();
                desc = overwrite.desc();
            } else if (method.isAnnotationPresent(WrapInvoke.class)) {
                WrapInvoke wrap = method.getAnnotation(WrapInvoke.class);
                name = wrap.method();
                desc = wrap.desc();
            } else if (method.isAnnotationPresent(ModifyLocals.class)) {
                ModifyLocals modify = method.getAnnotation(ModifyLocals.class);
                name = modify.method();
                desc = modify.desc();
            } else if (method.isAnnotationPresent(Transform.class)) {
                Transform transform = method.getAnnotation(Transform.class);
                name = transform.method();
                desc = transform.desc();
            } else {
                continue;
            }
            if (!Modifier.isStatic(method.getModifiers())) {
                throw new IllegalArgumentException("@Patch handler " + method + " must be static");
            }
            if (desc.isEmpty()) {
                throw new IllegalArgumentException(
                        "@Patch handler " + method + " has an empty desc; an exact descriptor is required");
            }
            handlers.add(new Handler(method, name, desc));
        }
        return handlers;
    }

    private static void applyOne(MethodNode method, Handler handler, List<AbstractInsnNode> original,
                                 java.util.Set<AbstractInsnNode> consumed) {
        Method target = handler.method();
        if (handler.isInject()) {
            applyInject(method, target, original, consumed);
        } else if (handler.isOverwrite()) {
            overwriteMethod(method, target);
        } else if (handler.isWrapInvoke()) {
            wrapInvoke(method, target, original, consumed);
        } else if (handler.isModifyLocals()) {
            modifyLocals(method, target, original);
        } else if (handler.isTransform()) {
            applyTransform(method, target);
        }
    }

    // ==================================================================================
    // shared stack emission
    // ==================================================================================

    /** Pushes the receiver (when instance) followed by every method argument, read from locals. */
    private static int pushReceiverAndArgs(InsnList insns, MethodNode method) {
        int slot = 0;
        if (!Modifier.isStatic(method.access)) {
            insns.add(new VarInsnNode(Opcodes.ALOAD, 0));
            slot = 1;
        }
        for (Type argument : Type.getArgumentTypes(method.desc)) {
            insns.add(new VarInsnNode(argument.getOpcode(Opcodes.ILOAD), slot));
            slot += argument.getSize();
        }
        return slot;
    }

    /** Pushes every {@code @Local}-annotated handler parameter, in declaration order. */
    private static void pushLocals(InsnList insns, Method handler) {
        for (Parameter parameter : handler.getParameters()) {
            Local local = parameter.getAnnotation(Local.class);
            if (local == null) {
                continue;
            }
            Type type = Type.getType(parameter.getType());
            insns.add(new VarInsnNode(type.getOpcode(Opcodes.ILOAD), local.value()));
        }
    }

    private static int localCount(Method handler) {
        int count = 0;
        for (Parameter parameter : handler.getParameters()) {
            if (parameter.isAnnotationPresent(Local.class)) {
                count++;
            }
        }
        return count;
    }

    /**
     * Expected handler parameter count: receiver (when instance), the target's arguments, the
     * {@code @Local} slots in declaration order, and finally the trailing framework parameter
     * ({@code CallbackInfo} for {@code @Inject}, {@code Invocation} for {@code @WrapInvoke}, none for
     * {@code @Overwrite}).
     */
    private static void requireParams(MethodNode method, Method handler, Class<?> trailingType) {
        int expected = (Modifier.isStatic(method.access) ? 0 : 1)
                + Type.getArgumentTypes(method.desc).length
                + localCount(handler)
                + (trailingType == null ? 0 : 1);
        if (handler.getParameterCount() != expected) {
            throw new IllegalArgumentException("Handler " + handler + " has " + handler.getParameterCount()
                    + " parameters but target " + method.name + method.desc + " requires " + expected
                    + " (" + (Modifier.isStatic(method.access) ? "" : "receiver, ") + "arguments"
                    + (localCount(handler) > 0 ? ", @Local slots" : "")
                    + (trailingType == null ? "" : ", " + trailingType.getSimpleName()) + ")");
        }
        if (trailingType != null) {
            Class<?> last = handler.getParameterTypes()[expected - 1];
            if (!trailingType.isAssignableFrom(last)) {
                throw new IllegalArgumentException("Handler " + handler + " must take " + trailingType.getSimpleName()
                        + " as its last parameter but declares " + last.getSimpleName());
            }
        }
    }

    /** Emits the {@code cancelled} test and, on the cancel edge, the matching return sequence. */
    private static void emitCancelCheck(InsnList insns, int callbackSlot, Type returnType) {
        LabelNode notCancelled = new LabelNode();
        insns.add(new VarInsnNode(Opcodes.ALOAD, callbackSlot));
        insns.add(new FieldInsnNode(Opcodes.GETFIELD, CALLBACK_INFO, "cancelled", "Z"));
        insns.add(new JumpInsnNode(Opcodes.IFEQ, notCancelled));
        insns.add(new VarInsnNode(Opcodes.ALOAD, callbackSlot));
        insns.add(new FieldInsnNode(Opcodes.GETFIELD, CALLBACK_INFO, "result", "Ljava/lang/Object;"));
        if (returnType == Type.VOID_TYPE) {
            insns.add(new InsnNode(Opcodes.POP));
            insns.add(new InsnNode(Opcodes.RETURN));
        } else {
            insns.add(ASMHelpers.unboxFromObject(returnType));
            insns.add(new InsnNode(returnType.getOpcode(Opcodes.IRETURN)));
        }
        insns.add(notCancelled);
    }

    private static void emitDefaultReturn(InsnList insns, Type returnType) {
        if (returnType == Type.VOID_TYPE) {
            insns.add(new InsnNode(Opcodes.RETURN));
        } else {
            insns.add(new InsnNode(returnType.getOpcode(Opcodes.IRETURN)));
        }
    }

    // ==================================================================================
    // @Inject
    // ==================================================================================

    private static void applyInject(MethodNode method, Method handler, List<AbstractInsnNode> original,
                                    java.util.Set<AbstractInsnNode> consumed) {
        requireParams(method, handler, CallbackInfo.class);
        Inject inject = handler.getAnnotation(Inject.class);
        At at = inject.at();
        if (at.value() == At.Type.HEAD && localCount(handler) > 0) {
            throw new IllegalArgumentException("@Inject(HEAD) " + handler
                    + " cannot use @Local: the targeted slots are not initialised yet");
        }
        Type returnType = Type.getReturnType(method.desc);
        switch (at.value()) {
            case HEAD -> injectHead(method, handler, returnType);
            case TAIL -> injectTail(method, handler, inject.slice(), returnType, original);
            case BEFORE_INVOKE -> injectAroundInvoke(method, handler, at, inject.slice(), returnType, true,
                    original, consumed);
            case AFTER_INVOKE -> injectAroundInvoke(method, handler, at, inject.slice(), returnType, false,
                    original, consumed);
        }
    }

    private static void injectHead(MethodNode method, Method handler, Type returnType) {
        InsnList insns = new InsnList();
        int callbackSlot = method.maxLocals;
        method.maxLocals += 1;

        pushReceiverAndArgs(insns, method);
        insns.add(ASMHelpers.boxedDefault(returnType));
        insns.add(new MethodInsnNode(Opcodes.INVOKESTATIC, CALLBACK_INFO, "create",
                "(Ljava/lang/Object;)" + CALLBACK_INFO_DESC, false));
        insns.add(new VarInsnNode(Opcodes.ASTORE, callbackSlot));
        insns.add(new VarInsnNode(Opcodes.ALOAD, callbackSlot));
        insns.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                Type.getInternalName(handler.getDeclaringClass()), handler.getName(),
                Type.getMethodDescriptor(handler), false));
        emitCancelCheck(insns, callbackSlot, returnType);
        method.instructions.insert(insns);
        LOGGER.debug("@Inject(HEAD) {}{} <- {}#{}", method.name, method.desc,
                handler.getDeclaringClass().getSimpleName(), handler.getName());
    }

    private static void injectTail(MethodNode method, Method handler, Slice slice, Type returnType,
                                   List<AbstractInsnNode> original) {
        int returnOpcode = returnType.getOpcode(Opcodes.IRETURN);
        List<AbstractInsnNode> returnSites = new ArrayList<>();
        for (AbstractInsnNode insn : original) {
            if (insn.getOpcode() == returnOpcode) {
                returnSites.add(insn);
            }
        }
        returnSites = applySlice(returnSites, slice);
        if (returnSites.isEmpty()) {
            LOGGER.warn("@Inject(TAIL) {}#{} found no return site in {}{} — handler skipped",
                    handler.getDeclaringClass().getSimpleName(), handler.getName(), method.name, method.desc);
            return;
        }
        int callbackSlot = method.maxLocals;
        method.maxLocals += 1;

        for (AbstractInsnNode returnSite : returnSites) {
            InsnList insns = new InsnList();
            // Stack on entry holds the value the method is about to return.
            if (returnType == Type.VOID_TYPE) {
                insns.add(new InsnNode(Opcodes.ACONST_NULL));
            } else {
                insns.add(ASMHelpers.boxToObject(returnType));
            }
            insns.add(new MethodInsnNode(Opcodes.INVOKESTATIC, CALLBACK_INFO, "create",
                    "(Ljava/lang/Object;)" + CALLBACK_INFO_DESC, false));
            insns.add(new VarInsnNode(Opcodes.ASTORE, callbackSlot));

            pushReceiverAndArgs(insns, method);
            pushLocals(insns, handler);
            insns.add(new VarInsnNode(Opcodes.ALOAD, callbackSlot));
            insns.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                    Type.getInternalName(handler.getDeclaringClass()), handler.getName(),
                    Type.getMethodDescriptor(handler), false));

            // Reload the (possibly rewritten) return value from CallbackInfo.result.
            insns.add(new VarInsnNode(Opcodes.ALOAD, callbackSlot));
            insns.add(new FieldInsnNode(Opcodes.GETFIELD, CALLBACK_INFO, "result", "Ljava/lang/Object;"));
            if (returnType == Type.VOID_TYPE) {
                insns.add(new InsnNode(Opcodes.POP));
            } else {
                insns.add(ASMHelpers.unboxFromObject(returnType));
            }
            method.instructions.insertBefore(returnSite, insns);
        }
        LOGGER.debug("@Inject(TAIL) {}{} <- {}#{} ({} site(s))", method.name, method.desc,
                handler.getDeclaringClass().getSimpleName(), handler.getName(), returnSites.size());
    }

    private static void injectAroundInvoke(MethodNode method, Method handler, At at, Slice slice,
                                           Type returnType, boolean before, List<AbstractInsnNode> original,
                                           java.util.Set<AbstractInsnNode> consumed) {
        if (at.method().isEmpty() || at.desc().isEmpty()) {
            throw new IllegalArgumentException("@At " + handler + " needs method and desc for " + at.value());
        }
        String[] ownerName = ASMHelpers.splitOwnerName(at.method());
        List<AbstractInsnNode> sites = collectInvokeSites(original, ownerName[0], ownerName[1], at.desc());
        sites = applySlice(sites, slice);
        sites.removeIf(consumed::contains);
        if (sites.isEmpty()) {
            LOGGER.warn("@Inject({}) {}#{} found no call site of {}{} in {}{} — handler skipped",
                    at.value(), handler.getDeclaringClass().getSimpleName(), handler.getName(),
                    at.method(), at.desc(), method.name, method.desc);
            return;
        }
        int callbackSlot = method.maxLocals;
        method.maxLocals += 1;

        for (AbstractInsnNode site : sites) {
            InsnList insns = new InsnList();
            pushReceiverAndArgs(insns, method);
            pushLocals(insns, handler);
            insns.add(ASMHelpers.boxedDefault(returnType));
            insns.add(new MethodInsnNode(Opcodes.INVOKESTATIC, CALLBACK_INFO, "create",
                    "(Ljava/lang/Object;)" + CALLBACK_INFO_DESC, false));
            insns.add(new VarInsnNode(Opcodes.ASTORE, callbackSlot));
            insns.add(new VarInsnNode(Opcodes.ALOAD, callbackSlot));
            insns.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                    Type.getInternalName(handler.getDeclaringClass()), handler.getName(),
                    Type.getMethodDescriptor(handler), false));
            emitCancelCheck(insns, callbackSlot, returnType);
            if (before) {
                method.instructions.insertBefore(site, insns);
            } else {
                method.instructions.insert(site, insns);
            }
        }
        LOGGER.debug("@Inject({}) {}{} <- {}#{} ({} site(s))", at.value(), method.name, method.desc,
                handler.getDeclaringClass().getSimpleName(), handler.getName(), sites.size());
    }

    // ==================================================================================
    // @Overwrite
    // ==================================================================================

    private static void overwriteMethod(MethodNode method, Method handler) {
        requireParams(method, handler, null);
        Type methodReturn = Type.getReturnType(method.desc);
        Type handlerReturn = Type.getReturnType(handler);
        if (!methodReturn.equals(handlerReturn)) {
            throw new IllegalArgumentException("@Overwrite " + handler + " returns " + handlerReturn
                    + " but target " + method.name + method.desc + " returns " + methodReturn);
        }
        InsnList insns = new InsnList();
        pushReceiverAndArgs(insns, method);
        insns.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                Type.getInternalName(handler.getDeclaringClass()), handler.getName(),
                Type.getMethodDescriptor(handler), false));
        emitDefaultReturn(insns, methodReturn);
        method.instructions.insert(insns);
        LOGGER.debug("@Overwrite {}{} <- {}#{}", method.name, method.desc,
                handler.getDeclaringClass().getSimpleName(), handler.getName());
    }

    // ==================================================================================
    // @WrapInvoke
    // ==================================================================================

    private static void wrapInvoke(MethodNode method, Method handler, List<AbstractInsnNode> original,
                                   java.util.Set<AbstractInsnNode> consumed) {
        requireParams(method, handler, tech.nilore.asm.patch.runtime.Invocation.class);
        WrapInvoke wrap = handler.getAnnotation(WrapInvoke.class);
        String[] ownerName = ASMHelpers.splitOwnerName(wrap.target());
        List<AbstractInsnNode> sites = collectInvokeSites(original, ownerName[0], ownerName[1], wrap.targetDesc());
        sites = applySlice(sites, wrap.slice());
        sites.removeIf(consumed::contains);
        if (sites.isEmpty()) {
            LOGGER.warn("@WrapInvoke {}#{} found no call site of {}{} in {}{} — handler skipped",
                    handler.getDeclaringClass().getSimpleName(), handler.getName(),
                    wrap.target(), wrap.targetDesc(), method.name, method.desc);
            return;
        }
        Type wrappedReturn = Type.getReturnType(wrap.targetDesc());
        Type handlerReturn = Type.getReturnType(handler);
        if (!wrappedReturn.equals(handlerReturn)) {
            throw new IllegalArgumentException("@WrapInvoke " + handler + " returns " + handlerReturn
                    + " but the wrapped call " + wrap.target() + wrap.targetDesc() + " returns " + wrappedReturn);
        }

        String handlerOwner = Type.getInternalName(handler.getDeclaringClass());
        String handlerDesc = Type.getMethodDescriptor(handler);

        int wrapperSlot = method.maxLocals;
        method.maxLocals += 1;
        int invocationSlot = wrapperSlot + 1;
        method.maxLocals += 1;

        for (AbstractInsnNode site : sites) {
            MethodInsnNode invoke = (MethodInsnNode) site;
            boolean isStaticCall = invoke.getOpcode() == Opcodes.INVOKESTATIC;
            InsnList insns = new InsnList();

            insns.add(new LdcInsnNode(ownerName[0]));
            insns.add(new LdcInsnNode(ownerName[1]));
            insns.add(new LdcInsnNode(wrap.targetDesc()));
            insns.add(new MethodInsnNode(Opcodes.INVOKESTATIC, METHOD_WRAPPER, "getInstance",
                    "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)" + METHOD_WRAPPER_DESC, false));
            insns.add(new VarInsnNode(Opcodes.ASTORE, wrapperSlot));

            // Stack currently holds [receiver?, arg0 .. argN]; consume the args in reverse order,
            // boxing each one so the wrapper only ever sees Object references.
            Type[] argumentTypes = Type.getArgumentTypes(wrap.targetDesc());
            for (int i = argumentTypes.length - 1; i >= 0; i--) {
                insns.add(ASMHelpers.boxToObject(argumentTypes[i]));
                insns.add(new VarInsnNode(Opcodes.ALOAD, wrapperSlot));
                insns.add(new InsnNode(Opcodes.SWAP));
                insns.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, METHOD_WRAPPER, "addParam",
                        "(Ljava/lang/Object;)" + METHOD_WRAPPER_DESC, false));
                insns.add(new InsnNode(Opcodes.POP));
            }

            if (isStaticCall) {
                insns.add(new VarInsnNode(Opcodes.ALOAD, wrapperSlot));
                insns.add(new MethodInsnNode(Opcodes.INVOKESTATIC, INVOCATION_IMPL, "create",
                        "(" + METHOD_WRAPPER_DESC + ")" + INVOCATION_IMPL_DESC, false));
            } else {
                insns.add(new VarInsnNode(Opcodes.ALOAD, wrapperSlot));
                insns.add(new MethodInsnNode(Opcodes.INVOKESTATIC, INVOCATION_IMPL, "create",
                        "(Ljava/lang/Object;" + METHOD_WRAPPER_DESC + ")" + INVOCATION_IMPL_DESC, false));
            }
            insns.add(new VarInsnNode(Opcodes.ASTORE, invocationSlot));

            pushReceiverAndArgs(insns, method);
            pushLocals(insns, handler);
            insns.add(new VarInsnNode(Opcodes.ALOAD, invocationSlot));
            insns.add(new MethodInsnNode(Opcodes.INVOKESTATIC, handlerOwner, handler.getName(), handlerDesc, false));

            method.instructions.insertBefore(site, insns);
            method.instructions.remove(site);
            consumed.add(site);
        }
        LOGGER.debug("@WrapInvoke {}{} <- {}#{} wraps {}{} ({} site(s))", method.name, method.desc,
                handler.getDeclaringClass().getSimpleName(), handler.getName(),
                wrap.target(), wrap.targetDesc(), sites.size());
    }

    // ==================================================================================
    // @ModifyLocals
    // ==================================================================================

    private static void modifyLocals(MethodNode method, Method handler, List<AbstractInsnNode> original) {
        ModifyLocals modify = handler.getAnnotation(ModifyLocals.class);
        int[] indexes = modify.indexes();
        Class<?>[] typeClasses = modify.types();
        if (indexes.length != typeClasses.length) {
            throw new IllegalArgumentException("@ModifyLocals " + handler + " index/type count mismatch");
        }
        if (handler.getParameterCount() != 1 || !ILocals.class.isAssignableFrom(handler.getParameterTypes()[0])) {
            throw new IllegalArgumentException("@ModifyLocals " + handler + " must take a single ILocals");
        }
        Type[] types = new Type[typeClasses.length];
        for (int i = 0; i < typeClasses.length; i++) {
            types[i] = Type.getType(typeClasses[i]);
        }

        boolean atHead = modify.at().value() == At.Type.HEAD;
        AbstractInsnNode anchor = atHead ? null : resolveAnchor(method, modify.at(), original);
        if (!atHead && anchor == null) {
            LOGGER.warn("@ModifyLocals {}#{} found no anchor in {}{} — handler skipped",
                    handler.getDeclaringClass().getSimpleName(), handler.getName(), method.name, method.desc);
            return;
        }

        InsnList insns = new InsnList();
        insns.add(new MethodInsnNode(Opcodes.INVOKESTATIC, LOCALS, "create", "()" + Type.getDescriptor(Locals.class), false));
        for (int i = 0; i < indexes.length; i++) {
            insns.add(new InsnNode(Opcodes.DUP));
            insns.add(new LdcInsnNode(indexes[i]));
            insns.add(new VarInsnNode(types[i].getOpcode(Opcodes.ILOAD), indexes[i]));
            insns.add(ASMHelpers.boxToObject(types[i]));
            insns.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, ILOCALS, "set",
                    "(ILjava/lang/Object;)" + Type.getDescriptor(ILocals.class), true));
            insns.add(new InsnNode(Opcodes.POP));
        }
        insns.add(new InsnNode(Opcodes.DUP));
        insns.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                Type.getInternalName(handler.getDeclaringClass()), handler.getName(),
                Type.getMethodDescriptor(handler), false));
        for (int i = 0; i < indexes.length; i++) {
            insns.add(new InsnNode(Opcodes.DUP));
            insns.add(new LdcInsnNode(indexes[i]));
            insns.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, ILOCALS, "get", "(I)Ljava/lang/Object;", true));
            insns.add(ASMHelpers.unboxFromObject(types[i]));
            insns.add(new VarInsnNode(types[i].getOpcode(Opcodes.ISTORE), indexes[i]));
        }
        insns.add(new InsnNode(Opcodes.POP));

        if (atHead) {
            method.instructions.insert(insns);
        } else {
            method.instructions.insertBefore(anchor, insns);
        }
        LOGGER.debug("@ModifyLocals {}{} <- {}#{} locals={}", method.name, method.desc,
                handler.getDeclaringClass().getSimpleName(), handler.getName(), indexes.length);
    }

    private static AbstractInsnNode resolveAnchor(MethodNode method, At at, List<AbstractInsnNode> original) {
        switch (at.value()) {
            case HEAD -> throw new IllegalStateException("HEAD anchors are resolved by the caller");
            case TAIL -> {
                int returnOpcode = Type.getReturnType(method.desc).getOpcode(Opcodes.IRETURN);
                for (AbstractInsnNode insn : original) {
                    if (insn.getOpcode() == returnOpcode) {
                        return insn;
                    }
                }
                return null;
            }
            default -> {
                if (at.method().isEmpty() || at.desc().isEmpty()) {
                    throw new IllegalArgumentException("@At " + at.value() + " needs method and desc");
                }
                String[] ownerName = ASMHelpers.splitOwnerName(at.method());
                List<AbstractInsnNode> sites = collectInvokeSites(original, ownerName[0], ownerName[1], at.desc());
                if (sites.isEmpty()) {
                    return null;
                }
                return sites.get(0);
            }
        }
    }

    // ==================================================================================
    // @Transform
    // ==================================================================================

    private static void applyTransform(MethodNode method, Method handler) {
        if (handler.getParameterCount() != 1 || handler.getParameterTypes()[0] != MethodNode.class) {
            throw new IllegalArgumentException("@Transform " + handler + " must take a single MethodNode");
        }
        try {
            handler.setAccessible(true);
            handler.invoke(null, method);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to run @Transform " + handler, e.getCause() != null ? e.getCause() : e);
        }
    }

    // ==================================================================================
    // matching helpers
    // ==================================================================================

    private static List<AbstractInsnNode> collectInvokeSites(List<AbstractInsnNode> instructions, String owner,
                                                             String name, String desc) {
        List<AbstractInsnNode> sites = new ArrayList<>();
        for (AbstractInsnNode insn : instructions) {
            if (insn instanceof MethodInsnNode call
                    && call.owner.equals(owner)
                    && call.name.equals(name)
                    && call.desc.equals(desc)) {
                sites.add(call);
            }
        }
        return sites;
    }

    /**
     * Applies {@link Slice} ordinal filtering. {@code startIndex}/{@code endIndex} are 1-based and
     * inclusive; leaving both at {@code -1} keeps every match.
     */
    private static List<AbstractInsnNode> applySlice(List<AbstractInsnNode> all, Slice slice) {
        if (slice.startIndex() == -1 && slice.endIndex() == -1) {
            return all;
        }
        int start = slice.startIndex() == -1 ? 1 : slice.startIndex();
        int end = slice.endIndex() == -1 ? Integer.MAX_VALUE : slice.endIndex();
        List<AbstractInsnNode> window = new ArrayList<>();
        int index = 0;
        for (AbstractInsnNode insn : all) {
            index++;
            if (index >= start && index <= end) {
                window.add(insn);
            }
            if (index > end) {
                break;
            }
        }
        return window;
    }

    // ==================================================================================
    // diagnostics
    // ==================================================================================

    /** Human readable summary of what a patch declares, used by the startup log. */
    public static Map<String, Integer> describe(Class<?> patchClass) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Method method : patchClass.getDeclaredMethods()) {
            if (method.isAnnotationPresent(Inject.class)) {
                counts.merge("Inject(" + method.getAnnotation(Inject.class).at().value() + ")", 1, Integer::sum);
            } else if (method.isAnnotationPresent(Overwrite.class)) {
                counts.merge("Overwrite", 1, Integer::sum);
            } else if (method.isAnnotationPresent(WrapInvoke.class)) {
                counts.merge("WrapInvoke", 1, Integer::sum);
            } else if (method.isAnnotationPresent(ModifyLocals.class)) {
                counts.merge("ModifyLocals", 1, Integer::sum);
            } else if (method.isAnnotationPresent(Transform.class)) {
                counts.merge("Transform", 1, Integer::sum);
            }
        }
        return counts;
    }
}
