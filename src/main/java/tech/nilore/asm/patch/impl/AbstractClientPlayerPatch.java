package tech.nilore.asm.patch.impl;

import net.minecraft.client.player.AbstractClientPlayer;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.events.impl.EventUpdateFoV;

/** Field-of-view modifier hook, formerly {@code tech.mixin.MixinAbstractClientPlayer}. */
@Patch(AbstractClientPlayer.class)
public final class AbstractClientPlayerPatch {
    private AbstractClientPlayerPatch() {
    }

    @Inject(method = "getFieldOfViewModifier", desc = "(ZF)F", at = @At(At.Type.TAIL))
    public static void onFieldOfViewModifier(AbstractClientPlayer player, boolean firstPerson, float partialTick,
                                             CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return;
        }
        EventUpdateFoV event = new EventUpdateFoV((Float) callbackInfo.result);
        Nilore.getInstance().getEventManager().call(event);
        callbackInfo.result = event.getFov();
    }
}
