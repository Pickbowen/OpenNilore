package tech.nilore.utils.network;

import tech.nilore.Nilore;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventGlobalPacket;
import tech.nilore.utils.PacketUtils;
import tech.nilore.utils.movement.MovementFreezeManager;
import java.util.concurrent.LinkedBlockingQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;

public final class ServerPacketManager {
   private static final Minecraft mc = Minecraft.getInstance();
   private static final long TICK_MARK = -1337L;

   public static boolean active;
   public static final LinkedBlockingQueue<Object> packets = new LinkedBlockingQueue<>();
   public static int count;

   private ServerPacketManager() {
   }

   public static void performAction() {
      active = true;
   }

   public static void performActionAlt() {
      if (active) {
         count++;
      }
   }

   public static void performActionEx() {
      if (active) {
         packets.add(new ServerboundKeepAlivePacket(TICK_MARK));
      }
   }

   public static boolean onPacket(Packet<?> packet) {
      if (mc.screen instanceof ConnectScreen || mc.getConnection() == null) {
         clear();
         return false;
      }

      synchronized (packets) {
         if (!active || !PacketUtils.canDelay(packet)) {
            return false;
         }

         packets.add(packet);
         return true;
      }
   }

   public static void setActive() {
      drain(() -> null);
   }

   public static void releaseUntil(Packet<?> held) {
      drain(() -> held);
   }

   public static void releaseUntil(java.util.function.Supplier<Packet<?>> held) {
      drain(held);
   }

   private static void drain(java.util.function.Supplier<Packet<?>> heldSupplier) {
      if (mc.getConnection() == null) {
         clear();
         return;
      }

      boolean reachedHeld = heldSupplier.get() == null;

      while (true) {
         Packet<?> packet;
         synchronized (packets) {
            Object next = packets.poll();
            if (next == null) {
               active = false;
               count = 0;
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
            if (heldSupplier.get() == null) {
               continue;
            }

            count = Math.max(0, count - 1);
            if (reachedHeld) {
               return;
            }

            continue;
         }

         replay(packet);
         if (!reachedHeld && packet == heldSupplier.get()) {
            reachedHeld = true;
         }
      }
   }

   public static void clear() {
      active = false;
      count = 0;
      packets.clear();
   }

   @SuppressWarnings({"rawtypes", "unchecked"})
   private static void replay(Packet<?> packet) {
      if (mc.getConnection() == null) {
         return;
      }

      Nilore nilore = Nilore.getInstance();
      if (nilore != null && nilore.getEventManager() != null) {
         EventGlobalPacket event = new EventGlobalPacket(EventType.RECEIVE, packet);
         nilore.getEventManager().call(event);
         if (event.isCancelled()) {
            return;
         }
      }

      MovementFreezeManager.handlePacket(packet);

      try {
         ((Packet) packet).handle(mc.getConnection());
      } catch (Throwable throwable) {
         throwable.printStackTrace();
      }
   }
}
