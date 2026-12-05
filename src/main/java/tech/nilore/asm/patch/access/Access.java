package tech.nilore.asm.patch.access;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reflective bridge to members a patch handler could not reach from its own class.
 *
 * <p>Mixin handlers inherit their target's class scope, which is how {@code @Shadow} works. Patch
 * handlers are plain static methods in their own class, so private fields and methods of the target
 * are reached here instead. Every lookup walks the superclass chain and caches the resolved member;
 * failures fail loudly with the exact member that could not be found, because a silently wrong
 * lookup in an injected handler would corrupt game state instead of throwing.</p>
 *
 * <p>Signatures are resolved by name plus argument types on the first call, so overloaded targets
 * stay unambiguous: pass the argument types you expect, or let them be inferred from the argument
 * values (primitive arguments resolve to their boxed types).</p>
 */
public final class Access {
    private static final Map<String, Field> FIELDS = new ConcurrentHashMap<>();
    private static final Map<String, Method> METHODS = new ConcurrentHashMap<>();

    private Access() {
    }

    public static Object get(Object target, String fieldName) {
        return read(target, target.getClass(), fieldName);
    }

    public static Object getStatic(Class<?> owner, String fieldName) {
        return read(null, owner, fieldName);
    }

    private static Object read(Object target, Class<?> owner, String fieldName) {
        Field field = resolveField(owner, fieldName);
        try {
            return field.get(target);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot read " + owner.getName() + '.' + fieldName, e);
        }
    }

    public static void set(Object target, String fieldName, Object value) {
        write(target, target.getClass(), fieldName, value);
    }

    public static void setStatic(Class<?> owner, String fieldName, Object value) {
        write(null, owner, fieldName, value);
    }

    private static void write(Object target, Class<?> owner, String fieldName, Object value) {
        Field field = resolveField(owner, fieldName);
        try {
            field.set(target, coerce(field.getType(), value));
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot write " + owner.getName() + '.' + fieldName, e);
        }
    }

    private static Object coerce(Class<?> type, Object value) {
        if (value == null || type.isInstance(value)) {
            return value;
        }
        if (type == boolean.class) {
            return (Boolean) value;
        }
        if (type == byte.class) {
            return ((Number) value).byteValue();
        }
        if (type == short.class) {
            return ((Number) value).shortValue();
        }
        if (type == int.class) {
            return ((Number) value).intValue();
        }
        if (type == long.class) {
            return ((Number) value).longValue();
        }
        if (type == float.class) {
            return ((Number) value).floatValue();
        }
        if (type == double.class) {
            return ((Number) value).doubleValue();
        }
        if (type == char.class) {
            return (Character) value;
        }
        return value;
    }

    /** Invokes an instance method by name, inferring the signature from the argument values. */
    public static Object call(Object target, String methodName, Object... args) {
        return invoke(target, target.getClass(), methodName, args);
    }

    public static Object callStatic(Class<?> owner, String methodName, Object... args) {
        return invoke(null, owner, methodName, args);
    }

