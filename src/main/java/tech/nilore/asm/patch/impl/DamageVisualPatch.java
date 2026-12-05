package tech.nilore.asm.patch.impl;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.visuals.HandOrbit;

/**
 * Damage acknowledgement for the hand orbits, the counterpart of the WorldFX DamageVisualMixin.
 *
 * <p>{@code ClientboundDamageEventPacket} has already been dispatched on the client thread when
 * {@code handleDamageEvent} runs, and only the client half reaches this anchor because the server
 * half is a different level instance. The guard repeats the mixin's own {@code isClientSide} check
 * and leaves the server path untouched.</p>
 */
@Patch(LivingEntity.class)
public final class DamageVisualPatch {
    private DamageVisualPatch() {
    }

    @Inject(
            method = "handleDamageEvent",
            desc = "(Lnet/minecraft/world/damagesource/DamageSource;)V",
            at = @At(At.Type.TAIL)
    )
    public static void onDamage(LivingEntity self, DamageSource source, CallbackInfo callbackInfo) {
        if (self.level().isClientSide()) HandOrbit.hit(self, source);
    }
}
