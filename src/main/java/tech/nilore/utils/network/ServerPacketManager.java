package tech.nilore.utils.network;

import tech.nilore.utils.PacketUtils;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;

public final class ServerPacketManager {
   private static final Minecraft mc = Minecraft.getInstance();

   public static boolean deSyncing = false;
   public static boolean releasing = false;
   public static final LinkedBlockingQueue<Object> packets = new LinkedBlockingQueue<>();
   public static int deSyncTick;

   private ServerPacketManager() {
   }

   public static void setup() {
      if (!deSyncing) {
         deSyncing = true;
      }
   }

   public static void onTick() {
      if (deSyncing) {
         deSyncTick++;
      }
   }

   public static int delayedCount() {
      return packets.size();
   }

   public static boolean onPacket(Packet<?> packet, PacketListener listener) {
      if (mc.getConnection() == null) {
         stop();
         return false;
      }
      if (deSyncing && PacketUtils.canDelay(packet)) {
         packets.add(new DelayedPacket(packet));
         return true;
      }
      return false;
   }

   public static void reset() {
      reset(true);
   }

   public static void reset(boolean event) {
      releasing = true;
      try {
         if (mc.getConnection() == null) {
            stop();
            return;
         }
         while (true) {
            Object object = packets.poll();
            if (object == null) {
               deSyncing = false;
               deSyncTick = 0;
               break;
            }
            if (object instanceof Runnable runnable) {
               runnable.run();
               continue;
            }
            if (!(object instanceof DelayedPacket delayed)) {
               continue;
            }
            Packet<?> packet = delayed.packet();
            if (packet instanceof ServerboundKeepAlivePacket) {
               continue;
            }
            replay(packet);
         }
      } catch (Throwable throwable) {
         throwable.printStackTrace();
      }
      releasing = false;
   }

   public static void releaseTick(boolean event) {
      releasing = true;
      try {
         if (mc.getConnection() == null) {
            stop();
            return;
         }
         while (true) {
            Object object = packets.poll();
            if (object == null) {
               deSyncing = false;
               deSyncTick = 0;
               break;
            }
            if (object instanceof Runnable runnable) {
               runnable.run();
               continue;
            }
            if (!(object instanceof DelayedPacket delayed)) {
               continue;
            }
            Packet<?> packet = delayed.packet();
            if (packet instanceof ServerboundKeepAlivePacket) {
               deSyncTick--;
               break;
            }
            replay(packet);
         }
      } catch (Throwable throwable) {
         throwable.printStackTrace();
      } finally {
         releasing = false;
      }
   }

   public static void releaseUntil(Predicate<Packet<?>> flag, boolean event) {
      releasing = true;
      try {
         if (mc.getConnection() == null) {
            stop();
            return;
         }
         boolean stopRelease = false;
         while (true) {
            Object object = packets.poll();
            if (object == null) {
               deSyncTick = 0;
               break;
            }
            if (object instanceof Runnable runnable) {
               runnable.run();
               continue;
            }
            if (!(object instanceof DelayedPacket delayed)) {
               continue;
            }
            Packet<?> packet = delayed.packet();
            if (packet instanceof ServerboundKeepAlivePacket) {
               deSyncTick--;
               if (stopRelease) {
                  break;
               }
            } else {
               replay(packet);
               if (flag.test(packet)) {
                  stopRelease = true;
               }
            }
         }
      } catch (Throwable throwable) {
         throwable.printStackTrace();
      } finally {
         releasing = false;
      }
   }

   public static void filteredRelease(Predicate<Packet<?>> flag, boolean event) {
      releasing = true;
      try {
         if (mc.getConnection() == null) {
            stop();
            return;
         }
         while (true) {
            Object object = packets.poll();
            if (object == null) {
               deSyncing = false;
               deSyncTick = 0;
               return;
            }
            if (object instanceof Runnable runnable) {
               runnable.run();
               continue;
            }
            if (!(object instanceof DelayedPacket delayed)) {
               continue;
            }
            Packet<?> packet = delayed.packet();
            if (packet instanceof ServerboundKeepAlivePacket) {
               deSyncTick--;
            } else if (!flag.test(packet)) {
               replay(packet);
            }
         }
      } catch (Throwable throwable) {
         throwable.printStackTrace();
      } finally {
         releasing = false;
      }
   }

   public static void postTick() {
      if (deSyncing) {
         packets.add(new DelayedPacket(new ServerboundKeepAlivePacket(-1337L)));
      }
   }

   public static void stop() {
      deSyncing = false;
      deSyncTick = 0;
      packets.clear();
   }

   @SuppressWarnings({"rawtypes", "unchecked"})
   private static void replay(Packet<?> packet) {
      ClientPacketListener listener = mc.getConnection();
      if (listener == null) {
         return;
      }
      try {
         ((Packet) packet).handle(listener);
      } catch (Throwable throwable) {
         throwable.printStackTrace();
      }
   }

   private record DelayedPacket(Packet<?> packet) {
   }
}
