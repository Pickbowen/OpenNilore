package tech.nilore.asm.patch.loader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PatchRewriter {
    public static final String DUMP_DIR_PROPERTY = "nilore.patch.dump";

    private static final Logger LOGGER = LoggerFactory.getLogger("Nilore/PatchTransformer");

    protected final Map<String, List<Class<?>>> index;
    private final java.util.concurrent.atomic.AtomicInteger transformed =
            new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger skipped =
            new java.util.concurrent.atomic.AtomicInteger();

    public PatchRewriter() {
        this.index = PatchRegistry.byTarget();
    }

    public int transformedCount() {
        return transformed.get();
    }

    public int skippedCount() {
        return skipped.get();
    }

    public byte[] rewrite(ClassLoader loader, String className, byte[] classfileBuffer) {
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
                skipped.addAndGet(report.skipped().size());
                LOGGER.error("{} handler(s) did not apply on {}: {}", report.skipped().size(), className,
                        report.skipped());
            }
            if (applications == 0) {
                LOGGER.error("Patches for {} applied nothing — leaving class untouched", className);
                return null;
            }

            ClassLoader frameLoader = loader != null ? loader : Thread.currentThread().getContextClassLoader();
            ClassWriter writer = PatchClassWriter.create(reader, frameLoader);
            node.accept(writer);
            byte[] rewritten = writer.toByteArray();
            try {
                dump(className, rewritten);
            } catch (Throwable ignored) {
            }
            transformed.incrementAndGet();
            LOGGER.info("Patched {} ({} handler application(s))", className, applications);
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

    public List<String> targetNames() {
        return new ArrayList<>(index.keySet());
    }
}
