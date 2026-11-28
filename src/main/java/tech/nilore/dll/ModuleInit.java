package tech.nilore.dll;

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
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.nilore.asm.patch.loader.PatchAgent;
import tech.nilore.utils.Resources;

/**
 * DLL injection bridge: moves the whole client jar onto NeoForge's game class loader.
 *
 * <p>The native injector attaches the agent ({@code PatchAgent.agentmain} publishes the
 * {@link Instrumentation} handle), then loads this class through a throwaway
 * {@code URLClassLoader(parent = gameLoader)} and calls {@code load(String, ClassLoader)}.</p>
 *
 * <p>Why the classes have to move: retransformed Minecraft methods carry
 * {@code INVOKESTATIC tech/nilore/asm/patch/impl/...} references. The JVM resolves those against
 * the defining loader of the class that contains them (the game loader). If the patch classes only
 * existed in the sibling {@code URLClassLoader}, resolution would fail with
 * {@code NoClassDefFoundError} on the first tick.</p>
 *
 * <p>Because the game loader never learns about the jar, every non-class entry is extracted to a
 * temporary directory published as {@link Resources#RESOURCE_DIR_PROPERTY}; {@link Resources} reads
 * fonts, shaders and the potion table from there.</p>
 *
 * <p>The build renames every {@code tech.nilore.**} class to an opaque name, so the native side
 * loads this class by the name written into {@code native/dll/src/generated_names.h}. The
 * {@code load(String, ClassLoader)} signature is preserved by the rename.</p>
 */
public final class ModuleInit {
    private static final Logger LOGGER = LoggerFactory.getLogger("Nilore/DllBridge");

    private ModuleInit() {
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

        Path resourceDir = Paths.get(System.getProperty("java.io.tmpdir"),
                "nilore-resources-" + ProcessHandle.current().pid());
        Files.createDirectories(resourceDir);

        // Classes are defined in pass 2 so a class can wait for its superclass; everything else is
        // a resource and is simply written out.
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

        System.setProperty(Resources.RESOURCE_DIR_PROPERTY, resourceDir.toAbsolutePath().toString());

        long elapsed = (System.nanoTime() - start) / 1_000_000L;
        LOGGER.info("Defined {} class(es), extracted {} resource(s) to {} ({} ms)",
                classCount, resourceCount, resourceDir, elapsed);

        Class<?> bootstrap = Class.forName("tech.nilore.dll.ClientInit", true, gameLoader);
        LOGGER.info("ClientInit loader (expected game loader): {}", bootstrap.getClassLoader());
        bootstrap.getMethod("start", String.class).invoke(null, jarPath);
    }

    /**
     * Defines classes in repeated passes, retrying whatever failed once its dependencies exist.
     * Stops when everything is defined or a full pass makes no progress.
     */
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
                    // Retried next pass once its superclass/interface has been defined.
                }
            }
        }
        return defined;
    }

    /** Opens {@code java.base/java.lang} so reflective {@code defineClass} works without JVM flags. */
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
