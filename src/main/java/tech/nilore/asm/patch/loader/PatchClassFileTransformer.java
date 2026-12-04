package tech.nilore.asm.patch.loader;

import java.io.IOException;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.IllegalClassFormatException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Agent side {@link ClassFileTransformer} that rewrites patch targets while they are (re)defined.
 *
 * <p>The instance lives in the mod class loader, not in the agent class loader: the agent only
 * publishes the {@link java.lang.instrument.Instrumentation} handle through a system property, and
 * the mod installs a transformer built from classes it can actually see. Classes without a
 * registered patch are returned untouched ({@code null}).</p>
 *
 * <p>Set {@code -Dnilore.patch.dump=<dir>} to write every rewritten class to disk for inspection
 * with {@code javap -v}.</p>
 */
public final class PatchClassFileTransformer implements ClassFileTransformer {
    public static final String DUMP_DIR_PROPERTY = "nilore.patch.dump";

    private static final Logger LOGGER = LoggerFactory.getLogger("Nilore/PatchTransformer");

    private final Map<String, List<Class<?>>> index;
    private volatile int transformed;
    private volatile int skipped;

    public PatchClassFileTransformer() {
        this.index = PatchRegistry.byTarget();
    }

    public int transformedCount() {
        return transformed;
    }

    public int skippedCount() {
        return skipped;
    }

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
                            ProtectionDomain protectionDomain, byte[] classfileBuffer)
            throws IllegalClassFormatException {
        if (className == null) {
            return null;
        }
        List<Class<?>> patches = index.get(className);
        if (patches == null || patches.isEmpty()) {
            return null;
        }
        try {
            ClassReader reader = new ClassReader(classfileBuffer);
            ClassNode node = new ClassNode();
            reader.accept(node, ClassReader.SKIP_FRAMES);

            PatchReport report = new PatchReport();
            int applications = 0;
            for (Class<?> patch : patches) {
                applications += PatchTransformer.apply(patch, node, report);
            }
            if (!report.skipped().isEmpty()) {
                skipped += report.skipped().size();
                LOGGER.error("{} handler(s) did not apply on {}: {}", report.skipped().size(), className,
                        report.skipped());
            }
            if (applications == 0) {
                LOGGER.error("Patches for {} applied nothing — leaving class untouched", className);
                return null;
            }

            // Resolving common superclasses for stack map frames must go through the loader that
            // owns the target class (NeoForge's TransformingClassLoader), not ours.
            ClassLoader frameLoader = loader != null ? loader : Thread.currentThread().getContextClassLoader();
            ClassWriter writer = PatchClassWriter.create(reader, frameLoader);
            node.accept(writer);
            byte[] rewritten = writer.toByteArray();
            transformed++;
            LOGGER.info("Patched {} ({} handler application(s))", className, applications);
            dump(className, rewritten);
            return rewritten;
        } catch (Throwable failure) {
            LOGGER.error("Failed to patch {} — class left unmodified", className, failure);
            return null;
        }
    }

    private static void dump(String internalName, byte[] bytes) {
        String dumpDir = System.getProperty(DUMP_DIR_PROPERTY);
        if (dumpDir == null || dumpDir.isEmpty()) {
            return;
        }
        try {
            Path target = Path.of(dumpDir).resolve(internalName + ".class");
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(target, bytes);
        } catch (IOException e) {
            LOGGER.warn("Could not dump patched class {}", internalName, e);
        }
    }

    /** Every target this transformer knows about, for startup diagnostics. */
    public List<String> targetNames() {
        List<String> names = new ArrayList<>();
        for (String key : index.keySet()) {
            names.add(key);
        }
        return names;
    }
}
