package tech.nilore.utils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

public final class Resources {
    private static volatile Path extractionDir;

    private Resources() {
    }

    public static void publish(Path directory) {
        extractionDir = directory == null ? null : directory.toAbsolutePath().normalize();
    }

    public static InputStream open(String path) {
        InputStream stream = Resources.class.getResourceAsStream(path);
        if (stream != null) {
            return stream;
        }
        return openFromExtractionDir(path);
    }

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
        Path directory = extractionDir;
        if (directory == null) {
            return null;
        }
        String relative = path.startsWith("/") ? path.substring(1) : path;
        Path file = directory.resolve(relative);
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
