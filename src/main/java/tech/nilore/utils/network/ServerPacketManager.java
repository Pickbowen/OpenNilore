package tech.nilore.utils.network;

import tech.nilore.utils.PacketUtils;
import tech.nilore.utils.movement.MovementFreezeManager;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventGlobalPacket;
import java.util.concurrent.LinkedBlockingQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;

/**
 * Delays selected inbound packets so a module can re-time them against the server tick.
 *
 * <p>Held packets are replayed through {@link #handlePacket(Packet, boolean)}; the flag says whether
 * the replay re-publishes the receive event. The velocity path passes {@code false}: republishing
 * there feeds the module its own held motion packet again and re-arms the hold forever.</p>
 */
public final class ServerPacketManager {
   private static final Minecraft mc = Minecraft.getInstance();
   private static final long DEFAULT_LONG = -1337L;
   private static final int HOLD_TIMEOUT_TICKS = 40;

   public static volatile boolean active;
   public static final LinkedBlockingQueue<Object> packets = new LinkedBlockingQueue<>();
   public static volatile int count;
   public static int countValue;
   private static int holdTicks;

   private ServerPacketManager() {
   }

   public static void performAction() {
      active = true;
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
      if (++holdTicks > HOLD_TIMEOUT_TICKS) {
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

      synchronized (packets) {
         if (active) {
            tech.nilore.Nilore instance = tech.nilore.Nilore.getInstance();
            if (instance != null && instance.getEventManager() != null) {
               instance.getEventManager().call(new tech.nilore.events.impl.EventServerPacket(packet));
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

   public static void clear() {
      active = false;
      count = 0;
      holdTicks = 0;
      packets.clear();
   }

   /** Replays everything that is held. */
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

   /** Replays one tick worth of held packets, up to the next keep-alive marker. */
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

   public static void handlePacket(Packet<?> packet) {
      if (mc.getConnection() != null) {
         ((Packet) packet).handle(mc.getConnection());
      }
   }

   /**
    * Replays one packet.
    *
    * <p>{@code flag} republishes the receive event for the replayed packet, which is what lets a
    * cancel stop the replay — the reference behaviour, previously dropped here. The velocity path
    * reaches the one-argument overload instead: republishing there would feed the module its own
    * held motion packet again and re-arm the hold forever.</p>
    */
   public static void handlePacket(Packet<?> packet, boolean flag) {
      if (flag) {
         tech.nilore.Nilore instance = tech.nilore.Nilore.getInstance();
         if (instance == null || instance.getEventManager() == null) {
            return;
         }
         EventGlobalPacket event = new EventGlobalPacket(EventType.RECEIVE, packet);
         instance.getEventManager().call(event);
         if (event.isCancelled()) {
            return;
         }
         packet = (Packet<?>) event.getPacket();
      }

      MovementFreezeManager.handlePacket(packet);

      try {
         handlePacket(packet);
      } catch (Throwable throwable) {
         throwable.printStackTrace();
      }
   }
}
