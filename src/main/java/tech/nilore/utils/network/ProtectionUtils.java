package tech.nilore.utils.network;

import net.minecraft.ReportedException;
import net.minecraft.network.PacketListener;
import net.minecraft.network.PacketProcessor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.server.RunningOnDifferentThreadException;
import org.slf4j.Logger;

public class ProtectionUtils {
   public static void handleTeamPacketSafely(Logger logger, ClientboundSetPlayerTeamPacket teamS2CPacket, ClientGamePacketListener clientPlayPacketListener) {
      try {
         teamS2CPacket.handle(clientPlayPacketListener);
      } catch (IllegalStateException e) {
         logger.warn("Failed to handle team packet: {}", e.getMessage());
      } catch (NullPointerException e2) {
         logger.warn("Safely suppressed NullPointerException while handling team packet: {}", e2.getMessage());
      } catch (Exception e3) {
         logger.error("Error handling team packet", e3);
      }
   }

   public static <T extends PacketListener> void onEnsureRunningOnSameThread(Logger logger, Packet<T> packet, T val, PacketProcessor packetProcessor) throws RunningOnDifferentThreadException {
      if (!packetProcessor.isSameThread()) {
         packetProcessor.scheduleIfPossible(() -> handleTeamPacketSafely(val, packet, logger));
         throw RunningOnDifferentThreadException.RUNNING_ON_DIFFERENT_THREAD;
      }
   }

   public static <T extends PacketListener> void handleTeamPacketSafely(T val, Packet<T> packet, Logger logger) {
      if (!val.shouldHandleMessage(packet)) {
         logger.debug("Ignoring packet due to disconnection: {}", packet);
      } else {
         try {
            if (packet instanceof ClientboundSetPlayerTeamPacket teamS2CPacket && val instanceof ClientGamePacketListener clientPlayPacketListener) {
               handleTeamPacketSafely(logger, teamS2CPacket, clientPlayPacketListener);
               return;
            }

            packet.handle(val);
         } catch (Exception e) {
            if (e instanceof NullPointerException) {
               logger.warn("Safely suppressed NullPointerException while handling packet {}: {}", packet, e.getMessage());
               return;
            }

            if (e instanceof ReportedException crashException && crashException.getCause() instanceof OutOfMemoryError) {
               return;
            }

            val.onPacketError(packet, e);
         }
      }
   }
}
