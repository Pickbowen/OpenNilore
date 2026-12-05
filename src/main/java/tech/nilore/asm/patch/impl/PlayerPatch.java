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
        // KeepSprint level one (reference KeepSprint.canKeepSprint): with no knockback enchant the
        // attack never actually stops the sprint, so the client must not apply the attack slowdown
        // either — a client-side damp the server does not predict is a simulation offset per swing.
        if (Aura.canKeepSprint()) {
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
        // Reference (MixinPlayerEntity#hookSlowSprint): while the aura keeps sprint, the attack's
        // sprint reset is replaced by "stay sprinting". The aura stops sprint itself one tick
        // before the swing, so only that deliberate stop ever reaches the server.
        if (Nilore.getInstance() != null) {
            Object sprinting = invocation.args().isEmpty() ? null : invocation.args().get(0);
            if (Boolean.FALSE.equals(sprinting)) {
                // Level one (reference KeepSprint.canKeepSprint): swallow the stop entirely, the call
                // never reaches setSprinting at all.
                if (Aura.canKeepSprint()) {
                    return;
                }
                // Level two (reference KillAura.keepSprint): rewrite the argument to true, so an
                // enchanted weapon still keeps the sprint through the attack.
                if (Aura.keepSprintEnabled()) {
                    invocation.args().set(0, true);
                }
            }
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
