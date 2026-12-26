package tech.nilore.utils.rotation;

import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class RayCastUtil {
   private RayCastUtil() {
   }

   public static HitResult rayCast(Rotation rotation, double range) {
      return rayCast(rotation, range, 0.0F);
   }

   public static boolean inView(Entity entity) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.player == null || entity == null) {
         return false;
      }

      double renderDistance = mc.options.renderDistance().get() * 16.0;
      Rotation rotations = RotationUtils.calculate(entity);
      if (Math.abs(Mth.wrapDegrees(mc.player.getYRot() - rotations.getYaw())) > mc.options.fov().get()) {
         return false;
      }

      double dist = mc.player.distanceTo(entity);
      if (dist > 100.0 || !(entity instanceof Player)) {
         HitResult result = rayCast(rotations, renderDistance, 0.2F);
         return result != null && result.getType() == HitResult.Type.ENTITY;
      }

      AABB box = entity.getBoundingBox();
      double width = box.getXsize();
      double height = box.getYsize();
      double depth = box.getZsize();
      Vec3 basePos = entity.position();
      for (double yPercent = 1.0; yPercent >= -1.0; yPercent -= 0.5) {
         for (double xPercent = 1.0; xPercent >= -1.0; xPercent -= 1.0) {
            for (double zPercent = 1.0; zPercent >= -1.0; zPercent -= 1.0) {
               Vec3 targetPoint = basePos.add(width * xPercent, height * yPercent, depth * zPercent);
               HitResult result = rayCast(RotationUtils.calculate(targetPoint), renderDistance, 0.2F);
               if (result != null && result.getType() == HitResult.Type.ENTITY) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   public static HitResult rayCast(Rotation rotation, double range, float expand) {
      return rayCast(rotation, range, expand, Minecraft.getInstance().player);
   }

   public static HitResult rayCast(Rotation rotation, double range, float expand, Entity entity) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || entity == null) {
         return null;
      }

      float partialTicks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
      Vec3 eyePos = entity.getEyePosition(partialTicks);
      Vec3 lookVec = Vec3.directionFromRotation(rotation.getPitch(), rotation.getYaw());
      Vec3 endVec = eyePos.add(lookVec.scale(range));
      HitResult objectMouseOver = mc.level.clip(
         new ClipContext(eyePos, endVec, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, entity)
      );
      double distToBlock = range;
      if (objectMouseOver.getType() != HitResult.Type.MISS) {
         distToBlock = objectMouseOver.getLocation().distanceTo(eyePos);
      }

      Entity pointedEntity = null;
      Vec3 hitVec = null;
      double currentDist = distToBlock;
      AABB searchBox = entity.getBoundingBox().expandTowards(lookVec.scale(range)).inflate(1.0);
      List<Entity> candidates = mc.level.getEntities(entity, searchBox, candidate -> !candidate.isSpectator() && candidate.isPickable());
      for (Entity candidate : candidates) {
         float collisionSize = candidate.getPickRadius() + expand;
         AABB entityBox = candidate.getBoundingBox().inflate(collisionSize);
         Optional<Vec3> intercept = entityBox.clip(eyePos, endVec);
         if (entityBox.contains(eyePos)) {
            if (currentDist >= 0.0) {
               pointedEntity = candidate;
               hitVec = intercept.orElse(eyePos);
               currentDist = 0.0;
            }
         } else if (intercept.isPresent()) {
            Vec3 interceptVec = intercept.get();
            double interceptDistance = eyePos.distanceTo(interceptVec);
            if (interceptDistance < currentDist || currentDist == 0.0) {
               if (candidate.getRootVehicle() == entity.getRootVehicle()) {
                  if (currentDist == 0.0) {
                     pointedEntity = candidate;
                     hitVec = interceptVec;
                  }
               } else {
                  pointedEntity = candidate;
                  hitVec = interceptVec;
                  currentDist = interceptDistance;
               }
            }
         }
      }

      if (pointedEntity != null && (currentDist < distToBlock || objectMouseOver.getType() == HitResult.Type.MISS)) {
         return new EntityHitResult(pointedEntity, hitVec);
      }

      return objectMouseOver;
   }

   public static boolean overBlock(Rotation rotation, Direction direction, BlockPos pos, boolean strict) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.player == null || mc.level == null) {
         return false;
      }

      Vec3 lookVec = Vec3.directionFromRotation(rotation.getPitch(), rotation.getYaw());
      Vec3 eyePos = mc.player.getEyePosition(1.0F);
      Vec3 endVec = eyePos.add(lookVec.scale(4.5));
      BlockHitResult result = mc.level.clip(
         new ClipContext(eyePos, endVec, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player)
      );
      if (result.getType() == HitResult.Type.MISS) {
         return false;
      }

      return result.getBlockPos().equals(pos) && (!strict || result.getDirection() == direction);
   }

   public static Boolean overBlock(Rotation rotation, BlockPos pos) {
      return overBlock(rotation, Direction.UP, pos, false);
   }

   public static Boolean overBlock(Rotation rotation, BlockPos pos, Direction direction) {
      return overBlock(rotation, direction, pos, true);
   }
}
