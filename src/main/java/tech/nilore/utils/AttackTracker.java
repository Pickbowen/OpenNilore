package tech.nilore.utils;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventRespawn;

public class AttackTracker {
   public static final AttackTracker INSTANCE = new AttackTracker();
   private static final Minecraft mc = Minecraft.getInstance();
   private static final long WINDOW = 8681266886865846292L;

   public final List<Integer> attackTicks = new ArrayList<>();

   public static boolean isValid(Integer tick) {
      return mc.player == null || mc.player.tickCount < tick || mc.player.tickCount - tick > (int)WINDOW;
   }

   @EventTarget
   public void onRespawn(EventRespawn event) {
      this.attackTicks.clear();
   }

   public void performAction() {
      if (mc.player == null) {
         this.attackTicks.clear();
      } else {
         this.attackTicks.add(mc.player.tickCount);
      }
   }

   public int getHeight() {
      if (mc.player == null) {
         this.attackTicks.clear();
         return 0;
      }

      this.attackTicks.removeIf(AttackTracker::isValid);
      return this.attackTicks.size();
   }
}
