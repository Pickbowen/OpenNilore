package tech.nilore.modules.impl.move;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventMoveInput;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;

@ModuleInfo(
   name = "SafeWalk",
   description = "Prevents you from falling off blocks",
   category = Category.MOVEMENT
)
public class SafeWalk extends Module {
   private final FloatValue edgeDistance = ValueBuilder.create(this, "Edge Distance")
      .setDefaultFloatValue(0.3F)
      .setMinFloatValue(0.1F)
      .setMaxFloatValue(0.9F)
      .setFloatStep(0.05F)
      .build()
      .getFloatValue();
   public final ModeValue sneakMode = ValueBuilder.create(this, "Sneak Mode")
      .setModes(new String[]{"Always", "Hold"})
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();
   private static final int RELEASE_DELAY = 2;
   private boolean sneaking;
   private int releaseTicks;
   private boolean shouldSneak;

   public static boolean isOnBlockEdge(float inset) {
      return hasNoSupport(mc.player.getBoundingBox().move(0.0, -0.5, 0.0).inflate((double)(-inset), 0.0, (double)(-inset)));
   }

   private static boolean hasNoSupport(AABB box) {
      return !mc.level.getCollisions(mc.player, box).iterator().hasNext();
   }

   private boolean isDangerous() {
      float inset = this.edgeDistance.getCurrentValue();
      AABB box = mc.player.getBoundingBox();
      if (hasNoSupport(box.move(0.0, -0.5, 0.0).inflate((double)(-inset), 0.0, (double)(-inset)))) {
         return true;
      }

      Vec3 motion = mc.player.getDeltaMovement();
      if (motion.horizontalDistanceSqr() > 1.0E-6
         && hasNoSupport(box.move(motion.x, -0.5, motion.z).inflate((double)(-inset), 0.0, (double)(-inset)))) {
         return true;
      }

      return this.sneaking && !mc.player.onGround() && motion.y <= 0.0;
   }

   @EventTarget
   public void onMotion(EventMotion e) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      if (e.getType() == EventType.PRE) {
         this.shouldSneak = mc.player.onGround()
            && mc.player.getXRot() > 70.0F
            && mc.level.getBlockState(mc.player.blockPosition().below()).getBlock() instanceof AirBlock;
         if (this.sneakMode.isCurrentMode("Hold") && mc.options.keyShift.isDown()) {
            this.shouldSneak = false;
         }

         return;
      }

      if (isShiftPhysicallyDown()) {
         this.sneaking = false;
         this.releaseTicks = 0;
         return;
      }

      if (this.isDangerous()) {
         this.sneaking = true;
         this.releaseTicks = 0;
      } else if (this.sneaking && ++this.releaseTicks >= RELEASE_DELAY) {
         this.sneaking = false;
         this.releaseTicks = 0;
      }

      mc.options.keyShift.setDown(this.sneaking);
   }

   @EventTarget
   public void onMoveInput(EventMoveInput e) {
      if (!this.shouldSneak) {
         return;
      }

      Scaffold scaffold = (Scaffold)Nilore.getInstance().getModuleManager().getModule(Scaffold.class);
      if (!scaffold.isEnabled() || !scaffold.safeWalk.getCurrentValue()) {
         e.setSneak(true);
      }
   }

   private static boolean isShiftPhysicallyDown() {
      return InputConstants.isKeyDown(mc.getWindow(), mc.options.keyShift.getKey().getValue());
   }

   @Override
   public void onDisable() {
      this.sneaking = false;
      this.releaseTicks = 0;
      this.shouldSneak = false;
      mc.options.keyShift.setDown(isShiftPhysicallyDown());
      super.onDisable();
   }
}
