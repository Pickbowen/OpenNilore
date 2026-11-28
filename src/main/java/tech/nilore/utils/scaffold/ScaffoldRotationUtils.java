package tech.nilore.utils.scaffold;

import tech.nilore.utils.RayTraceUtils;
import tech.nilore.utils.rotation.Rotation;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class ScaffoldRotationUtils {
   private static final Minecraft mc = Minecraft.getInstance();
   private static final Random RANDOM = new Random();

   private ScaffoldRotationUtils() {
   }

   public static Rotation calculate(Vec3 eyePos, Vec3 target) {
      return new Rotation(eyePos, target);
   }

   public static Rotation getClosestToBlockFace(BlockPos pos, Direction face, float lastYaw, float lastPitch) {
      if (mc.player == null || mc.level == null || pos == null || face == null) {
         return new Rotation(lastYaw, 80.5F);
      }

      Rotation currentRot = new Rotation(lastYaw, lastPitch);
      if (RayTraceUtils.didHitBlockFace(currentRot, pos, face, true)) {
         return currentRot;
      }

      Vec3 eyePos = RayTraceUtils.eyePos != null ? RayTraceUtils.eyePos : mc.player.getEyePosition();
      VoxelShape shape = mc.level.getBlockState(pos).getShape(mc.level, pos);
      if (shape.isEmpty()) {
         shape = Shapes.block();
      }

      List<AABB> boxes = shape.toAabbs();
      Rotation bestRot = null;
      Rotation closeRot = null;
      double minDiff = Double.MAX_VALUE;

      for (AABB box : boxes) {
         AABB worldBox = box.move(pos);
         Vec3 optimalPoint = null;
         List<Vec3> hitPoints = new ArrayList<>();
         List<Vec3> optimalPoints = getOptimalPointOnFace(worldBox, face, eyePos, lastYaw);
         double minYawDiff = Double.MAX_VALUE;

         for (Vec3 point : optimalPoints) {
            Rotation rot = calculate(eyePos, point);
            if (Math.abs(rot.getPitch()) > 89.9F) {
               rot.setYaw(lastYaw);
            }

            double diff;
            if (!RayTraceUtils.didHitBlockFace(rot, pos, face, true) || !((diff = Math.abs(normalizeYaw(rot.getYaw() - lastYaw))) < minYawDiff)) {
               continue;
            }

            minYawDiff = diff;
            bestRot = rot;
            optimalPoint = point;
         }

         if (optimalPoint != null) {
            hitPoints.add(optimalPoint);
         }

         Vec3 projectedPoint = getProjectedPointOnFace(worldBox, face, eyePos, lastYaw, generateRandomFloat(0.05F, 0.1F));
         closeRot = calculate(eyePos, projectedPoint);
         if (tryHit(projectedPoint, pos, face, eyePos)) {
            hitPoints.add(projectedPoint);
         }

         if (hitPoints.isEmpty()) {
            continue;
         }

         for (Vec3 hitPoint : hitPoints) {
            Rotation rot = calculate(eyePos, hitPoint);
            if (Math.abs(rot.getPitch()) > 89.9F) {
               rot.setYaw(lastYaw);
            }

            double yawDiff;
            if (!((yawDiff = Math.abs(normalizeYaw(rot.getYaw() - lastYaw))) < minDiff)) {
               continue;
            }

            minDiff = yawDiff;
            bestRot = rot;
         }
      }

      return bestRot != null ? bestRot : closeRot;
   }

   private static boolean tryHit(Vec3 target, BlockPos pos, Direction face, Vec3 eyePos) {
      Rotation rot = calculate(eyePos, target);
      return RayTraceUtils.didHitBlockFace(rot, pos, face, true);
   }

   private static List<Vec3> getOptimalPointOnFace(AABB box, Direction face, Vec3 eyePos, float lastYaw) {
      List<Vec3> points = new ArrayList<>();
      double edgeInset = generateRandomFloat(0.1F, 0.15F);
      if (face.getAxis() == Direction.Axis.Y) {
         double planeY = face == Direction.UP ? box.maxY : box.minY;
         double clampedX = Mth.clamp(eyePos.x, box.minX + edgeInset, box.maxX - edgeInset);
         double clampedZ = Mth.clamp(eyePos.z, box.minZ + edgeInset, box.maxZ - edgeInset);
         points.add(new Vec3(clampedX, planeY, clampedZ));
         double centerX = (box.minX + box.maxX) * 0.5;
         double centerZ = (box.minZ + box.maxZ) * 0.5;
         points.add(new Vec3(centerX, planeY, centerZ));
      } else {
         double centerX = face.getAxis() == Direction.Axis.X ? (face == Direction.EAST ? box.maxX : box.minX) : (box.minX + box.maxX) * 0.5;
         double centerY = (box.minY + box.maxY) * 0.5;
         double centerZ = face.getAxis() == Direction.Axis.Z ? (face == Direction.SOUTH ? box.maxZ : box.minZ) : (box.minZ + box.maxZ) * 0.5;
         points.add(new Vec3(centerX, centerY, centerZ));
         double yawRad = Math.toRadians(lastYaw);
         double dirX = -Math.sin(yawRad);
         double dirZ = Math.cos(yawRad);
         double bestX = centerX;
         double bestZ = centerZ;

         if (face.getAxis() == Direction.Axis.Z) {
            double planeZ = face == Direction.SOUTH ? box.maxZ : box.minZ;
            if (Math.abs(dirZ) > 1.0E-4) {
               double t = (planeZ - eyePos.z) / dirZ;
               if (t > 0.0) {
                  double intersectX = eyePos.x + t * dirX;
                  bestX = Mth.clamp(intersectX, box.minX + edgeInset, box.maxX - edgeInset);
                  bestZ = planeZ;
               }
            }
         } else if (face.getAxis() == Direction.Axis.X) {
            double planeX = face == Direction.EAST ? box.maxX : box.minX;
            if (Math.abs(dirX) > 1.0E-4) {
               double t = (planeX - eyePos.x) / dirX;
               if (t > 0.0) {
                  double intersectZ = eyePos.z + t * dirZ;
                  bestZ = Mth.clamp(intersectZ, box.minZ + edgeInset, box.maxZ - edgeInset);
                  bestX = planeX;
               }
            }
         }

         for (double y = box.minY + 0.1; y < box.maxY; y += 0.4) {
            points.add(new Vec3(bestX, y, bestZ));
         }

         points.add(new Vec3(bestX, box.maxY - 0.1, bestZ));
         points.add(new Vec3(bestX, box.minY + 0.1, bestZ));
      }

      return points;
   }

   private static Vec3 getProjectedPointOnFace(AABB box, Direction face, Vec3 eye, float lastYaw, double epsilon) {
      double cx = face.getAxis() == Direction.Axis.X ? (face == Direction.EAST ? box.maxX : box.minX) : (box.minX + box.maxX) * 0.5;
      double cy = face.getAxis() == Direction.Axis.Y ? (face == Direction.UP ? box.maxY : box.minY) : (box.minY + box.maxY) * 0.5;
      double cz = face.getAxis() == Direction.Axis.Z ? (face == Direction.SOUTH ? box.maxZ : box.minZ) : (box.minZ + box.maxZ) * 0.5;
      Vec3 center = new Vec3(cx, cy, cz);
      Vec3 u;
      Vec3 v;
      switch (face.getAxis()) {
         case X -> {
            u = new Vec3(0.0, 1.0, 0.0);
            v = new Vec3(0.0, 0.0, 1.0);
         }
         case Y -> {
            u = new Vec3(1.0, 0.0, 0.0);
            v = new Vec3(0.0, 0.0, 1.0);
         }
         default -> {
            u = new Vec3(1.0, 0.0, 0.0);
            v = new Vec3(0.0, 1.0, 0.0);
         }
      }

      double halfU = (u.x != 0.0 ? box.maxX - box.minX : (u.y != 0.0 ? box.maxY - box.minY : box.maxZ - box.minZ)) * 0.5;
      double halfV = (v.x != 0.0 ? box.maxX - box.minX : (v.y != 0.0 ? box.maxY - box.minY : box.maxZ - box.minZ)) * 0.5;
      double rad = Math.toRadians(lastYaw + 90.0F);
      Vec3 dir = new Vec3(Math.cos(rad), 0.0, Math.sin(rad));
      Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
      double denom = normal.dot(dir);
      if (Math.abs(denom) > 1.0E-6) {
         double t = normal.dot(center.subtract(eye)) / denom;
         if (t > 0.0) {
            Vec3 hit = eye.add(dir.scale(t));
            double du = hit.subtract(center).dot(u);
            double dv = hit.subtract(center).dot(v);
            if (Math.abs(du) <= halfU && Math.abs(dv) <= halfV) {
               return adjustInsideFace(center, u, v, du, dv, halfU, halfV, epsilon);
            }
         }
      }

      return projectToFaceBoundary(eye, dir, center, u, v, halfU, halfV, epsilon);
   }

   private static Vec3 projectToFaceBoundary(Vec3 eye, Vec3 dir, Vec3 center, Vec3 u, Vec3 v, double halfU, double halfV, double epsilon) {
      Vec3 proj = eye.add(dir.scale(100.0));
      double du = proj.subtract(center).dot(u);
      double dv = proj.subtract(center).dot(v);
      du = Math.max(-halfU, Math.min(halfU, du));
      dv = Math.max(-halfV, Math.min(halfV, dv));
      return adjustInsideFace(center, u, v, du, dv, halfU, halfV, epsilon);
   }

   private static Vec3 adjustInsideFace(Vec3 center, Vec3 u, Vec3 v, double du, double dv, double halfU, double halfV, double epsilon) {
      if (Math.abs(du) >= halfU - 1.0E-4) {
         du = Math.copySign(halfU - epsilon, du);
      }

      if (Math.abs(dv) >= halfV - 1.0E-4) {
         dv = Math.copySign(halfV - epsilon, dv);
      }

      return center.add(u.scale(du)).add(v.scale(dv));
   }

   public static double normalizeYaw(double yaw) {
      return ((yaw + 180.0) % 360.0 + 360.0) % 360.0 - 180.0;
   }

   public static double normalizeYawDiff(float yaw, float yaw2) {
      double diff = yaw - yaw2;
      return Math.abs(normalizeYaw(diff));
   }

   public static double yawDiffDirectly(float yaw, float yaw2) {
      double diff = yaw - yaw2;
      return normalizeYaw(diff);
   }

   public static float smooth(float diff, float value) {
      if (Math.abs(diff) < value) {
         return diff;
      } else if (diff > 0.0F) {
         return value;
      } else {
         return diff < 0.0F ? -value : 0.0F;
      }
   }

   public static double getRandomInRange(double min, double max) {
      return min == max ? min : RANDOM.nextDouble() * (max - min) + min;
   }

   public static double nextDouble(double startInclusive, double endInclusive) {
      return startInclusive == endInclusive ? startInclusive : startInclusive + RANDOM.nextDouble() * (endInclusive - startInclusive);
   }

   public static float generateRandomFloat(float minPrecision, float maxPrecision) {
      if (!(minPrecision <= 0.0F) && !(maxPrecision <= minPrecision)) {
         boolean negativeRange = RANDOM.nextBoolean();
         if (negativeRange) {
            return -minPrecision - RANDOM.nextFloat() * (maxPrecision - minPrecision);
         } else {
            float result;
            do {
               result = -minPrecision + RANDOM.nextFloat() * (maxPrecision + minPrecision);
            } while (Math.abs(result) < minPrecision);

            return result;
         }
      } else {
         return 0.0F;
      }
   }
}
