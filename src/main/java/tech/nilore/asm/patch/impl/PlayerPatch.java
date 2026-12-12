package tech.nilore.asm.patch.impl;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.events.impl.EventAttackSlowdown;
import tech.nilore.events.impl.EventAttackYaw;
import tech.nilore.events.impl.EventStayingOnGroundSurface;
import tech.nilore.modules.impl.combat.Aura;

/**
 * Player attack hooks, formerly {@code tech.mixin.MixinPlayer}.
 */
@Patch(Player.class)
public final class PlayerPatch {
    private PlayerPatch() {
    }

    @WrapInvoke(
            method = "causeExtraKnockback",
            desc = "(Lnet/minecraft/world/entity/Entity;FLnet/minecraft/world/phys/Vec3;)V",
            target = "net/minecraft/world/entity/player/Player/getYRot",
            targetDesc = "()F"
    )
    public static float onAttackYaw(Player player, Entity target, float strength, Vec3 motion,
                                    Invocation<Player, Float> invocation) throws Exception {
        float yaw = (Float) invocation.call();
        if (Nilore.getInstance() == null) {
            return yaw;
        }
        EventAttackYaw event = new EventAttackYaw(yaw);
        Nilore.getInstance().getEventManager().call(event);
        return event.getYaw();
    }

    @WrapInvoke(
            method = "causeExtraKnockback",
            desc = "(Lnet/minecraft/world/entity/Entity;FLnet/minecraft/world/phys/Vec3;)V",
            target = "net/minecraft/world/entity/player/Player/setDeltaMovement",
            targetDesc = "(Lnet/minecraft/world/phys/Vec3;)V"
    )
    public static void onSetDeltaMovement(Player player, Entity target, float strength, Vec3 motion,
                                          Invocation<Player, Void> invocation) throws Exception {
        // Reference wraps only the local player (EntityHooks checks `self == Minecraft.player`). The
        // hook lives on Player itself, so an integrated server's ServerPlayer runs through it too;
        // Aura.canKeepSprint reads the local player's enchantments, so without this guard another
        // player's attack would be rewritten based on the wrong entity's state.
        if (player != Minecraft.getInstance().player) {
            invocation.call();
            return;
        }
        if (Nilore.getInstance() != null) {
            EventAttackSlowdown event = new EventAttackSlowdown();
            Nilore.getInstance().getEventManager().call(event);
            if (event.isCancelled()) {
                return;
            }
        }
        invocation.call();
    }

    @WrapInvoke(
            method = "causeExtraKnockback",
            desc = "(Lnet/minecraft/world/entity/Entity;FLnet/minecraft/world/phys/Vec3;)V",
            target = "net/minecraft/world/entity/player/Player/setSprinting",
            targetDesc = "(Z)V"
    )
    public static void onSetSprinting(Player player, Entity target, float strength, Vec3 motion,
                                      Invocation<Player, Void> invocation) throws Exception {
        // Local player only, same reasoning as onSetDeltaMovement above.
        if (player != Minecraft.getInstance().player) {
            invocation.call();
            return;
        }
        if (Aura.sprintStopTicks > 0) {
            invocation.args().set(0, false);
            invocation.call();
            return;
        }
        if (Boolean.FALSE.equals(invocation.args().isEmpty() ? null : invocation.args().get(0))
                && (Aura.canKeepSprint() || Aura.keepSprintEnabled())) {
            invocation.call();
            Minecraft.getInstance().options.keySprint.setDown(true);
            return;
        }
        if (Nilore.getInstance() != null) {
            EventAttackSlowdown event = new EventAttackSlowdown();
            Nilore.getInstance().getEventManager().call(event);
            if (event.isCancelled()) {
                return;
            }
        }
        invocation.call();
    }

    @Inject(method = "isStayingOnGroundSurface", desc = "()Z", at = @At(At.Type.TAIL))
    public static void onStayingOnGroundSurface(Player player, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null) {
            return;
        }
        EventStayingOnGroundSurface event = new EventStayingOnGroundSurface((Boolean) callbackInfo.result);
        Nilore.getInstance().getEventManager().call(event);
        callbackInfo.result = event.isStay();
    }
}
