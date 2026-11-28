package tech.nilore.asm.patch.loader;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;

/**
 * {@link ClassWriter} that recomputes stack map frames against a specific class loader.
 *
 * <p>NeoForge loads Minecraft through its own transforming class loader, so resolving common
 * superclasses has to go through that loader rather than the one that loaded this class. Any
 * resolution failure falls back to {@code java/lang/Object}, which keeps the writer productive on
 * classes whose optional dependencies are absent.</p>
 */
public final class PatchClassWriter extends ClassWriter {
    private final ClassLoader loader;

    private PatchClassWriter(ClassReader reader, ClassLoader loader) {
        super(reader, ClassWriter.COMPUTE_FRAMES);
        this.loader = loader;
    }

    public static PatchClassWriter create(ClassReader reader, ClassLoader loader) {
        return new PatchClassWriter(reader, loader);
    }

    @Override
    protected ClassLoader getClassLoader() {
        return loader;
    }

    @Override
    protected String getCommonSuperClass(String type1, String type2) {
        try {
            Class<?> class1 = Class.forName(type1.replace('/', '.'), false, loader);
            Class<?> class2 = Class.forName(type2.replace('/', '.'), false, loader);
            if (class1.isAssignableFrom(class2)) {
                return type1;
            }
            if (class2.isAssignableFrom(class1)) {
                return type2;
            }
            if (class1.isInterface() || class2.isInterface()) {
                return "java/lang/Object";
            }
            Class<?> walker = class1;
            do {
                walker = walker.getSuperclass();
            } while (walker != null && !walker.isAssignableFrom(class2));
            return walker == null ? "java/lang/Object" : walker.getName().replace('.', '/');
        } catch (Throwable ignored) {
            return "java/lang/Object";
        }
    }
}
