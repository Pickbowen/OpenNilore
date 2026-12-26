package tech.nilore.utils.rotation;

import tech.nilore.utils.MathHelper;
import tech.nilore.utils.MathUtils;
import tech.nilore.utils.Vector2f;
import tech.nilore.asm.patch.impl.LocalPlayerPatch;
import java.util.Iterator;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;

public class RotationUtils {
   private static final Minecraft mc = Minecraft.getInstance();
   public static final double ATTACK_REACH = 3.0;
   public static final double REACH_MARGIN = 0.04;

   public static float getAngleDifference(float a, float b) {
      return Mth.wrapDegrees(a - b);
   }

   public static Vec3 getLook() {
      return getLook(mc.player.getYRot(), mc.player.getXRot());
   }

   public static Vec3 getLook(float yaw, float pitch) {
      float f = Mth.cos(-yaw * (float) (Math.PI / 180.0) - (float) Math.PI);
      float f1 = Mth.sin(-yaw * (float) (Math.PI / 180.0) - (float) Math.PI);
      float f2 = -Mth.cos(-pitch * (float) (Math.PI / 180.0));
      float f3 = Mth.sin(-pitch * (float) (Math.PI / 180.0));
      return new Vec3((double)(f1 * f2), (double)f3, (double)(f * f2));
   }

   public static Rotation getRotations(Vec3 eye, Vec3 target) {
      double x = target.x - eye.x;
      double y = target.y - eye.y;
      double z = target.z - eye.z;
      double diffXZ = Math.sqrt(x * x + z * z);
      float yaw = (float)Math.toDegrees(Math.atan2(z, x)) - 90.0F;
      float pitch = (float)(-Math.toDegrees(Math.atan2(y, diffXZ)));
      return new Rotation(Mth.wrapDegrees(yaw), Mth.wrapDegrees(pitch));
   }

   public static Rotation calculate(Vec3 from, Vec3 to) {
      Vec3 diff = to.subtract(from);
      double distance = Math.hypot(diff.x, diff.z);
      float yaw = (float)(Mth.atan2(diff.z, diff.x) * (180.0 / Math.PI)) - 90.0F;
      float pitch = (float)(-(Mth.atan2(diff.y, distance) * (180.0 / Math.PI)));
      return new Rotation(yaw, pitch);
   }

   public static Rotation calculate(Entity entity) {
      return calculate(
         entity.position().add(
            0.0,
            Math.max(
               0.0,
               Math.min(
                  mc.player.getY() - entity.getY() + mc.player.getEyeHeight(),
                  (entity.getBoundingBox().maxY - entity.getBoundingBox().minY) * 0.9
               )
            ),
            0.0
         )
      );
   }

   public static Rotation calculate(Entity entity, boolean adaptive, double range) {
      Rotation normalRotation = calculate(entity);
      HitResult result = RayCastUtil.rayCast(normalRotation, range, 0.0F);
      if (!adaptive || result != null && result.getType() == Type.ENTITY) {
         return normalRotation;
      }

      AABB box = entity.getBoundingBox();
      Vec3 basePos = entity.position();
      for (double yPercent = 1.0; yPercent >= 0.0; yPercent -= 0.25 + Math.random() * 0.1) {
         for (double xPercent = 1.0; xPercent >= -0.5; xPercent -= 0.5) {
            for (double zPercent = 1.0; zPercent >= -0.5; zPercent -= 0.5) {
               Vec3 targetPoint = basePos.add(
                  (box.maxX - box.minX) * xPercent,
                  (box.maxY - box.minY) * yPercent,
                  (box.maxZ - box.minZ) * zPercent
               );
               Rotation adaptiveRotation = calculate(targetPoint);
               HitResult cast = RayCastUtil.rayCast(adaptiveRotation, range, 0.0F);
               if (cast != null && cast.getType() == Type.ENTITY) {
                  return adaptiveRotation;
               }
            }
         }
      }

      return normalRotation;
   }

   public static Rotation calculate(BlockPos to) {
      return calculate(mc.player.getEyePosition(), new Vec3(to.getX(), to.getY(), to.getZ()).add(0.5, 0.5, 0.5));
   }

