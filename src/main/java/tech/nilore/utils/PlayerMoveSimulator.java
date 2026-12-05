package tech.nilore.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import tech.nilore.utils.rotation.RotationManager;

public class PlayerMoveSimulator {
   private double x;
   private double y;
   private double z;
   private Vec3 motion;
   private Vec3 eyePos;
   private float yaw;
   private float strafe;
   private float forward;
   private float jumpMovementFactor;
   private float movementSpeed;
   private boolean onGround;
   private final Minecraft mc = Minecraft.getInstance();

   public PlayerMoveSimulator(Player player) {
      this.x = player.getX();
      this.y = player.getY();
      this.z = player.getZ();
      this.motion = player.getDeltaMovement();
      this.yaw = RotationManager.getActiveRotation().getYaw();
      this.strafe = this.mc.player.input.getMoveVector().x;
      this.forward = this.mc.player.input.getMoveVector().y;
      this.movementSpeed = player.getSpeed();
      this.onGround = player.onGround();
      this.jumpMovementFactor = player.isSprinting() ? 0.026F : 0.02F;
      this.eyePos = this.mc.player.getEyePosition();
   }

   private void performAction() {
      float f = 0.91F;
      float f2 = f;
      float f3 = 0.98F;
      float jumpMovementFactor2 = this.jumpMovementFactor;
      this.performAction(jumpMovementFactor2, new Vec3(this.strafe, 0.0, this.forward));
      this.x = this.x + this.motion.x;
      this.y = this.y + this.motion.y;
      this.z = this.z + this.motion.z;
      this.performActionEx();
      double d = 0.08;
      this.motion = this.motion.add(0.0, -d, 0.0);
      this.eyePos = new Vec3(this.x, this.y + this.mc.player.getEyeHeight(this.mc.player.getPose()), this.z);
      this.motion = new Vec3(this.motion.x * f, this.motion.y * f3, this.motion.z * f2);
   }

   private void performActionEx() {
      Vec3 vec = new Vec3(this.x, this.y, this.z);
      Vec3 vec2 = vec.add(0.0, -0.2, 0.0);
      BlockHitResult hitResult = this.raycastHit(vec, vec2);
      if (hitResult != null && hitResult.getType() == Type.BLOCK && hitResult.getDirection() == Direction.UP) {
         this.onGround = true;
      } else {
         this.onGround = false;
      }
   }

   private void performAction(float f, Vec3 vec) {
      double d = vec.lengthSqr();
      if (!(d < 1.0E-7)) {
         Vec3 vec2 = (d > 1.0 ? vec.normalize() : vec).scale(f);
         float f2 = Mth.sin(this.yaw * (float) (Math.PI / 180.0));
         float f3 = Mth.cos(this.yaw * (float) (Math.PI / 180.0));
         double d2 = vec2.x * f3 - vec2.z * f2;
         double d3 = vec2.z * f3 + vec2.x * f2;
         this.motion = this.motion.add(d2, 0.0, d3);
      }
   }

   public void onKeyTyped(int n) {
      for (int i = 0; i < n; i++) {
         this.performAction();
      }
   }

   public BlockPos findBlockPos(int n) {
      float f = this.mc.player != null ? this.mc.player.getBbWidth() / 2.0F : 0.3F;

      for (int i = 0; i < n; i++) {
         Vec3 vec = new Vec3(this.x, this.y, this.z);
         this.performAction();
         Vec3 vec2 = new Vec3(this.x, this.y, this.z);
         BlockPos pos;
         if ((pos = this.findBlockPos(vec, vec2)) != null) {
            return pos;
         }

         if ((pos = this.findBlockPos(vec.add(f, 0.0, f), vec2.add(f, 0.0, f))) != null) {
            return pos;
         }

         if ((pos = this.findBlockPos(vec.add(-f, 0.0, f), vec2.add(-f, 0.0, f))) != null) {
            return pos;
         }

         if ((pos = this.findBlockPos(vec.add(f, 0.0, -f), vec2.add(f, 0.0, -f))) != null) {
            return pos;
         }

         if ((pos = this.findBlockPos(vec.add(-f, 0.0, -f), vec2.add(-f, 0.0, -f))) != null) {
            return pos;
         }

         if ((pos = this.findBlockPos(vec.add(f, 0.0, 0.0), vec2.add(f, 0.0, 0.0))) != null) {
            return pos;
         }

         if ((pos = this.findBlockPos(vec.add(-f, 0.0, 0.0), vec2.add(-f, 0.0, 0.0))) != null) {
            return pos;
         }

         if ((pos = this.findBlockPos(vec.add(0.0, 0.0, f), vec2.add(0.0, 0.0, f))) != null) {
            return pos;
         }

         if ((pos = this.findBlockPos(vec.add(0.0, 0.0, -f), vec2.add(0.0, 0.0, -f))) != null) {
            return pos;
         }
      }

      return null;
   }

   private BlockHitResult raycastHit(Vec3 vec, Vec3 vec2) {
      double dist = vec.distanceTo(vec2);
      return dist < 1.0E-7 ? null : RefRaytrace.raycast(dist, RotationManager.computeRotation(vec, vec2, false), false, 1.0F);
   }

   private BlockPos findBlockPos(Vec3 vec, Vec3 vec2) {
      BlockHitResult hitResult = this.raycastHit(vec, vec2);
      return hitResult != null && hitResult.getType() == Type.BLOCK && hitResult.getDirection() == Direction.UP ? hitResult.getBlockPos() : null;
   }

   public Vec3 computePosition() {
      return this.eyePos.add(0.0);
   }

   public Vec3 computePositionEx() {
      return new Vec3(this.x, this.y, this.z);
   }

   public double getX() {
      return this.x;
   }

   public double getY() {
      return this.y;
   }

   public double getZ() {
      return this.z;
   }

   public Vec3 getMotion() {
      return this.motion;
   }
}
