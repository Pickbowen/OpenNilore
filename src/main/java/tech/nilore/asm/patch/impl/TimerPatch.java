package tech.nilore.asm.patch.impl;

import net.minecraft.client.DeltaTracker;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;

/**
 * Timer / tick rate override, formerly {@code tech.mixin.MixinTimer}.
 *
 * <p>{@code advanceTime} is fully reimplemented for the {@code TICK_TIMER != 1} case; at the default
 * rate the handler only caps the per-frame catch-up.</p>
 */
@Patch(DeltaTracker.Timer.class)
public final class TimerPatch {
    private TimerPatch() {
    }

    @Inject(method = "advanceTime", desc = "(JZ)I", at = @At(At.Type.HEAD))
    public static void onAdvanceTime(DeltaTracker.Timer timer, long timeMillis, boolean advanceGameTime,
                                     CallbackInfo callbackInfo) {
        if (Nilore.TICK_TIMER == 1.0F) {
            return;
        }
        float msPerTick = (Float) Access.get(timer, "msPerTick");
        long lastUiMs = (Long) Access.get(timer, "lastUiMs");

        Access.set(timer, "realtimeDeltaTicks", (timeMillis - lastUiMs) / msPerTick);
        Access.set(timer, "lastUiMs", timeMillis);
        if (!advanceGameTime) {
            callbackInfo.result = 0;
            callbackInfo.cancel();
            return;
        }
        long lastMs = (Long) Access.get(timer, "lastMs");
        float deltaTicks = (timeMillis - lastMs) / msPerTick * Nilore.TICK_TIMER;
        Access.set(timer, "lastMs", timeMillis);
        Access.set(timer, "deltaTicks", deltaTicks);

        float residual = (Float) Access.get(timer, "deltaTickResidual") + deltaTicks;
        int wholeTicks = (int) residual;
        Access.set(timer, "deltaTickResidual", residual - wholeTicks);

        callbackInfo.result = wholeTicks;
        callbackInfo.cancel();
    }

    @Inject(method = "advanceTime", desc = "(JZ)I", at = @At(At.Type.TAIL))
    public static void clampCatchUp(DeltaTracker.Timer timer, long timeMillis, boolean advanceGameTime,
                                    CallbackInfo callbackInfo) {
        if (Nilore.TICK_TIMER != 1.0F || !advanceGameTime) {
            return;
        }
        Object result = callbackInfo.result;
        if (!(result instanceof Integer ticks) || ticks <= 1) {
            return;
        }
        callbackInfo.result = 1;
        Access.set(timer, "deltaTickResidual", 0.0F);
        Access.set(timer, "deltaTicks", 1.0F);
    }
}
