package tech.nilore.modules.impl.combat;

import tech.nilore.asm.patch.access.Access;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventSprint;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.CpsUtil;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;
import java.lang.reflect.Method;
import java.util.Random;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.ClientHooks;

@ModuleInfo(
   name = "AutoClicker",
   description = "Automatically clicks for you",
   category = Category.COMBAT
)
public class AutoClicker extends Module {
   private final FloatValue cps = ValueBuilder.create(this, "CPS")
      .setDefaultFloatValue(25.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(4.0F)
      .setMaxFloatValue(25.0F)
      .build()
      .getFloatValue();
   private final ModeValue clickSide = ValueBuilder.create(this, "Mode").setModes("Left", "Right", "Both").setDefaultModeIndex(1).build().getModeValue();
   private final ModeValue clickMethod = ValueBuilder.create(this, "Click Mode")
      .setModes("Method", "Key", "Mouse")
      .setDefaultModeIndex(2)
      .build()
      .getModeValue();
   private final ModeValue cpsMode = ValueBuilder.create(this, "CPS Mode")
      .setModes("Normal", "DBC", "Human")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();
   private final BooleanValue breakBlock = ValueBuilder.create(this, "Break Block").setDefaultBooleanValue(true).build().getBooleanValue();
   private final ClickTimer leftClickTimer = new ClickTimer();
   private final ClickTimer rightClickTimer = new ClickTimer();
   private final Random humanRandom = new Random();
   private double humanCps = -1.0;
   private static Method startAttackMethod;
   private static Method startUseItemMethod;

   @Override
   public void onEnable() {
      this.leftClickTimer.reset();
      this.rightClickTimer.reset();
      this.humanCps = -1.0;
   }

   @Override
   public void onDisable() {
   }

   @EventTarget
   public void onSprint(EventSprint event) {
      if (mc.player == null || mc.level == null) {
         return;
      }
      if (this.clickSide.isCurrentMode("Left")) {
         this.doLeftClick();
      } else if (this.clickSide.isCurrentMode("Right")) {
         this.doRightClick();
      } else {
         this.doLeftClick();
         this.doRightClick();
      }
   }

   private long currentDelayMs() {
      return this.cpsMode.isCurrentMode("Human") ? this.humanDelayMs() : CpsUtil.toDelayMs(this.cpsMode.getCurrentMode(), this.cps.getCurrentValue());
   }

   private long humanDelayMs() {
      double target = this.cps.getCurrentValue();
      if (this.humanCps < 0.0) {
         this.humanCps = target;
      }
      double pull = (target - this.humanCps) * 0.25;
      double noise = (this.humanRandom.nextDouble() - 0.5) * 1.6;
      this.humanCps = Math.min(Math.max(this.humanCps + pull + noise, target * 0.75), target * 1.25);
      double delay = 1000.0 / this.humanCps;
      if (this.humanRandom.nextDouble() < 0.12) {
         delay *= 0.55;
      }
      return Math.max(20L, (long)delay);
   }

   private void doLeftClick() {
      if (mc.player.isUsingItem() || !mc.options.keyAttack.isDown() || mc.screen != null || !this.leftClickTimer.hasPassed(this.currentDelayMs())) {
         return;
      }
      if (this.breakBlock.getCurrentValue() && mc.hitResult instanceof BlockHitResult blockHitResult && blockHitResult.getType() == HitResult.Type.BLOCK) {
         return;
      }
      Access.set(mc, "missTime", 0);
      if (this.clickMethod.isCurrentMode("Method")) {
         this.invokeStartAttack();
      } else if (this.clickMethod.isCurrentMode("Key")) {
         KeyMapping.click(mc.options.keyAttack.getKey());
      } else {
         MouseButtonInfo buttonInfo = new MouseButtonInfo(mc.options.keyAttack.getKey().getValue(), 0);
         ClientHooks.onMouseButtonPre(buttonInfo, 1);
         KeyMapping.click(mc.options.keyAttack.getKey());
         ClientHooks.onMouseButtonPost(buttonInfo, 1);
      }
      this.leftClickTimer.reset();
   }

   private void doRightClick() {
      if (mc.player.isUsingItem()
         || !(mc.hitResult instanceof BlockHitResult)
         || !(mc.player.getMainHandItem().getItem() instanceof BlockItem blockItem)
         || blockItem.getBlock() instanceof DoorBlock
         || !mc.options.keyUse.isDown()
         || mc.screen != null
         || !this.rightClickTimer.hasPassed(this.currentDelayMs())) {
         return;
      }
      if (this.clickMethod.isCurrentMode("Method")) {
         this.invokeStartUseItem();
      } else if (this.clickMethod.isCurrentMode("Key")) {
         KeyMapping.click(mc.options.keyUse.getKey());
      } else {
         MouseButtonInfo buttonInfo = new MouseButtonInfo(mc.options.keyUse.getKey().getValue(), 0);
         ClientHooks.onMouseButtonPre(buttonInfo, 1);
         KeyMapping.click(mc.options.keyUse.getKey());
         ClientHooks.onMouseButtonPost(buttonInfo, 1);
      }
      Access.set(mc, "rightClickDelay", 0);
      this.rightClickTimer.reset();
   }

   private void invokeStartAttack() {
      try {
         Method method = startAttackMethod;
         if (method == null) {
            method = Minecraft.class.getDeclaredMethod("startAttack");
            method.setAccessible(true);
            startAttackMethod = method;
         }
         method.invoke(mc);
      } catch (ReflectiveOperationException ignored) {
      }
   }

   private void invokeStartUseItem() {
      try {
         Method method = startUseItemMethod;
         if (method == null) {
            method = Minecraft.class.getDeclaredMethod("startUseItem");
            method.setAccessible(true);
            startUseItemMethod = method;
         }
         method.invoke(mc);
      } catch (ReflectiveOperationException ignored) {
      }
   }

   private static final class ClickTimer {
      private long time = System.currentTimeMillis();

      private void reset() {
         this.time = System.currentTimeMillis();
      }

      private boolean hasPassed(long durationMs) {
         return System.currentTimeMillis() - this.time > durationMs;
      }
   }
}
