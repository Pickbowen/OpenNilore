package tech.nilore.utils.rotation;

import tech.nilore.utils.Vector2f;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public class Rotation {
   public float yaw;
   public float pitch;
   public double distanceSq;
   public Runnable task;
   public Runnable postTask;
   public Vec3 targetPosition;
   public Vec3 sourcePosition;

   public Rotation() {
      this.yaw = 0.0F;
      this.pitch = 0.0F;
   }

   public Rotation(float yaw, float pitch) {
      this.yaw = yaw;
      this.pitch = pitch;
   }

   public Rotation(float yaw, float pitch, Vec3 targetPosition, Vec3 sourcePosition) {
      this.yaw = yaw;
      this.pitch = pitch;
      this.targetPosition = targetPosition;
      this.sourcePosition = sourcePosition;
   }

   public Rotation(Vector2f vec) {
      this.yaw = vec.getX();
      this.pitch = vec.getY();
   }

   public Rotation(Vec3 from, Vec3 to) {
      Vec3 diff = to.subtract(from);
      this.yaw = Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90.0F);
      this.pitch = Mth.wrapDegrees((float)(-Math.toDegrees(Math.atan2(diff.y, Math.sqrt(diff.x * diff.x + diff.z * diff.z)))));
   }

   public void setProgress(float sensitivity) {
      float f = sensitivity * 0.6F + 0.2F;
      float gcd = f * f * f * 1.2F;
      this.yaw = this.yaw - this.yaw % gcd;
      this.pitch = this.pitch - this.pitch % gcd;
   }

   public Vector2f toVec2f() {
      return new Vector2f(this.yaw, this.pitch);
   }

   public Rotation subtract(Rotation other) {
      return new Rotation(this.yaw - other.yaw, this.pitch - other.pitch);
   }

   public Rotation invert() {
      return new Rotation(-this.yaw, -this.pitch);
   }

   public Rotation onApply(Runnable task) {
      this.task = task;
      return this;
   }

   public Rotation onPost(Runnable postTask) {
      this.postTask = postTask;
      return this;
   }

   public void apply() {
      Minecraft.getInstance().player.setYRot(this.yaw);
      Minecraft.getInstance().player.setXRot(this.pitch);
   }

   public void toPlayer(Player player) {
      if (!Float.isNaN(this.yaw) && !Float.isNaN(this.pitch)) {
         this.setProgress(sensitivity());
         player.setYRot(this.yaw);
         player.setXRot(this.pitch);
      }
   }

   public void fixedSensitivity(Float sensitivity) {
      this.setProgress(sensitivity);
   }

   public static float updateRotation(float current, float calc, float maxDelta) {
      float f = Mth.wrapDegrees(calc - current);
      if (f > maxDelta) {
         f = maxDelta;
      }

      if (f < -maxDelta) {
         f = -maxDelta;
      }

      return current + f;
   }

   public double getAngleTo(Rotation other) {
      float yaw1 = Mth.wrapDegrees(this.yaw);
      float yaw2 = Mth.wrapDegrees(other.yaw);
      float diffYaw = Mth.wrapDegrees(yaw1 - yaw2);
      float pitch1 = Mth.wrapDegrees(this.pitch);
      float pitch2 = Mth.wrapDegrees(other.pitch);
      float diffPitch = Mth.wrapDegrees(pitch1 - pitch2);
      return Math.sqrt(diffYaw * diffYaw + diffPitch * diffPitch);
   }

   public float rotateToYaw(float yawSpeed, float currentYaw, float calcYaw) {
      float target = updateRotation(currentYaw, calcYaw, yawSpeed);
      float delta = target - currentYaw;
      if (delta == 0.0F) {
         return currentYaw;
      }

      float grid = sensitivityGrid();
      delta -= delta % grid;
      return currentYaw + delta;
   }

   public float rotateToYaw(float yawSpeed, float[] currentRots, float calcYaw) {
      return this.rotateToYaw(yawSpeed, currentRots[0], calcYaw);
   }

   public float rotateToPitch(float pitchSpeed, float currentPitch, float calcPitch) {
      float target = updateRotation(currentPitch, calcPitch, pitchSpeed);
      float delta = target - currentPitch;
      if (delta != 0.0F) {
         float grid = sensitivityGrid();
         delta -= delta % grid;
      }

      return Mth.clamp(currentPitch + delta, -90.0F, 90.0F);
   }

   public float rotateToPitch(float pitchSpeed, float[] currentRots, float calcPitch) {
      return this.rotateToPitch(pitchSpeed, currentRots[1], calcPitch);
   }

   private static float sensitivity() {
      Minecraft mc = Minecraft.getInstance();
      if (mc.options == null) {
         return 0.5F;
      }

      return mc.options.sensitivity().get().floatValue();
   }

   private static float sensitivityGrid() {
      float f = sensitivity() * 0.6F + 0.2F;
      return f * f * f * 1.2F;
   }

   public void set(float yaw, float pitch) {
      this.yaw = yaw;
      this.pitch = pitch;
   }

   public float getYaw() {
      return this.yaw;
   }

   public float getPitch() {
      return this.pitch;
   }

   public double getDistanceSq() {
      return this.distanceSq;
   }

   public Runnable getTask() {
      return this.task;
   }

   public Runnable getPostTask() {
      return this.postTask;
   }

   public Vec3 getTargetPosition() {
      return this.targetPosition;
   }

   public Vec3 getSourcePosition() {
      return this.sourcePosition;
   }

   public void setYaw(float yaw) {
      this.yaw = yaw;
   }

   public void setPitch(float pitch) {
      this.pitch = pitch;
   }

   public void setDistanceSq(double distanceSq) {
      this.distanceSq = distanceSq;
   }

   public void setTask(Runnable task) {
      this.task = task;
   }

   public void setPostTask(Runnable postTask) {
      this.postTask = postTask;
   }

   public void setTargetPosition(Vec3 targetPosition) {
      this.targetPosition = targetPosition;
   }

   public void setSourcePosition(Vec3 sourcePosition) {
      this.sourcePosition = sourcePosition;
   }

   @Override
   public boolean equals(Object o) {
      if (o == this) {
         return true;
      } else if (!(o instanceof Rotation other)) {
         return false;
      } else if (!other.canEqual(this)) {
         return false;
      } else if (Float.compare(this.getYaw(), other.getYaw()) != 0) {
         return false;
      } else if (Float.compare(this.getPitch(), other.getPitch()) != 0) {
         return false;
      } else if (Double.compare(this.getDistanceSq(), other.getDistanceSq()) != 0) {
         return false;
      } else {
         Object this$task = this.getTask();
         Object other$task = other.getTask();
         if (this$task == null ? other$task == null : this$task.equals(other$task)) {
            Object this$postTask = this.getPostTask();
            Object other$postTask = other.getPostTask();
            return this$postTask == null ? other$postTask == null : this$postTask.equals(other$postTask);
         } else {
            return false;
         }
      }
   }

   protected boolean canEqual(Object other) {
      return other instanceof Rotation;
   }

   @Override
   public int hashCode() {
      int result = 1;
      result = result * 59 + Float.floatToIntBits(this.getYaw());
      result = result * 59 + Float.floatToIntBits(this.getPitch());
      long distance = Double.doubleToLongBits(this.getDistanceSq());
      result = result * 59 + (int)(distance >>> 32 ^ distance);
      Object this$task = this.getTask();
      result = result * 59 + (this$task == null ? 43 : this$task.hashCode());
      Object this$postTask = this.getPostTask();
      return result * 59 + (this$postTask == null ? 43 : this$postTask.hashCode());
   }

   @Override
   public String toString() {
      return "Rotation(yaw="
         + this.getYaw()
         + ", pitch="
         + this.getPitch()
         + ", distanceSq="
         + this.getDistanceSq()
         + ", task="
         + this.getTask()
         + ", postTask="
         + this.getPostTask()
         + ")";
   }
}
