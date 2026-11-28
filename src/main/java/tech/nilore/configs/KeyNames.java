package tech.nilore.configs;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Locale;

public final class KeyNames {
    private KeyNames() {
    }

    /** Round-trippable name for a stored key code, or {@code null} when the code means "unbound". */
    public static String save(int code) {
        if (code == 0 || code == InputConstants.UNKNOWN.getValue()) {
            return null;
        }
        if (code < 0) {
            return InputConstants.Type.MOUSE.getOrCreate(-code).getName();
        }
        return InputConstants.Type.KEYSYM.getOrCreate(code).getName();
    }

    /**
     * Parses a stored name back into the module key convention.
     *
     * @return the key code, or {@link InputConstants#UNKNOWN} when the name is unknown
     */
    public static int parse(String name) {
        if (name == null || name.isBlank() || name.equalsIgnoreCase("none")) {
            return InputConstants.UNKNOWN.getValue();
        }
        try {
            InputConstants.Key key = resolve(name.toLowerCase(Locale.ROOT));
            if (key == null || key.getValue() <= 0) {
                return InputConstants.UNKNOWN.getValue();
            }
            int value = key.getValue();
            return key.getType() == InputConstants.Type.MOUSE ? -value : value;
        } catch (RuntimeException e) {
            return InputConstants.UNKNOWN.getValue();
        }
    }

    /**
     * Resolves a user typed key token: {@code r}, {@code key.keyboard.r}, {@code left.shift},
     * {@code f4}, {@code m4} / {@code mouse4}.
     */
    public static InputConstants.Key resolve(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String lower = token.trim().toLowerCase(Locale.ROOT);
        if (lower.matches("m\\d+") || lower.matches("mouse\\d+")) {
            String button = lower.replaceAll("\\D", "");
            return InputConstants.Type.MOUSE.getOrCreate(Integer.parseInt(button));
        }
        if (lower.startsWith("key.")) {
            return InputConstants.getKey(lower);
        }
        try {
            return InputConstants.getKey("key.keyboard." + lower);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static String display(int code) {
        if (code == 0 || code == InputConstants.UNKNOWN.getValue()) {
            return "";
        }
        String text = code < 0
                ? InputConstants.Type.MOUSE.getOrCreate(-code).getDisplayName().getString()
                : InputConstants.Type.KEYSYM.getOrCreate(code).getDisplayName().getString();
        return text.toUpperCase(Locale.ROOT);
    }

    public static String displayName(String storedName) {
        int code = parse(storedName);
        String label = display(code);
        return label.isEmpty() ? String.valueOf(storedName) : label;
    }
}
