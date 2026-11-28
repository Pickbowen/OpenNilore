package tech.nilore.utils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Resource lookup that works on both startup paths.
 *
 * <p>On the mod path the jar sits on the transforming class loader, so
 * {@code Class#getResourceAsStream} finds everything. On the DLL injection path the classes are
 * re-defined onto NeoForge's game class loader by {@code tech.nilore.dll.ModuleInit}, and that
 * loader never learns about the jar — resources would silently resolve to {@code null}, which shows
 * up much later as "Font not found" or an empty shader program.</p>
 *
 * <p>{@code ModuleInit} extracts every non-class entry to a temporary directory and publishes it as
 * the {@code svc.resources} system property; this class falls back to that directory before giving
 * up.</p>
 */
public final class Resources {
    public static final String RESOURCE_DIR_PROPERTY = "svc.resources";

    private Resources() {
    }

    /**
     * Opens a jar resource by absolute classpath name (leading {@code /} allowed).
     *
     * @return the stream, or {@code null} when neither the class path nor the extraction directory
     *         has it
     */
    public static InputStream open(String path) {
        InputStream stream = Resources.class.getResourceAsStream(path);
        if (stream != null) {
            return stream;
        }
        return openFromExtractionDir(path);
    }

    /** Opens a jar resource relative to {@code anchor}'s package. */
    public static InputStream openRelative(Class<?> anchor, String path) {
        InputStream stream = anchor.getResourceAsStream(path);
        if (stream != null) {
            return stream;
        }
        if (path.startsWith("/")) {
            return openFromExtractionDir(path);
        }
        String packagePath = anchor.getPackageName().replace('.', '/');
        return openFromExtractionDir("/" + packagePath + "/" + path);
    }

    private static InputStream openFromExtractionDir(String path) {
        String directory = System.getProperty(RESOURCE_DIR_PROPERTY);
        if (directory == null || directory.isEmpty()) {
            return null;
        }
        String relative = path.startsWith("/") ? path.substring(1) : path;
        Path file = Path.of(directory, relative);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            return Files.newInputStream(file);
        } catch (IOException e) {
            return null;
        }
    }
}