   public static Rotation calculate(Vec3 to) {
      return calculate(mc.player.getEyePosition(), to);
   }

   public static Rotation calculate(Vec3 position, Direction direction) {
      return calculate(
         new Vec3(
            position.x + 0.5 + direction.getStepX() * 0.5,
            position.y + 0.5 + direction.getStepY() * 0.5,
            position.z + 0.5 + direction.getStepZ() * 0.5
         )
      );
   }

   public static Rotation calculate(BlockPos position, Direction direction) {
      return calculate(
         new Vec3(
            position.getX() + 0.5 + direction.getStepX() * 0.5,
            position.getY() + 0.5 + direction.getStepY() * 0.5,
            position.getZ() + 0.5 + direction.getStepZ() * 0.5
         )
      );
   }

   public static Rotation applySensitivityPatch(Rotation rotation) {
      if (mc.player == null) {
         return rotation;
      }

      Rotation previous = new Rotation(mc.player.yRotO, mc.player.xRotO);
      return applySensitivityPatch(rotation, previous);
   }

   public static Rotation applySensitivityPatch(Rotation rotation, Rotation previous) {
      float sensitivity = (float)(mc.options.sensitivity().get() * (1.0 + Math.random() / 1.0E7) * 0.6F + 0.2F);
      double multiplier = sensitivity * sensitivity * sensitivity * 8.0F * 0.15;
      float yaw = previous.getYaw() + (float)(Math.round((rotation.getYaw() - previous.getYaw()) / multiplier) * multiplier);
      float pitch = previous.getPitch() + (float)(Math.round((rotation.getPitch() - previous.getPitch()) / multiplier) * multiplier);
      return new Rotation(yaw, Mth.clamp(pitch, -90.0F, 90.0F));
   }

   public static Rotation relateToPlayerRotation(Rotation rotation) {
      Rotation previous = new Rotation(mc.player.yRotO, mc.player.xRotO);
      float yaw = previous.getYaw() + Mth.wrapDegrees(rotation.getYaw() - previous.getYaw());
      float pitch = Mth.clamp(rotation.getPitch(), -90.0F, 90.0F);
      return new Rotation(yaw, pitch);
   }

   public static Rotation resetRotation(Rotation rotation) {
      if (rotation == null) {
         return null;
      }

      float yaw = rotation.getYaw() + Mth.wrapDegrees(mc.player.getYRot() - rotation.getYaw());
      return new Rotation(yaw, mc.player.getXRot());
   }

   public static Rotation move(Rotation lastRotation, Rotation targetRotation, double speed) {
      if (speed != 0.0) {
         double deltaYaw = Mth.wrapDegrees(targetRotation.getYaw() - lastRotation.getYaw());
         double deltaPitch = targetRotation.getPitch() - lastRotation.getPitch();
         double distance = Math.sqrt(deltaYaw * deltaYaw + deltaPitch * deltaPitch);
         double distributionYaw = Math.abs(deltaYaw / distance);
         double distributionPitch = Math.abs(deltaPitch / distance);
         double maxYaw = speed * distributionYaw;
         double maxPitch = speed * distributionPitch;
         float moveYaw = (float)Math.max(Math.min(deltaYaw, maxYaw), -maxYaw);
         float movePitch = (float)Math.max(Math.min(deltaPitch, maxPitch), -maxPitch);
         return new Rotation(moveYaw, movePitch);
      }

      return new Rotation(0.0F, 0.0F);
   }

   public static Rotation smooth(Rotation lastRotation, Rotation targetRotation, double speed) {
      float yaw = targetRotation.getYaw();
      float pitch = targetRotation.getPitch();
      float lastYaw = lastRotation.getYaw();
      float lastPitch = lastRotation.getPitch();
      if (speed != 0.0) {
         Rotation move = move(lastRotation, targetRotation, speed);
         yaw = lastYaw + move.getYaw();
         pitch = lastPitch + move.getPitch();
         for (int i = 1; i <= (int)(Minecraft.getInstance().getFps() / 20.0F + Math.random() * 10.0); i++) {
            if (Math.abs(move.getYaw()) + Math.abs(move.getPitch()) > 0.0001) {
               yaw += (Math.random() - 0.5) / 1000.0;
               pitch -= Math.random() / 200.0;
            }

            Rotation fixed = applySensitivityPatch(new Rotation(yaw, pitch));
            yaw = fixed.getYaw();
            pitch = Math.max(-90.0F, Math.min(90.0F, fixed.getPitch()));
         }
      }

      return new Rotation(yaw, pitch);
   }

