package tech.nilore.utils.rotation;

import java.util.List;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class AimPointUtils {
   private AimPointUtils() {
   }

   public static float[] getFloatList(Vec3 vec, Vec3 vec2) {
      double dx = vec2.x - vec.x;
      double dy = vec2.y - vec.y;
      double dz = vec2.z - vec.z;
      double dist = Math.sqrt(dx * dx + dz * dz);
      float f = (float)(Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
      float f2 = (float)(-Math.toDegrees(Math.atan2(dy, dist)));
      return new float[]{Mth.wrapDegrees(f), f2};
   }

   public static Vec3 computePosition(Entity entity) {
      AABB box = entity.getBoundingBox();
      return new Vec3((box.minX + box.maxX) * 0.5, Mth.lerp(0.8, box.minY, box.maxY), (box.minZ + box.maxZ) * 0.5);
   }

   public static Vec3 computePositionEx(Entity entity) {
      AABB box = entity.getBoundingBox();
      return new Vec3((box.minX + box.maxX) * 0.5, Mth.lerp(0.15, box.minY, box.maxY), (box.minZ + box.maxZ) * 0.5);
   }

   public static Vec3 computePositionAlt(Entity entity) {
      AABB box = entity.getBoundingBox();
      return new Vec3((box.minX + box.maxX) * 0.5, (box.minY + box.maxY) * 0.5, (box.minZ + box.maxZ) * 0.5);
   }

   public static Vec3 computePosition(Vec3 vec, AABB box) {
      return new Vec3(Mth.clamp(vec.x, box.minX, box.maxX), Mth.clamp(vec.y, box.minY, box.maxY), Mth.clamp(vec.z, box.minZ, box.maxZ));
   }

   public static float computeFloat(float x, float y) {
      return Math.abs(Mth.wrapDegrees(x - y));
   }

   public static Rotation computeRotation(Inner inner) {
      return new Rotation(inner.targetYaw, inner.pitch);
   }

   public static Inner getInner(LocalPlayer player, Entity entity, float partialTick) {
      Vec3 vector = player.getEyePosition();
      AABB box = entity.getBoundingBox();
      Vec3 closest = computePosition(vector, box);
      List<Vec3> candidates = List.of(closest, computePosition(entity), computePositionAlt(entity), computePositionEx(entity));
      Vec3 best = closest;
      float bestDiff = Float.MAX_VALUE;
      boolean foundVisible = false;
      float yaw = player.getViewYRot(partialTick);
      float pitch = player.getViewXRot(partialTick);

      for (Vec3 candidate : candidates) {
         float[] rotation = getFloatList(vector, candidate);
         boolean hovered = RotationUtils.rayHitsBox(rotation[0], rotation[1], 3.0, box);
         float diff = computeFloat(yaw, rotation[0]) + Math.abs(pitch - rotation[1]);
         if (hovered) {
            if (!foundVisible || diff < bestDiff) {
               foundVisible = true;
               bestDiff = diff;
               best = candidate;
            }
         } else if (!foundVisible && diff < bestDiff) {
            bestDiff = diff;
            best = candidate;
         }
      }

      float[] rotation = getFloatList(vector, best);
      return new Inner(rotation[0], rotation[1], best, foundVisible, computeFloat(rotation[0], yaw), Math.abs(rotation[1] - pitch));
   }

   public static final class Inner {
      public final float targetYaw;
      public final float pitch;
      public final Vec3 point;
      public final boolean visible;
      public final float yawDiff;
      public final float pitchDiff;

      public Inner(float targetYaw, float pitch, Vec3 point, boolean visible, float yawDiff, float pitchDiff) {
         this.targetYaw = targetYaw;
         this.pitch = pitch;
         this.point = point;
         this.visible = visible;
         this.yawDiff = yawDiff;
         this.pitchDiff = pitchDiff;
      }
   }
}
