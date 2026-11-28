package tech.nilore.utils;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

public final class CpsManager {
   private static final Minecraft mc = Minecraft.getInstance();
   private static final List<Integer> clicks = new ArrayList<>();
   private static final int WINDOW_TICKS = 20;
   private static final int LIMIT = 20;

   private CpsManager() {
   }

   public static void click() {
      if (mc.player == null) {
         clicks.clear();
         return;
      }

      clicks.add(mc.player.tickCount);
   }

   public static int currentCps() {
      if (mc.player == null) {
         clicks.clear();
         return 0;
      }

      int age = mc.player.tickCount;
      clicks.removeIf(tick -> age < tick || age - tick > WINDOW_TICKS);
      return clicks.size();
   }

   public static boolean cancelAttack() {
      return currentCps() >= LIMIT;
   }

   public static void reset() {
      clicks.clear();
   }
}
