package tech.nilore.asm.patch.impl;

import net.minecraft.client.Camera;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.modules.impl.render.ViewClip;

/** View clip distance override, formerly {@code tech.mixin.MixinCamera}. */
@Patch(Camera.class)
public final class CameraPatch {
    private CameraPatch() {
    }

    @Inject(method = "getMaxZoom", desc = "(F)F", at = @At(At.Type.HEAD))
    public static void onGetMaxZoom(Camera camera, float startingDistance, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null || Nilore.getInstance().getModuleManager() == null) {
            return;
        }
        ViewClip module = (ViewClip) Nilore.getInstance().getModuleManager().getModule(ViewClip.class);
        if (!module.isEnabled()) {
            return;
        }
        callbackInfo.result = (float) (startingDistance
                * module.scale.getCurrentValue()
                * module.personViewAnimation.value / 100.0);
        callbackInfo.cancel();
    }
}
