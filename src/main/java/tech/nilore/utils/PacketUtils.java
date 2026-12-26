package tech.nilore.utils;

import tech.nilore.Nilore;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventGlobalPacket;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.client.multiplayer.prediction.PredictiveAction;
import net.minecraft.network.ServerboundPacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.RunningOnDifferentThreadException;
import net.minecraft.world.InteractionHand;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PacketUtils {
   private static final Logger LOGGER = LoggerFactory.getLogger("Nilore/PacketUtils");
   private static final Minecraft mc = Minecraft.getInstance();

   public static int noPositionMoveTicks = 0;
   public static final Map<Class<?>, PacketFlow> packetSideCache = new HashMap<>();

   public static void interactItemWithRotation(Rotation rotation) {
      if (mc.gameMode == null || mc.player == null || rotation == null) {
         return;
      }

      Rotation currentRotation = RotationManager.currentRotation;
      Rotation restore = currentRotation == null
         ? null
         : new Rotation(currentRotation.yaw, currentRotation.pitch, currentRotation.targetPosition, currentRotation.sourcePosition);
      RotationManager.currentRotation = rotation;

      try {
         mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
      } finally {
         RotationManager.currentRotation = restore;
      }
   }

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

   public static void sendPacketDirect(Packet<?> packet) {
      if (mc.getConnection() == null) {
         return;
      }

      mc.getConnection().getConnection().send(packet);
      postPacketSent(packet);
   }

   public static void sendOrApplyPacket(Packet<?> packet) {
      if (packet == null || mc.getConnection() == null) {
         return;
      }

      try {
         if (getNetworkSide(packet.getClass()) == PacketFlow.CLIENTBOUND) {
            applyInbound(packet);
         } else {
            sendPacket(packet);
         }
      } catch (RunningOnDifferentThreadException ignored) {
      } catch (Throwable throwable) {
         LOGGER.error("Unexpected error in PacketUtils", throwable);
      }
   }

   public static void sendOrApplyDirect(Packet<?> packet) {
      if (packet == null || mc.getConnection() == null) {
         return;
      }

      try {
         if (getNetworkSide(packet.getClass()) == PacketFlow.CLIENTBOUND) {
            applyInbound(packet);
         } else {
            sendPacketDirect(packet);
         }
      } catch (RunningOnDifferentThreadException ignored) {
      } catch (Throwable throwable) {
         LOGGER.error("Unexpected error in PacketUtils", throwable);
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

   public static PacketFlow getNetworkSide(Class<?> clazz) {
      if (clazz == null) {
         return PacketFlow.CLIENTBOUND;
      }

      synchronized (packetSideCache) {
         PacketFlow cached = packetSideCache.get(clazz);
         if (cached != null) {
            return cached;
         }

         PacketFlow flow = resolveNetworkSide(clazz);
         packetSideCache.put(clazz, flow);
         return flow;
      }
   }

   public static boolean isImportantPacket(Packet<?> packet) {
      return canDelay(packet);
   }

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
         && !(packet instanceof ClientboundDamageEventPacket)
         && !(packet instanceof ClientboundStartConfigurationPacket)
         && !(packet instanceof ClientboundDisconnectPacket);
   }

   private static PacketFlow resolveNetworkSide(Class<?> clazz) {
      Class<?> current = clazz;

      while (current != null && current != Object.class) {
         PacketFlow flow = sideOf(current.getGenericSuperclass());
         if (flow != null) {
            return flow;
         }

         for (Type type : current.getGenericInterfaces()) {
            flow = sideOf(type);
            if (flow != null) {
               return flow;
            }
         }

         current = current.getSuperclass();
      }

      return PacketFlow.CLIENTBOUND;
   }

   private static PacketFlow sideOf(Type type) {
      if (!(type instanceof ParameterizedType parameterized)) {
         return null;
      }

      if (parameterized.getRawType() != Packet.class) {
         return null;
      }

      Type[] arguments = parameterized.getActualTypeArguments();
      if (arguments.length != 1 || !(arguments[0] instanceof Class<?> listener)) {
         return null;
      }

      return ServerboundPacketListener.class.isAssignableFrom(listener) ? PacketFlow.SERVERBOUND : PacketFlow.CLIENTBOUND;
   }

   @SuppressWarnings({"rawtypes", "unchecked"})
   private static void applyInbound(Packet<?> packet) {
      ((Packet) packet).handle(mc.getConnection());
   }

   private static void postPacketSent(Packet<?> packet) {
      Nilore instance = Nilore.getInstance();
      if (instance == null || instance.getEventManager() == null) {
         return;
      }

      instance.getEventManager().call(new EventGlobalPacket(EventType.SEND, packet));
   }
}
