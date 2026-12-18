package tech.nilore.utils.rotation;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.api.types.Priority;
import tech.nilore.events.impl.EventAttackYaw;
import tech.nilore.events.impl.EventClientWorld;
import tech.nilore.events.impl.EventDisableRotation;
import tech.nilore.events.impl.EventFallFlying;
import tech.nilore.events.impl.EventGlobalPacket;
import tech.nilore.events.impl.EventJump;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventRayTrace;
import tech.nilore.events.impl.EventRespawn;
import tech.nilore.events.impl.EventRotationAnimation;
import tech.nilore.events.impl.EventStrafe;
import tech.nilore.events.impl.EventUseItemRayTrace;
import tech.nilore.modules.impl.combat.AttackCrystal;
import tech.nilore.modules.impl.combat.Aura;
import tech.nilore.modules.impl.combat.AutoThrow;
import tech.nilore.modules.impl.misc.Helper;
import tech.nilore.utils.Vector2f;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class RotationManager {
   private static final Minecraft mc = Minecraft.getInstance();
   public static Rotation currentRotation;
   public static Rotation prevRotation;
   public static Rotation serverRotation;
   public static boolean active;
   public static MoveFixMode moveFixMode = MoveFixMode.Silent;
   public static final List<RotationRequest> rotationRequests = new ArrayList<>();
   public static Vector2f rotations;
   public static Vector2f lastRotations;
   public static Vector2f animationRotation;
   public static Vector2f lastAnimationRotation;
   private static final EventDisableRotation disableRotationEvent = new EventDisableRotation();
   public static final int PRIORITY_MLG = 1000;
   private static final int PRIORITY_SCAFFOLD = 5;
   private static final int PRIORITY_AURA = 1;
   private static final int PRIORITY_AUX = 0;
   private static final int PRIORITY_CRYSTAL = -1335;

   public record RotationRequest(Rotation rotation, int priority) {
   }

   public static void requestRotation(Rotation rotation, int priority) {
      if (rotation == null || !Float.isFinite(rotation.getYaw()) || !Float.isFinite(rotation.getPitch())) {
         return;
      }

      Rotation normalized = new Rotation(Mth.wrapDegrees(rotation.getYaw()), Mth.clamp(rotation.getPitch(), -90.0F, 90.0F));
      normalized.setTargetPosition(rotation.getTargetPosition());
      normalized.setSourcePosition(rotation.getSourcePosition());
      enqueue(normalized, priority);
   }

   public static void requestRotation(Vector2f rotation, int priority) {
      requestRotation(new Rotation(rotation.x, rotation.y), priority);
   }

   public static void requestRotationWithMoveFix(Rotation rotation, int priority, MoveFixMode mode) {
      requestRotation(rotation, priority);
      moveFixMode = mode;
   }

   public static void setRotation(Rotation rotation) {
      enqueue(rotation, 0);
   }

   public static void setRotationWithMoveFix(Rotation rotation, MoveFixMode mode) {
      currentRotation = rotation;
      moveFixMode = mode;
   }

   public static void performAction(Rotation rotation, MoveFixMode mode) {
      currentRotation = rotation;
      moveFixMode = mode;
   }

   private static void enqueue(Rotation rotation, int priority) {
      rotationRequests.add(new RotationRequest(rotation, priority));
   }

   public static boolean canOverridePriority(int priority) {
      return priority >= rotationRequests.stream().mapToInt(RotationRequest::priority).max().orElse(Integer.MIN_VALUE);
   }

   public static List<RotationRequest> getRotationRequests() {
      return rotationRequests;
   }

   public static float currentSensitivity() {
      return mc.options == null ? 0.5F : mc.options.sensitivity().get().floatValue();
   }

   public static float currentSensitivityGrid() {
      float f = currentSensitivity() * 0.6F + 0.2F;
      return f * f * f * 1.2F;
   }

   public static Rotation fixRotation(Rotation rotation) {
      if (rotation == null) {
         return null;
      }

      Rotation fixed = new Rotation(
         rotation.getYaw(), rotation.getPitch(), rotation.getTargetPosition(), rotation.getSourcePosition()
      );
      fixed.fixedSensitivity(currentSensitivity());
      return fixed;
   }

   public static float[] getFloatList(float yaw, float pitch, float yawBase, float pitchBase) {
      float grid = currentSensitivityGrid();
      float targetYaw = yaw - yawBase;
      float targetPitch = pitch - pitchBase;
      targetYaw -= targetYaw % grid;
      targetPitch -= targetPitch % grid;
      float resultYaw = yawBase + targetYaw;
      float resultPitch = pitchBase + targetPitch;
      if (resultPitch > 90.0F) {
         resultPitch = 90.0F;
      }

      if (resultPitch < -90.0F) {
         resultPitch = -90.0F;
      }

      return new float[]{resultYaw, resultPitch};
   }

   public static MoveFixMode getMoveFixMode() {
      return moveFixMode;
   }

   public static void setMoveFixMode(MoveFixMode mode) {
      moveFixMode = mode;
   }

   public static boolean moveFixActive() {
      return currentRotation != null && moveFixMode != null && moveFixMode != MoveFixMode.Off;
   }

   public static boolean isValid() {
      return isValid(MoveFixMode.Strict);
   }

   public static boolean isValidEx() {
      return isValid(MoveFixMode.Silent);
   }

   private static boolean isValid(MoveFixMode mode) {
      return moveFixMode != null
         && moveFixMode != MoveFixMode.Off
         && moveFixMode != mode
         && currentRotation != null;
   }

   public static Rotation computeRotation(Vec3 from, Vec3 to, boolean spread) {
      Vec3 delta = to.subtract(from);
      float yaw = Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0F);
      float pitch = Mth.wrapDegrees((float)(-Math.toDegrees(Math.atan2(delta.y, Math.sqrt(delta.x * delta.x + delta.z * delta.z)))));
      float yawSpread = spread ? (float)ThreadLocalRandom.current().nextGaussian() * 5.0F : 0.0F;
      float pitchSpread = spread ? (float)ThreadLocalRandom.current().nextGaussian() * 2.0F : 0.0F;
      return new Rotation(yaw + yawSpread, pitch + pitchSpread, to, from);
   }

   public static Rotation computeRotation(Vec3 from, Vec3 to) {
      double dx = to.x - from.x;
      double dy = to.y - from.y;
      double dz = to.z - from.z;
      double horizontal = Math.sqrt(dx * dx + dz * dz);
      float yaw = (float)(Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
      float pitch = (float)(-Math.toDegrees(Math.atan2(dy, horizontal)));
      yaw %= 360.0F;
      if (yaw >= 180.0F) {
         yaw -= 360.0F;
      }

      if (yaw < -180.0F) {
         yaw += 360.0F;
      }

      return new Rotation(yaw, Mth.clamp(pitch, -90.0F, 90.0F), to, from);
   }

   public static Rotation computeRotation(Vec3 target, float partialTicks) {
      if (mc.player == null) {
         return new Rotation(0.0F, 0.0F);
      }

      Vec3 predicted = new Vec3(mc.player.getX(), mc.player.getY() + mc.player.getEyeHeight(mc.player.getPose()), mc.player.getZ())
         .add(mc.player.getDeltaMovement().scale(partialTicks));
      return computeRotation(predicted, target);
   }

   public static Rotation computeRotation(Vec3 pos, Direction direction) {
      Vec3i unit = direction.getUnitVec3i();
      return getRotationToPos(new Vec3(pos.x + 0.5 + unit.getX() * 0.5, pos.y + 0.5 + unit.getY() * 0.5, pos.z + 0.5 + unit.getZ() * 0.5));
   }

   public static Rotation getRotationToPos(Vec3 pos) {
      LocalPlayer player = mc.player;
      if (player == null) {
         return new Rotation(0.0F, 0.0F);
      }

      Vec3 eye = new Vec3(player.getX(), player.getEyeY(), player.getZ());
      Vec3 delta = pos.subtract(eye);
      double horizontal = Mth.length(delta.x, delta.z);
      return new Rotation(
         (float)(Mth.atan2(delta.z, delta.x) * (180.0 / Math.PI)) - 90.0F,
         (float)(-(Mth.atan2(delta.y, horizontal) * (180.0 / Math.PI))),
         pos,
         eye
      );
   }

   public static Rotation getRotationToEntity(Entity entity) {
      if (entity == null || mc.player == null) {
         return null;
      }

      double dx = entity.getX() - mc.player.getX();
      double dz = entity.getZ() - mc.player.getZ();
      double entityEye = entity.getEyeHeight(entity.getPose());
      double playerEye = mc.player.getEyeHeight(mc.player.getPose());
      double dy = entity.getY() + entityEye * 0.9 - (mc.player.getY() + playerEye);
      double horizontal = Math.sqrt(dx * dx + dz * dz);
      float yaw = (float)Math.toDegrees(Math.atan2(dz, dx)) - 90.0F;
      float pitch = (float)(-Math.toDegrees(Math.atan2(dy, horizontal)));
      return new Rotation(
         mc.player.getYRot() + Mth.wrapDegrees(yaw - mc.player.getYRot()),
         mc.player.getXRot() + Mth.wrapDegrees(pitch - mc.player.getXRot()),
         entity.position(),
         mc.player.getEyePosition()
      );
   }

   public static Rotation getRotationToBlockFace(BlockPos pos, Direction direction) {
      if (mc.player == null) {
         return new Rotation(0.0F, 0.0F);
      }

      double x = pos.getX() + 0.5 + direction.getStepX() * 0.5;
      double y = pos.getY() + 0.5 + direction.getStepY() * 0.5;
      double z = pos.getZ() + 0.5 + direction.getStepZ() * 0.5;
      double dx = x - mc.player.getX();
      double dy = y - (mc.player.getY() + mc.player.getEyeHeight(mc.player.getPose()));
      double dz = z - mc.player.getZ();
      double horizontal = Math.sqrt(dx * dx + dz * dz);
      return new Rotation(
         (float)(Math.toDegrees(Math.atan2(dz, dx)) - 90.0),
         (float)(-Math.toDegrees(Math.atan2(dy, horizontal))),
         new Vec3(x, y, z),
         mc.player.getEyePosition()
      );
   }

   public static Rotation raycast(Entity target, double range, double reachFix, float partialTicks) {
      if (mc.player == null || target == null || mc.level == null) {
         return null;
      }

      Vec3 eye = mc.player.getEyePosition();
      Vec3 targetEye = target.getEyePosition();
      AABB box = target.getBoundingBox();
      double clampY = eye.y < box.minY ? box.minY : Math.min(eye.y, box.maxY);
      Rotation rotation = computeRotation(eye, new Vec3(targetEye.x, clampY, targetEye.z), false);
      EntityHitResult hit = entityRaycast(rotation, range);
      return hit != null && hit.getType() == HitResult.Type.ENTITY
         ? rotation
         : raycastEx(target, range, reachFix, partialTicks);
   }

   public static Rotation raycast(Entity camera, Entity target, double range) {
      if (mc.level == null || camera == null || target == null) {
         return null;
      }

      Vec3 eye = camera.getEyePosition();
      Rotation rotation = null;
      double best = Double.MAX_VALUE;

      for (Vec3 point : collectItems(target.getBoundingBox())) {
         double distance = eye.distanceTo(point);
         if (distance > range) {
            continue;
         }

         BlockHitResult hit = mc.level.clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
         if (hit.getType() != HitResult.Type.MISS) {
            Vec3 location = hit.getLocation();
            double dx = eye.x - location.x;
            double dy = eye.y - location.y;
            double dz = eye.z - location.z;
            if (dx * dx + dy * dy + dz * dz >= eye.distanceToSqr(point) - 0.01) {
               continue;
            }
         }

         if (distance < best) {
            best = distance;
            double dx = point.x - eye.x;
            double dy = point.y - eye.y;
            double dz = point.z - eye.z;
            double horizontal = Math.sqrt(dx * dx + dz * dz);
            rotation = new Rotation(
               (float)Math.toDegrees(Math.atan2(dz, dx)) - 90.0F,
               (float)(-Math.toDegrees(Math.atan2(dy, horizontal))),
               point,
               eye
            );
         }
      }

      return rotation;
   }

   public static Rotation raycastEx(Entity target, double range, double reachFix, float partialTicks) {
      if (mc.player == null || target == null) {
         return null;
      }

      AABB box = target.getBoundingBox();
      if (partialTicks != 0.0F) {
         box = box.move(
            (target.getX() - target.xOld) * partialTicks,
            (target.getY() - target.yOld) * partialTicks,
            (target.getZ() - target.zOld) * partialTicks
         );
      }

      Vec3 eye = mc.player.getEyePosition();
      Vec3 point = new Vec3(
         eye.x < box.minX ? box.minX : Math.min(eye.x, box.maxX),
         eye.y < box.minY ? box.minY : Math.min(eye.y, box.maxY),
         eye.z < box.minZ ? box.minZ : Math.min(eye.z, box.maxZ)
      );
      Rotation rotation = computeRotation(eye, point, false);
      if (point.subtract(eye).lengthSqr() <= reachFix * reachFix) {
         return rotation;
      }

      EntityHitResult hit = entityRaycast(rotation, range);
      double limit = Math.max(reachFix, range);
      return hit != null && hit.getEntity() == target && hit.getLocation().subtract(eye).lengthSqr() <= limit * limit
         ? rotation
         : null;
   }

   private static EntityHitResult entityRaycast(Rotation rotation, double range) {
      Entity camera = mc.getCameraEntity();
      if (camera == null || rotation == null) {
         return null;
      }

      Vec3 eye = camera.getEyePosition();
      Vec3 look = viewVector(rotation.getYaw(), rotation.getPitch());
      Vec3 end = eye.add(look.x * range, look.y * range, look.z * range);
      AABB search = camera.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0, 1.0, 1.0);
      return ProjectileUtil.getEntityHitResult(camera, eye, end, search, RotationManager::isValidTarget, range * range);
   }

   private static Vec3 viewVector(float yaw, float pitch) {
      float yawCos = (float)Math.cos(-yaw * (float)(Math.PI / 180.0) - (float)Math.PI);
      float yawSin = (float)Math.sin(-yaw * (float)(Math.PI / 180.0) - (float)Math.PI);
      float pitchCos = (float)(-Math.cos(-pitch * (float)(Math.PI / 180.0)));
      float pitchSin = (float)Math.sin(-pitch * (float)(Math.PI / 180.0));
      return new Vec3(yawSin * pitchCos, pitchSin, yawCos * pitchCos);
   }

   public static boolean isValidTarget(Entity entity) {
      return !entity.isSpectator() && !entity.isRemoved() && entity.isAlive() && entity.isPickable();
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

   public static double getAngleDelta(float yaw, float pitch) {
      double delta = yaw - pitch;
      return ((delta + 180.0) % 360.0 + 360.0) % 360.0 - 180.0;
   }

   public static double computeDelta(float from, float to) {
      double delta = to - from;
      return ((delta + 180.0) % 360.0 + 360.0) % 360.0 - 180.0;
   }

   public static double getAngleDifference(float yaw, float pitch) {
      return Math.abs(getAngleDelta(yaw, pitch));
   }

   public static double computeDistance(AABB box) {
      if (mc.player == null) {
         return 0.0;
      }

      Vec3 eye = mc.player.getEyePosition();
      Vec3 closest = null;

      for (double x = 0.0; x <= 1.0; x += 0.05) {
         for (double y = 0.0; y < 1.0; y += 0.05) {
            for (double z = 0.0; z <= 1.0; z += 0.05) {
               Vec3 point = new Vec3(
                  box.minX + (box.maxX - box.minX) * x,
                  box.minY + (box.maxY - box.minY) * y,
                  box.minZ + (box.maxZ - box.minZ) * z
               );
               if (closest == null || eye.distanceToSqr(closest) > eye.distanceToSqr(point)) {
                  closest = point;
               }
            }
         }
      }

      return closest == null ? 0.0 : closest.distanceTo(eye);
   }

   public static float getMovementYaw() {
      if (mc.player == null) {
         return 0.0F;
      }

      float yaw = mc.player.getYRot();
      float forward = mc.player.zza;
      float sideways = mc.player.xxa;
      float result = yaw;
      if (forward < 0.0F) {
         result = yaw + 180.0F;
      }

      float factor = 1.0F;
      if (forward < 0.0F) {
         factor = -0.5F;
      } else if (forward > 0.0F) {
         factor = 0.5F;
      }

      if (sideways > 0.0F) {
         result -= 90.0F * factor;
      }

      if (sideways < 0.0F) {
         result += 90.0F * factor;
      }

      return result;
   }

   public static Rotation getActiveRotation() {
      if (currentRotation != null) {
         return currentRotation;
      }

      return mc.player == null ? new Rotation(0.0F, 0.0F) : new Rotation(mc.player.getYRot(), mc.player.getXRot());
   }

   public static Rotation getCurrentRotation() {
      return currentRotation;
   }

   public static Rotation getPrevRotation() {
      return prevRotation;
   }

   public static Rotation getServerRotation() {
      return serverRotation;
   }

   public static void recordServerRotation(float yaw, float pitch) {
      serverRotation = new Rotation(yaw, pitch);
   }

   public static float lastSentYaw(float fallback) {
      if (mc.player != null) {
         Object last = tech.nilore.asm.patch.access.Access.get(mc.player, "yRotLast");
         if (last instanceof Float value && Float.isFinite(value)) {
            return value;
         }
      }

      if (serverRotation != null && Float.isFinite(serverRotation.getYaw())) {
         return serverRotation.getYaw();
      }

      return fallback;
   }

   public static void reset() {
      currentRotation = null;
      prevRotation = null;
      serverRotation = null;
      rotations = null;
      lastRotations = null;
      animationRotation = null;
      lastAnimationRotation = null;
      active = false;
      rotationRequests.clear();
   }

   @EventTarget
   public void onClientWorld(EventClientWorld event) {
      reset();
   }

   @EventTarget
   public void onRespawn(EventRespawn event) {
      reset();
   }

   @EventTarget(Priority.LOWEST)
   public void onPacket(EventGlobalPacket event) {
      if (event.isCancelled() || event.getType() != EventType.RECEIVE) {
         return;
      }

      if (event.getPacket() instanceof ClientboundPlayerPositionPacket packet) {
         serverRotation = new Rotation(packet.change().yRot(), packet.change().xRot());
      }
   }

   public static void updateRotations() {
      if (mc.player == null || Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
         return;
      }

      if (prevRotation == null) {
         prevRotation = new Rotation(mc.player.getYRot(), mc.player.getXRot());
      }

      if (serverRotation == null) {
         serverRotation = new Rotation(mc.player.getYRot(), mc.player.getXRot());
      }

      disableRotationEvent.setDisableRotation(false);
      Nilore.getInstance().getEventManager().call(disableRotationEvent);
      collectRequests();
      if (rotationRequests.isEmpty()) {
         setRotation(null);
      }

      currentRotation = disableRotationEvent.isDisableRotation() ? null : computeRotation(rotationRequests);
      rotationRequests.clear();
      rotations = currentRotation == null ? null : currentRotation.toVec2f();
      active = currentRotation != null;
   }

   private static void collectRequests() {
      AttackCrystal attackCrystal = (AttackCrystal)Nilore.getInstance().getModuleManager().getModule(AttackCrystal.class);
      if (attackCrystal != null && attackCrystal.isEnabled() && AttackCrystal.rotations != null) {
         requestRotation(new Rotation(AttackCrystal.rotations.x, AttackCrystal.rotations.y), PRIORITY_CRYSTAL);
      }

      Helper helper = (Helper)Nilore.getInstance().getModuleManager().getModule(Helper.class);
      if (helper != null && helper.isEnabled() && helper.rotation != null) {
         requestRotation(new Rotation(helper.rotation.x, helper.rotation.y), PRIORITY_AUX);
      }

      AutoThrow autoThrow = (AutoThrow)Nilore.getInstance().getModuleManager().getModule(AutoThrow.class);
      if (autoThrow != null && autoThrow.isEnabled() && autoThrow.rotation != null) {
         requestRotation(new Rotation(autoThrow.rotation.getX(), autoThrow.rotation.getY()), PRIORITY_AUX);
      }

      Aura aura = (Aura)Nilore.getInstance().getModuleManager().getModule(Aura.class);
      if (aura != null && aura.isEnabled() && Aura.target != null && Aura.rotation != null) {
         requestRotation(new Rotation(Aura.rotation.x, Aura.rotation.y), PRIORITY_AURA);
      }
   }

   private static Rotation computeRotation(List<RotationRequest> requests) {
      int max = requests.stream().mapToInt(RotationRequest::priority).max().orElse(-1);
      List<RotationRequest> top = requests.stream().filter(request -> request.priority == max).toList();
      if (top.size() > 1) {
         return top.get(ThreadLocalRandom.current().nextInt(top.size())).rotation;
      }

      return top.size() == 1 ? top.get(0).rotation : null;
   }

   @EventTarget
   public void onAnimation(EventRotationAnimation event) {
      if (animationRotation != null && lastAnimationRotation != null) {
         event.setYaw(animationRotation.x);
         event.setLastYaw(lastAnimationRotation.x);
         event.setPitch(animationRotation.y);
         event.setLastPitch(lastAnimationRotation.y);
      }
   }

   @EventTarget(Priority.LOWEST)
   public void onPre(EventMotion event) {
      if (event.getType() != EventType.PRE) {
         return;
      }

      lastAnimationRotation = animationRotation;
      if (prevRotation == null) {
         prevRotation = new Rotation(event.getYaw(), event.getPitch());
      }

      if (currentRotation != null && !Float.isNaN(currentRotation.getYaw()) && !Float.isNaN(currentRotation.getPitch())) {
         event.setYaw(currentRotation.getYaw());
         event.setPitch(Mth.clamp(currentRotation.getPitch(), -90.0F, 90.0F));
      }

      animationRotation = new Vector2f(event.getYaw(), event.getPitch());
      lastRotations = animationRotation;
      prevRotation = new Rotation(
         event.getYaw(),
         event.getPitch(),
         currentRotation == null ? null : currentRotation.getTargetPosition(),
         currentRotation == null ? null : currentRotation.getSourcePosition()
      );
   }

   @EventTarget
   public void onRayTrace(EventRayTrace event) {
      if (currentRotation != null && event.entity == mc.player) {
         event.setYaw(currentRotation.getYaw());
         event.setPitch(currentRotation.getPitch());
      }
   }

   @EventTarget
   public void onItemRayTrace(EventUseItemRayTrace event) {
      if (currentRotation != null) {
         event.setYaw(currentRotation.getYaw());
         event.setPitch(currentRotation.getPitch());
      }
   }

   @EventTarget
   public void onStrafe(EventStrafe event) {
      if (moveFixActive()) {
         event.setYaw(currentRotation.getYaw());
      }
   }

   @EventTarget
   public void onJump(EventJump event) {
      if (moveFixActive()) {
         event.setYaw(currentRotation.getYaw());
      }
   }

   @EventTarget
   public void onFallFlying(EventFallFlying event) {
      if (currentRotation != null) {
         event.setPitch(currentRotation.getPitch());
      }
   }

   @EventTarget
   public void onAttack(EventAttackYaw event) {
      if (currentRotation != null) {
         event.setYaw(currentRotation.getYaw());
      }
   }
}
