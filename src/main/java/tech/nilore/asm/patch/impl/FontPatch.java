package tech.nilore.asm.patch.impl;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.ModifyLocals;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.ILocals;
import tech.nilore.utils.TextReplacer;

/**
 * Width measurement name protection, formerly {@code tech.mixin.MixinFont}.
 *
 * <p>Every {@code Font#width} overload measures the rewritten text so protected names keep their
 * original pixel width and the HUD does not shift.</p>
 */
@Patch(Font.class)
public final class FontPatch {
    private FontPatch() {
    }

    @ModifyLocals(
            method = "width",
            desc = "(Ljava/lang/String;)I",
            indexes = {1},
            types = {String.class},
            at = @At(At.Type.HEAD)
    )
    public static void onWidthString(ILocals locals) {
        locals.set(1, TextReplacer.replace((String) locals.get(1)));
    }

    @ModifyLocals(
            method = "width",
            desc = "(Lnet/minecraft/network/chat/FormattedText;)I",
            indexes = {1},
            types = {FormattedText.class},
            at = @At(At.Type.HEAD)
    )
    public static void onWidthText(ILocals locals) {
        locals.set(1, TextReplacer.rewriteText((FormattedText) locals.get(1)));
    }

    @ModifyLocals(
            method = "width",
            desc = "(Lnet/minecraft/util/FormattedCharSequence;)I",
            indexes = {1},
            types = {FormattedCharSequence.class},
            at = @At(At.Type.HEAD)
    )
    public static void onWidthSequence(ILocals locals) {
        locals.set(1, TextReplacer.rewriteSequence((FormattedCharSequence) locals.get(1)));
    }
}
