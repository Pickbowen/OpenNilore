package tech.nilore.asm.patch.impl;

import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.minecraft.util.debugchart.LocalSampleLogger;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventGlobalPacket;
import tech.nilore.modules.impl.misc.Disabler;
import tech.nilore.modules.impl.misc.InventoryCleaner;
import tech.nilore.utils.HttpUtils;
import tech.nilore.utils.MovementUtils;
import tech.nilore.utils.NetworkUtils;
import tech.nilore.utils.PacketUtils;
import tech.nilore.utils.movement.MovementFreezeManager;
import tech.nilore.utils.network.ServerPacketManager;

/**
 * Global packet hooks, formerly {@code tech.mixin.MixinConnection}.
 *
 * <p>{@code genericsFtw} is the single dispatch point for inbound packets and {@code sendPacket} for
 * outbound ones, so wrapping those two covers every packet in both directions. Packets registered in
 * {@link NetworkUtils#passthroughsPackets} bypass the event entirely.</p>
 */
@Patch(Connection.class)
public final class ConnectionPatch {
    private ConnectionPatch() {
    }

    @Inject(
            method = "connectToServer",
            desc = "(Ljava/net/InetSocketAddress;Lnet/minecraft/server/network/EventLoopGroupHolder;Lnet/minecraft/util/debugchart/LocalSampleLogger;)Lnet/minecraft/network/Connection;",
            at = @At(At.Type.HEAD)
    )
    public static void onConnectToServer(InetSocketAddress address, EventLoopGroupHolder group,
                                         LocalSampleLogger sampleLogger, CallbackInfo callbackInfo) {
        reportNativeHook();
    }

    @Inject(
            method = "connect",
            desc = "(Ljava/net/InetSocketAddress;Lnet/minecraft/server/network/EventLoopGroupHolder;Lnet/minecraft/network/Connection;)Lio/netty/channel/ChannelFuture;",
            at = @At(At.Type.HEAD)
    )
    public static void onConnect(InetSocketAddress address, EventLoopGroupHolder group, Connection connection,
                                 CallbackInfo callbackInfo) {
        reportNativeHook();
    }

    @WrapInvoke(
            method = "channelRead0",
            desc = "(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V",
            target = "net/minecraft/network/Connection/genericsFtw",
            targetDesc = "(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;)V"
    )
    public static void onGenericsFtw(Connection connection, ChannelHandlerContext context, Packet<?> packet,
                                     Invocation<Connection, Void> invocation) throws Exception {
        // The integrated server's connection lives on the server thread; firing client events from
        // it renders chat text without a render context. Only real network connections are patched.
        if (connection.isMemoryConnection()
                || Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            invocation.call();
            return;
        }
        updateSprintState(packet);
        if (Disabler.shouldDelay(packet)) {
            return;
        }
        // A bundle is dispatched once per sub-packet by ClientPacketListener.handleBundlePacket,
        // which never routes the sub-packets back through genericsFtw. Firing the RECEIVE event for
        // the bundle container alone leaves every module that matches a concrete packet type blind
        // (a bundled ClientboundSetEntityMotionPacket is seen as ClientboundBundlePacket and fails
        // the instanceof). The sub-packet pass lives in ClientPacketListenerPatch instead.
        if (packet instanceof ClientboundBundlePacket) {
            invocation.call();
            return;
        }
        EventGlobalPacket event = new EventGlobalPacket(EventType.RECEIVE, packet);
        Nilore.getInstance().getEventManager().call(event);
        if (event.isCancelled()) {
            return;
        }
        if (ServerPacketManager.shouldHandlePacket(packet)) {
            return;
        }
        MovementFreezeManager.handlePacket(packet);
        invocation.call();
    }

    @WrapInvoke(
            method = "send",
            desc = "(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V",
            target = "net/minecraft/network/Connection/sendPacket",
            targetDesc = "(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V"
    )
    public static void onSend(Connection connection, Packet<?> packet, ChannelFutureListener listener, boolean flush,
                              Invocation<Connection, Void> invocation) throws Exception {
        if (connection.isMemoryConnection()) {
            invocation.call();
            return;
        }
        PacketUtils.trackMovementPacket(packet);
        if (NetworkUtils.passthroughsPackets.contains(packet)) {
            NetworkUtils.passthroughsPackets.remove(packet);
            invocation.call();
            return;
        }
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            invocation.call();
            return;
        }
        EventGlobalPacket event = new EventGlobalPacket(EventType.SEND, packet);
        Nilore.getInstance().getEventManager().call(event);
        if (event.isCancelled()) {
            return;
        }
        Packet<?> outgoing = event.getPacket();
        invocation.args().set(0, outgoing);
        invocation.call();
        if (outgoing instanceof ServerboundContainerClickPacket click) {
            InventoryCleaner.appendSilentClose(click.containerId());
        }
    }

    /** Tells the local helper service which connection state the client is in. */
    private static void reportNativeHook() {
        try {
            HttpUtils.get("http://127.0.0.1:23233/api/setHook?hook=1");
        } catch (IOException ignored) {
            // Helper service not running: not an error.
        }
    }

    private static void updateSprintState(Packet<?> packet) {
        if (packet instanceof ClientboundSetEntityDataPacket data && Minecraft.getInstance().player != null
                && data.id() == Minecraft.getInstance().player.getId()) {
            List<DataValue<?>> values = data.packedItems();
            for (DataValue<?> value : values) {
                if (value.id() == 0 && value.value() instanceof Byte flags) {
                    MovementUtils.active = (flags & 8) != 0;
                }
            }
        }
    }
}
