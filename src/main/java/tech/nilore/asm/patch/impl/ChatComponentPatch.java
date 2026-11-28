package tech.nilore.asm.patch.impl;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.ModifyLocals;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.ILocals;
import tech.nilore.modules.impl.render.NameProtect;

/**
 * Chat message name protection, formerly {@code tech.mixin.MixinChatComponent}.
 *
 * <p>Rewrites argument slot 1 (the {@link Component} message) before the message is stored, which is
 * the ASM equivalent of {@code @ModifyVariable(at = HEAD, argsOnly = true, ordinal = 0)}.</p>
 */
@Patch(ChatComponent.class)
public final class ChatComponentPatch {
    private ChatComponentPatch() {
    }

    @ModifyLocals(
            method = "addMessage",
            desc = "(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V",
            indexes = {1},
            types = {Component.class},
            at = @At(At.Type.HEAD)
    )
    public static void onAddMessage(ILocals locals) {
        Component message = (Component) locals.get(1);
        locals.set(1, NameProtect.rewriteComponent(message));
    }
}
