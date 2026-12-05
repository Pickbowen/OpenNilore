package tech.nilore.asm.patch.impl;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.WeatherEffectRenderer.ColumnInstance;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.LevelRenderState;
import net.minecraft.client.renderer.state.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.Slice;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.visuals.FallingRain;
import tech.nilore.visuals.RainTexture;
import tech.nilore.visuals.VisualConfig;

/**
 * Rain replacement for the DLL injection path, the counterpart of the WorldFX
 * {@code WeatherEffectRendererMixin}.
 *
 * <p>Two call sites in {@code render} are wrapped: the first
 * {@code RenderTypes.weather(Identifier, boolean)} call (the rain branch — the second one is snow)
 * gets the sprite {@link RainTexture} registered, and the first {@code renderInstances} call is
 * replaced by {@link FallingRain} with wind-slanted, non-billboarded quads. Both handlers keep the
 * original call for snow and whenever the sprite is unavailable.</p>
 */
@Patch(WeatherEffectRenderer.class)
public final class WeatherEffectRendererPatch {
    private static final String RENDER = "(Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/phys/Vec3;"
            + "Lnet/minecraft/client/renderer/state/WeatherRenderState;Lnet/minecraft/client/renderer/state/LevelRenderState;)V";

    private WeatherEffectRendererPatch() {
    }

    /** Replaces the texture argument of the rain {@code RenderTypes.weather} call. */
    @WrapInvoke(
            method = "render",
            desc = RENDER,
            target = "net/minecraft/client/renderer/rendertype/RenderTypes/weather",
            targetDesc = "(Lnet/minecraft/resources/Identifier;Z)Lnet/minecraft/client/renderer/rendertype/RenderType;",
            slice = @Slice(startIndex = 1, endIndex = 1)
    )
    public static RenderType onRainTexture(WeatherEffectRenderer renderer, MultiBufferSource bufferSource,
                                           Vec3 cameraPosition, WeatherRenderState renderState,
                                           LevelRenderState levelRenderState,
                                           Invocation<Object, RenderType> invocation) throws Exception {
        if (VisualConfig.realisticRainEnabled && RainTexture.available()) {
            invocation.args().set(0, RainTexture.TEXTURE);
        }
        return invocation.call();
    }

    /** Replaces the rain {@code renderInstances} call with the custom column geometry. */
    @WrapInvoke(
            method = "render",
            desc = RENDER,
            target = "net/minecraft/client/renderer/WeatherEffectRenderer/renderInstances",
            targetDesc = "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Ljava/util/List;Lnet/minecraft/world/phys/Vec3;FIF)V",
            slice = @Slice(startIndex = 1, endIndex = 1)
    )
    public static void onRainColumns(WeatherEffectRenderer renderer, MultiBufferSource bufferSource,
                                     Vec3 cameraPosition, WeatherRenderState renderState,
                                     LevelRenderState levelRenderState,
                                     Invocation<WeatherEffectRenderer, Void> invocation) throws Exception {
        if (!VisualConfig.realisticRainEnabled || !RainTexture.available()) {
            invocation.call();
            return;
        }
        @SuppressWarnings("unchecked")
        List<ColumnInstance> columns = (List<ColumnInstance>) invocation.args().get(1);
        VertexConsumer buffer = (VertexConsumer) invocation.args().get(0);
        float amount = (Float) invocation.args().get(3);
        int radius = (Integer) invocation.args().get(4);
        float intensity = (Float) invocation.args().get(5);
        // `amount` only shifts alpha between the two vanilla strengths; the distance curve is ours.
        FallingRain.draw(buffer, columns, cameraPosition, radius, intensity * Math.min(amount, 1.0F));
    }
}
