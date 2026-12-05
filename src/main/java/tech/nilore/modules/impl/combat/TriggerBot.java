package tech.nilore.modules.impl.combat;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.Priority;
import tech.nilore.events.impl.EventClientTick;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.AttackTracker;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;

@ModuleInfo(
   name = "TriggerBot",
   description = "Attacks whatever the crosshair is on",
   category = Category.COMBAT
)
public class TriggerBot extends Module {
   public final FloatValue minCps = ValueBuilder.create(this, "Min CPS")
      .setDefaultFloatValue(8.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(20.0F)
      .build()
      .getFloatValue();
   public final FloatValue maxCps = ValueBuilder.create(this, "Max CPS")
      .setDefaultFloatValue(10.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(20.0F)
      .build()
      .getFloatValue();
   public final BooleanValue useAttackCooldown = ValueBuilder.create(this, "Attack 1.9+").setDefaultBooleanValue(false).build().getBooleanValue();

   private static Entity target;
   private long attackDelay = 100L;
   private long lastAttackMs;

   @EventTarget(Priority.MEDIUM)
   public void onClientTick(EventClientTick event) {
      if (mc.player == null || mc.level == null || mc.gameMode == null) {
         return;
      }

      // The crosshair is the only authority. Keeping the previous target alive swung at entities that
      // had already left the ray, and swung at nothing at all once the box went out of view.
      if (!(mc.hitResult instanceof EntityHitResult hit) || hit.getType() != Type.ENTITY) {
         target = null;
         return;
      }

      target = hit.getEntity();
      if (!(target instanceof LivingEntity living) || !this.isValidTarget(living)) {
         return;
      }

      if (System.currentTimeMillis() - this.lastAttackMs < this.attackDelay) {
         return;
      }

      if (!this.useAttackCooldown.getCurrentValue() || mc.player.getAttackStrengthScale(0.0F) >= 1.0F) {
         Access.call(mc, "startAttack");
         AttackTracker.INSTANCE.performAction();
      }

      this.lastAttackMs = System.currentTimeMillis();
      this.attackDelay = this.nextDelay();
   }

   private long nextDelay() {
      double min = this.minCps.getCurrentValue();
      double max = this.maxCps.getCurrentValue();
      double cps = min != max && max - min > 0.0 ? min + (max - min) * Math.random() : min;
      return cps <= 0.0 ? Long.MAX_VALUE : (long)(1000.0 / cps);
   }

   public boolean isValidTarget(LivingEntity living) {
      if (mc.player == null || mc.level == null || living == null || mc.player.isUsingItem()) {
         return false;
      }

      return !(angleTo(living) > 5.0F) && this.computeDistance(living) <= 3.0;
   }

   public double computeDistance(LivingEntity living) {
      if (mc.player == null) {
         return 0.0;
      }

      Vec3 eye = mc.player.getEyePosition();
      AABB box = living.getBoundingBox().inflate(living.getPickRadius());
      double x = Mth.clamp(eye.x, box.minX, box.maxX);
      double y = Mth.clamp(eye.y, box.minY, box.maxY);
      double z = Mth.clamp(eye.z, box.minZ, box.maxZ);
      return eye.distanceTo(new Vec3(x, y, z));
   }

   private static float angleTo(Entity entity) {
      if (mc.player == null) {
         return 0.0F;
      }

      Vec3 eye = mc.player.getEyePosition(1.0F);
      AABB box = entity.getBoundingBox();
      double x = closest(eye.x, box.minX, box.maxX);
      double y = closest(eye.y, box.minY, box.maxY);
      double z = closest(eye.z, box.minZ, box.maxZ);
      double dx = Math.abs(x - eye.x);
      double dy = Math.abs(y - eye.y);
      double dz = Math.abs(z - eye.z);
      return (float)Math.sqrt(Math.pow(dx, 2.0) + Math.pow(dy, 2.0) + Math.pow(dz, 2.0));
   }

   private static double closest(double value, double min, double max) {
      return value > max ? max : (value < min ? min : value);
   }
}
