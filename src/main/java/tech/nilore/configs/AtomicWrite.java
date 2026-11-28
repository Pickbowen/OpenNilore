package tech.nilore.configs;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Write-through-a-temp-file helper for config persistence.
 *
 * <p>Writing a config target in place means a crash leaves a truncated file that the next launch
 * reads as "no settings at all". Every write lands in a sibling {@code .tmp} first and is renamed
 * into place afterwards — the target is replaced, never appended to, so saving twice under one name
 * leaves exactly the newest content.</p>
 */
public final class AtomicWrite {

    @FunctionalInterface
    public interface Body {
        void writeTo(BufferedWriter writer) throws IOException;
    }

    private AtomicWrite() {
    }

    public static void writeAtomically(Path target, Body body) throws IOException {
        Path fileName = target.getFileName();
        if (fileName == null) {
            throw new IOException("Config target has no file name: " + target);
        }
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tmp = target.resolveSibling(fileName + ".tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                body.writeTo(writer);
            }
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
