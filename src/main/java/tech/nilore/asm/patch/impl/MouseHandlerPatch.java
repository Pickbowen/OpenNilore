package tech.nilore.asm.patch.impl;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.events.impl.EventMouseClick;

/**
 * Mouse click hook, formerly {@code tech.mixin.MixinMouseHandler}.
 *
 * <p>Anchored before {@code KeyMapping.set(InputConstants.Key, boolean)} rather than at the method
 * head, matching the original mixin: the event fires only for clicks the key mapping layer accepts.</p>
 */
@Patch(MouseHandler.class)
public final class MouseHandlerPatch {
    private MouseHandlerPatch() {
    }

    @Inject(
            method = "onButton",
            desc = "(JLnet/minecraft/client/input/MouseButtonInfo;I)V",
            at = @At(
                    value = At.Type.BEFORE_INVOKE,
                    method = "net/minecraft/client/KeyMapping/set",
                    desc = "(Lcom/mojang/blaze3d/platform/InputConstants$Key;Z)V"
            )
    )
    public static void onButton(MouseHandler handler, long window, MouseButtonInfo buttonInfo, int action,
                                CallbackInfo callbackInfo) {
        EventMouseClick event = new EventMouseClick(buttonInfo.button(), action == 0);
        Nilore.getInstance().getEventManager().call(event);
    }
}
