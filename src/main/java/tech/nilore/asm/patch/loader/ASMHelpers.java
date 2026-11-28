package tech.nilore.asm.patch.loader;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * Stack-shape helpers shared by the patch transformer: boxing, unboxing, default values and
 * {@code owner/name} splitting.
 *
 * <p>Every helper is written against the exact JVM stack shape. Primitive local variables of type
 * {@code byte}, {@code short}, {@code char} and {@code boolean} occupy a single slot and are always
 * stored as {@code int} on the stack, which is why {@link #boxToObject(Type)} passes the raw value
 * straight to the matching wrapper's {@code valueOf}.</p>
 */
public final class ASMHelpers {
    private ASMHelpers() {
    }

    /** Replaces an {@code Object} on top of the stack with the unboxed value of {@code type}. */
    public static InsnList unboxFromObject(Type type) {
        InsnList list = new InsnList();
        switch (type.getSort()) {
            case Type.INT -> {
                list.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Integer"));
                list.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Integer", "intValue", "()I", false));
            }
            case Type.BOOLEAN -> {
                list.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Boolean"));
                list.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Boolean", "booleanValue", "()Z", false));
            }
            case Type.CHAR -> {
                list.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Character"));
                list.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Character", "charValue", "()C", false));
            }
            case Type.BYTE -> {
                list.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Byte"));
                list.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Byte", "byteValue", "()B", false));
            }
            case Type.SHORT -> {
                list.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Short"));
                list.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Short", "shortValue", "()S", false));
            }
            case Type.LONG -> {
                list.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Long"));
                list.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Long", "longValue", "()J", false));
            }
            case Type.FLOAT -> {
                list.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Float"));
                list.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Float", "floatValue", "()F", false));
            }
            case Type.DOUBLE -> {
                list.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/Double"));
                list.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Double", "doubleValue", "()D", false));
            }
            default -> list.add(new TypeInsnNode(Opcodes.CHECKCAST, type.getInternalName()));
        }
        return list;
    }

    /** Wraps the value on top of the stack in its boxed form; reference types only need a cast. */
    public static InsnList boxToObject(Type type) {
        InsnList list = new InsnList();
        switch (type.getSort()) {
            case Type.INT -> list.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;", false));
            case Type.BOOLEAN -> list.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Boolean", "valueOf", "(Z)Ljava/lang/Boolean;", false));
            case Type.CHAR -> list.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Character", "valueOf", "(C)Ljava/lang/Character;", false));
            case Type.BYTE -> list.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Byte", "valueOf", "(B)Ljava/lang/Byte;", false));
            case Type.SHORT -> list.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Short", "valueOf", "(S)Ljava/lang/Short;", false));
            case Type.LONG -> list.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Long", "valueOf", "(J)Ljava/lang/Long;", false));
            case Type.FLOAT -> list.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Float", "valueOf", "(F)Ljava/lang/Float;", false));
            case Type.DOUBLE -> list.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Double", "valueOf", "(D)Ljava/lang/Double;", false));
            default -> {
                if (type.getSort() != Type.OBJECT && type.getSort() != Type.ARRAY) {
                    throw new IllegalArgumentException("Cannot box " + type);
                }
            }
        }
        return list;
    }

    /**
     * Pushes the boxed default value of {@code type} ({@code null} for void and reference types).
     *
     * <p>Used to seed {@code CallbackInfo.result} at {@code HEAD} anchors so a handler may cancel
     * without assigning a result: the caller observes {@code false}/{@code 0}/ {@code null} exactly
     * like a Mixin {@code CallbackInfoReturnable} would.</p>
     */
    public static InsnList boxedDefault(Type type) {
        InsnList list = new InsnList();
        switch (type.getSort()) {
            case Type.VOID, Type.OBJECT, Type.ARRAY -> list.add(new InsnNode(Opcodes.ACONST_NULL));
            case Type.LONG -> {
                list.add(new InsnNode(Opcodes.LCONST_0));
                list.add(boxToObject(type));
            }
            case Type.FLOAT -> {
                list.add(new InsnNode(Opcodes.FCONST_0));
                list.add(boxToObject(type));
            }
            case Type.DOUBLE -> {
                list.add(new InsnNode(Opcodes.DCONST_0));
                list.add(boxToObject(type));
            }
            default -> {
                list.add(new InsnNode(Opcodes.ICONST_0));
                list.add(boxToObject(type));
            }
        }
        return list;
    }

    /** Splits {@code "owner/of/Class/methodName"} into {@code ("owner/of/Class", "methodName")}. */
    public static String[] splitOwnerName(String ownerSlashName) {
        int slash = ownerSlashName.lastIndexOf('/');
        if (slash < 0) {
            throw new IllegalArgumentException("Expected owner/name but got \"" + ownerSlashName + '"');
        }
        return new String[] {ownerSlashName.substring(0, slash), ownerSlashName.substring(slash + 1)};
    }
}
