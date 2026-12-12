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

   public static int noPositionMoveTicks = 0;

   public static void trackMovementPacket(Packet<?> packet) {
      if (packet instanceof ServerboundMovePlayerPacket playerMoveC2SPacket) {
         if (playerMoveC2SPacket.hasPosition()) {
            noPositionMoveTicks = 0;
         } else {
            noPositionMoveTicks++;
         }
      }
   }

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

   /**
    * Whether an inbound packet may be held by {@code ServerPacketManager}.
    *
    * <p>Reference {@code isImportantPacket}: the position packet is <b>not</b> excluded, so while a
    * module holds packets the server's position correction waits in the queue and is replayed with
    * the rest of the window instead of snapping the player back the moment it arrives. Excluding it
    * here made every correction land immediately, which reads as rubber-banding — most visibly while
    * keep-sprint keeps the player at sprint speed, where the client/server position delta is largest.</p>
    *
    * <p>The first five exclusions are local safeguards the reference does not have: holding a login,
    * respawn or chunk packet leaves the player stuck on the loading screen. They are kept, and
    * {@code ServerPacketManager} additionally force-releases the queue after 40 ticks, so a held
    * position packet can never wait longer than that.</p>
    */
   public static boolean canDelay(Packet<?> packet) {
      return !(packet instanceof ClientboundLoginPacket)
         && !(packet instanceof ClientboundRespawnPacket)
         && !(packet instanceof ClientboundLevelChunkWithLightPacket)
         && !(packet instanceof ClientboundForgetLevelChunkPacket)
         && !(packet instanceof ClientboundSetChunkCacheCenterPacket)
         && !(packet instanceof ClientboundPlayerChatPacket)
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
         && !(packet instanceof ClientboundKeepAlivePacket)
         && !(packet instanceof ClientboundDamageEventPacket);
   }
}
