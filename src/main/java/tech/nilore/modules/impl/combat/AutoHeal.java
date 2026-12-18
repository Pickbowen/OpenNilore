package tech.nilore.modules.impl.combat;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.InventoryUtils;
import tech.nilore.utils.ItemUseDispatcher;
import tech.nilore.utils.PacketUtils;
import tech.nilore.utils.TimeHelper;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

@ModuleInfo(
   name = "AutoHeal",
   description = "Automatically heals you when you're low on health.",
   category = Category.COMBAT
)
public class AutoHeal extends Module {
   private final TimeHelper timer = new TimeHelper();
   private final TimeHelper refillTimer = new TimeHelper();
   private final BooleanValue autoRefill = ValueBuilder.create(this, "Auto Refill").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue speedCheck = ValueBuilder.create(this, "Speed Check").setDefaultBooleanValue(true).build().getBooleanValue();
   private final BooleanValue regenCheck = ValueBuilder.create(this, "Regen Check").setDefaultBooleanValue(true).build().getBooleanValue();
   private final FloatValue delay = ValueBuilder.create(this, "Delay")
      .setDefaultFloatValue(500.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(300.0F)
      .setMaxFloatValue(1000.0F)
      .build()
      .getFloatValue();
   private final FloatValue health = ValueBuilder.create(this, "Health Percent")
      .setDefaultFloatValue(0.5F)
      .setFloatStep(0.05F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(1.0F)
      .build()
      .getFloatValue();
   private final ModeValue mode = ValueBuilder.create(this, "Mode").setModes("Soup", "Head").setDefaultModeIndex(0).build().getModeValue();
   private boolean switchBack = false;
   private boolean useItem = false;
   private boolean throwItem = false;

   @EventTarget
   public void onMotion(EventMotion e) {
      if (e.getType() == EventType.PRE) {
         if (this.useItem) {
            ItemUseDispatcher.applyInteractRotation(mc.player);
            try {
               PacketUtils.sendSequencedPacket(id -> new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, id, mc.player.getYRot(), mc.player.getXRot()));
            } finally {
               ItemUseDispatcher.restoreInteractRotation(mc.player);
            }
            this.useItem = false;
            return;
         }

         if (this.throwItem) {
            mc.getConnection().send(new ServerboundPlayerActionPacket(Action.DROP_ITEM, BlockPos.ZERO, Direction.DOWN));
            this.throwItem = false;
            return;
         }

         if (this.switchBack) {
            mc.getConnection().send(new ServerboundSetCarriedItemPacket(mc.player.getInventory().getSelectedSlot()));
            this.switchBack = false;
            return;
         }

         if (!this.timer.delay((double)this.delay.getCurrentValue())) {
            return;
         }

         if (this.autoRefill.getCurrentValue() && mc.player.tickCount > 10 && this.refillTimer.delay(50.0)) {
            this.refillHotbar();
            this.refillTimer.reset();
         }

         if (mc.player.hasEffect(MobEffects.SPEED) && this.speedCheck.getCurrentValue()) {
            return;
         }

         if (mc.player.hasEffect(MobEffects.REGENERATION) && this.regenCheck.getCurrentValue()) {
            return;
         }

         if (mc.player.getHealth() / mc.player.getMaxHealth() < this.health.getCurrentValue()) {
            if (this.mode.isCurrentMode("Soup")) {
               for (int i = 0; i < 9; i++) {
                  ItemStack stack = mc.player.getInventory().getItem(i);
                  if (stack.getItem() == Items.MUSHROOM_STEW) {
                     this.switchUseItem(i, true);
                     this.switchBack = true;
                     break;
                  }
               }
            } else if (this.mode.isCurrentMode("Head")) {
               for (int ix = 0; ix < 9; ix++) {
                  ItemStack stack = mc.player.getInventory().getItem(ix);
                  if (InventoryUtils.isGoldenHead(stack)) {
                     this.switchUseItem(ix, false);
                     this.switchBack = true;
                     break;
                  }
               }
            }
         }
      }
   }

   private void switchUseItem(int slot, boolean throwItem) {
      mc.getConnection().send(new ServerboundSetCarriedItemPacket(slot));
      this.throwItem = throwItem;
      this.useItem = true;
   }

   private void refillHotbar() {
      if (mc.player == null || mc.gameMode == null) {
         return;
      }
      boolean soup = this.mode.isCurrentMode("Soup");
      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (soup ? stack.is(Items.MUSHROOM_STEW) : InventoryUtils.isGoldenHead(stack)) {
            return;
         }
      }
      int source = -1;
      for (int i = 9; i < 36; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (soup ? stack.is(Items.MUSHROOM_STEW) : InventoryUtils.isGoldenHead(stack)) {
            source = i;
            break;
         }
      }
      if (source == -1) {
         return;
      }
      for (int i = 0; i < 9; i++) {
         if (mc.player.getInventory().getItem(i).isEmpty()) {
            mc.gameMode.handleInventoryMouseClick(0, source, i, ClickType.SWAP, mc.player);
            return;
         }
      }
   }
}
