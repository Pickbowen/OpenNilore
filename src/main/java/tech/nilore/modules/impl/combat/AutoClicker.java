package tech.nilore.modules.impl.combat;

import tech.nilore.asm.patch.access.Access;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventRender;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.NanoTimer;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.world.item.BlockItem;

@ModuleInfo(
   name = "AutoClicker",
   description = "Auto Simulation Click",
   category = Category.COMBAT
)
public class AutoClicker extends Module {
   public BooleanValue leftClick = ValueBuilder.create(this, "Left Click").setDefaultBooleanValue(true).build().getBooleanValue();
   public FloatValue minLeftCps = ValueBuilder.create(this, "Min Left CPS")
      .setDefaultFloatValue(8.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(20.0F)
      .build()
      .getFloatValue();
   public FloatValue maxLeftCps = ValueBuilder.create(this, "Max Left CPS")
      .setDefaultFloatValue(10.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(20.0F)
      .build()
      .getFloatValue();
   public BooleanValue stopWhileBreaking = ValueBuilder.create(this, "Stop While Break").setDefaultBooleanValue(true).build().getBooleanValue();
   public BooleanValue rightClick = ValueBuilder.create(this, "Right Click").setDefaultBooleanValue(true).build().getBooleanValue();
   public FloatValue minRightCps = ValueBuilder.create(this, "Min Right CPS")
      .setDefaultFloatValue(8.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(20.0F)
      .build()
      .getFloatValue();
   public FloatValue maxRightCps = ValueBuilder.create(this, "Max Right CPS")
      .setDefaultFloatValue(10.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(20.0F)
      .build()
      .getFloatValue();
   public BooleanValue onlyBlocks = ValueBuilder.create(this, "Only Blocks").setDefaultBooleanValue(true).build().getBooleanValue();
   private final NanoTimer leftClickTimer = new NanoTimer();
   private final NanoTimer rightClickTimer = new NanoTimer();
   private long leftClickDelay;
   private long rightClickDelay;

   @Override
   public void onEnable() {
      this.leftClickTimer.reset();
      this.rightClickTimer.reset();
   }

   @EventTarget
   public void onRender(EventRender event) {
      if (mc.player == null || mc.gameMode == null) {
         return;
      }

      this.clickLeft();
      this.clickRight();
   }

   private void clickLeft() {
      if (!this.leftClick.getCurrentValue()
         || !this.leftClickTimer.hasTimePassedDouble((double)this.leftClickDelay)
         || !mc.options.keyAttack.isDown()
         || this.stopWhileBreaking.getCurrentValue() && mc.gameMode.isDestroying()) {
         return;
      }

      this.leftClickTimer.reset();
      Access.set(mc, "missTime", 0);
      Access.call(mc, "startAttack");
      this.leftClickDelay = durationMs(this.minLeftCps, this.maxLeftCps);
   }

   private void clickRight() {
      if (!this.rightClick.getCurrentValue()
         || !this.rightClickTimer.hasTimePassedDouble((double)this.rightClickDelay)
         || !mc.options.keyUse.isDown()
         || this.onlyBlocks.getCurrentValue()
            && !(mc.player.getMainHandItem().getItem() instanceof BlockItem)
            && !(mc.player.getOffhandItem().getItem() instanceof BlockItem)) {
         return;
      }

      this.rightClickTimer.reset();
      Access.call(mc, "startUseItem");
      this.rightClickDelay = durationMs(this.minRightCps, this.maxRightCps);
   }

   private static long durationMs(FloatValue min, FloatValue max) {
      double low = min.getCurrentValue();
      double high = max.getCurrentValue();
      double cps = high > low ? ThreadLocalRandom.current().nextDouble(low, high) : low;
      return cps <= 0.0 ? Long.MAX_VALUE : (long)(1000.0 / cps);
   }
}
