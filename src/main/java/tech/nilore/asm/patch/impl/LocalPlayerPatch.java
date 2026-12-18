package tech.nilore.asm.patch.impl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Pos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.PosRot;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.StatusOnly;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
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
import tech.nilore.events.impl.EventSprinting;
import tech.nilore.events.impl.EventUpdate;
import tech.nilore.modules.impl.misc.Disabler;
import tech.nilore.utils.ItemUseDispatcher;
import tech.nilore.utils.MovementUtils;
import tech.nilore.utils.MoveUtils;
import tech.nilore.utils.PacketUtils;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;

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
    public static double lastSentX;
    public static double lastSentY;
    public static double lastSentZ;
    public static boolean hasLastSent;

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
        MovementUtils.countPrimary++;
        Nilore.getInstance().getEventManager().call(new EventUpdate());
        Nilore.getInstance().getEventManager().call(new EventSprint());
        Access.call(Minecraft.getInstance(), "handleKeybinds");
        if (MovementUtils.count > 0) {
            MovementUtils.count--;
            callbackInfo.cancel();
        }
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
            MovementUtils.countValue++;
            MovementUtils.countData = 0;
        } else {
            MoveUtils.countData++;
            MovementUtils.countValue = 0;
            MovementUtils.countData++;
            MovementUtils.countRef = MovementUtils.countData;
        }
        EventMotion pre = new EventMotion(EventType.PRE, player.getX(), player.getY(), player.getZ(),
                player.getYRot(), player.getXRot(), player.onGround());
        Nilore.getInstance().getEventManager().call(pre);
        if (pre.isCancelled()) {
            Nilore.getInstance().getEventManager().call(new EventMotion(EventType.POST, pre.getYaw(), pre.getPitch()));
            return;
        }

        Rotation interactRotation = ItemUseDispatcher.pendingInteractRotation();
        if (interactRotation != null && Disabler.isInteractWindowOpen()) {
            pre.setYaw(interactRotation.getYaw());
            pre.setPitch(interactRotation.getPitch());
        }

        sendIsSprintingWithEvent(player);
        if ((Boolean) Access.call(player, "isControlledCamera")) {
            double lastX = (Double) Access.get(player, "xLast");
            double lastY = (Double) Access.get(player, "yLast");
            double lastZ = (Double) Access.get(player, "zLast");
            float lastYaw = (Float) Access.get(player, "yRotLast");
            float lastPitch = (Float) Access.get(player, "xRotLast");
            int reminder = (Integer) Access.get(player, "positionReminder");
            boolean lastOnGround = (Boolean) Access.get(player, "lastOnGround");
            boolean lastHorizontalCollision = (Boolean) Access.get(player, "lastHorizontalCollision");

            double deltaX = pre.getX() - lastX;
            double deltaY = pre.getY() - lastY;
            double deltaZ = pre.getZ() - lastZ;
            float yaw = Disabler.normalizeYawDiff(pre.getYaw(), lastYaw);
            double deltaYaw = yaw - lastYaw;
            double deltaPitch = pre.getPitch() - lastPitch;

            MovementUtils.value = Math.abs(deltaPitch);

            reminder++;
            Access.set(player, "positionReminder", reminder);
            boolean moved = Mth.lengthSquared(deltaX, deltaY, deltaZ) > Mth.square(2.0E-4)
                    || reminder >= 20 || pre.isForceFullPacket();
            boolean rotated = deltaYaw != 0.0 || deltaPitch != 0.0 || pre.isForceFullPacket();

            if (player.isPassenger()) {
                Vec3 movement = player.getDeltaMovement();
                player.connection.send(new PosRot(movement.x, -999.0, movement.z, yaw, pre.getPitch(),
                        pre.isOnGround(), player.horizontalCollision));
                moved = false;
            } else if (moved && rotated) {
                player.connection.send(new PosRot(pre.getX(), pre.getY(), pre.getZ(), yaw, pre.getPitch(),
                        pre.isOnGround(), player.horizontalCollision));
            } else if (moved) {
                player.connection.send(new Pos(pre.getX(), pre.getY(), pre.getZ(), pre.isOnGround(),
                        player.horizontalCollision));
            } else if (rotated) {
                player.connection.send(new Rot(yaw, pre.getPitch(), pre.isOnGround(),
                        player.horizontalCollision));
            } else if (lastOnGround != pre.isOnGround() || lastHorizontalCollision != player.horizontalCollision) {
                player.connection.send(new StatusOnly(pre.isOnGround(), player.horizontalCollision));
            } else if (pre.isForceGroundPacket()) {
                player.connection.send(new StatusOnly(pre.isOnGround(), player.horizontalCollision));
            } else {
                PacketUtils.trackMovementPacket(
                        new StatusOnly(pre.isOnGround(), player.horizontalCollision));
            }

            Disabler.flush();
            // The interaction window covers this tick's movement packet: it is closed here, after the
            // packet has left, so no rewrite can separate the two angles Grim compares.
            Disabler.closeInteractWindow();
            if (moved) {
                lastSentX = pre.getX();
                lastSentY = pre.getY();
                lastSentZ = pre.getZ();
                hasLastSent = true;
                Access.set(player, "xLast", pre.getX());
                Access.set(player, "yLast", pre.getY());
                Access.set(player, "zLast", pre.getZ());
                Access.set(player, "positionReminder", 0);
                reminder = 0;
            }
            if (rotated) {
                Access.set(player, "yRotLast", yaw);
                Access.set(player, "xRotLast", pre.getPitch());
                RotationManager.recordServerRotation(yaw, pre.getPitch());
            }
            Access.set(player, "lastOnGround", pre.isOnGround());
            Access.set(player, "lastHorizontalCollision", player.horizontalCollision);
            Access.set(player, "autoJumpEnabled", Minecraft.getInstance().options.autoJump().get());
        }
        Nilore.getInstance().getEventManager().call(new EventMotion(EventType.POST, pre.getYaw(), pre.getPitch()));
    }

    /**
     * Reference {@code EntityHooks#sendIsSprintingIfNeeded}: vanilla's sprint packet decision with a
     * cancellable event in front of it.
     *
     * <p>Vanilla sends {@code START_SPRINTING}/{@code STOP_SPRINTING} only when
     * {@code isSprinting()} differs from the {@code wasSprinting} field, then stores the new value.
     * Reproducing that here lets {@code EventSprinting} cancel the packet outright or announce a
     * different state, which is what keep-sprint needs: without this hook the packet is decided
     * before any module can look at it.</p>
     */
    private static void sendIsSprintingWithEvent(LocalPlayer player) {
        boolean wasSprinting = (Boolean) Access.get(player, "wasSprinting");
        boolean isSprinting = player.isSprinting();

        // The aura stops the sprint on purpose before a crit swing, and keeps it stopped for two
        // ticks. Announcing the stop here is what makes the packet actually leave: the Sprint module
        // is held off meanwhile, so aiStep cannot restart the sprint and hide the state change.
        boolean forceStop = tech.nilore.modules.impl.combat.Aura.sprintStopTicks > 0;
        if (forceStop) {
            isSprinting = false;
        }

        if (Nilore.getInstance() != null && Nilore.getInstance().getEventManager() != null) {
            EventSprinting event = new EventSprinting(isSprinting);
            Nilore.getInstance().getEventManager().call(event);
            if (event.isCancelled()) {
                return;
            }
            isSprinting = event.isSprinting();
            if (forceStop) {
                isSprinting = false;
            }
        }

        if (isSprinting != wasSprinting) {
            player.connection.send(new ServerboundPlayerCommandPacket(player,
                    isSprinting ? ServerboundPlayerCommandPacket.Action.START_SPRINTING
                                : ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
            Access.set(player, "wasSprinting", isSprinting);
        }
    }
}