   public static Rotation getRotations(BlockPos pos, float partialTicks) {
      Vec3 playerVector = new Vec3(
         mc.player.getX() + mc.player.getDeltaMovement().x * (double)partialTicks,
         mc.player.getY() + (double)mc.player.getEyeHeight() + mc.player.getDeltaMovement().y() * (double)partialTicks,
         mc.player.getZ() + mc.player.getDeltaMovement().z() * (double)partialTicks
      );
      double x = (double)pos.getX() - playerVector.x + 0.5;
      double y = (double)pos.getY() - playerVector.y + 0.5;
      double z = (double)pos.getZ() - playerVector.z + 0.5;
      return diffCalc(randomization(x), randomization(y), randomization(z));
   }

   public static Rotation diffCalc(double diffX, double diffY, double diffZ) {
      double diffXZ = Math.sqrt(diffX * diffX + diffZ * diffZ);
      float yaw = (float)Math.toDegrees(Math.atan2(diffZ, diffX)) - 90.0F;
      float pitch = (float)(-Math.toDegrees(Math.atan2(diffY, diffXZ)));
      return new Rotation(Mth.wrapDegrees(yaw), Mth.wrapDegrees(pitch));
   }

   private static double randomization(double value) {
      return value + MathUtils.getRandomDoubleInRange(0.05, 0.08) * (MathUtils.getRandomDoubleInRange(0.0, 1.0) * 2.0 - 1.0);
   }

   public static double getMinDistance(Entity target, Vector2f rotations) {
      double minDistance = Double.MAX_VALUE;
      Iterator var4 = getPossibleEyeHeights().iterator();

      while (var4.hasNext()) {
         double eye = (double)((Float)var4.next()).floatValue();
         Vec3 playerPosition = new Vec3(mc.player.getX(), mc.player.getY(), mc.player.getZ());
         Vec3 eyePos = playerPosition.add(0.0, eye, 0.0);
         minDistance = Math.min(minDistance, getDistance(target, eyePos, rotations));
      }

      return minDistance;
   }

   public static double getDistance(Entity target, Vec3 eyePos, Vector2f rotations) {
      AABB targetBox = getTargetBoundingBox(target);
      HitResult position = getIntercept(targetBox, rotations, eyePos, 6.0);
      if (position != null) {
         Vec3 intercept = position.getLocation();
         return intercept.distanceTo(eyePos);
      } else {
         return 1000.0;
      }
   }

   public static HitResult getIntercept(AABB targetBox, Vector2f rotations, Vec3 eyePos, double reach) {
      Vec3 vec31 = getLook(rotations.x, rotations.y);
      Vec3 vec32 = eyePos.add(vec31.x * reach, vec31.y * reach, vec31.z * reach);
      return ProjectileUtil.getEntityHitResult(
         mc.player, eyePos, vec32, targetBox, p_172770_ -> !p_172770_.isSpectator() && p_172770_.isPickable(), reach * reach
      );
   }

   public static HitResult getIntercept(AABB targetBox, Vector2f rotations, Vec3 eyePos) {
      return getIntercept(targetBox, rotations, eyePos, 6.0);
   }

   public static Vector2f diffCalcVector(double diffX, double diffY, double diffZ) {
      double diffXZ = Math.sqrt(diffX * diffX + diffZ * diffZ);
      float yaw = (float)Math.toDegrees(Math.atan2(diffZ, diffX)) - 90.0F;
      float pitch = (float)(-Math.toDegrees(Math.atan2(diffY, diffXZ)));
      return new Vector2f(MathHelper.wrapDegrees(yaw), MathHelper.wrapDegrees(pitch));
   }

