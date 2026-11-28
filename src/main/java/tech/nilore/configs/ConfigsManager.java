package tech.nilore.configs;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.nilore.files.FileManager;

public final class ConfigsManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("Nilore/ConfigsManager");

    /** Live state folder. */
    public static final File CONFIG_DIR = new File(FileManager.clientFolder, "configs");

    /** Named profiles folder, next to {@code configs/}. */
    public static final File SAVED_CONFIGS_DIR = new File(FileManager.clientFolder, "saved_configs");

    /** Minimum gap between two real-time writes of the live files. */
    private static final long FLUSH_INTERVAL_MS = 250L;

    private long lastFlushMs;

    /**
     * True while a stored profile is being applied. Restoring a profile flips modules through
     * {@code setEnabled}, which fires a toggle event per module; the UI reads this flag to stay
     * quiet about changes the user never made.
     */
    private static volatile boolean applyingConfig;

    public ConfigsManager() {
        ensureConfigDir();
        ensureSavedConfigsDir();
        migrateLegacyFiles();
    }

    public static File ensureConfigDir() {
        if (!CONFIG_DIR.exists() && CONFIG_DIR.mkdirs()) {
            LOGGER.info("Created config folder {}", CONFIG_DIR);
        }
        return CONFIG_DIR;
    }

    public static File ensureSavedConfigsDir() {
        if (!SAVED_CONFIGS_DIR.exists() && SAVED_CONFIGS_DIR.mkdirs()) {
            LOGGER.info("Created saved configs folder {}", SAVED_CONFIGS_DIR);
        }
        return SAVED_CONFIGS_DIR;
    }

    private static void migrateLegacyFiles() {
        File[] strays = CONFIG_DIR.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".json"));
        if (strays != null) {
            for (File stray : strays) {
                String lower = stray.getName().toLowerCase(Locale.ROOT);
                // Legacy live state (modules.json / values.json / binds.json) is imported once by
                // SavedConfigs#loadLegacyLive and then superseded by the .cfg files.
                if (lower.equals("modules.json") || lower.equals("values.json") || lower.equals("binds.json")) {
                    continue;
                }
                try {
                    Files.copy(stray.toPath(), SAVED_CONFIGS_DIR.toPath().resolve(stray.getName()),
                            StandardCopyOption.REPLACE_EXISTING);
                    Files.deleteIfExists(stray.toPath());
                    LOGGER.info("Moved profile {} into saved_configs/", stray.getName());
                } catch (IOException e) {
                    LOGGER.warn("Could not move {} into saved_configs/", stray.getName(), e);
                }
            }
        }
        try (Stream<Path> entries = Files.list(CONFIG_DIR.toPath())) {
            for (Path entry : (Iterable<Path>) entries::iterator) {
                String lower = entry.getFileName().toString().toLowerCase(Locale.ROOT);
                if (lower.endsWith(".bak") || lower.endsWith(".tmp")) {
                    Files.deleteIfExists(entry);
                }
            }
        } catch (IOException e) {
            LOGGER.warn("Could not clean the config folder", e);
        }
    }

    public static boolean isApplyingConfig() {
        return applyingConfig;
    }

    /** Enters silent-apply mode; returns the previous state so nesting stays safe. */
    public static boolean beginApplyingConfig() {
        boolean previous = applyingConfig;
        applyingConfig = true;
        return previous;
    }

    public static void endApplyingConfig(boolean previous) {
        applyingConfig = previous;
    }

    public void loadSession() {
        if (LiveConfig.exists()) {
            boolean previous = beginApplyingConfig();
            try {
                LOGGER.info("Startup live state -> {}", LiveConfig.loadAll());
            } finally {
                endApplyingConfig(previous);
            }
            return;
        }

        // First run on this layout: import whatever the previous build left behind, then convert to
        // the .cfg files so the next launch takes the normal path.
        if (SavedConfigs.loadLegacyLive()) {
            LOGGER.info("Imported legacy live config, converted to {}/{}", LiveConfig.MODULES_FILE, LiveConfig.VALUES_FILE);
            LiveConfig.saveAll();
            return;
        }

        if (SavedConfigs.file("default").isFile()) {
            LOGGER.info("Startup saved_configs/default profile -> {}", SavedConfigs.load("default"));
            return;
        }
        LOGGER.info("No stored state yet; starting from defaults");
    }

    public void reloadAll() {
        boolean previous = beginApplyingConfig();
        try {
            LiveConfig.loadAll();
        } finally {
            endApplyingConfig(previous);
        }
    }

    public void saveAll() {
        LiveConfig.saveAll();
    }

    public void tick() {
        long now = System.currentTimeMillis();
        if (now - this.lastFlushMs < FLUSH_INTERVAL_MS) {
            return;
        }
        this.lastFlushMs = now;
        LiveConfig.flush();
    }
}
