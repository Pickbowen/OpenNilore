package tech.nilore.utils.scaffold;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

public final class ScaffoldMovementUtils {
   private static final Minecraft mc = Minecraft.getInstance();

   public static boolean cancelMove = false;
   public static Vec3 motion;
   private static double fallDistance = 0.0F;
   private static boolean holdInputRequested = false;

   private ScaffoldMovementUtils() {
   }

   public static void cancelMove() {
      if (mc.player != null && !cancelMove) {
         cancelMove = true;
         motion = mc.player.getDeltaMovement();
         fallDistance = mc.player.fallDistance;
      }
   }

   public static void resetMove() {
      if (mc.player != null && motion != null) {
         cancelMove = false;
         mc.player.setDeltaMovement(motion);
         mc.player.fallDistance = fallDistance;
         motion = null;
      } else {
         cancelMove = false;
         motion = null;
      }
   }

   public static void apply() {
      if (mc.player != null && cancelMove && motion != null) {
         mc.player.setDeltaMovement(Vec3.ZERO);
      }
   }

   public static void requestInputHold() {
      holdInputRequested = true;
   }

   public static boolean consumeInputHold() {
      boolean requested = holdInputRequested;
      holdInputRequested = false;
      return requested;
   }

   public static void reset() {
      cancelMove = false;
      motion = null;
      holdInputRequested = false;
   }
}
