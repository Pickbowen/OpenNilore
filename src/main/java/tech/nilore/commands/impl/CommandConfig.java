package tech.nilore.commands.impl;

import java.io.File;
import java.io.IOException;
import java.util.List;
import tech.nilore.commands.Command;
import tech.nilore.commands.CommandInfo;
import tech.nilore.Nilore;
import tech.nilore.configs.ConfigsManager;
import tech.nilore.configs.LiveConfig;
import tech.nilore.configs.SavedConfigs;
import tech.nilore.utils.ChatUtils;

/**
 * Config profiles: one JSON per profile inside {@code configs/}, holding module states, every value
 * and every key binding.
 *
 * <p>{@code .config save pvp} writes {@code configs/pvp.json}. Saving again under the same name
 * replaces that file, and {@code .config load pvp} always applies the file as it is on disk. The
 * current state itself lives in {@code configs/modules.json}, {@code configs/values.json} and
 * {@code configs/binds.json}, which are updated as things change, so quitting never depends on a
 * shutdown hook.</p>
 */
@CommandInfo(
        name = "config",
        description = "Config profiles: folder/save/load/list",
        aliases = {}
)
public class CommandConfig extends Command {
    private static final String USAGE = "§7Usage: §b.config §7<§bfolder§7|§bsave§7|§bload§7|§blist§7|§breload§7> [name]";

    @Override
    public void onCommand(String[] args) {
        if (args.length == 0) {
            ChatUtils.addChatMessage(USAGE);
            return;
        }
        switch (args[0].toLowerCase()) {
            case "folder" -> openFolder();
            case "save" -> save(args);
            case "load" -> load(args);
            case "list" -> list();
            case "reload" -> reload();
            default -> ChatUtils.addChatMessage(USAGE);
        }
    }

    private void save(String[] args) {
        if (args.length < 2) {
            ChatUtils.addChatMessage("§7Usage: §b.config save §7<name>");
            return;
        }
        String name = args[1];
        if (!SavedConfigs.isValidName(name)) {
            ChatUtils.addChatMessage("§cInvalid config name: §f" + name);
            return;
        }
        if (SavedConfigs.save(name)) {
            ChatUtils.addChatMessage("§aSaved config §f" + name + "§a.");
        } else {
            ChatUtils.addChatMessage("§cFailed to save config §f" + name + "§c.");
        }
    }

    private void load(String[] args) {
        if (args.length < 2) {
            ChatUtils.addChatMessage("§7Usage: §b.config load §7<name>");
            return;
        }
        String name = args[1];
        if (!SavedConfigs.isValidName(name)) {
            ChatUtils.addChatMessage("§cInvalid config name: §f" + name);
            return;
        }
        switch (SavedConfigs.load(name)) {
            case SUCCESS -> ChatUtils.addChatMessage("§aLoaded config §f" + name + "§a.");
            case NOT_FOUND -> ChatUtils.addChatMessage("§cConfig §f" + name + "§c not found. §7Try §b.config list");
            case CORRUPT -> ChatUtils.addChatMessage(
                    "§cConfig §f" + name + "§c is corrupted, nothing was applied.");
        }
    }

    private void list() {
        List<String> names = SavedConfigs.list();
        if (names.isEmpty()) {
            ChatUtils.addChatMessage("§7No saved configs. §b.config save <name>§7 creates one.");
            return;
        }
        String active = null;
        StringBuilder builder = new StringBuilder("§7Saved configs (§f").append(names.size()).append("§7): ");
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            if (i > 0) {
                builder.append("§7, ");
            }
            builder.append(name.equals(active) ? "§a" + name + "§7*" : "§b" + name);
        }
        ChatUtils.addChatMessage(builder.toString());
        ChatUtils.addChatMessage(
                "§7Live state: §f" + LiveConfig.MODULES_FILE + "§7 + §f" + LiveConfig.VALUES_FILE + "§7 in §fconfigs/§7.");
    }

    private void reload() {
        Nilore.getInstance().getConfigsManager().reloadAll();
        ChatUtils.addChatMessage("§aReloaded §f" + LiveConfig.MODULES_FILE + "§a and §f" + LiveConfig.VALUES_FILE + "§a.");
    }

    private void openFolder() {
        File directory = ConfigsManager.ensureSavedConfigsDir();
        try {
            // Quote the path: the home directory routinely contains spaces and an unquoted
            // argument makes explorer open somewhere else entirely.
            Runtime.getRuntime().exec("explorer \"" + directory.getAbsolutePath() + "\"");
        } catch (IOException ignored) {
            // Explorer missing is not worth surfacing in chat.
        }
    }

    @Override
    public String[] onTab(String[] args) {
        if (args.length <= 1) {
            return new String[]{"folder", "save", "load", "list", "reload"};
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("load")) {
            String prefix = args[1].toLowerCase();
            return SavedConfigs.list().stream()
                    .filter(name -> name.toLowerCase().startsWith(prefix))
                    .toArray(String[]::new);
        }
        return new String[0];
    }
}
