package tech.nilore.asm.patch.impl;

import net.minecraft.network.PacketListener;
import net.minecraft.network.PacketProcessor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.server.RunningOnDifferentThreadException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.events.impl.EventHandlePacket;

/**
 * Packet dispatch interception, formerly {@code tech.mixin.MixinPacketThreadUtils}.
 *
 * <p>Off-thread packets are normally rescheduled; here they are routed through
 * {@link EventHandlePacket} first so a module can drop them. On-thread packets are untouched.</p>
 */
@Patch(PacketUtils.class)
public final class PacketUtilsPatch {
    private static final Logger LOGGER = LoggerFactory.getLogger("Nilore/PacketUtils");

    private PacketUtilsPatch() {
    }

    @Inject(
            method = "ensureRunningOnSameThread",
            desc = "(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
            at = @At(At.Type.HEAD)
    )
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void onEnsureRunningOnSameThread(Packet<?> packet, PacketListener listener,
                                                   PacketProcessor packetProcessor, CallbackInfo callbackInfo) {
        if (packetProcessor.isSameThread()) {
            return;
        }
        Packet rawPacket = packet;
        packetProcessor.scheduleIfPossible(() -> {
            if (!listener.isAcceptingMessages()) {
                LOGGER.debug("Ignoring packet due to disconnection: {}", rawPacket);
                return;
            }
            try {
                if (Nilore.getInstance() != null && Nilore.getInstance().getEventManager() != null) {
                    EventHandlePacket event = new EventHandlePacket(rawPacket);
                    Nilore.getInstance().getEventManager().call(event);
                    if (event.isCancelled()) {
                        return;
                    }
                }
                rawPacket.handle(listener);
            } catch (Exception exception) {
                LOGGER.error("Failed to handle packet {}, suppressing error", rawPacket, exception);
            }
        });
        throw RunningOnDifferentThreadException.RUNNING_ON_DIFFERENT_THREAD;
    }
}
