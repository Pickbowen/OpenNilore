package tech.nilore.asm.patch.impl;

import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.visuals.HandContours;

/**
 * First-person hand contours for the DLL injection path, the counterpart of the WorldFX
 * {@code HandContoursMixin}.
 *
 * <p>Injection happens immediately after {@code ItemInHandRenderer.renderHandsWithItems} returns
 * inside {@code GameRenderer.renderItemInHand}: the vanilla first-person, visible-GUI, awake,
 * non-spectator branch has just submitted and flushed the hand geometry, the hand-only depth
 * buffer is populated, and the later screen effects have not submitted anything yet. HandOrbit's
 * pass-return hook has already run at the same point.</p>
 */
@Patch(GameRenderer.class)
public final class HandContoursPatch {
    private HandContoursPatch() {
    }

    private static final String RENDER_HANDS =
            "net/minecraft/client/renderer/ItemInHandRenderer/renderHandsWithItems";
    private static final String RENDER_HANDS_DESC =
            "(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;"
                    + "Lnet/minecraft/client/player/LocalPlayer;I)V";

    @Inject(
            method = "renderItemInHand",
            desc = "(FZLorg/joml/Matrix4f;)V",
            at = @At(value = At.Type.AFTER_INVOKE, method = RENDER_HANDS, desc = RENDER_HANDS_DESC)
    )
    public static void onRenderItemInHand(GameRenderer renderer, float partialTick, boolean sleeping,
                                          Matrix4f projectionMatrix, CallbackInfo callbackInfo) {
        HandContours.draw();
    }
}