   public static Vector2f getRotationsVector(Vec3 vec) {
      Vec3 playerVector = new Vec3(mc.player.getX(), mc.player.getY() + (double)mc.player.getEyeHeight(), mc.player.getZ());
      double x = vec.x - playerVector.x;
      double y = vec.y - playerVector.y;
      double z = vec.z - playerVector.z;
      return diffCalcVector(x, y, z);
   }

   public static Vec3 getVectorForRotation(Rotation rotation) {
      float yawCos = (float)Math.cos((double)(-rotation.getYaw() * (float) (Math.PI / 180.0) - (float) Math.PI));
      float yawSin = (float)Math.sin((double)(-rotation.getYaw() * (float) (Math.PI / 180.0) - (float) Math.PI));
      float pitchCos = (float)(-Math.cos((double)(-rotation.getPitch() * (float) (Math.PI / 180.0))));
      float pitchSin = (float)Math.sin((double)(-rotation.getPitch() * (float) (Math.PI / 180.0)));
      return new Vec3((double)(yawSin * pitchCos), (double)pitchSin, (double)(yawCos * pitchCos));
   }

   public static Rotation computeRotation(Vec3 from, Vec3 to, boolean noise) {
      Vec3 delta = to.subtract(from);
      float yaw = Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0F);
      float pitch = Mth.wrapDegrees((float)(-Math.toDegrees(Math.atan2(delta.y, Math.sqrt(delta.x * delta.x + delta.z * delta.z)))));
      float yawNoise = noise ? (float)ThreadLocalRandom.current().nextGaussian() * 5.0F : 0.0F;
      float pitchNoise = noise ? (float)ThreadLocalRandom.current().nextGaussian() * 2.0F : 0.0F;
      return new Rotation(yaw + yawNoise, pitch + pitchNoise);
   }

   public static List<Vec3> collectItems(AABB box) {
      List<Vec3> points = new ArrayList<>();
      points.add(box.getCenter());
      points.add(new Vec3(box.getCenter().x, box.maxY, box.getCenter().z));
      points.add(new Vec3(box.getCenter().x, box.minY, box.getCenter().z));

      for (double x : new double[]{box.minX, box.maxX}) {
         for (double y : new double[]{box.minY, box.maxY}) {
            for (double z : new double[]{box.minZ, box.maxZ}) {
               points.add(new Vec3(x, y, z));
            }
         }
      }

      for (int i = 0; i < 10; i++) {
         points.add(new Vec3(
            box.minX + Math.random() * (box.maxX - box.minX),
            box.minY + Math.random() * (box.maxY - box.minY),
            box.minZ + Math.random() * (box.maxZ - box.minZ)
         ));
      }

      return points;
   }

   public static Rotation raycast(Entity camera, Entity target, double range) {
      if (mc.level == null || camera == null || target == null) {
         return null;
      }

      Vec3 eyePos = camera.getEyePosition();
      Rotation rotation = null;
      double best = Double.MAX_VALUE;

      for (Vec3 point : collectItems(target.getBoundingBox())) {
         double dist = eyePos.distanceTo(point);
         if (dist > range) {
            continue;
         }

         BlockHitResult hit = mc.level.clip(new ClipContext(eyePos, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
         if (hit.getType() != Type.MISS) {
            Vec3 pos = hit.getLocation();
            double dx = eyePos.x - pos.x;
            double dy = eyePos.y - pos.y;
            double dz = eyePos.z - pos.z;
            if (dx * dx + dy * dy + dz * dz >= eyePos.distanceToSqr(point) - 0.01) {
               continue;
            }
         }

         if (dist < best) {
            best = dist;
            double dx2 = point.x - eyePos.x;
            double dy2 = point.y - eyePos.y;
            double dz2 = point.z - eyePos.z;
            double horiz = Math.sqrt(dx2 * dx2 + dz2 * dz2);
            rotation = new Rotation(
               (float)Math.toDegrees(Math.atan2(dz2, dx2)) - 90.0F,
               (float)(-Math.toDegrees(Math.atan2(dy2, horiz)))
            );
         }
      }

      return rotation;
   }

   public static Rotation raycast(Entity target, double range, double d2, float f) {
      if (mc.player == null || target == null) {
         return null;
      }

      Vec3 targetEye = target.getEyePosition();
      Vec3 eye = mc.player.getEyePosition();
      AABB box = target.getBoundingBox();
      double clampY = eye.y < box.minY ? box.minY : Math.min(eye.y, box.maxY);
      Rotation rotation = computeRotation(eye, new Vec3(targetEye.x, clampY, targetEye.z), false);

      Entity camera = mc.getCameraEntity();
      EntityHitResult hit = null;
      if (camera != null) {
         Vec3 camEye = camera.getEyePosition();
         Vec3 look = getLook(rotation.getYaw(), rotation.getPitch());
         Vec3 end = camEye.add(look.x * range, look.y * range, look.z * range);
         AABB search = camera.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0, 1.0, 1.0);
         hit = ProjectileUtil.getEntityHitResult(camera, camEye, end, search, entity -> true, range * range);
      }

      return hit != null && hit.getType() == Type.ENTITY ? rotation : raycastEx(target, range, d2, f);
   }

   public static Rotation raycastEx(Entity target, double range, double d2, float f) {
      if (mc.player == null || target == null) {
         return null;
      }

      AABB box = target.getBoundingBox();
      if (f != 0.0F) {
         box = box.move(
            (target.getX() - target.xOld) * f,
            (target.getY() - target.yOld) * f,
            (target.getZ() - target.zOld) * f
         );
      }

      Vec3 eye = mc.player.getEyePosition();
      Vec3 point = new Vec3(
         eye.x < box.minX ? box.minX : Math.min(eye.x, box.maxX),
         eye.y < box.minY ? box.minY : Math.min(eye.y, box.maxY),
         eye.z < box.minZ ? box.minZ : Math.min(eye.z, box.maxZ)
      );
      Rotation rotation = computeRotation(eye, point, false);
      if (point.subtract(eye).lengthSqr() <= d2 * d2) {
         return rotation;
      }

      Entity camera = mc.getCameraEntity();
      EntityHitResult hit = null;
      if (camera != null) {
         Vec3 camEye = camera.getEyePosition();
         Vec3 look = getLook(rotation.getYaw(), rotation.getPitch());
         Vec3 end = camEye.add(look.x * range, look.y * range, look.z * range);
         AABB search = camera.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0, 1.0, 1.0);
         hit = ProjectileUtil.getEntityHitResult(camera, camEye, end, search, entity -> true, range * range);
      }

      double max = Math.max(d2, range);
      return hit != null && hit.getEntity() == target && hit.getLocation().subtract(eye).lengthSqr() <= max * max
         ? rotation
         : null;
   }

   public static RotationUtils.Data getRotationDataToEntity(
      Entity target, String mode, boolean noise, double range, boolean quantize, boolean requireRaycast
   ) {
      Vec3 eye = mc.player.getEyePosition();
      AABB box = target.getBoundingBox();
      Rotation rotation = switch (mode) {
         case "Normal" -> computeRotation(eye, getClosestPoint(eye, box), noise);
         case "Legit" -> raycast(target, range, 0.0, 1.0F);
         case "Better" -> raycast(mc.player, target, range);
         case "Smart" -> AimPointUtils.computeRotation(
            AimPointUtils.getInner(mc.player, target, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)));
         default -> null;
      };

      if (rotation == null) {
         return new RotationUtils.Data(eye, eye, 1000.0, null);
      }

      if (quantize) {
         float sensitivity = ((Double)mc.options.sensitivity().get()).floatValue();
         float f = sensitivity * 0.6F + 0.2F;
         float gcd = f * f * f * 1.2F;
         rotation = new Rotation(
            rotation.getYaw() - rotation.getYaw() % gcd,
            rotation.getPitch() - rotation.getPitch() % gcd
         );
      }

      if (requireRaycast && !rayHitsBox(rotation.getYaw(), rotation.getPitch(), range, box)) {
         return new RotationUtils.Data(eye, eye, 1000.0, null);
      }

      Vec3 point = getClosestPoint(eye, box);
      return new RotationUtils.Data(eye, point, point.distanceTo(eye), new Vector2f(rotation.getYaw(), rotation.getPitch()));
   }

   private static AABB getTargetBoundingBox(Entity entity) {
      return entity.getBoundingBox();
   }

   public static List<Float> getPossibleEyeHeights() {
      return List.of(mc.player.getEyeHeight());
   }

   public static Vec3 getClosestPoint(Vec3 vec, AABB aabb) {
      double closestX = Math.max(aabb.minX, Math.min(vec.x, aabb.maxX));
      double closestY = Math.max(aabb.minY, Math.min(vec.y, aabb.maxY));
      double closestZ = Math.max(aabb.minZ, Math.min(vec.z, aabb.maxZ));
      return new Vec3(closestX, closestY, closestZ);
   }

   public static boolean rayHitsBox(float yaw, float pitch, double range, AABB box) {
      if (mc.player == null || box == null) {
         return false;
      } else {
         Vec3 eyePos = mc.player.getEyePosition();
         Vec3 look = getLook(yaw, pitch);
         Vec3 end = eyePos.add(look.x * range, look.y * range, look.z * range);
         java.util.Optional<Vec3> clip = box.clip(eyePos, end);
         if (clip.isEmpty()) {
            return false;
         }

         double boxDistance = clip.get().distanceTo(eyePos);
         HitResult blockHit = RayTraceUtil.rayCast(range, 1.0F, false, new Rotation(yaw, pitch));
         if (blockHit != null && blockHit.getType() == HitResult.Type.BLOCK) {
            return blockHit.getLocation().distanceTo(eyePos) >= boxDistance - 0.05;
         }
         return true;
      }
   }

   /**
    * Reference {@code BlockLookUtils.isHovered}: does the aim ray reach the box within {@code range}
    * without a block standing in between.
    *
    * <p>Differs from {@link #rayHitsBox} only in the contact test: no 0.05 tolerance is added when
    * comparing the block hit against the box entry distance. The tolerance exists so a surface graze
    * still counts for the placement helpers, but on the targeting path it lets a hit land on an
    * angle the block edge already stopped, which then reads as extra reach.</p>
    */
   public static boolean isHovered(float yaw, float pitch, double range, AABB box) {
      if (mc.player == null || box == null) {
         return false;
      }

      Vec3 eye = serverEye();
      if (box.contains(eye)) {
         return true;
      }

      Vec3 look = getLook(yaw, pitch);
      if (look.lengthSqr() < 1.0E-12) {
         return false;
      }

      Vec3 end = eye.add(look.x * range, look.y * range, look.z * range);
      java.util.Optional<Vec3> clip = box.clip(eye, end);
      if (clip.isEmpty()) {
         return false;
      }

      double boxDistance = clip.get().distanceTo(eye);
      if (boxDistance < 0.0 || boxDistance > range) {
         return false;
      }

      HitResult blockHit = RayTraceUtil.rayCast(range, 1.0F, false, new Rotation(yaw, pitch));
      if (blockHit != null && blockHit.getType() == Type.BLOCK) {
         return blockHit.getLocation().distanceTo(eye) >= boxDistance;
      }
      return true;
   }

   public static boolean didHitEntity(float yaw, float pitch, double range, Entity entity) {
      return entity != null && rayHitsBox(yaw, pitch, range, entity.getBoundingBox().inflate(0.05));
   }

   public static Vec3 serverEye() {
      if (mc.player == null) {
         return Vec3.ZERO;
      }

      Vec3 eye = mc.player.getEyePosition();
      if (LocalPlayerPatch.hasLastSent) {
         double eyeOffset = mc.player.getEyeY() - mc.player.getY();
         Vec3 sent = new Vec3(LocalPlayerPatch.lastSentX, LocalPlayerPatch.lastSentY + eyeOffset, LocalPlayerPatch.lastSentZ);
         if (eye.distanceToSqr(sent) < 64.0) {
            return sent;
         }
      }

      return eye;
   }

   public static boolean canAttack(float yaw, float pitch, AABB box) {
      return canAttack(yaw, pitch, box, ATTACK_REACH - REACH_MARGIN);
   }

   public static boolean canAttack(float yaw, float pitch, AABB box, double limit) {
      if (mc.player == null || box == null || !isHovered(yaw, pitch, limit, box)) {
         return false;
      }

      Vec3 eye = serverEye();
      return getClosestPoint(eye, box).distanceTo(eye) <= limit;
   }

   public static Vector2f getRotations(Entity entity) {
      if (entity == null) {
         return null;
      } else {
         double diffX = entity.getX() - mc.player.getX();
         double diffZ = entity.getZ() - mc.player.getZ();
         double diffY = entity.getY() + (double)entity.getEyeHeight() - (mc.player.getY() + (double)mc.player.getEyeHeight());
         return diffCalcVector(diffX, diffY, diffZ);
      }
   }

   public static float rotateToYaw(float yawSpeed, float currentYaw, float calcYaw) {
      return updateRotation(currentYaw, calcYaw, yawSpeed);
   }

   public static float updateRotation(float current, float calc, float maxDelta) {
      float f = MathHelper.wrapDegrees(calc - current);
      if (f > maxDelta) {
         f = maxDelta;
      }

      if (f < -maxDelta) {
         f = -maxDelta;
      }

      return current + f;
   }

   public static boolean inFoV(Entity entity, float fov) {
      Vector2f rotations = getRotations(entity);
      float diff = Math.abs(getAngleDifference(rotations.x, mc.player.getYRot()));
      return diff <= fov;
   }

   public static float getDistanceBetweenAngles(float angle1, float angle2) {
      return Math.abs(Mth.wrapDegrees(angle1 - angle2));
   }

   public static Vec3 getEyesPos() {
      return new Vec3(mc.player.getX(), mc.player.getY() + (double)mc.player.getEyeHeight(mc.player.getPose()), mc.player.getZ());
   }

   public static class Data {
      private final Vec3 eye;
      private final Vec3 hitVec;
      private final double distance;
      private final Vector2f rotation;

      public Data(Vec3 eye, Vec3 hitVec, double distance, Vector2f rotation) {
         this.eye = eye;
         this.hitVec = hitVec;
         this.distance = distance;
         this.rotation = rotation;
      }

      public Vec3 getEye() {
         return this.eye;
      }

      public Vec3 getHitVec() {
         return this.hitVec;
      }

      public double getDistance() {
         return this.distance;
      }

      public Vector2f getRotation() {
         return this.rotation;
      }

      @Override
      public boolean equals(Object o) {
         if (o == this) {
            return true;
         } else if (!(o instanceof RotationUtils.Data other)) {
            return false;
         } else if (!other.canEqual(this)) {
            return false;
         } else if (Double.compare(this.getDistance(), other.getDistance()) != 0) {
            return false;
         } else {
            Object this$eye = this.getEye();
            Object other$eye = other.getEye();
            if (this$eye == null ? other$eye == null : this$eye.equals(other$eye)) {
               Object this$hitVec = this.getHitVec();
               Object other$hitVec = other.getHitVec();
               if (this$hitVec == null ? other$hitVec == null : this$hitVec.equals(other$hitVec)) {
                  Object this$rotation = this.getRotation();
                  Object other$rotation = other.getRotation();
                  return this$rotation == null ? other$rotation == null : this$rotation.equals(other$rotation);
               } else {
                  return false;
               }
            } else {
               return false;
            }
         }
      }

      protected boolean canEqual(Object other) {
         return other instanceof RotationUtils.Data;
      }

      @Override
      public int hashCode() {
         int PRIME = 59;
         int result = 1;
         long $distance = Double.doubleToLongBits(this.getDistance());
         result = result * 59 + (int)($distance >>> 32 ^ $distance);
         Object $eye = this.getEye();
         result = result * 59 + ($eye == null ? 43 : $eye.hashCode());
         Object $hitVec = this.getHitVec();
         result = result * 59 + ($hitVec == null ? 43 : $hitVec.hashCode());
         Object $rotation = this.getRotation();
         return result * 59 + ($rotation == null ? 43 : $rotation.hashCode());
      }

      @Override
      public String toString() {
         return "RotationUtils.Data(eye="
            + this.getEye()
            + ", hitVec="
            + this.getHitVec()
            + ", distance="
            + this.getDistance()
            + ", rotation="
            + this.getRotation()
            + ")";
      }
   }
}
