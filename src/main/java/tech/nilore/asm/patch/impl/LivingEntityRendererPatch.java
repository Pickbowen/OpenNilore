package tech.nilore.asm.patch.impl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.Slice;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.events.impl.EventRotationAnimation;

/**
 * Rotation animation for rendered entities, formerly
 * {@code tech.mixin.MixinLivingEntityRenderer}.
 *
 * <p>{@code extractRenderState} interpolates the body yaw through the first {@code Mth.rotLerp} call
 * and the pitch through the first {@code getXRot(float)} call; both are rotation-animated for the
 * local player only.</p>
 */
@Patch(LivingEntityRenderer.class)
public final class LivingEntityRendererPatch {
    private LivingEntityRendererPatch() {
    }

    @Inject(
            method = "extractRenderState",
            desc = "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At(At.Type.HEAD)
    )
    public static void onExtractRenderState(LivingEntityRenderer<?, ?, ?> renderer, LivingEntity entity,
                                            LivingEntityRenderState state, float partialTick,
                                            CallbackInfo callbackInfo) {
        EventRotationAnimation.currentEntity = entity;
    }

    @WrapInvoke(
            method = "extractRenderState",
            desc = "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            target = "net/minecraft/util/Mth/rotLerp",
            targetDesc = "(FFF)F",
            slice = @Slice(startIndex = 1, endIndex = 1)
    )
    public static float onRotLerp(LivingEntityRenderer<?, ?, ?> renderer, LivingEntity entity,
                                  LivingEntityRenderState state, float partialTick,
                                  Invocation<Object, Float> invocation) throws Exception {
        float delta = (Float) invocation.args().get(0);
        float start = (Float) invocation.args().get(1);
        float end = (Float) invocation.args().get(2);
        if (Nilore.getInstance() == null || EventRotationAnimation.currentEntity != Minecraft.getInstance().player) {
            return Mth.rotLerp(delta, start, end);
        }
        EventRotationAnimation event = new EventRotationAnimation(end, start, 0.0F, 0.0F);
        Nilore.getInstance().getEventManager().call(event);
        return Mth.rotLerp(delta, event.getLastYaw(), event.getYaw());
    }

    @WrapInvoke(
            method = "extractRenderState",
            desc = "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            target = "net/minecraft/world/entity/LivingEntity/getXRot",
            targetDesc = "(F)F",
            slice = @Slice(startIndex = 1, endIndex = 1)
    )
    public static float onPitch(LivingEntityRenderer<?, ?, ?> renderer, LivingEntity entity,
                                LivingEntityRenderState state, float partialTick,
                                Invocation<LivingEntity, Float> invocation) throws Exception {
        float pitch = (Float) invocation.call();
        if (Nilore.getInstance() == null || EventRotationAnimation.currentEntity != Minecraft.getInstance().player) {
            return pitch;
        }
        EventRotationAnimation event = new EventRotationAnimation(0.0F, 0.0F, pitch, pitch);
        Nilore.getInstance().getEventManager().call(event);
        return Mth.lerp(partialTick, event.getLastPitch(), event.getPitch());
    }
}
