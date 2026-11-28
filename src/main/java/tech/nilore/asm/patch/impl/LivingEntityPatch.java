package tech.nilore.asm.patch.impl;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.events.impl.EventFallFlying;
import tech.nilore.events.impl.EventJump;
import tech.nilore.events.impl.EventRotationAnimation;
import tech.nilore.modules.impl.render.AntiNausea;
import tech.nilore.modules.impl.render.FullBright;

/** Living entity hooks, formerly {@code tech.mixin.MixinLivingEntity}. */
@Patch(LivingEntity.class)
public final class LivingEntityPatch {
    private LivingEntityPatch() {
    }

    @WrapInvoke(
            method = "jumpFromGround",
            desc = "()V",
            target = "net/minecraft/world/entity/LivingEntity/getYRot",
            targetDesc = "()F"
    )
    public static float onJumpYaw(LivingEntity entity, Invocation<LivingEntity, Float> invocation) throws Exception {
        float yaw = (Float) invocation.call();
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return yaw;
        }
        EventJump event = new EventJump(yaw);
        Nilore.getInstance().getEventManager().call(event);
        return event.getYaw();
    }

    @WrapInvoke(
            method = "updateFallFlyingMovement",
            desc = "(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
            target = "net/minecraft/world/entity/LivingEntity/getXRot",
            targetDesc = "()F"
    )
    public static float onFallFlyingPitch(LivingEntity entity, net.minecraft.world.phys.Vec3 movement,
                                          Invocation<LivingEntity, Float> invocation) throws Exception {
        float pitch = (Float) invocation.call();
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return pitch;
        }
        EventFallFlying event = new EventFallFlying(pitch);
        Nilore.getInstance().getEventManager().call(event);
        return event.getPitch();
    }

    @Inject(method = "hasEffect", desc = "(Lnet/minecraft/core/Holder;)Z", at = @At(At.Type.HEAD))
    public static void onHasEffect(LivingEntity entity, Holder<MobEffect> effect, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null || entity != Minecraft.getInstance().player) {
            return;
        }
        if (effect.value() == MobEffects.NIGHT_VISION.value()) {
            FullBright fullBright = (FullBright) Nilore.getInstance().getModuleManager().getModule(FullBright.class);
            if (fullBright.isEnabled()) {
                callbackInfo.result = Boolean.TRUE;
                callbackInfo.cancel();
                return;
            }
        }
        if (effect.value() == MobEffects.NAUSEA.value()) {
            AntiNausea antiNausea = (AntiNausea) Nilore.getInstance().getModuleManager().getModule(AntiNausea.class);
            if (antiNausea.isEnabled()) {
                callbackInfo.result = Boolean.FALSE;
                callbackInfo.cancel();
            }
        }
    }

    @WrapInvoke(
            method = "tickHeadTurn",
            desc = "(F)V",
            target = "net/minecraft/world/entity/LivingEntity/getYRot",
            targetDesc = "()F"
    )
    public static float onHeadTurnYaw(LivingEntity entity, float yBodyRot,
                                      Invocation<LivingEntity, Float> invocation) throws Exception {
        float yaw = (Float) invocation.call();
        if (Nilore.getInstance() == null || entity != Minecraft.getInstance().player) {
            return yaw;
        }
        EventRotationAnimation event = new EventRotationAnimation(yaw, 0.0F, 0.0F, 0.0F);
        Nilore.getInstance().getEventManager().call(event);
        return event.getYaw();
    }
}
