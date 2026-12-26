package tech.nilore.utils.network;

import tech.nilore.Nilore;
import tech.nilore.utils.PacketUtils;
import tech.nilore.utils.movement.MovementFreezeManager;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventGlobalPacket;
import tech.nilore.events.impl.EventServerPacket;
import java.util.concurrent.LinkedBlockingQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;

public final class ServerPacketManager {
   private static final Minecraft mc = Minecraft.getInstance();
   private static final long DEFAULT_LONG = -1337L;
   private static final int DEFAULT_HOLD_TIMEOUT_TICKS = 40;
   private static int holdTimeoutTicks = DEFAULT_HOLD_TIMEOUT_TICKS;

   public static volatile boolean active;
   public static final LinkedBlockingQueue<Object> packets = new LinkedBlockingQueue<>();
   public static volatile int count;
   public static int countValue;
   private static int holdTicks;

   private ServerPacketManager() {
   }

   public static void performAction() {
      if (!active) {
         active = true;
      }
   }

   public static void performActionImpl() {
      setActive(true);
   }

   public static void performActionAlt() {
      if (!active) {
         holdTicks = 0;
         return;
      }

      count++;
      if (++holdTicks >= holdTimeoutTicks) {
         holdTicks = 0;
         setActive(false);
      }
   }

   public static void performActionEx() {
      if (active) {
         packets.add(new ServerboundKeepAlivePacket(DEFAULT_LONG));
      }
   }

   public static boolean shouldHandlePacket(Packet<?> packet) {
      if (mc.screen instanceof ConnectScreen || mc.getConnection() == null || mc.player == null || mc.level == null) {
         clear();
         return false;
      }

      if (packet instanceof ClientboundStartConfigurationPacket
         || packet instanceof ClientboundLoginPacket
         || packet instanceof ClientboundRespawnPacket
         || packet instanceof ClientboundDisconnectPacket) {
         clear();
         return false;
      }

      synchronized (packets) {
         if (active) {
            Nilore instance = Nilore.getInstance();
            if (instance != null && instance.getEventManager() != null) {
               instance.getEventManager().call(new EventServerPacket(packet));
            }

            if (PacketUtils.canDelay(packet)) {
               packets.add(packet);
               return true;
            }
         }

         return false;
      }
   }

   public static void setCountValue(int value) {
      countValue = value;
   }

   public static void setHoldTimeoutTicks(int ticks) {
      holdTimeoutTicks = Math.max(1, Math.min(DEFAULT_HOLD_TIMEOUT_TICKS, ticks));
   }

   public static void clear() {
      active = false;
      count = 0;
      holdTicks = 0;
      packets.clear();
   }

   public static void setActive(boolean flag) {
      if (mc.getConnection() == null) {
         clear();
         return;
      }

      while (true) {
         Packet<?> packet;
         synchronized (packets) {
            Object next = packets.poll();
            if (next == null) {
               active = false;
               count = 0;
               holdTicks = 0;
               return;
            }

            if (next instanceof Runnable action) {
               action.run();
               continue;
            }

            if (!(next instanceof Packet<?> polled)) {
               continue;
            }

            packet = polled;
         }

         if (packet instanceof ServerboundKeepAlivePacket) {
            continue;
         }

         handlePacket(packet, flag);
      }
   }

   public static void setActiveEx(boolean flag) {
      if (mc.getConnection() == null) {
         clear();
         return;
      }

      while (true) {
         Packet<?> packet;
         synchronized (packets) {
            Object next = packets.poll();
            if (next instanceof Runnable action) {
               action.run();
               continue;
            }

            if (!(next instanceof Packet<?> polled)) {
               count = 0;
               return;
            }

            packet = polled;
         }

         if (packet instanceof ServerboundKeepAlivePacket) {
            count = Math.max(0, count - 1);
            return;
         }

         handlePacket(packet, flag);
      }
   }

   @SuppressWarnings({"rawtypes", "unchecked"})
   public static void handlePacket(Packet<?> packet) {
      if (mc.getConnection() != null) {
         ((Packet) packet).handle(mc.getConnection());
      }
   }

   public static void handlePacket(Packet<?> packet, boolean flag) {
      if (flag) {
         Nilore instance = Nilore.getInstance();
         if (instance == null || instance.getEventManager() == null) {
            return;
         }

         EventGlobalPacket event = new EventGlobalPacket(EventType.RECEIVE, packet);
         instance.getEventManager().call(event);
         if (event.isCancelled()) {
            return;
         }

         packet = event.getPacket();
      }

      MovementFreezeManager.handlePacket(packet);

      try {
         handlePacket(packet);
      } catch (Throwable throwable) {
         throwable.printStackTrace();
      }
   }
}
