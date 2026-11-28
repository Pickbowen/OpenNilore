package tech.nilore.asm.patch.impl;

import java.io.IOException;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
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
import tech.nilore.events.impl.EventServerSetPosition;
import tech.nilore.utils.HttpUtils;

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
