package tech.nilore.utils;

import tech.nilore.asm.patch.access.Access;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.client.multiplayer.prediction.PredictiveAction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.game.*;

public class PacketUtils {
   private static final Minecraft mc = Minecraft.getInstance();

   public static void sendPacket(Packet<?> packet) {
      if (mc.getConnection() != null) {
         mc.getConnection().send(packet);
      }
   }

   public static void sendSequencedPacket(PredictiveAction packetCreator) {
      if (mc.getConnection() != null && mc.level != null) {
         BlockStatePredictionHandler pendingUpdateManager =
              ((BlockStatePredictionHandler) Access.call(mc.level, "getBlockStatePredictionHandler"))
                    .startPredicting();

         try {
            int i = pendingUpdateManager.currentSequence();
            mc.getConnection().send(packetCreator.predict(i));
         } catch (Throwable var5) {
            if (pendingUpdateManager != null) {
               try {
                  pendingUpdateManager.close();
               } catch (Throwable var4) {
                  var5.addSuppressed(var4);
               }
            }

            throw var5;
         }

         if (pendingUpdateManager != null) {
            pendingUpdateManager.close();
         }
      }
   }

   public static boolean canDelay(Packet<?> packet) {
      return !(packet instanceof ClientboundPlayerChatPacket)
         && !(packet instanceof ClientboundSystemChatPacket)
         && !(packet instanceof ClientboundDisguisedChatPacket)
         && !(packet instanceof ClientboundSetDisplayObjectivePacket)
         && !(packet instanceof ClientboundSetEquipmentPacket)
         && !(packet instanceof ClientboundClearTitlesPacket)
         && !(packet instanceof ClientboundSetTitleTextPacket)
         && !(packet instanceof ClientboundBossEventPacket)
         && !(packet instanceof ClientboundRemoveEntitiesPacket)
         && !(packet instanceof ClientboundSetHealthPacket)
         && !(packet instanceof ClientboundSetObjectivePacket)
         && !(packet instanceof ClientboundResetScorePacket)
         && !(packet instanceof ClientboundSetScorePacket)
         && !(packet instanceof ClientboundSetSubtitleTextPacket)
         && !(packet instanceof ClientboundSetTitlesAnimationPacket)
         && !(packet instanceof ClientboundSoundPacket)
         && !(packet instanceof ClientboundSoundEntityPacket)
         && !(packet instanceof ClientboundRotateHeadPacket)
         && !(packet instanceof ClientboundMoveEntityPacket)
         && !(packet instanceof ClientboundTeleportEntityPacket)
         && !(packet instanceof ClientboundEntityPositionSyncPacket)
         && !(packet instanceof ClientboundSetEntityDataPacket data && (mc.player == null || data.id() != mc.player.getId()))
         && !(packet instanceof ClientboundKeepAlivePacket)
         && !(packet instanceof ClientboundDamageEventPacket)
         && !(packet instanceof ClientboundSetEntityMotionPacket motion && (mc.player == null || motion.getId() != mc.player.getId()))
         && !(packet instanceof ClientboundPlayerPositionPacket);
   }
}
