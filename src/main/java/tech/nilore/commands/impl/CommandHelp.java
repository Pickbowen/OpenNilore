package tech.nilore.commands.impl;

import java.util.Collection;
import tech.nilore.commands.Command;
import tech.nilore.commands.CommandInfo;
import tech.nilore.commands.CommandManager;
import tech.nilore.utils.ChatUtils;

/**
 * Command index: {@code .help} / {@code .h}.
 *
 * <p>Lists every registered command with its aliases and description so the prefix is discoverable
 * without reading the source.</p>
 */
@CommandInfo(
        name = "help",
        description = "List all commands",
        aliases = {"h", "?"}
)
public class CommandHelp extends Command {
    @Override
    public void onCommand(String[] args) {
        Collection<Command> commands = CommandManager.getInstance().getCommands();
        ChatUtils.addChatMessage("§7Commands (§f" + commands.size() + "§7):");
        for (Command command : commands) {
            StringBuilder line = new StringBuilder(" §b.").append(command.getName());
            String[] aliases = command.getAliases();
            if (aliases != null && aliases.length > 0) {
                line.append("§7 (");
                for (int i = 0; i < aliases.length; i++) {
                    if (i > 0) {
                        line.append("§7, ");
                    }
                    line.append("§b.").append(aliases[i]);
                }
                line.append("§7)");
            }
            line.append(" §7- ").append(command.getDescription());
            ChatUtils.addChatMessage(line.toString());
        }
    }

    @Override
    public String[] onTab(String[] args) {
        return new String[0];
    }
}
