package tech.nilore.modules.impl.misc;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.combat.Aura;
import tech.nilore.modules.impl.move.Scaffold;
import tech.nilore.utils.InventoryUtils;
import tech.nilore.utils.PacketUtils;
import tech.nilore.utils.TimeHelper;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.common.custom.DiscardedPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

@ModuleInfo(
   name = "ChestStealer",
   description = "Automatically steals items from chests",
   category = Category.MISC
)
public class ChestStealer extends Module {
   private static final TimeHelper actionTimer = new TimeHelper();
   private static final TimeHelper stealTimer = new TimeHelper();
   private static final TimeHelper openTimer = new TimeHelper();
   private static long clickDelayMs;
   private final FloatValue delay = ValueBuilder.create(this, "Delay (ms)")
      .setDefaultFloatValue(140.0F)
      .setFloatStep(10.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(1000.0F)
      .build()
      .getFloatValue();
   private final FloatValue openDelay = ValueBuilder.create(this, "Open Delay")
      .setDefaultFloatValue(3.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(10.0F)
      .build()
      .getFloatValue();
   private final BooleanValue pickEnderChest = ValueBuilder.create(this, "Ender Chest").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue danger = ValueBuilder.create(this, "Danger")
      .setDefaultBooleanValue(false)
      .setVisibility(() -> this.delay.getCurrentValue() <= 0.0F)
      .build()
      .getBooleanValue();
   private AbstractContainerMenu pendingMenu;
   private boolean hasPendingClick;
   private int pendingSlot = -1;
   private int ticksSinceMenu;
   private int accessCount;
   private int openDelayTicks;
   private Screen lastTickScreen;

   public static boolean isWorking() {
      return !actionTimer.delay(150.0);
   }

   @Override
   public void onDisable() {
      this.resetAll();
   }

   @EventTarget
   public void onRunTicks(EventRunTicks event) {
      if (event.getType() != EventType.PRE) {
         return;
      }

      if (this.hasPendingClick && this.pendingMenu != null && this.pendingSlot >= 0) {
         ++this.ticksSinceMenu;
         if (this.ticksSinceMenu >= 1) {
            this.executePendingClick();
            this.resetState();
         }
      }
   }

   @EventTarget
   public void onMotion(EventMotion event) {
      if (event.getType() != EventType.PRE) {
         return;
      }

      if (mc.player == null || mc.level == null || mc.gameMode == null || mc.getConnection() == null) {
         return;
      }

      if (this.isBlockedByCombat()) {
         return;
      }

      if (!openTimer.delay(clickDelayMs)) {
         return;
      }

      if (!mc.player.isAlive() || mc.player.isDeadOrDying() || mc.player.isSpectator()) {
         return;
      }

      Screen screen = mc.screen;
      if (screen instanceof ContainerScreen container && container.getMenu() instanceof ChestMenu menu) {
         if (screen != this.lastTickScreen) {
            actionTimer.reset();
            this.openDelayTicks = 0;
            this.resetState();
         } else {
            ++this.openDelayTicks;
            if (this.openDelayTicks < this.openDelay.getCurrentValue()) {
               this.lastTickScreen = screen;
               return;
            }

            String chestTitle = container.getTitle().getString();
            String chest = Component.translatable("container.chest").getString();
            String largeChest = Component.translatable("container.chestDouble").getString();
            String enderChest = Component.translatable("container.enderchest").getString();
            if (chestTitle.equals(chest)
               || chestTitle.equals(largeChest)
               || chestTitle.equals("Chest")
               || this.pickEnderChest.getCurrentValue() && chestTitle.equals(enderChest)) {
               if (this.shouldCloseChest(menu)) {
                  this.stealFromChest(menu);
               }
            }
         }
      } else {
         this.openDelayTicks = 0;
         this.resetState();
      }

      this.lastTickScreen = screen;
   }

   private boolean isBlockedByCombat() {
      if (Aura.target != null) {
         return true;
      }

      Nilore nilore = Nilore.getInstance();
      if (nilore == null || nilore.getModuleManager() == null) {
         return false;
      }

      Module scaffold = nilore.getModuleManager().getModule(Scaffold.class);
      return scaffold != null && scaffold.isEnabled();
   }

   private boolean shouldCloseChest(ChestMenu menu) {
      if (this.isChestEmpty(menu) && stealTimer.delay(100.0)) {
         mc.player.closeContainer();
         return false;
      }

      return true;
   }

   private void stealFromChest(ChestMenu menu) {
      ++this.accessCount;
      List<Integer> slots = this.getStealableChestSlots(menu);
      if (this.isInstantMode()) {
         this.clickInstant(menu, slots);
         return;
      }

      if (this.accessCount <= 1 || slots.isEmpty()) {
         return;
      }

      Collections.shuffle(slots);
      this.schedulePendingClick(menu, slots.get(0));
   }

   private void clickInstant(ChestMenu menu, List<Integer> slots) {
      clickDelayMs = (long)this.delay.getCurrentValue();
      for (int slot : slots) {
         if (this.danger.getCurrentValue() && mc.getConnection() != null) {
            PacketUtils.sendPacket(new ServerboundCustomPayloadPacket(new DiscardedPayload(Identifier.fromNamespaceAndPath("minecraft", "test"))));
            PacketUtils.sendPacket(new ServerboundPongPacket(Integer.MAX_VALUE));
         }

         mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, 1, ClickType.QUICK_MOVE, mc.player);
      }

      actionTimer.reset();
      mc.player.closeContainer();
   }

   private void schedulePendingClick(AbstractContainerMenu menu, int slot) {
      if (!this.hasPendingClick) {
         this.pendingMenu = menu;
         this.pendingSlot = slot;
         this.hasPendingClick = true;
         this.ticksSinceMenu = 0;
         this.executePendingClick();
         this.resetState();
      }
   }

   private void executePendingClick() {
      if (this.pendingMenu != null && this.pendingSlot >= 0) {
         clickDelayMs = (long)this.delay.getCurrentValue();
         if (this.pendingSlot < this.pendingMenu.slots.size()) {
            mc.gameMode.handleInventoryMouseClick(this.pendingMenu.containerId, this.pendingSlot, 0, ClickType.QUICK_MOVE, mc.player);
         }

         openTimer.reset();
         stealTimer.reset();
         actionTimer.reset();
      }
   }

   private boolean isInstantMode() {
      return this.delay.getCurrentValue() <= 0.0F;
   }

   private List<Integer> getStealableChestSlots(ChestMenu menu) {
      List<Integer> slots = new ArrayList<>();
      for (int i = 0; i < menu.getRowCount() * 9; i++) {
         ItemStack stack = menu.getSlot(i).getItem();
         if (stack.isEmpty() || !isItemUseful(stack) || !this.isBestItemInChest(menu, stack)) {
            continue;
         }

         slots.add(i);
      }

      return slots;
   }

   private void resetAll() {
      this.resetState();
      this.openDelayTicks = 0;
   }

   private void resetState() {
      this.hasPendingClick = false;
      this.pendingSlot = -1;
      this.pendingMenu = null;
      this.ticksSinceMenu = 0;
   }

   private boolean isBestItemInChest(ChestMenu menu, ItemStack stack) {
      if (!InventoryUtils.isGodItem(stack) && !InventoryUtils.isSharpnessAxe(stack)) {
         for (int i = 0; i < menu.getRowCount() * 9; i++) {
            ItemStack checkStack = menu.getSlot(i).getItem();
            if (InventoryUtils.isArmor(stack) && InventoryUtils.isArmor(checkStack)) {
               EquipmentSlot slot = InventoryUtils.getEquipmentSlot(stack);
               EquipmentSlot checkSlot = InventoryUtils.getEquipmentSlot(checkStack);
               if (slot == checkSlot && InventoryUtils.getProtection(checkStack) > InventoryUtils.getProtection(stack)) {
                  return false;
               }
            } else if (InventoryUtils.isSword(stack) && InventoryUtils.isSword(checkStack)) {
               if (InventoryUtils.getSwordDamage(checkStack) > InventoryUtils.getSwordDamage(stack)) {
                  return false;
               }
            } else if (InventoryUtils.isPickaxe(stack) && InventoryUtils.isPickaxe(checkStack)) {
               if (InventoryUtils.getToolScore(checkStack) > InventoryUtils.getToolScore(stack)) {
                  return false;
               }
            } else if (InventoryUtils.isAxe(stack) && InventoryUtils.isAxe(checkStack)) {
               if (InventoryUtils.getToolScore(checkStack) > InventoryUtils.getToolScore(stack)) {
                  return false;
               }
            } else if (InventoryUtils.isShovel(stack)
               && InventoryUtils.isShovel(checkStack)
               && InventoryUtils.getToolScore(checkStack) > InventoryUtils.getToolScore(stack)) {
               return false;
            }
         }

         return true;
      } else {
         return true;
      }
   }

   private boolean isChestEmpty(ChestMenu menu) {
      for (int i = 0; i < menu.getRowCount() * 9; i++) {
         ItemStack item = menu.getSlot(i).getItem();
         if (!item.isEmpty() && isItemUseful(item) && this.isBestItemInChest(menu, item)) {
            return false;
         }
      }

      return true;
   }

   public static boolean isItemUseful(ItemStack stack) {
      if (stack.isEmpty()) {
         return false;
      } else if (InventoryUtils.isGodItem(stack) || InventoryUtils.isSharpnessAxe(stack)) {
         return true;
      } else if (InventoryUtils.isArmor(stack)) {
         EquipmentSlot slot = InventoryUtils.getEquipmentSlot(stack);
         float protection = InventoryUtils.getProtection(stack);
         float bestArmor = InventoryUtils.getBestArmorScore(slot);
         return !(protection <= bestArmor);
      } else if (InventoryUtils.isSword(stack)) {
         float damage = InventoryUtils.getSwordDamage(stack);
         float bestDamage = InventoryUtils.getBestSwordDamage();
         return !(damage <= bestDamage);
      } else if (InventoryUtils.isPickaxe(stack)) {
         float score = InventoryUtils.getToolScore(stack);
         float bestScore = InventoryUtils.getBestPickaxeScore();
         return !(score <= bestScore);
      } else if (InventoryUtils.isAxe(stack)) {
         float score = InventoryUtils.getToolScore(stack);
         float bestScore = InventoryUtils.getBestAxeScore();
         return !(score <= bestScore);
      } else if (InventoryUtils.isShovel(stack)) {
         float score = InventoryUtils.getToolScore(stack);
         float bestScore = InventoryUtils.getBestShovelScore();
         return !(score <= bestScore);
      } else if (stack.getItem() instanceof CrossbowItem) {
         float score = InventoryUtils.getCrossbowScore(stack);
         float bestScore = InventoryUtils.getBestCrossbowScore();
         return !(score <= bestScore);
      } else if (stack.getItem() instanceof BowItem && InventoryUtils.isPunchBow(stack)) {
         float score = InventoryUtils.getPunchBowScore(stack);
         float bestScore = InventoryUtils.getBestPunchBowScore();
         return !(score <= bestScore);
      } else if (stack.getItem() instanceof BowItem && InventoryUtils.isPowerBow(stack)) {
         float score = InventoryUtils.getPowerBowScore(stack);
         float bestScore = InventoryUtils.getBestPowerBowScore();
         return !(score <= bestScore);
      } else if (stack.getItem() == Items.COMPASS) {
         return !InventoryUtils.hasItem(stack.getItem());
      } else if (stack.getItem() == Items.WATER_BUCKET && InventoryUtils.getItemCount(Items.WATER_BUCKET) >= InventoryCleaner.getWaterBucketCount()) {
         return false;
      } else if (stack.getItem() == Items.LAVA_BUCKET && InventoryUtils.getItemCount(Items.LAVA_BUCKET) >= InventoryCleaner.getLavaBucketCount()) {
         return false;
      } else if (stack.getItem() instanceof BlockItem
         && Scaffold.isValidStack(stack)
         && InventoryUtils.getBlockCountInInventory() + stack.getCount() >= InventoryCleaner.getMaxBlockSize()) {
         return false;
      } else if (stack.getItem() == Items.ARROW && InventoryUtils.getItemCount(Items.ARROW) + stack.getCount() >= InventoryCleaner.getMaxArrowSize()) {
         return false;
      } else if (stack.getItem() instanceof FishingRodItem && InventoryUtils.getItemCount(Items.FISHING_ROD) >= 1) {
         return false;
      } else if (stack.getItem() != Items.SNOWBALL && stack.getItem() != Items.EGG
         || InventoryUtils.getItemCount(Items.SNOWBALL) + InventoryUtils.getItemCount(Items.EGG) + stack.getCount() < InventoryCleaner.getMaxProjectileSize()
            && InventoryCleaner.shouldKeepProjectile()) {
         return InventoryUtils.isPlantableSeed(stack) ? false : InventoryUtils.isCommonItemUseful(stack);
      } else {
         return false;
      }
   }
}
