package tech.nilore.asm.patch.impl;

import net.minecraft.client.renderer.fog.environment.BlindnessFogEnvironment;
import net.minecraft.client.renderer.fog.environment.MobEffectFogEnvironment;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.FogType;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.modules.impl.render.AntiBlindness;

/** Blindness fog removal, formerly {@code tech.mixin.MixinFogRenderer}. */
@Patch(MobEffectFogEnvironment.class)
public final class MobEffectFogEnvironmentPatch {
    private MobEffectFogEnvironmentPatch() {
    }

    @Inject(
            method = "isApplicable",
            desc = "(Lnet/minecraft/world/level/material/FogType;Lnet/minecraft/world/entity/Entity;)Z",
            at = @At(At.Type.HEAD)
    )
    public static void onIsApplicable(MobEffectFogEnvironment environment, FogType fogType, Entity entity,
                                      CallbackInfo callbackInfo) {
        if (!(environment instanceof BlindnessFogEnvironment) || Nilore.getInstance() == null) {
            return;
        }
        if (Nilore.getInstance().getModuleManager().getModule(AntiBlindness.class).isEnabled()) {
            callbackInfo.result = Boolean.FALSE;
            callbackInfo.cancel();
        }
    }
}
