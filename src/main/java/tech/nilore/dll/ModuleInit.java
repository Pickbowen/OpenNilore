package tech.nilore.dll;

import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.nilore.asm.patch.loader.PatchAgent;
import tech.nilore.utils.Resources;

public final class ModuleInit {
    private static final Logger LOGGER = LoggerFactory.getLogger("Nilore/DllBridge");

    private ModuleInit() {
    }

    public static void prepare(String jarPath, ClassLoader gameLoader) throws Throwable {
        long start = System.nanoTime();
        LOGGER.info("ModuleInit.prepare jar={} gameLoader={}", jarPath, gameLoader);

        Path resourceDir = extractResources(jarPath);

        long elapsed = (System.nanoTime() - start) / 1_000_000L;
        LOGGER.info("Resources ready in {} ms", elapsed);

        Class<?> bootstrap = Class.forName("tech.nilore.dll.ClientInit", true, gameLoader);
        LOGGER.info("ClientInit loader (expected game loader): {}", bootstrap.getClassLoader());
        bootstrap.getMethod("startJvmti", String.class).invoke(null, jarPath);
    }

    public static byte[] transform(String internalName, byte[] bytes) {
        return tech.nilore.asm.patch.PatchBootstrap.transform(internalName, bytes);
    }

    public static String[] targets() {
        return tech.nilore.asm.patch.PatchBootstrap.targetInternalNames();
    }

    private static Path extractResources(String jarPath) throws IOException {
        String tmpDir = System.getProperty("java.io.tmpdir");
        if (tmpDir == null || tmpDir.isEmpty()) {
            tmpDir = ".";
        }
        Path resourceDir = Paths.get(tmpDir, randomDirName()).toAbsolutePath().normalize();
        Files.createDirectories(resourceDir);

        int count = 0;
        int rejected = 0;
        try (ZipFile zip = new ZipFile(jarPath)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName();
                if (name.startsWith("META-INF/") || name.endsWith(".class")) {
                    continue;
                }
                try {
                    Path target = resourceDir.resolve(name).normalize();
                    if (!target.startsWith(resourceDir)) {
                        LOGGER.warn("Skipping suspicious jar entry {}", name);
                        rejected++;
                        continue;
                    }
                    byte[] bytes;
                    try (InputStream stream = zip.getInputStream(entry)) {
                        bytes = stream.readAllBytes();
                    }
                    Path parent = target.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    Files.write(target, bytes);
                    count++;
                } catch (IOException | RuntimeException bad) {
                    LOGGER.warn("Skipping jar entry {}: {}", name, bad.toString());
                    rejected++;
                }
            }
        }
        LOGGER.info("Extracted {} resource(s), {} rejected", count, rejected);
        Resources.publish(resourceDir);
        scheduleCleanup(resourceDir);
        return resourceDir;
    }

    private static void scheduleCleanup(Path resourceDir) {
        try {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try (java.util.stream.Stream<Path> walk = Files.walk(resourceDir)) {
                    walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                        }
                    });
                } catch (IOException ignored) {
                }
            }, "nilore-tmp-cleanup"));
        } catch (Throwable ignored) {
        }
    }

    public static void load(String jarPath, ClassLoader gameLoader) throws Throwable {
        long start = System.nanoTime();
        LOGGER.info("ModuleInit.load jar={} gameLoader={}", jarPath, gameLoader);

        Instrumentation instrumentation = PatchAgent.getInstrumentation();
        if (instrumentation == null) {
            throw new IllegalStateException("No Instrumentation handle — did the native agent attach run?");
        }
        openJavaBaseToSelf(instrumentation);

        Method defineClass = ClassLoader.class.getDeclaredMethod(
                "defineClass", String.class, byte[].class, int.class, int.class);
        defineClass.setAccessible(true);

        Path resourceDir = Paths.get(System.getProperty("java.io.tmpdir"), randomDirName());
        Files.createDirectories(resourceDir);

        LinkedHashMap<String, byte[]> pendingClasses = new LinkedHashMap<>();
        int resourceCount = 0;

        try (ZipFile zip = new ZipFile(jarPath)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName();
                if (name.startsWith("META-INF/")) {
                    continue;
                }
                byte[] bytes;
                try (InputStream stream = zip.getInputStream(entry)) {
                    bytes = stream.readAllBytes();
                }
                if (name.endsWith(".class")) {
                    String className = name.substring(0, name.length() - 6).replace('/', '.');
                    if (className.equals(ModuleInit.class.getName())) {
                        continue;
                    }
                    pendingClasses.put(className, bytes);
                } else {
                    Path target = resourceDir.resolve(name);
                    Path parent = target.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    Files.write(target, bytes);
                    resourceCount++;
                }
            }
        }

        int classCount = defineUntilFixedPoint(defineClass, gameLoader, pendingClasses);
        if (!pendingClasses.isEmpty()) {
            LOGGER.warn("{} class(es) could not be defined on the game loader:", pendingClasses.size());
            for (Map.Entry<String, byte[]> entry : pendingClasses.entrySet()) {
                try {
                    defineClass.invoke(gameLoader, entry.getKey(), entry.getValue(), 0, entry.getValue().length);
                } catch (Throwable failure) {
                    Throwable cause = failure.getCause() != null ? failure.getCause() : failure;
                    LOGGER.warn("  {} -> {}", entry.getKey(), cause.toString());
                }
            }
        }

        Resources.publish(resourceDir);

        long elapsed = (System.nanoTime() - start) / 1_000_000L;
        LOGGER.info("Defined {} class(es), extracted {} resource(s) to {} ({} ms)",
                classCount, resourceCount, resourceDir, elapsed);

        Class<?> bootstrap = Class.forName("tech.nilore.dll.ClientInit", true, gameLoader);
        LOGGER.info("ClientInit loader (expected game loader): {}", bootstrap.getClassLoader());
        bootstrap.getMethod("start", String.class).invoke(null, jarPath);
    }

    private static int defineUntilFixedPoint(Method defineClass, ClassLoader gameLoader,
                                             LinkedHashMap<String, byte[]> pending) {
        int defined = 0;
        boolean progressed = true;
        while (progressed && !pending.isEmpty()) {
            progressed = false;
            Iterator<Map.Entry<String, byte[]>> iterator = pending.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<String, byte[]> entry = iterator.next();
                try {
                    defineClass.invoke(gameLoader, entry.getKey(), entry.getValue(), 0, entry.getValue().length);
                    iterator.remove();
                    progressed = true;
                    defined++;
                } catch (Throwable ignored) {
                }
            }
        }
        return defined;
    }

    private static String randomDirName() {
        final String alphabet = "abcdefghijklmnopqrstuvwxyz0123456789";
        StringBuilder sb = new StringBuilder(16);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 16; i++) {
            sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return sb.toString();
    }

    private static void openJavaBaseToSelf(Instrumentation instrumentation) {
        try {
            instrumentation.redefineModule(
                    ClassLoader.class.getModule(),
                    Set.of(),
                    Map.of(),
                    Map.of("java.lang", Set.of(ModuleInit.class.getModule())),
                    Set.of(),
                    Map.of());
        } catch (Throwable failure) {
            LOGGER.warn("redefineModule for java.base/java.lang failed (already open?): {}", failure.toString());
        }
    }
}
