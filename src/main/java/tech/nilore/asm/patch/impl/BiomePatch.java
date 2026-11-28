package tech.nilore.asm.patch.impl;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.modules.impl.render.TimeChanger;

/**
 * Snowy weather override, formerly {@code tech.mixin.MixinBiome}.
 *
 * <p>{@code getPrecipitationAt} is the single place vanilla decides whether precipitation is rain
 * or snow, so rewriting its return value covers both particles and the sky rendering path without
 * touching biome temperature.</p>
 */
@Patch(Biome.class)
public final class BiomePatch {
    private BiomePatch() {
    }

    @Inject(
            method = "getPrecipitationAt",
            desc = "(Lnet/minecraft/core/BlockPos;I)Lnet/minecraft/world/level/biome/Biome$Precipitation;",
            at = @At(At.Type.TAIL)
    )
    public static void onGetPrecipitationAt(Biome biome, BlockPos pos, int seaLevel, CallbackInfo callbackInfo) {
        if (callbackInfo.result == Biome.Precipitation.RAIN && TimeChanger.isSnowy()) {
            callbackInfo.result = Biome.Precipitation.SNOW;
        }
    }
}
