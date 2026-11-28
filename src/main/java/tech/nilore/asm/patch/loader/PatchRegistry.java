package tech.nilore.asm.patch.loader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.objectweb.asm.Type;
import tech.nilore.asm.patch.annotation.Patch;

/**
 * Registry of every {@code @Patch} class that should be applied.
 *
 * <p>Registration is explicit (see {@code tech.nilore.asm.patch.PatchBootstrap}) so the set of
 * transformed classes is deterministic and visible in one place, exactly like a mixin config.</p>
 */
public final class PatchRegistry {
    private static final List<Class<?>> PATCHES = new CopyOnWriteArrayList<>();

    private PatchRegistry() {
    }

    public static void register(Class<?> patchClass) {
        if (!patchClass.isAnnotationPresent(Patch.class)) {
            throw new IllegalArgumentException(patchClass.getName() + " is missing @Patch");
        }
        if (!PATCHES.contains(patchClass)) {
            PATCHES.add(patchClass);
        }
    }

    public static List<Class<?>> getPatches() {
        return Collections.unmodifiableList(new ArrayList<>(PATCHES));
    }

    /** JVM internal name of the class each patch targets. */
    public static String targetOf(Class<?> patchClass) {
        return PatchTransformer.targetOwner(patchClass);
    }

    /** Target internal name to the patch classes that modify it. */
    public static Map<String, List<Class<?>>> byTarget() {
        Map<String, List<Class<?>>> index = new LinkedHashMap<>();
        for (Class<?> patch : PATCHES) {
            index.computeIfAbsent(targetOf(patch), key -> new ArrayList<>()).add(patch);
        }
        return index;
    }

    public static boolean isPatchedTarget(String internalName) {
        for (Class<?> patch : PATCHES) {
            if (targetOf(patch).equals(internalName)) {
                return true;
            }
        }
        return false;
    }

    /** {@code owner/name} helper kept for logging. */
    static String describeTarget(Class<?> patchClass) {
        Type type = Type.getObjectType(targetOf(patchClass));
        return type.getClassName();
    }
}
