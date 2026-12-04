package tech.nilore.asm.patch.impl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Pos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.PosRot;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.StatusOnly;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Overwrite;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventSlowdown;
import tech.nilore.events.impl.EventSprint;
import tech.nilore.events.impl.EventUpdate;
import tech.nilore.modules.impl.misc.Disabler;
import tech.nilore.utils.MoveUtils;

/**
 * Local player movement hooks, formerly {@code tech.mixin.MixinLocalPlayer}.
 *
 * <p>{@code sendPosition} is a full {@link Overwrite}: the whole method body is replaced so the
 * motion event can rewrite position and rotation before the packet is chosen. It reproduces the
 * vanilla decision tree exactly, including the {@code positionReminder} bookkeeping, and reaches the
 * private last-sent values through {@link Access}.</p>
 */
@Patch(LocalPlayer.class)
public final class LocalPlayerPatch {
    private LocalPlayerPatch() {
    }

    @Inject(
            method = "tick",
            desc = "()V",
            at = @At(
                    value = At.Type.BEFORE_INVOKE,
                    method = "net/minecraft/client/player/AbstractClientPlayer/tick",
                    desc = "()V"
            )
    )
    public static void onUpdate(LocalPlayer player, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return;
        }
        Nilore.getInstance().getEventManager().call(new EventUpdate());
        Nilore.getInstance().getEventManager().call(new EventSprint());
        Access.call(Minecraft.getInstance(), "handleKeybinds");
    }

    @WrapInvoke(
            method = "aiStep",
            desc = "()V",
            target = "net/minecraft/client/player/LocalPlayer/isSlowDueToUsingItem",
            targetDesc = "()Z"
    )
    public static boolean onSlowdown(LocalPlayer player, Invocation<LocalPlayer, Boolean> invocation)
            throws Exception {
        boolean useItem = player.isUsingItem();
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return useItem && (Boolean) invocation.call();
        }
        EventSlowdown event = new EventSlowdown(useItem);
        Nilore.getInstance().getEventManager().call(event);
        return event.isSlowdown();
    }

    @WrapInvoke(
            method = "modifyInput",
            desc = "(Lnet/minecraft/world/phys/Vec2;)Lnet/minecraft/world/phys/Vec2;",
            target = "net/minecraft/client/player/LocalPlayer/isUsingItem",
            targetDesc = "()Z"
    )
    public static boolean onSlowdownInput(LocalPlayer player, Vec2 input, Invocation<LocalPlayer, Boolean> invocation)
            throws Exception {
        boolean useItem = player.isUsingItem();
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return useItem && (Boolean) invocation.call();
        }
        EventSlowdown event = new EventSlowdown(useItem);
        Nilore.getInstance().getEventManager().call(event);
        return event.isSlowdown();
    }

    @Overwrite(method = "sendPosition", desc = "()V")
    public static void sendPosition(LocalPlayer player) {
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return;
        }
        if (!player.onGround()) {
            MoveUtils.countData = 0;
        } else {
            MoveUtils.countData++;
        }
        EventMotion pre = new EventMotion(EventType.PRE, player.getX(), player.getY(), player.getZ(),
                player.getYRot(), player.getXRot(), player.onGround());
        Nilore.getInstance().getEventManager().call(pre);
        if (pre.isCancelled()) {
            Nilore.getInstance().getEventManager().call(new EventMotion(EventType.POST, pre.getYaw(), pre.getPitch()));
            return;
        }

        Access.call(player, "sendIsSprintingIfNeeded");
        if ((Boolean) Access.call(player, "isControlledCamera")) {
            double lastX = (Double) Access.get(player, "xLast");
            double lastY = (Double) Access.get(player, "yLast");
            double lastZ = (Double) Access.get(player, "zLast");
            float lastYaw = (Float) Access.get(player, "yRotLast");
            float lastPitch = (Float) Access.get(player, "xRotLast");
            int reminder = (Integer) Access.get(player, "positionReminder");
            boolean lastOnGround = (Boolean) Access.get(player, "lastOnGround");

            double deltaX = pre.getX() - lastX;
            double deltaY = pre.getY() - lastY;
            double deltaZ = pre.getZ() - lastZ;
            double deltaYaw = pre.getYaw() - lastYaw;
            double deltaPitch = pre.getPitch() - lastPitch;

            reminder++;
            boolean moved = Mth.lengthSquared(deltaX, deltaY, deltaZ) > Mth.square(2.0E-4) || reminder >= 20;
            boolean rotated = deltaYaw != 0.0 || deltaPitch != 0.0;

            if (player.isPassenger()) {
                Vec3 movement = player.getDeltaMovement();
                player.connection.send(new PosRot(movement.x, -999.0, movement.z, pre.getYaw(), pre.getPitch(),
                        pre.isOnGround(), player.horizontalCollision));
                moved = false;
            } else if (moved && rotated) {
                player.connection.send(new PosRot(pre.getX(), pre.getY(), pre.getZ(), pre.getYaw(), pre.getPitch(),
                        pre.isOnGround(), player.horizontalCollision));
            } else if (moved) {
                player.connection.send(new Pos(pre.getX(), pre.getY(), pre.getZ(), pre.isOnGround(),
                        player.horizontalCollision));
            } else if (rotated) {
                player.connection.send(new Rot(pre.getYaw(), pre.getPitch(), pre.isOnGround(),
                        player.horizontalCollision));
            } else if (lastOnGround != pre.isOnGround()) {
                player.connection.send(new StatusOnly(pre.isOnGround(), player.horizontalCollision));
            }

            Disabler.flush();
            if (moved) {
                Access.set(player, "xLast", pre.getX());
                Access.set(player, "yLast", pre.getY());
                Access.set(player, "zLast", pre.getZ());
                Access.set(player, "positionReminder", 0);
                reminder = 0;
            }
            if (rotated) {
                Access.set(player, "yRotLast", pre.getYaw());
                Access.set(player, "xRotLast", pre.getPitch());
            }
            Access.set(player, "lastOnGround", pre.isOnGround());
            Access.set(player, "autoJumpEnabled", Minecraft.getInstance().options.autoJump().get());
        }
        Nilore.getInstance().getEventManager().call(new EventMotion(EventType.POST, pre.getYaw(), pre.getPitch()));
    }
}