    /** Invokes an instance method with an explicit signature. */
    public static Object callExact(Object target, String methodName, Class<?>[] parameterTypes, Object... args) {
        Method method = resolveMethod(target.getClass(), methodName, parameterTypes);
        try {
            return method.invoke(target, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot invoke " + target.getClass().getName() + '.' + methodName, e);
        }
    }

    private static Object invoke(Object target, Class<?> owner, String methodName, Object... args) {
        Object[] arguments = args == null ? new Object[0] : args;
        Class<?>[] parameterTypes = new Class<?>[arguments.length];
        for (int i = 0; i < arguments.length; i++) {
            parameterTypes[i] = arguments[i] == null ? Object.class : arguments[i].getClass();
        }
        Method method = resolveMethodByValues(owner, methodName, parameterTypes);
        try {
            return method.invoke(target, arguments);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot invoke " + owner.getName() + '.' + methodName, e);
        }
    }

    private static Field resolveField(Class<?> owner, String name) {
        String key = owner.getName() + '#' + name;
        Field cached = FIELDS.get(key);
        if (cached != null) {
            return cached;
        }
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                FIELDS.put(key, field);
                return field;
            } catch (NoSuchFieldException ignored) {
                // keep walking up
            }
        }
        throw new IllegalStateException("No field " + name + " on " + owner.getName() + " or its superclasses");
    }

    private static Method resolveMethod(Class<?> owner, String name, Class<?>[] parameterTypes) {
        String key = owner.getName() + '#' + name + Arrays.toString(parameterTypes);
        Method cached = METHODS.get(key);
        if (cached != null) {
            return cached;
        }
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try {
                Method method = current.getDeclaredMethod(name, parameterTypes);
                method.setAccessible(true);
                METHODS.put(key, method);
                return method;
            } catch (NoSuchMethodException ignored) {
                // keep walking up
            }
        }
        throw new IllegalStateException("No method " + name + Arrays.toString(parameterTypes)
                + " on " + owner.getName() + " or its superclasses");
    }

    /** Matches by name and arity, allowing widening of boxed primitives to their parameter types. */
    private static Method resolveMethodByValues(Class<?> owner, String name, Class<?>[] argumentTypes) {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            for (Method method : current.getDeclaredMethods()) {
                if (!method.getName().equals(name) || method.getParameterCount() != argumentTypes.length) {
                    continue;
                }
                if (!signatureMatches(method.getParameterTypes(), argumentTypes)) {
                    continue;
                }
                method.setAccessible(true);
                METHODS.put(owner.getName() + '#' + name + Arrays.toString(method.getParameterTypes()), method);
                return method;
            }
        }
        throw new IllegalStateException("No method " + name + " with " + argumentTypes.length
                + " argument(s) on " + owner.getName() + " or its superclasses");
    }

    private static boolean signatureMatches(Class<?>[] parameterTypes, Class<?>[] argumentTypes) {
        for (int i = 0; i < parameterTypes.length; i++) {
            Class<?> parameter = wrap(parameterTypes[i]);
            if (!parameter.isAssignableFrom(argumentTypes[i])) {
                return false;
            }
        }
        return true;
    }

    private static Class<?> wrap(Class<?> type) {
        if (!type.isPrimitive()) {
            return type;
        }
        if (type == boolean.class) {
            return Boolean.class;
        }
        if (type == byte.class) {
            return Byte.class;
        }
        if (type == short.class) {
            return Short.class;
        }
        if (type == int.class) {
            return Integer.class;
        }
        if (type == long.class) {
            return Long.class;
        }
        if (type == float.class) {
            return Float.class;
        }
        if (type == double.class) {
            return Double.class;
        }
        if (type == char.class) {
            return Character.class;
        }
        return type;
    }

    public static boolean isStatic(Method method) {
        return Modifier.isStatic(method.getModifiers());
    }

    /** Reference-compatible aliases used by the ported utilities. */
    public static Object getStaticObject(Class<?> owner, String fieldName) {
        return getStatic(owner, fieldName);
    }

    @SuppressWarnings("unchecked")
    public static <T> T getObject(Class<?> owner, Object target, String fieldName) {
        return (T) get(target, fieldName);
    }

    public static int getSelectedSlot(net.minecraft.world.entity.player.Inventory inventory) {
        return (Integer) get(inventory, "selected");
    }

    public static java.util.List<net.minecraft.world.item.ItemStack> getInventoryItems(
            net.minecraft.world.entity.player.Inventory inventory) {
        java.util.List<net.minecraft.world.item.ItemStack> items = new java.util.ArrayList<>();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            items.add(inventory.getItem(i));
        }
        return items;
    }

    public static net.minecraft.world.phys.Vec2 getMoveVector(net.minecraft.client.player.ClientInput input) {
        return (net.minecraft.world.phys.Vec2) get(input, "moveVector");
    }

    public static void setMoveVector(net.minecraft.client.player.ClientInput input, net.minecraft.world.phys.Vec2 value) {
        set(input, "moveVector", value);
    }

    public static int getNoJumpDelay(net.minecraft.world.entity.LivingEntity entity) {
        return (Integer) get(entity, "noJumpDelay");
    }

    public static void setNoJumpDelay(net.minecraft.world.entity.LivingEntity entity, int ticks) {
        set(entity, "noJumpDelay", ticks);
    }
}
