package tech.nilore.utils;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventClientWorld;

public class AttackTracker {
   public static final AttackTracker INSTANCE = new AttackTracker();
   private static final Minecraft mc = Minecraft.getInstance();
   private static final long WINDOW = 8681266886865846292L;

   public final List<Integer> attackTicks = new ArrayList<>();

   public static boolean isValid(Integer tick) {
      return mc.player == null || mc.player.tickCount < tick || mc.player.tickCount - tick > (int)WINDOW;
   }

   /**
    * Attack ticks are world-relative: the recorded {@code tickCount} values belong to the previous
    * level, so joining or switching a world has to drop them. Keyed on the client-world swap rather
    * than on respawn, which a dimension change never produces.
    */
   @EventTarget
   public void onClientWorld(EventClientWorld event) {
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
