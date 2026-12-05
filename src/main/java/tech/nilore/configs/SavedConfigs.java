package tech.nilore.configs;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.nilore.Nilore;
import tech.nilore.modules.Module;
import tech.nilore.values.HasValue;
import tech.nilore.values.Value;
import tech.nilore.values.ValueManager;

public final class SavedConfigs {
    private static final Logger LOGGER = LoggerFactory.getLogger("Nilore/SavedConfigs");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String EXTENSION = ".json";

    private SavedConfigs() {
    }

    public enum LoadResult {
        SUCCESS,
        NOT_FOUND,
        CORRUPT
    }

    public static File directory() {
        return ConfigsManager.ensureSavedConfigsDir();
    }

    public static boolean isValidName(String name) {
        return name != null
                && !name.isBlank()
                && name.length() <= 64
                && !name.contains("/")
                && !name.contains("\\")
                && !name.contains("..");
    }

    public static File file(String name) {
        return new File(directory(), name + EXTENSION);
    }

    public static List<String> list() {
        String[] files = directory().list((dir, fileName) ->
                fileName.toLowerCase(Locale.ROOT).endsWith(EXTENSION));
        if (files == null) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        for (String fileName : files) {
            names.add(fileName.substring(0, fileName.length() - EXTENSION.length()));
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    public static boolean save(String name) {
        JsonObject root = new JsonObject();
        root.add("modules", collectModules());
        root.add("values", collectValues());
        root.add("binds", collectBinds());
        try {
            AtomicWrite.writeAtomically(file(name).toPath(), writer -> writer.write(GSON.toJson(root)));
            return true;
        } catch (IOException e) {
            LOGGER.error("Failed to save config {}", name, e);
            return false;
        }
    }

    public static LoadResult load(String name) {
        File target = file(name);
        if (!target.isFile()) {
            return LoadResult.NOT_FOUND;
        }
        JsonObject root = read(target, name);
        if (root == null) {
            return LoadResult.CORRUPT;
        }
        return apply(root, name) ? LoadResult.SUCCESS : LoadResult.CORRUPT;
    }

    // ------------------------------------------------------------------ legacy live state

    public static boolean loadLegacyLive() {
        boolean any = false;
        for (String name : new String[]{"modules", "values", "binds"}) {
            File target = new File(ConfigsManager.CONFIG_DIR, name + EXTENSION);
            if (!target.isFile()) {
                continue;
            }
            any = true;
            JsonObject root = read(target, name);
            if (root == null) {
                continue;
            }
            boolean previous = ConfigsManager.beginApplyingConfig();
            try {
                switch (name) {
                    case "modules", "values" -> applyLegacyFlat(root, name);
                    case "binds" -> applyBinds(root);
                    default -> {
                    }
                }
            } catch (RuntimeException e) {
                LOGGER.error("Failed to apply legacy live config {}", name, e);
            } finally {
                ConfigsManager.endApplyingConfig(previous);
            }
        }
        return any;
    }

    private static void applyLegacyFlat(JsonObject root, String kind) {
        JsonObject wrapped = new JsonObject();
        wrapped.add(kind, root);
        if ("modules".equals(kind)) {
            applyModules(wrapped);
        } else {
            applyValues(wrapped);
        }
    }

    // ------------------------------------------------------------------ collect

    private static JsonObject collectModules() {
        JsonObject modules = new JsonObject();
        for (Module module : Nilore.getInstance().getModuleManager().getModules()) {
            modules.addProperty(module.getName(), module.isEnabled());
        }
        return modules;
    }

    private static JsonObject collectValues() {
        JsonObject values = new JsonObject();
        for (Value value : Nilore.getInstance().getValueManager().getValues()) {
            HasValue owner = value.getKey();
            if (owner == null || owner.getName() == null) {
                continue;
            }
            JsonObject bucket = values.getAsJsonObject(owner.getName());
            if (bucket == null) {
                bucket = new JsonObject();
                values.add(owner.getName(), bucket);
            }
            try {
                switch (value.getValueType()) {
                    case BOOLEAN -> bucket.addProperty("B:" + value.getName(),
                            value.getBooleanValue().getCurrentValue());
                    case FLOAT -> bucket.addProperty("F:" + value.getName(),
                            value.getFloatValue().getCurrentValue());
                    case MODE -> bucket.addProperty("M:" + value.getName(),
                            value.getModeValue().getCurrentMode());
                    case STRING -> bucket.addProperty("S:" + value.getName(),
                            value.getStringValue().getCurrentValue());
                }
            } catch (RuntimeException e) {
                LOGGER.warn("Failed to save value {} of {}", value.getName(), owner.getName(), e);
            }
        }
        return values;
    }

    private static JsonObject collectBinds() {
        JsonObject moduleKeys = new JsonObject();
        for (Module module : Nilore.getInstance().getModuleManager().getModules()) {
            String name = KeyNames.save(module.getKey());
            if (name != null) {
                moduleKeys.addProperty(module.getName(), name);
            }
        }
        return moduleKeys;
    }

    // ------------------------------------------------------------------ apply

    private static boolean apply(JsonObject root, String name) {
        boolean previous = ConfigsManager.beginApplyingConfig();
        try {
            applyModules(root);
            applyValues(root);
            applyBinds(root);
        } catch (RuntimeException e) {
            LOGGER.error("Failed to apply config {}", name, e);
            return false;
        } finally {
            ConfigsManager.endApplyingConfig(previous);
        }
        LiveConfig.saveAll();
        return true;
    }

    private static JsonObject read(File target, String name) {
        try {
            JsonElement element = JsonParser.parseString(
                    Files.readString(target.toPath(), StandardCharsets.UTF_8));
            return element.isJsonObject() ? element.getAsJsonObject() : null;
        } catch (Exception e) {
            LOGGER.error("Failed to read config {}", name, e);
            return null;
        }
    }

    private static void applyModules(JsonObject root) {
        JsonElement element = root.get("modules");
        if (element == null || !element.isJsonObject()) {
            return;
        }
        var moduleManager = Nilore.getInstance().getModuleManager();
        for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
            try {
                var module = moduleManager.getModule(entry.getKey());
                if (module != null && entry.getValue().isJsonPrimitive()) {
                    module.setEnabled(entry.getValue().getAsBoolean());
                }
            } catch (RuntimeException e) {
                LOGGER.warn("Config references unknown module {}", entry.getKey());
            }
        }
    }

    private static void applyValues(JsonObject root) {
        JsonElement element = root.get("values");
        if (element == null || !element.isJsonObject()) {
            return;
        }
        var hasValueManager = Nilore.getInstance().getHasValueManager();
        ValueManager valueManager = Nilore.getInstance().getValueManager();

        for (Map.Entry<String, JsonElement> ownerEntry : element.getAsJsonObject().entrySet()) {
            HasValue owner = hasValueManager.getHasValue(ownerEntry.getKey());
            if (owner == null || !ownerEntry.getValue().isJsonObject()) {
                continue;
            }
            for (Map.Entry<String, JsonElement> valueEntry : ownerEntry.getValue().getAsJsonObject().entrySet()) {
                String key = valueEntry.getKey();
                int separator = key.indexOf(':');
                if (separator != 1 || !valueEntry.getValue().isJsonPrimitive()) {
                    continue;
                }
                String typeCode = key.substring(0, 1);
                String valueName = key.substring(separator + 1);
                if ("Aurora".equalsIgnoreCase(ownerEntry.getKey()) && "Time".equalsIgnoreCase(valueName)) {
                    continue;
                }
                try {
                    Value value = valueManager.getValue(owner, valueName);
                    applyValue(value, typeCode, valueEntry.getValue());
                } catch (RuntimeException e) {
                    LOGGER.warn("Config references unknown value {} of {}", valueName, ownerEntry.getKey());
                }
            }
        }
    }

    private static void applyBinds(JsonObject root) {
        JsonElement element = root.get("binds");
        if (element == null || !element.isJsonObject()) {
            return;
        }
        for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
            try {
                Module module = Nilore.getInstance().getModuleManager().getModule(entry.getKey());
                if (module != null && entry.getValue().isJsonPrimitive()) {
                    module.setKey(KeyNames.parse(entry.getValue().getAsString()));
                }
            } catch (RuntimeException e) {
                LOGGER.warn("Binds reference unknown module {}", entry.getKey());
            }
        }
    }

    private static void applyValue(Value value, String typeCode, JsonElement raw) {
        String text = raw.getAsString();
        switch (typeCode) {
            case "B" -> value.getBooleanValue().setCurrentValue(raw.getAsBoolean());
            case "F" -> value.getFloatValue().setCurrentValue(raw.getAsFloat());
            case "S" -> value.getStringValue().setCurrentValue(text);
            case "M" -> {
                var mode = value.getModeValue();
                String[] modes = mode.getValues();
                for (int i = 0; i < modes.length; i++) {
                    if (modes[i].equals(text)) {
                        mode.setCurrentValue(i);
                        return;
                    }
                }
                LOGGER.warn("Config references unknown mode \"{}\" for {}", text, value.getName());
            }
            default -> LOGGER.warn("Config uses unknown value type code \"{}\"", typeCode);
        }
    }
}
