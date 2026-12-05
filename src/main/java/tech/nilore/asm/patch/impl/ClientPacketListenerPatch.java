package tech.nilore.asm.patch.impl;

import java.io.IOException;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.Slice;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventGlobalPacket;
import tech.nilore.events.impl.EventServerSetPosition;
import tech.nilore.utils.HttpUtils;
import tech.nilore.utils.movement.MovementFreezeManager;

/**
 * Login / teleport hooks, formerly {@code tech.mixin.MixinClientPacketListener}.
 *
 * <p>{@code handleMovePlayer} sends two packets; the position acknowledgement is the second one, so
 * the wrap is pinned to occurrence 2.</p>
 */
@Patch(ClientPacketListener.class)
public final class ClientPacketListenerPatch {
    private ClientPacketListenerPatch() {
    }

    @WrapInvoke(
            method = "handleMovePlayer",
            desc = "(Lnet/minecraft/network/protocol/game/ClientboundPlayerPositionPacket;)V",
            target = "net/minecraft/network/Connection/send",
            targetDesc = "(Lnet/minecraft/network/protocol/Packet;)V",
            slice = @Slice(startIndex = 2, endIndex = 2)
    )
    public static void onSendPositionPacket(ClientPacketListener listener, ClientboundPlayerPositionPacket packet,
                                            Invocation<Connection, Void> invocation) throws Exception {
        Object outgoing = invocation.args().isEmpty() ? null : invocation.args().get(0);
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            invocation.call();
            return;
        }
        EventServerSetPosition event = new EventServerSetPosition((Packet<?>) outgoing);
        Nilore.getInstance().getEventManager().call(event);
        invocation.args().set(0, event.getPacket());
        invocation.call();
    }

    /**
     * Per-sub-packet receive pass. Vanilla's {@code handleBundlePacket} walks {@code subPackets()}
     * and calls {@code Packet#handle} directly, so a bundled packet never reaches
     * {@code Connection.genericsFtw} and never raises {@code EventGlobalPacket}. Without this the
     * modules that key on a concrete inbound type — Velocity's knockback detection above all —
     * silently stop working whenever the server packs its tick into one bundle.
     *
     * <p>Only the event is raised, not the hold path: {@code ServerPacketManager} cannot remove a
     * sub-packet from the bundle, so queueing one would replay it on top of the vanilla dispatch.
     * The freeze bookkeeping mirrors the non-bundled path.</p>
     */
    @Inject(
            method = "handleBundlePacket",
            desc = "(Lnet/minecraft/network/protocol/game/ClientboundBundlePacket;)V",
            at = @At(At.Type.HEAD)
    )
    public static void onHandleBundlePacket(ClientPacketListener listener, ClientboundBundlePacket packet,
                                            CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return;
        }
        for (Packet<?> sub : packet.subPackets()) {
            EventGlobalPacket event = new EventGlobalPacket(EventType.RECEIVE, sub);
            Nilore.getInstance().getEventManager().call(event);
            if (event.isCancelled()) {
                continue;
            }
            MovementFreezeManager.handlePacket((Packet<?>) event.getPacket());
        }
    }

    @Inject(
            method = "handleLogin",
            desc = "(Lnet/minecraft/network/protocol/game/ClientboundLoginPacket;)V",
            at = @At(
                    value = At.Type.AFTER_INVOKE,
                    method = "net/minecraft/client/telemetry/WorldSessionTelemetryManager/onPlayerInfoReceived",
                    desc = "(Lnet/minecraft/world/level/GameType;Z)V"
            )
    )
    public static void onLogin(ClientPacketListener listener, ClientboundLoginPacket packet,
                               CallbackInfo callbackInfo) {
        try {
            HttpUtils.get("http://127.0.0.1:23233/api/setHook?hook=0");
        } catch (IOException ignored) {
            // Helper service not running: not an error.
        }
    }
}
