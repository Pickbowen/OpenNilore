package tech.nilore.asm.patch.impl;

import net.minecraft.client.gui.screens.ChatScreen;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.commands.CommandManager;

/**
 * Dot commands, handled locally at the chat input.
 *
 * <p>Vanilla's {@code handleChatInput} normalises the text and then dispatches on
 * {@code startsWith("/")} — rewriting {@code .cmd} into {@code /cmd} therefore handed the text to the
 * vanilla command pipeline, which is why the input box showed a slash and the suggestion popup
 * offered server commands. Instead the message is grabbed here, executed by
 * {@link CommandManager}, and the method is cancelled so nothing is ever sent to the server.</p>
 */
@Patch(ChatScreen.class)
public final class ChatScreenPatch {
    private ChatScreenPatch() {
    }

    @Inject(method = "handleChatInput", desc = "(Ljava/lang/String;Z)V", at = @At(At.Type.HEAD))
    public static void onHandleChatInput(ChatScreen screen, String message, boolean addToHistory,
                                         CallbackInfo callbackInfo) {
        CommandManager manager = CommandManager.getInstance();
        if (manager != null && manager.dispatchChatMessage(message)) {
            callbackInfo.cancel();
        }
    }
}
