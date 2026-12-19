package tech.nilore.configs;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.nilore.Nilore;
import tech.nilore.exceptions.NoSuchModuleException;
import tech.nilore.modules.Module;
import tech.nilore.values.HasValue;
import tech.nilore.values.Value;

public final class LiveConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("Nilore/LiveConfig");
    public static final String MODULES_FILE = "modules.cfg";
    public static final String VALUES_FILE = "values.cfg";

    private static String lastModules;
    private static String lastValues;

    private LiveConfig() {
    }

    public static File modulesFile() {
        return new File(ConfigsManager.CONFIG_DIR, MODULES_FILE);
    }

    public static File valuesFile() {
        return new File(ConfigsManager.CONFIG_DIR, VALUES_FILE);
    }

    public static boolean exists() {
        return modulesFile().isFile() || valuesFile().isFile();
    }

    // ------------------------------------------------------------------ read

    public static boolean loadAll() {
        boolean any = false;
        if (modulesFile().isFile()) {
            any = true;
            try {
                readModules();
            } catch (Exception e) {
                LOGGER.error("Failed to read {}", MODULES_FILE, e);
            }
        }
        if (valuesFile().isFile()) {
            any = true;
            try {
                readValues();
            } catch (Exception e) {
                LOGGER.error("Failed to read {}", VALUES_FILE, e);
            }
        }
        return any;
    }

    private static void readModules() throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(modulesFile().toPath(), StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                String[] parts = line.split(":", 3);
                if (parts.length != 3) {
                    LOGGER.error("Failed to read line {}!", line);
                    continue;
                }
                try {
                    Module module = Nilore.getInstance().getModuleManager().getModule(parts[0]);
                    if (module == null) {
                        continue;
                    }
                    module.setKey(Integer.parseInt(parts[1].trim()));
                    module.setEnabled(Boolean.parseBoolean(parts[2].trim()));
                } catch (NoSuchModuleException ignored) {
                    // Drop persisted state for modules that no longer exist.
                } catch (RuntimeException e) {
                    LOGGER.error("Failed to read line {}!", line, e);
                }
            }
        }
    }

    private static void readValues() throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(valuesFile().toPath(), StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                try {
                    String[] parts = line.split(":", 4);
                    if (parts.length != 4) {
                        LOGGER.error("Failed to read line {}!", line);
                        continue;
                    }
                    String type = parts[0];
                    String ownerName = parts[1];
                    String valueName = parts[2];
                    String raw = parts[3];
                    if ("Aurora".equalsIgnoreCase(ownerName) && "Time".equalsIgnoreCase(valueName)) {
                        continue;
                    }
                    HasValue owner = Nilore.getInstance().getHasValueManager().getHasValue(ownerName);
                    if (owner == null) {
                        continue;
                    }
                    Value value = Nilore.getInstance().getValueManager().getValue(owner, valueName);
                    applyValue(value, type, raw);
                } catch (RuntimeException e) {
                    LOGGER.error("Failed to read line {}!", line, e);
                }
            }
        }
    }

    private static void applyValue(Value value, String type, String raw) {
        switch (type.trim()) {
            case "B" -> value.getBooleanValue().setCurrentValue(Boolean.parseBoolean(raw.trim()));
            case "F" -> value.getFloatValue().setCurrentValue(Float.parseFloat(raw.trim()));
            case "S" -> value.getStringValue().setCurrentValue(raw);
            case "M" -> {
                var mode = value.getModeValue();
                String[] modes = mode.getValues();
                for (int i = 0; i < modes.length; i++) {
                    if (modes[i].equals(raw)) {
                        mode.setCurrentValue(i);
                        return;
                    }
                }
                LOGGER.warn("Unknown mode \"{}\" for {}", raw, value.getName());
            }
            default -> LOGGER.warn("Unknown value type \"{}\"", type);
        }
    }

    // ------------------------------------------------------------------ write

    public static void saveAll() {
        write(modulesFile(), buildModules(), true);
        write(valuesFile(), buildValues(), true);
    }

    /** Real-time writer: only files whose contents changed are rewritten. */
    public static void flush() {
        write(modulesFile(), buildModules(), false);
        write(valuesFile(), buildValues(), false);
    }

    private static void write(File file, String content, boolean force) {
        String previous = file == modulesFile() ? lastModules : lastValues;
        if (!force && content.equals(previous)) {
            return;
        }
        try {
            AtomicWrite.writeAtomically(file.toPath(), writer -> writer.write(content));
            if (file == modulesFile()) {
                lastModules = content;
            } else {
                lastValues = content;
            }
        } catch (IOException e) {
            LOGGER.error("Failed to write {}", file.getName(), e);
        }
    }

    private static String buildModules() {
        StringBuilder builder = new StringBuilder();
        for (Module module : Nilore.getInstance().getModuleManager().getModules()) {
            builder.append(module.getName())
                    .append(':')
                    .append(module.getKey())
                    .append(':')
                    .append(module.isEnabled())
                    .append('\n');
        }
        return builder.toString();
    }

    private static String buildValues() {
        StringBuilder builder = new StringBuilder();
        for (Value value : Nilore.getInstance().getValueManager().getValues()) {
            HasValue owner = value.getKey();
            if (owner == null || owner.getName() == null) {
                continue;
            }
            try {
                String line = switch (value.getValueType()) {
                    case BOOLEAN -> "B:" + owner.getName() + ':' + value.getName() + ':' + value.getBooleanValue().getCurrentValue();
                    case FLOAT -> "F:" + owner.getName() + ':' + value.getName() + ':' + value.getFloatValue().getCurrentValue();
                    case MODE -> "M:" + owner.getName() + ':' + value.getName() + ':' + value.getModeValue().getCurrentMode();
                    case STRING -> "S:" + owner.getName() + ':' + value.getName() + ':' + value.getStringValue().getCurrentValue();
                };
                builder.append(line.replace('\n', ' ')).append('\n');
            } catch (RuntimeException e) {
                LOGGER.warn("Failed to save value {} of {}", value.getName(), owner.getName(), e);
            }
        }
        return builder.toString();
    }
}
