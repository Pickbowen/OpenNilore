package tech.nilore.asm.patch.runtime;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.objectweb.asm.Type;

/**
 * Captures the (receiver, arguments) tuple of a wrapped call site and re-invokes the original
 * implementation on demand through a cached {@link MethodHandle}.
 *
 * <p>Resolution walks the class hierarchy because the call site names the <em>static</em> receiver
 * type while the method is frequently declared higher up (for example {@code Player#setSprinting}
 * is declared on {@code Entity}).</p>
 */
public final class MethodWrapper {
    private static final MethodHandles.Lookup LOOKUP = MethodHandles.lookup();
    private static final Map<String, MethodHandle> CACHE = new ConcurrentHashMap<>();

    private final MethodHandle handle;
    private final List<Object> params = new ArrayList<>();

    private MethodWrapper(MethodHandle handle) {
        this.handle = handle;
    }

    /**
     * Bytecode entry point. {@code methodDesc} is the descriptor of the wrapped method, so an
     * overloaded target resolves to exactly the method the original instruction referenced.
     */
    public static MethodWrapper getInstance(String classOwner, String methodName, String methodDesc) {
        String key = classOwner + '/' + methodName + methodDesc;
        MethodHandle cached = CACHE.get(key);
        if (cached == null) {
            cached = resolve(classOwner, methodName, methodDesc);
            CACHE.put(key, cached);
        }
        return new MethodWrapper(cached);
    }

    private static MethodHandle resolve(String classOwner, String methodName, String methodDesc) {
        try {
            Class<?> owner = Class.forName(classOwner.replace('/', '.'), false,
                    Thread.currentThread().getContextClassLoader());
            for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
                Method found = findDeclared(current, methodName, methodDesc);
                if (found != null) {
                    found.setAccessible(true);
                    return LOOKUP.unreflect(found);
                }
            }
            for (Class<?> itf : allInterfaces(owner)) {
                Method found = findDeclared(itf, methodName, methodDesc);
                if (found != null) {
                    found.setAccessible(true);
                    return LOOKUP.unreflect(found);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException(
                    "Cannot resolve wrapped target " + classOwner + '.' + methodName + methodDesc, e);
        }
        throw new IllegalStateException("No method " + methodName + methodDesc + " on " + classOwner);
    }

    private static Method findDeclared(Class<?> type, String name, String desc) {
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Method method : current.getDeclaredMethods()) {
                if (method.getName().equals(name) && Type.getMethodDescriptor(method).equals(desc)) {
                    return method;
                }
            }
        }
        return null;
    }

    private static List<Class<?>> allInterfaces(Class<?> type) {
        List<Class<?>> out = new ArrayList<>();
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            for (Class<?> itf : current.getInterfaces()) {
                out.add(itf);
                out.addAll(allInterfaces(itf));
            }
        }
        return out;
    }

    public List<Object> getMethodParams() {
        return params;
    }

    /** Bytecode entry point: arguments arrive last-to-first, so each one is prepended. */
    public MethodWrapper addParam(Object param) {
        params.add(0, param);
        return this;
    }

    /**
     * Re-invokes the wrapped method. {@code instance} is the receiver captured at the call site and
     * is {@code null} for static targets.
     */
    public Object call(Object instance) throws Throwable {
        if (instance == null) {
            return params.isEmpty() ? handle.invoke() : handle.invokeWithArguments(params);
        }
        List<Object> arguments = new ArrayList<>(params.size() + 1);
        arguments.add(instance);
        arguments.addAll(params);
        return handle.invokeWithArguments(arguments);
    }
}
