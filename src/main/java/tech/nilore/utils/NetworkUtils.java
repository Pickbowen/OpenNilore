package tech.nilore.utils;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventGlobalPacket;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventPacket;
import tech.nilore.modules.impl.combat.Aura;
import tech.nilore.ui.notification.Notification;
import tech.nilore.ui.notification.NotificationLevel;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.Identifier;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class NetworkUtils {
   public static Set<Packet<?>> passthroughsPackets = new HashSet<>();
   private static final TimeHelper timer = new TimeHelper();
   private static final Notification lagging = new Notification(NotificationLevel.WARNING, "Server lagging!", 2000L);
   private static long totalTime = 0L;
   public static final Logger LOGGER = LogManager.getLogger("PacketUtil");

   public static boolean isServerLag() {
      // Integrated server never sends the keep-alive style packets used as the lag heartbeat.
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft != null && minecraft.isSingleplayer()) {
         return false;
      }
      return timer.delay(500.0);
   }

   @EventTarget
   public void onMotion(EventMotion e) {
      if (e.getType() == EventType.PRE) {
         Minecraft minecraft = Minecraft.getInstance();
         if (minecraft != null && minecraft.isSingleplayer()) {
            timer.reset();
            totalTime = 0L;
            return;
         }
         if (isServerLag()) {
            totalTime = Math.round(timer.getLastDelay());
            lagging.setCreateTime(System.currentTimeMillis());
            lagging.setLevel(NotificationLevel.WARNING);
            Aura aura = getAura();
            if (aura != null && aura.isDisableOnLag() && aura.isEnabled()) {
               aura.setEnabled(false);
               lagging.setMessage("Server lagging! Aura disabled. (" + totalTime + "ms)");
            } else {
               lagging.setMessage("Server lagging! (" + totalTime + "ms)");
            }

            Nilore.getInstance().getNotificationManager().addNotification(lagging);
         } else {
            lagging.setLevel(NotificationLevel.SUCCESS);
            lagging.setMessage("Server currently online! (" + totalTime + "ms)");
         }
      }
   }

   private static Aura getAura() {
      try {
         return (Aura)Nilore.getInstance().getModuleManager().getModule(Aura.class);
      } catch (Exception var1) {
         return null;
      }
   }

   public static void sendPacketNoEvent(Packet<?> packet) {
      LOGGER.info("Sending: " + packet.getClass().getName());
      if (packet instanceof ServerboundCustomPayloadPacket sb) {
         Identifier payloadId = sb.payload().type().id();
         LOGGER.info("RE custompayload, {}", payloadId);
         if (payloadId.toString().equals("heypixelmod:s2cevent")) {
            LOGGER.info("RE custompayload s2cevent, payload={}", sb.payload().getClass().getName());
         }
      }

      passthroughsPackets.add(packet);
      Minecraft.getInstance().getConnection().send(packet);
   }

   @EventTarget(4)
   public void onGlobalPacket(EventGlobalPacket e) {
      if (e.getPacket() instanceof ClientboundPingPacket
         || e.getPacket() instanceof ClientboundMoveEntityPacket
         || e.getPacket() instanceof ClientboundSetTimePacket
         || e.getPacket() instanceof ClientboundSetPlayerTeamPacket) {
         timer.reset();
      }

      if (!e.isCancelled()) {
         Packet<?> packet = e.getPacket();
         EventPacket event = new EventPacket(e.getType(), packet);
         Nilore.getInstance().getEventManager().call(event);
         if (event.isCancelled()) {
            e.setCancelled(true);
         }

         e.setPacket(event.getPacket());
      }
   }
}
