package tech.nilore.utils.scaffold;

import tech.nilore.utils.rotation.Rotation;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public class ScaffoldRotationHelper {
   private static final Minecraft mc = Minecraft.getInstance();
   private static final float SMOOTH_FACTOR = 0.15F;
   private static final float MIN_ANGLE_DIFF = 0.1F;
   private static Rotation targetRotation = null;
   private static Rotation currentRotation = null;
   private static boolean isRotating = false;

   private static Rotation from(Vec3 origin, Vec3 target) {
      return new Rotation(origin, target);
   }

   private static Rotation copy(Rotation rotation) {
      return new Rotation(rotation.getYaw(), rotation.getPitch());
   }

   private static float distance(Rotation a, Rotation b) {
      return (float)Math.hypot(wrapDegrees(a.getYaw() - b.getYaw()), a.getPitch() - b.getPitch());
   }

   public static Rotation getRotation(BlockPos pos, Direction face) {
      if (mc.player == null) {
         return null;
      } else {
         Vec3 targetPos = Vec3.atCenterOf(pos).add(face.getStepX() * 0.501, face.getStepY() * 0.501, face.getStepZ() * 0.501);
         Vec3 playerPos = mc.player.getEyePosition();
         return from(playerPos, targetPos);
      }
   }

   public static Rotation getRotationDown(BlockPos pos, Direction face) {
      if (mc.player == null) {
         return null;
      } else {
         Vec3 targetPos = Vec3.atCenterOf(pos).add(face.getStepX() * 0.501, face.getStepY() * 0.301, face.getStepZ() * 0.501);
         Vec3 playerPos = mc.player.getEyePosition();
         return from(playerPos, targetPos);
      }
   }

   public static Rotation getSmoothRotation(BlockPos pos, Direction face, Rotation current) {
      return getSmoothRotation(pos, face, current, SMOOTH_FACTOR);
   }

   public static Rotation getSmoothRotation(BlockPos pos, Direction face, Rotation current, float smoothFactor) {
      if (mc.player == null) {
         return null;
      } else {
         Rotation target = getRotation(pos, face);
         return target == null ? null : smoothRotation(current, target, smoothFactor);
      }
   }

   public static Rotation getSmoothRotationDown(BlockPos pos, Direction face, Rotation current, float smoothFactor) {
      if (mc.player == null) {
         return null;
      } else {
         Rotation target = getRotationDown(pos, face);
         return target == null ? null : smoothRotation(current, target, smoothFactor);
      }
   }

   public static Rotation getSmoothRotationDown1(BlockPos pos, Direction face, Rotation current, float smoothFactor) {
      if (mc.player == null) {
         return null;
      } else {
         Rotation target = getRotationDown1(pos, face);
         return target == null ? null : smoothRotation(current, target, smoothFactor);
      }
   }

   public static Rotation getRotationDown1(BlockPos pos, Direction face) {
      if (mc.player == null) {
         return null;
      } else {
         Vec3 targetPos = Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
         Vec3 playerPos = mc.player.getEyePosition();
         Vec3 direction = targetPos.subtract(playerPos);
         float currentYaw = mc.player.getYRot();
         double yawRadians = Math.toRadians(currentYaw);
         double horizontalDistance = direction.x * -Math.sin(yawRadians) + direction.z * Math.cos(yawRadians);
         float pitch = (float)Math.toDegrees(-Math.atan2(direction.y, Math.abs(horizontalDistance)));
         return new Rotation(currentYaw, pitch);
      }
   }

   private static Rotation smoothRotation(Rotation current, Rotation target, float factor) {
      float yawDiff = wrapDegrees(target.getYaw() - current.getYaw());
      float pitchDiff = target.getPitch() - current.getPitch();
      if (Math.abs(yawDiff) < MIN_ANGLE_DIFF && Math.abs(pitchDiff) < MIN_ANGLE_DIFF) {
         return copy(target);
      } else {
         float newYaw = current.getYaw() + yawDiff * factor;
         float newPitch = current.getPitch() + pitchDiff * factor;
         newPitch = Mth.clamp(newPitch, -90.0F, 90.0F);
         return new Rotation(newYaw, newPitch);
      }
   }

   public static void startSmoothRotation(BlockPos pos, Direction face) {
      if (mc.player != null) {
         targetRotation = getRotation(pos, face);
         currentRotation = new Rotation(mc.player.getYRot(), mc.player.getXRot());
         isRotating = true;
      }
   }

   public static Rotation updateRotation(Rotation current) {
      if (isRotating && mc.player != null && targetRotation != null) {
         currentRotation = current;
         Rotation smoothed = smoothRotation(currentRotation, targetRotation, SMOOTH_FACTOR);
         if (distance(smoothed, targetRotation) < 0.1F) {
            isRotating = false;
            return copy(targetRotation);
         } else {
            return smoothed;
         }
      } else {
         return null;
      }
   }

   public static Rotation getConstrainedRotation(BlockPos pos, Direction face, float maxYawChange, float maxPitchChange) {
      if (mc.player == null) {
         return null;
      } else {
         Rotation target = getRotation(pos, face);
         if (target == null) {
            return null;
         } else {
            Rotation current = new Rotation(mc.player.getYRot(), mc.player.getXRot());
            float yawDiff = wrapDegrees(target.getYaw() - current.getYaw());
            float pitchDiff = target.getPitch() - current.getPitch();
            yawDiff = Mth.clamp(yawDiff, -maxYawChange, maxYawChange);
            pitchDiff = Mth.clamp(pitchDiff, -maxPitchChange, maxPitchChange);
            float newYaw = current.getYaw() + yawDiff;
            float newPitch = Mth.clamp(current.getPitch() + pitchDiff, -90.0F, 90.0F);
            return new Rotation(newYaw, newPitch);
         }
      }
   }

   private static float wrapDegrees(float degrees) {
      degrees %= 360.0F;
      if (degrees >= 180.0F) {
         degrees -= 360.0F;
      }

      if (degrees < -180.0F) {
         degrees += 360.0F;
      }

      return degrees;
   }

   public static boolean isRotating() {
      return isRotating;
   }

   public static void stopRotation() {
      isRotating = false;
      targetRotation = null;
   }
}
