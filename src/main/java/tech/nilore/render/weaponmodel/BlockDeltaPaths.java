package tech.nilore.render.weaponmodel;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** Resolves the external Block Delta pack from the client's {@code .nilore} configuration folder. */
public final class BlockDeltaPaths {
    private static Path cachedRoot;

    private BlockDeltaPaths() {
    }

    public static Path configDirectory() {
        String appData = System.getenv("APPDATA");
        Path base = appData != null && !appData.isBlank()
                ? Paths.get(appData)
                : Paths.get(System.getProperty("user.home"), "AppData", "Roaming");
        return base.toAbsolutePath().normalize().resolve(".nilore");
    }

    public static Path assetDirectory() {
        return configDirectory().resolve("blockdelta-config-assets");
    }

    public static boolean hasModels() {
        return root() != null;
    }

    public static synchronized Path root() {
        if (cachedRoot != null) {
            return cachedRoot;
        }
        cachedRoot = findRoot(assetDirectory());
        return cachedRoot;
    }

    static Path findRoot(Path input) {
        if (input == null) {
            return null;
        }
        for (Path candidate : new Path[] {input, input.resolve("blockdelta"), input.resolve("assets/blockdelta")}) {
            Path weapons = candidate.resolve("weapon");
            if (!Files.isDirectory(weapons)) {
                continue;
            }
            for (int i = 1; i <= 19; i++) {
                Path weapon = weapons.resolve((i < 10 ? "w0" : "w") + i);
                if (Files.isRegularFile(weapon.resolve("first_person.bin"))
                        || Files.isRegularFile(weapon.resolve("world.bin"))) {
                    return candidate.toAbsolutePath().normalize();
                }
            }
        }
        return null;
    }

    public static synchronized void reset() {
        cachedRoot = null;
    }
}
