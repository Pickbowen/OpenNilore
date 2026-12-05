package tech.nilore.utils;

import tech.nilore.events.impl.EventMoveInput;
import net.minecraft.client.Minecraft;

public class MoveUtils {
   private static final Minecraft mc = Minecraft.getInstance();
   /**
    * Consecutive grounded movement packets.
    *
    * <p>Mirrored writes live in {@code LocalPlayerPatch.sendPosition}, which updates this field and
    * {@code MovementUtils.countData} in the same branch so both always hold the same value. They are
    * kept apart only because the ported modules reference different names: Velocity reads this one,
    * Scaffold reads {@code MovementUtils.countData}. Changing one write without the other breaks the
    * mirror.</p>
    */
   public static int countData;

   private static float direction(float forward, float strafe) {
      float direction = mc.player.getYRot();
      boolean isMovingForward = forward > 0.0F;
      boolean isMovingBack = forward < 0.0F;
      boolean isMovingRight = strafe > 0.0F;
      boolean isMovingLeft = strafe < 0.0F;
      boolean isMovingSideways = isMovingRight || isMovingLeft;
      boolean isMovingStraight = isMovingForward || isMovingBack;
      if (forward != 0.0F || strafe != 0.0F) {
         if (isMovingBack && !isMovingSideways) {
            return direction + 180.0F;
         }

         if (isMovingForward && isMovingLeft) {
            return direction + 45.0F;
         }

         if (isMovingForward && isMovingRight) {
            return direction - 45.0F;
         }

         if (!isMovingStraight && isMovingLeft) {
            return direction + 90.0F;
         }

         if (!isMovingStraight && isMovingRight) {
            return direction - 90.0F;
         }

         if (isMovingBack && isMovingLeft) {
            return direction + 135.0F;
         }

         if (isMovingBack) {
            return direction - 135.0F;
         }
      }

      return direction;
   }

   public static void fixMovement(EventMoveInput event, float yaw) {
      float forward = event.getForward();
      float strafe = event.getStrafe();
      int angleUnit = 45;
      float angleTolerance = 22.5F;
      float directionFactor = Math.max(Math.abs(forward), Math.abs(strafe));
      double angleDifference = (double)MathHelper.wrapDegrees(direction(forward, strafe) - yaw);
      double angleDistance = Math.abs(angleDifference);
      forward = 0.0F;
      strafe = 0.0F;
      if (angleDistance <= (double)((float)angleUnit + angleTolerance)) {
         forward++;
      } else if (angleDistance >= (double)(180.0F - (float)angleUnit - angleTolerance)) {
         forward--;
      }

      if (angleDifference >= (double)((float)angleUnit - angleTolerance) && angleDifference <= (double)(180.0F - (float)angleUnit + angleTolerance)) {
         strafe--;
      } else if (angleDifference <= (double)((float)(-angleUnit) + angleTolerance) && angleDifference >= (double)(-180.0F + (float)angleUnit - angleTolerance)) {
         strafe++;
      }

      forward *= directionFactor;
      strafe *= directionFactor;
      event.setForward(forward);
      event.setStrafe(strafe);
   }

   public static boolean isMoving() {
      return mc.player.input.getMoveVector().lengthSquared() != 0.0F
         || mc.options.keyJump.isDown()
         || mc.options.keyLeft.isDown()
         || mc.options.keyRight.isDown()
         || mc.options.keyUp.isDown()
         || mc.options.keyDown.isDown();
   }

   /**
    * Horizontal speed in blocks per tick, same definition as the reference client's
    * {@code MovementUtil.getSpeed}.
    */
   public static double getSpeed() {
      if (mc.player == null) {
         return 0.0;
      }

      return Math.hypot(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().z);
   }

   /**
    * Horizontal speed converted to blocks per second.
    */
   public static double getSpeedBps() {
      return getSpeed() * 20.0;
   }
}
