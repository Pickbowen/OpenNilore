package tech.nilore.asm.patch.impl;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.ModifyLocals;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.ILocals;
import tech.nilore.modules.impl.render.NameProtect;
import tech.nilore.utils.TextReplacer;

/**
 * Draw call name protection, formerly {@code tech.mixin.MixinGuiGraphics}.
 *
 * <p>Argument slot 2 is the text being drawn ({@code self = 0}, {@code font = 1}, {@code text = 2}),
 * so all three {@code drawString} overloads are rewritten in place.</p>
 */
@Patch(GuiGraphics.class)
public final class GuiGraphicsPatch {
    private GuiGraphicsPatch() {
    }

    @ModifyLocals(
            method = "drawString",
            desc = "(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)V",
            indexes = {2},
            types = {String.class},
            at = @At(At.Type.HEAD)
    )
    public static void onDrawString(ILocals locals) {
        locals.set(2, TextReplacer.replace((String) locals.get(2)));
    }

    @ModifyLocals(
            method = "drawString",
            desc = "(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)V",
            indexes = {2},
            types = {Component.class},
            at = @At(At.Type.HEAD)
    )
    public static void onDrawComponent(ILocals locals) {
        locals.set(2, NameProtect.rewriteComponent((Component) locals.get(2)));
    }

    @ModifyLocals(
            method = "drawString",
            desc = "(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V",
            indexes = {2},
            types = {FormattedCharSequence.class},
            at = @At(At.Type.HEAD)
    )
    public static void onDrawSequence(ILocals locals) {
        locals.set(2, TextReplacer.rewriteSequence((FormattedCharSequence) locals.get(2)));
    }
}
