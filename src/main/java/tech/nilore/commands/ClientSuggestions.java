package tech.nilore.commands;

import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import tech.nilore.commands.Command;

/**
 * Builds the completion list for {@code .} commands.
 *
 * <p>Vanilla only computes suggestions for input starting with {@code /}, so the chat screen would
 * show nothing (or, worse, the server command tree) for our prefix. This produces a plain Brigadier
 * {@link Suggestions} object that the vanilla widget renders: completion, tab cycling and the
 * per-entry tooltip all come from the game itself.</p>
 *
 * <p>Two shapes are produced:</p>
 * <ul>
 *     <li>{@code .<prefix>} — every command name and alias that starts with the prefix, tooltip =
 *         the command description.</li>
 *     <li>{@code .<command> <prefix>} — whatever the command's {@link Command#onTab(String[])}
 *         returns, filtered by the token being completed.</li>
 * </ul>
 */
public final class ClientSuggestions {
    private ClientSuggestions() {
    }

    /** An empty suggestion set; {@code Suggestions.empty()} returns a future, which is not what we need here. */
    private static Suggestions empty() {
        return new Suggestions(StringRange.at(0), List.of());
    }

    public static Suggestions build(String input) {
        if (input == null || !input.startsWith(CommandManager.PREFIX) || input.length() < 2) {
            return empty();
        }
        CommandManager manager = CommandManager.getInstance();
        if (manager == null) {
            return empty();
        }

        int firstSpace = input.indexOf(' ');
        if (firstSpace < 0) {
            return buildCommandNames(manager, input);
        }

        String commandName = input.substring(CommandManager.PREFIX.length(), firstSpace).toLowerCase(Locale.ROOT);
        Command command = manager.lookup(commandName);
        if (command == null) {
            return empty();
        }
        return buildArguments(input, firstSpace, command);
    }

    private static Suggestions buildCommandNames(CommandManager manager, String input) {
        String prefix = input.substring(CommandManager.PREFIX.length()).toLowerCase(Locale.ROOT);
        StringRange range = new StringRange(CommandManager.PREFIX.length(), input.length());
        List<Suggestion> suggestions = new ArrayList<>();

        for (Command command : manager.getCommands()) {
            String description = command.getDescription() == null ? "" : command.getDescription();
            add(suggestions, range, command.getName(), prefix, description);
            String[] aliases = command.getAliases();
            if (aliases != null) {
                for (String alias : aliases) {
                    add(suggestions, range, alias, prefix, description);
                }
            }
        }
        suggestions.sort(Comparator.comparing(Suggestion::getText, String.CASE_INSENSITIVE_ORDER));
        return new Suggestions(range, suggestions);
    }

    private static Suggestions buildArguments(String input, int firstSpace, Command command) {
        String rest = input.substring(firstSpace + 1);
        String[] tokens = rest.isEmpty() ? new String[]{""} : rest.split(" ", -1);
        String prefix = tokens[tokens.length - 1].toLowerCase(Locale.ROOT);
        int start = input.length() - prefix.length();
        StringRange range = new StringRange(start, input.length());

        List<Suggestion> suggestions = new ArrayList<>();
        String[] options;
        try {
            options = command.onTab(tokens);
        } catch (RuntimeException e) {
            return empty();
        }
        if (options != null) {
            for (String option : options) {
                if (option != null && option.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    suggestions.add(new Suggestion(range, option));
                }
            }
        }
        suggestions.sort(Comparator.comparing(Suggestion::getText, String.CASE_INSENSITIVE_ORDER));
        return new Suggestions(range, suggestions);
    }

    private static void add(List<Suggestion> out, StringRange range, String text, String prefix,
                            String tooltip) {
        if (text == null || !text.toLowerCase(Locale.ROOT).startsWith(prefix)) {
            return;
        }
        if (tooltip == null || tooltip.isEmpty()) {
            out.add(new Suggestion(range, text));
        } else {
            out.add(new Suggestion(range, text, Component.literal(tooltip)));
        }
    }
}
