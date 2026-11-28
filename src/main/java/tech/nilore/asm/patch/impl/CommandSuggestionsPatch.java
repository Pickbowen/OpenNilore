package tech.nilore.asm.patch.impl;

import com.mojang.brigadier.suggestion.Suggestions;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.commands.ClientSuggestions;

/**
 * Feeds our own completion list into the vanilla suggestion widget.
 *
 * <p>Vanilla only produces suggestions when the input starts with {@code /}. When the input starts
 * with our {@code .} prefix, this handler builds the list itself, stores it in
 * {@code pendingSuggestions} and asks the vanilla widget to show it — so the popup, tab cycling and
 * tooltips stay exactly as the game renders them, with none of the server command names leaking in.</p>
 *
 * <p>Cancelling the method is what keeps vanilla from immediately clearing the widget again.</p>
 */
@Patch(CommandSuggestions.class)
public final class CommandSuggestionsPatch {
    private CommandSuggestionsPatch() {
    }

    @Inject(method = "updateCommandInfo", desc = "()V", at = @At(At.Type.HEAD))
    public static void onUpdateCommandInfo(CommandSuggestions suggestions, CallbackInfo callbackInfo) {
        EditBox input = (EditBox) Access.get(suggestions, "input");
        if (input == null) {
            return;
        }
        String value = input.getValue();
        if (value == null || !value.startsWith(".") || value.length() < 2) {
            return;
        }
        Suggestions built = ClientSuggestions.build(value);
        if (built.isEmpty()) {
            return;
        }
        Access.set(suggestions, "pendingSuggestions", CompletableFuture.completedFuture(built));
        Access.callExact(suggestions, "showSuggestions", new Class<?>[]{boolean.class}, Boolean.TRUE);
        callbackInfo.cancel();
    }
}
