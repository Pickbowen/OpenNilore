package tech.nilore.modules.impl.misc;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.RedStoneOreBlock;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventUpdateHeldItem;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.InventoryUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;

@ModuleInfo(
   name = "AutoTools",
   description = "Automatically switches to the best tool for the job",
   category = Category.MISC
)
public class AutoTools extends Module {
   private final BooleanValue checkSword = ValueBuilder.create(this, "Check Sword").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue switchBack = ValueBuilder.create(this, "Switch Back").setDefaultBooleanValue(true).build().getBooleanValue();
   private final BooleanValue silent = ValueBuilder.create(this, "Silent").setDefaultBooleanValue(true).build().getBooleanValue();
   private final FloatValue delay = ValueBuilder.create(this, "Delay")
      .setDefaultFloatValue(0.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(3.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   private int previousSlot = -1;
   private int switchTicks;
   private BlockPos lastTarget;

   @EventTarget
   public void onUpdateHeldItem(EventUpdateHeldItem e) {
      if (mc.player == null) {
         return;
      }

      if (this.switchBack.getCurrentValue() && this.silent.getCurrentValue() && e.getHand() == InteractionHand.MAIN_HAND && this.previousSlot != -1) {
         e.setItem(mc.player.getInventory().getItem(this.previousSlot));
      }
   }

   @EventTarget
   public void onMotion(EventMotion e) {
      if (mc.player == null || mc.gameMode == null) {
         return;
      }

      if (e.getType() == EventType.POST) {
         if (!mc.gameMode.isDestroying()) {
            this.switchTicks = 0;
            this.lastTarget = null;
            return;
         }

         if (this.checkSword.getCurrentValue() && InventoryUtils.isSword(mc.player.getMainHandItem())) {
            return;
         }

         if (mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.BLOCK) {
            this.switchTicks = 0;
            this.lastTarget = null;
            return;
         }

         BlockHitResult blockHit = (BlockHitResult)mc.hitResult;
         int bestSlot = this.getBestTool(blockHit.getBlockPos());
         if (bestSlot == -1 || bestSlot == mc.player.getInventory().getSelectedSlot()) {
            this.switchTicks = 0;
            this.lastTarget = null;
            return;
         }

         if (blockHit.getBlockPos().equals(this.lastTarget)) {
            this.switchTicks++;
         } else {
            this.lastTarget = blockHit.getBlockPos();
            this.switchTicks = 0;
         }

         if (this.switchTicks >= (int)this.delay.getCurrentValue()) {
            this.previousSlot = mc.player.getInventory().getSelectedSlot();
            mc.player.getInventory().setSelectedSlot(bestSlot);
            this.switchTicks = 0;
            this.lastTarget = null;
         }
      } else if (!mc.gameMode.isDestroying() && this.switchBack.getCurrentValue() && this.previousSlot != -1) {
         mc.player.getInventory().setSelectedSlot(this.previousSlot);
         this.previousSlot = -1;
      }
   }

   private int getBestTool(BlockPos blockPos) {
      BlockState blockState = mc.level.getBlockState(blockPos);
      Block block = blockState.getBlock();
      int bestSlot = 0;
      float bestSpeed = 1.0F;

      for (int i = 0; i < 9; i++) {
         ItemStack itemStack = mc.player.getInventory().getItem(i);
         if (isWeaponItem(itemStack) || itemStack.isEmpty() || blockState.isAir()) {
            continue;
         }

         if (InventoryUtils.isSword(itemStack) && !(block instanceof WebBlock)) {
            continue;
         }

         float destroySpeed = itemStack.getItem().getDestroySpeed(itemStack, blockState);
         if (destroySpeed > 1.0F && !(block instanceof DropExperienceBlock) && !(block instanceof RedStoneOreBlock)) {
            int efficiencyLevel = InventoryUtils.getEnchantmentLevel(Enchantments.EFFICIENCY, itemStack);
            if (efficiencyLevel > 0) {
               destroySpeed += (float)(efficiencyLevel * efficiencyLevel + 1);
            }
         }

         if (destroySpeed > bestSpeed) {
            bestSlot = i;
            bestSpeed = destroySpeed;
         }
      }

      return bestSpeed > 1.0F ? bestSlot : -1;
   }

   private static boolean isWeaponItem(ItemStack itemStack) {
      if (itemStack.isEmpty()) {
         return false;
      }

      if (itemStack.getItem() instanceof AxeItem
         && itemStack.getItem() == Items.GOLDEN_AXE
         && InventoryUtils.getEnchantmentLevel(Enchantments.SHARPNESS, itemStack) > 100) {
         return true;
      }

      if (itemStack.getItem() == Items.SLIME_BALL && InventoryUtils.getEnchantmentLevel(Enchantments.KNOCKBACK, itemStack) > 1) {
         return true;
      }

      if (itemStack.getItem() == Items.TOTEM_OF_UNDYING) {
         return true;
      }

      return itemStack.getItem() == Items.END_CRYSTAL;
   }
}
