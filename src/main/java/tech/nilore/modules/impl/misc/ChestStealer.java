package tech.nilore.modules.impl.misc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.stream.Stream;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PlayerHeadItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.WritableBookItem;
import net.minecraft.world.item.WrittenBookItem;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.combat.Aura;
import tech.nilore.modules.impl.move.Scaffold;
import tech.nilore.utils.ChatUtils;
import tech.nilore.utils.EnchantmentUtils;
import tech.nilore.utils.InventoryUtils;
import tech.nilore.utils.ItemScoreUtils;
import tech.nilore.utils.MillisTimer;
import tech.nilore.utils.TimeHelper;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;
import tech.nilore.utils.scaffold.BlockLookUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;

@ModuleInfo(
   name = "ChestStealer",
   description = "Automatically steals items from chests",
   category = Category.MISC
)
public class ChestStealer extends Module {
   private static final TimeHelper actionTimer = new TimeHelper();
   private static final TimeHelper stealTimer = new TimeHelper();
   private static final TimeHelper openTimer = new TimeHelper();
   private static final MillisTimer lastTimeUtil = new MillisTimer();
   private static final MillisTimer lastTimeUtil2 = new MillisTimer();
   private static final MillisTimer lastTimeUtil3 = new MillisTimer();
   private static final long ACTIVE_WINDOW_MS = 150L;
   private static long clickDelayMs;
   public final BooleanValue useSwap = ValueBuilder.create(this, "Use Swap").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue silentlyStealing = ValueBuilder.create(this, "Silently Stealing").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue instant = ValueBuilder.create(this, "Instant").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue smart = ValueBuilder.create(this, "Smart").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue doubleClick = ValueBuilder.create(this, "DoubleClick").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue doubleClickHalf = ValueBuilder.create(this, "DoubleClickHalf").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue invManage = ValueBuilder.create(this, "InvManage").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue invManagerBoost = ValueBuilder.create(this, "InvManager Boost").setDefaultBooleanValue(false).build().getBooleanValue();
   public final FloatValue startDelay = this.msValue("Start Delay", 350.0F, 0.0F, 600.0F);
   public final FloatValue closeDelay = this.msValue("Close Delay", 350.0F, 0.0F, 600.0F);
   public final FloatValue minDelay = this.msValue("Min Delay", 80.0F, 0.0F, 200.0F);
   public final FloatValue maxDelay = this.msValue("Max Delay", 100.0F, 0.0F, 200.0F);
   public final FloatValue multiStackDelay = this.msValue("Multi Stack Delay", 130.0F, 0.0F, 200.0F);
   public final BooleanValue enderChest = ValueBuilder.create(this, "Ender Chest").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue autoDisable = ValueBuilder.create(this, "Auto Disable").setDefaultBooleanValue(false).build().getBooleanValue();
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
   private final BooleanValue pickEnderChest = ValueBuilder.create(this, "Ender Chest (Local)").setDefaultBooleanValue(false).build().getBooleanValue();
   private long nextClickDelay;
   private Screen previousScreen;
   private Screen lastTickScreen;
   private int openDelayTicks;

   private FloatValue msValue(String name, float defaultValue, float min, float max) {
      return ValueBuilder.create(this, name)
         .setDefaultFloatValue(defaultValue)
         .setMinFloatValue(min)
         .setMaxFloatValue(max)
         .setFloatStep(1.0F)
         .build()
         .getFloatValue();
   }

   public static boolean isWorking() {
      return !actionTimer.delay(150.0);
   }

   public static boolean isValidAlt() {
      return !lastTimeUtil.hasTimeElapsed(ACTIVE_WINDOW_MS);
   }

   @Override
   public void onDisable() {
      this.previousScreen = null;
      this.lastTickScreen = null;
      this.openDelayTicks = 0;
   }

   @EventTarget
   public void onMotion(EventMotion event) {
      if (event.getType() == EventType.POST || mc.player == null || mc.level == null || mc.gameMode == null) {
         return;
      }

      if (this.autoDisable.getCurrentValue()) {
         if (!mc.player.isAlive() || mc.player.tickCount <= 1) {
            this.setEnabled(false);
            return;
         }
      }

      if (!mc.player.isAlive() || mc.player.isDeadOrDying() || mc.player.isSpectator()) {
         return;
      }

      if (this.isBlockedByCombat()) {
         return;
      }

      Screen current = mc.screen;
      if (current instanceof ContainerScreen containerScreen && containerScreen.getMenu() instanceof ChestMenu menu) {
         if (!openTimer.delay(clickDelayMs)) {
            this.lastTickScreen = current;
            return;
         }

         if (current != this.lastTickScreen) {
            actionTimer.reset();
            this.openDelayTicks = 0;
            lastTimeUtil.reset();
            this.nextClickDelay = (long)this.startDelay.getCurrentValue();
         } else {
            ++this.openDelayTicks;
            if (this.openDelayTicks < this.openDelay.getCurrentValue()) {
               this.lastTickScreen = current;
               return;
            }

            if (this.isValidTitle(containerScreen)) {
               if (this.instant.getCurrentValue()) {
                  if (lastTimeUtil.hasTimeElapsed(this.nextClickDelay)) {
                     this.collectClicks(menu);
                  }
               } else if (this.isChestEmpty(menu) && lastTimeUtil.hasTimeElapsed(this.nextClickDelay)) {
                  this.closeChest();
               } else {
                  this.stealTick(menu);
               }
            }
         }
      } else {
         this.openDelayTicks = 0;
      }

      this.lastTickScreen = current;
      this.previousScreen = current;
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

   private boolean isValidTitle(ContainerScreen screen) {
      String title = screen.getTitle().getString();
      return title.equals(Component.translatable("container.chest").getString())
         || title.equals(Component.translatable("container.chestDouble").getString())
         || title.equals("Chest")
         || this.pickEnderChest.getCurrentValue() && title.equals(Component.translatable("container.enderchest").getString())
         || this.enderChest.getCurrentValue() && title.equals(Component.translatable("container.enderchest").getString());
   }

   private boolean collectClicks(ChestMenu menu) {
      ArrayList<Entry> list = new ArrayList<>();
      this.buildClicks(list, menu);
      if (list.isEmpty()) {
         this.checkFullInventory();
         return false;
      }

      boolean completed = true;

      for (Entry entry : List.copyOf(list)) {
         this.applyClick(entry);
         actionTimer.reset();
         if (entry.type == Mode.QUICK_MOVE && this.smart.getCurrentValue()) {
            this.resetDelay();
            return false;
         }

         this.buildClicks(list, menu);
         if (list.isEmpty()) {
            if (!this.checkFullInventory()) {
               completed = false;
            }

            break;
         }
      }

      if (completed) {
         this.resetDelay();
      }

      return true;
   }

   private void applyClick(Entry entry) {
      int syncId = mc.player.containerMenu.containerId;
      switch (entry.type) {
         case MOVE_TO_INVENTORY -> {
            clickSlot(syncId, entry.sourceSlot, 40, ClickType.SWAP);
            if (!mc.player.getOffhandItem().isEmpty()) {
               clickSlot(syncId, entry.targetSlot, 40, ClickType.SWAP);
               if (this.doubleClick.getCurrentValue() && entry.stack != null && isSplittable(entry.stack)) {
                  clickSlot(syncId, entry.targetSlot, 0, ClickType.PICKUP);
                  clickSlot(syncId, entry.targetSlot, 0, ClickType.PICKUP_ALL);
                  if (this.doubleClickHalf.getCurrentValue()) {
                     clickSlot(syncId, entry.targetSlot, 0, ClickType.PICKUP);
                  }
               }
            }
         }
         case MOVE_TO_OFFHAND -> clickSlot(syncId, entry.sourceSlot, 40, ClickType.SWAP);
         case QUICK_MOVE -> clickSlot(syncId, entry.sourceSlot, 0, ClickType.QUICK_MOVE);
         case SWAP_TO_HOTBAR -> swapSlot(syncId, entry.sourceSlot, entry.targetSlot);
      }
   }

   private void stealTick(ChestMenu menu) {
      for (int index : collectItems(menu)) {
         ItemStack stack = menu.getSlot(index).getItem();
         if (isStealable(stack)
            && this.isWorthStealing(menu, stack)
            && this.isBestItemInChest(menu, stack)
            && lastTimeUtil.hasTimeElapsed(this.nextClickDelay)) {
            OptionalInt boost = this.invManagerBoost.getCurrentValue() ? this.findBoostSlot(stack) : OptionalInt.empty();
            if (boost.isPresent() && swapSlot(menu.containerId, index, boost.getAsInt())) {
               this.resetDelay();
               actionTimer.reset();
               break;
            }

            boolean single = !this.instant.getCurrentValue();
            if (this.useSwap.getCurrentValue()) {
               int target = findEmptySlot();
               if (target == -1 || target + 18 >= 54) {
                  mc.player.closeContainer();
               } else if (stack.getMaxStackSize() <= 1) {
                  if (target < 9) {
                     clickSlot(menu.containerId, index, target, ClickType.SWAP);
                  } else {
                     clickSlot(menu.containerId, target + 18, 8, ClickType.SWAP);
                     clickSlot(menu.containerId, index, 8, ClickType.SWAP);
                  }
               } else if (lastTimeUtil2.hasTimeElapsed((long)this.multiStackDelay.getCurrentValue())) {
                  clickSlot(menu.containerId, index, 0, ClickType.QUICK_MOVE);
                  lastTimeUtil2.reset();
               }
            } else {
               clickSlot(menu.containerId, index, 0, ClickType.QUICK_MOVE);
            }

            actionTimer.reset();
            if (single) {
               this.resetDelay();
               break;
            }
         }
      }
   }

   private void closeChest() {
      if (lastTimeUtil3.hasTimeElapsed((int)this.closeDelay.getCurrentValue())) {
         clickDelayMs = (long)this.delay.getCurrentValue();
         openTimer.reset();
         stealTimer.reset();
         actionTimer.reset();
         mc.player.closeContainer();
         lastTimeUtil3.reset();
      }
   }

   private boolean checkFullInventory() {
      if (lastTimeUtil.hasTimeElapsed(this.nextClickDelay)) {
         if (this.instant.getCurrentValue() && ItemScoreUtils.isValid(mc.player.getInventory())) {
            mc.player.closeContainer();
            ChatUtils.addChatMessage("The inventory is full while instant stealing.");
            ChatUtils.addChatMessage("Please clean your inventory and reopen the chest");
            return true;
         }

         this.closeChest();
      }

      return false;
   }

   private void resetDelay() {
      lastTimeUtil.reset();
      long min = Math.max(0L, (long)this.minDelay.getCurrentValue());
      long max = Math.max(0L, (long)this.maxDelay.getCurrentValue());
      this.nextClickDelay = ThreadLocalRandom.current().nextLong(Math.min(min, max), Math.max(min, max) + 1L);
   }

   private static void clickSlot(int syncId, int slot, int button, ClickType type) {
      mc.gameMode.handleInventoryMouseClick(syncId, slot, button, type, mc.player);
   }

   private static List<Integer> collectItems(ChestMenu menu) {
      ArrayList<Integer> list = new ArrayList<>();

      for (int i = 0; i < menu.getRowCount() * 9; i++) {
         list.add(i);
      }

      Collections.shuffle(list);
      return list;
   }

   private void buildClicks(List<Entry> list, ChestMenu menu) {
      list.clear();
      List<Integer> candidates = collectItems(menu);
      boolean plain = true;
      if (this.invManage.getCurrentValue()) {
         plain = !this.buildInvManagerEntries(list);
         ArrayList<Entry> extra = new ArrayList<>();
         if (!plain) {
            this.buildOffhandEntry(extra);
         }

         for (int index : candidates) {
            if (!containsSource(list, index) && !containsSource(extra, index)) {
               ItemStack stack = menu.getSlot(index).getItem();
               if (isStealable(stack)
                  && this.isWorthStealing(menu, stack)
                  && this.isBestItemInChest(menu, stack)
                  && (!this.invManagerBoost.getCurrentValue() || !this.addBoostEntry(list, index, stack))) {
                  addQuickMove(list, extra, index, stack, 0);
               }
            }
         }

         if (!plain) {
            this.buildOffhandEntry(list);
         }
      }

      if (plain) {
         for (int index : candidates) {
            ItemStack stack = menu.getSlot(index).getItem();
            if (isStealable(stack)
               && this.isWorthStealing(menu, stack)
               && this.isBestItemInChest(menu, stack)
               && (!this.invManagerBoost.getCurrentValue() || !this.addBoostEntry(list, index, stack))) {
               addQuickMove(list, List.of(), index, stack, isSplittable(stack) && this.smart.getCurrentValue() ? -1 : 0);
            }
         }
      }
   }

   private static boolean containsSource(List<Entry> list, int slot) {
      return list.stream().anyMatch(entry -> entry.sourceSlot == slot);
   }

   private static boolean containsTarget(List<Entry> list, int slot) {
      return list.stream().anyMatch(entry -> entry.targetSlot == slot);
   }

   private static void addQuickMove(List<Entry> list, List<Entry> extra, int source, ItemStack stack, int mode) {
      for (Slot slot : mc.player.containerMenu.slots) {
         if (slot.container == mc.player.getInventory()
            && slot.getItem().isEmpty()
            && !containsTarget(list, slot.index)
            && !containsTarget(extra, slot.index)) {
            list.add(new Entry(source, mode, Mode.QUICK_MOVE, stack));
            break;
         }
      }
   }

   private boolean buildInvManagerEntries(List<Entry> list) {
      if (!this.invManage.getCurrentValue() || !this.instant.getCurrentValue()) {
         return false;
      }

      if (!(mc.screen instanceof ContainerScreen)) {
         return true;
      }

      InventoryCleaner invManager = getInvManager();
      if (!invManager.isValidEx()) {
         ChatUtils.addChatMessage("Inv 配置错误..");
         return false;
      }

      if (invManager.switchGoldenApple.getCurrentValue() && !invManager.offhandItems.isCurrentMode("Golden Apple")) {
         this.moveItemToList(list, slotOf(invManager.goldenAppleSlot), Items.GOLDEN_APPLE);
      }

      if (invManager.switchBlock.getCurrentValue()) {
         int slot = slotOf(invManager.blockSlot);
         ItemStack current = inventoryItem(slot);
         ItemStack best = bestContainerStack(InventoryCleaner::isFullBlock, slot2 -> -(double)slot2.getCount());
         if (best != null
            && (best.getCount() > current.getCount() || InventoryCleaner.isPlaceableBlock(current))
            && !invManager.offhandItems.isCurrentMode("Block")) {
            this.moveStackToList(list, slot, best);
         }
      }

      if (invManager.switchSword.getCurrentValue()) {
         int slot = slotOf(invManager.swordSlot);
         ItemStack bestSword = bestContainerStack(InventoryCleaner::isSwordStack, InventoryCleaner::swordContainerScore);
         ItemStack bestAxe = bestContainerStack(InventoryCleaner::isSharpAxe, InventoryCleaner::sharpAxeContainerScore);
         if (InventoryCleaner.sharpAxeContainerScore(bestAxe) > InventoryCleaner.swordContainerScore(bestSword)) {
            bestSword = bestAxe;
         }

         ItemStack current = inventoryItem(slot);
         if (bestSword != null && InventoryCleaner.weaponContainerScore(bestSword) > InventoryCleaner.weaponContainerScore(current)) {
            this.moveStackToList(list, slot, bestSword);
         }
      }

      if (invManager.switchPickaxe.getCurrentValue()) {
         this.moveToolToList(
            list, slotOf(invManager.pickaxeSlot), bestContainerStack(InventoryCleaner::isPickaxeStack, slot2 -> (double)InventoryCleaner.toolScore(slot2)), InventoryCleaner::isPickaxeStack
         );
      }

      if (invManager.switchAxe.getCurrentValue()) {
         this.moveToolToList(
            list, slotOf(invManager.axeSlot), bestContainerStack(InventoryCleaner::isPlainAxe, slot2 -> (double)InventoryCleaner.toolScore(slot2)), InventoryCleaner::isPlainAxe
         );
      }

      if (invManager.switchRod.getCurrentValue() && !invManager.offhandItems.isCurrentMode("Fishing Rod")) {
         int slot = slotOf(invManager.rodSlot);
         if (!(inventoryItem(slot).getItem() instanceof FishingRodItem)) {
            this.moveStackToList(list, slot, bestContainerStack(InventoryCleaner::isFishingRod, slot2 -> 1));
         }
      }

      if (invManager.switchEnderPearl.getCurrentValue()) {
         this.moveItemToList(list, slotOf(invManager.enderPearlSlot), Items.ENDER_PEARL);
      }

      if (invManager.switchWaterBucket.getCurrentValue()) {
         this.moveItemToList(list, slotOf(invManager.waterBucketSlot), Items.WATER_BUCKET);
      }

      if (invManager.switchFireball.getCurrentValue()) {
         this.moveItemToList(list, slotOf(invManager.fireballSlot), Items.FIRE_CHARGE);
      }

      if (invManager.isKeepProjectiles()
         && invManager.switchProjectile.getCurrentValue()
         && !invManager.offhandItems.isCurrentMode("Projectile")) {
         int slot = slotOf(invManager.projectileSlot);
         if (containerCount(Items.EGG) > 0) {
            this.moveItemToList(list, slot, Items.EGG);
         } else if (containerCount(Items.SNOWBALL) > 0) {
            this.moveItemToList(list, slot, Items.SNOWBALL);
         }
      }

      return true;
   }

   private void moveToolToList(List<Entry> list, int slot, ItemStack best, Predicate<ItemStack> predicate) {
      ItemStack current = inventoryItem(slot);
      if (best != null
         && predicate.test(best)
         && (InventoryCleaner.toolScore(best) > InventoryCleaner.toolScore(current) || !predicate.test(current))) {
         this.moveStackToList(list, slot, best);
      }
   }

   private void moveStackToList(List<Entry> list, int slot, ItemStack stack) {
      ItemStack current = inventoryItem(slot);
      if (InventoryCleaner.isPlainStack(current) && stack != current) {
         int source = findContainerSlot(stack);
         if (source != -1) {
            list.add(new Entry(source, containerSlot(slot), Mode.MOVE_TO_INVENTORY, stack));
         }
      }
   }

   private void moveItemToList(List<Entry> list, int slot, Item item) {
      ItemStack current = inventoryItem(slot);
      if (InventoryCleaner.isPlainStack(current)) {
         int source = findContainerSlot(item);
         if (source != -1) {
            ItemStack candidate = mc.player.containerMenu.getSlot(source).getItem();
            if (current.getItem() != item || current.getCount() < candidate.getCount()) {
               list.add(new Entry(source, containerSlot(slot), Mode.MOVE_TO_INVENTORY, candidate));
            }
         }
      }
   }

   private void buildOffhandEntry(List<Entry> list) {
      if (!this.invManage.getCurrentValue() || !this.instant.getCurrentValue() || !(mc.screen instanceof ContainerScreen containerScreen)) {
         return;
      }

      InventoryCleaner invManager = getInvManager();
      ItemStack offhand = mc.player.getOffhandItem();
      int slot = -1;
      if (invManager.offhandItems.isCurrentMode("Golden Apple")) {
         slot = findContainerOrHotbarSlot(Items.GOLDEN_APPLE);
         if (slot != -1 && offhand != null && offhand.getCount() >= containerScreen.getMenu().getSlot(slot).getItem().getCount()) {
            return;
         }
      } else if (invManager.offhandItems.isCurrentMode("Projectile")) {
         ItemStack best = bestContainerStack(InventoryCleaner::isProjectileStack, slot2 -> -(double)slot2.getCount());
         if (best != null) {
            slot = findContainerSlot(best);
         } else {
            ItemStack fallback = bestStack(InventoryCleaner::isProjectileStack, ItemStack::getCount);
            slot = fallback == null ? -1 : containerSlot(indexOf(fallback));
         }

         if (slot != -1
            && offhand != null
            && InventoryCleaner.isProjectileStack(offhand)
            && offhand.getCount() >= containerScreen.getMenu().getSlot(slot).getItem().getCount()) {
            return;
         }
      } else if (invManager.offhandItems.isCurrentMode("Fishing Rod")) {
         slot = findContainerOrHotbarSlot(Items.FISHING_ROD);
      } else if (invManager.offhandItems.isCurrentMode("Block")) {
         ItemStack best = bestContainerStack(InventoryCleaner::isFullBlock, slot2 -> -(double)slot2.getCount());
         if (best != null) {
            slot = findContainerSlot(best);
         } else {
            ItemStack fallback = bestStack(InventoryCleaner::isFullBlock, ItemStack::getCount);
            slot = fallback == null ? -1 : containerSlot(indexOf(fallback));
         }
      }

      if (slot != -1) {
         list.add(new Entry(slot, -1, Mode.MOVE_TO_OFFHAND, null));
      }
   }

   private boolean addBoostEntry(List<Entry> list, int slot, ItemStack stack) {
      OptionalInt boost = this.findBoostSlot(stack);
      if (boost.isEmpty()) {
         return false;
      }

      list.add(new Entry(slot, boost.getAsInt(), Mode.SWAP_TO_HOTBAR, stack));
      return true;
   }

   private OptionalInt findBoostSlot(ItemStack stack) {
      InventoryCleaner invManager = getInvManager();
      if (!this.invManagerBoost.getCurrentValue()
         || stack == null
         || stack.isEmpty()
         || mc.player == null
         || !invManager.isValidEx()) {
         return OptionalInt.empty();
      }

      int slot = matchHotbarSlot(
         invManager.switchGoldenApple.getCurrentValue()
            && !invManager.offhandItems.isCurrentMode("Golden Apple")
            && stack.is(Items.GOLDEN_APPLE),
         invManager.goldenAppleSlot,
         other -> isBetterStack(stack, other)
      );
      if (slot != -1) {
         return OptionalInt.of(slot);
      }

      slot = matchHotbarSlot(
         invManager.switchBlock.getCurrentValue() && !invManager.offhandItems.isCurrentMode("Block") && InventoryCleaner.isPlaceableBlock(stack),
         invManager.blockSlot,
         other -> !InventoryCleaner.isPlaceableBlock(other) || stack.getCount() > other.getCount()
      );
      if (slot != -1) {
         return OptionalInt.of(slot);
      }

      slot = matchHotbarSlot(
         invManager.switchSword.getCurrentValue() && (InventoryUtils.isSword(stack) || InventoryCleaner.isSharpAxe(stack)),
         invManager.swordSlot,
         other -> InventoryCleaner.weaponContainerScore(stack) > InventoryCleaner.weaponContainerScore(other)
      );
      if (slot != -1) {
         return OptionalInt.of(slot);
      }

      slot = matchHotbarSlot(
         invManager.switchPickaxe.getCurrentValue() && InventoryUtils.isPickaxe(stack),
         invManager.pickaxeSlot,
         other -> InventoryCleaner.toolScore(stack) > (InventoryUtils.isPickaxe(other) ? InventoryCleaner.toolScore(other) : 0)
      );
      if (slot != -1) {
         return OptionalInt.of(slot);
      }

      slot = matchHotbarSlot(
         invManager.switchAxe.getCurrentValue() && stack.getItem() instanceof AxeItem && !InventoryCleaner.isSharpAxe(stack),
         invManager.axeSlot,
         other -> InventoryCleaner.toolScore(stack) > (other.getItem() instanceof AxeItem ? InventoryCleaner.toolScore(other) : 0)
      );
      if (slot != -1) {
         return OptionalInt.of(slot);
      }

      slot = matchHotbarSlot(
         invManager.switchRod.getCurrentValue()
            && !invManager.offhandItems.isCurrentMode("Fishing Rod")
            && stack.getItem() instanceof FishingRodItem,
         invManager.rodSlot,
         other -> !(other.getItem() instanceof FishingRodItem)
      );
      if (slot != -1) {
         return OptionalInt.of(slot);
      }

      slot = matchHotbarSlot(
         invManager.switchBow.getCurrentValue() && (stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem),
         invManager.bowSlot,
         other -> bowScore(invManager, stack) > 0.0F && bowScore(invManager, stack) > bowScore(invManager, other)
      );
      if (slot != -1) {
         return OptionalInt.of(slot);
      }

      slot = matchHotbarSlot(
         invManager.switchEnderPearl.getCurrentValue() && stack.is(Items.ENDER_PEARL), invManager.enderPearlSlot, other -> isBetterStack(stack, other)
      );
      if (slot != -1) {
         return OptionalInt.of(slot);
      }

      slot = matchHotbarSlot(
         invManager.switchWaterBucket.getCurrentValue() && stack.is(Items.WATER_BUCKET), invManager.waterBucketSlot, other -> isBetterStack(stack, other)
      );
      if (slot != -1) {
         return OptionalInt.of(slot);
      }

      slot = matchHotbarSlot(
         invManager.switchFireball.getCurrentValue() && stack.is(Items.FIRE_CHARGE), invManager.fireballSlot, other -> isBetterStack(stack, other)
      );
      if (slot != -1) {
         return OptionalInt.of(slot);
      }

      slot = matchHotbarSlot(
         invManager.isKeepProjectiles()
            && invManager.switchProjectile.getCurrentValue()
            && !invManager.offhandItems.isCurrentMode("Projectile")
            && InventoryCleaner.isProjectileStack(stack),
         invManager.projectileSlot,
         other -> other.isEmpty() || !InventoryCleaner.isProjectileStack(other) || stack.getCount() > other.getCount()
      );
      return slot == -1 ? OptionalInt.empty() : OptionalInt.of(slot);
   }

   private static int matchHotbarSlot(boolean enabled, FloatValue value, Predicate<ItemStack> predicate) {
      if (enabled && value != null) {
         int slot = Math.max(1, Math.min(9, Math.round(value.getCurrentValue()))) - 1;
         return predicate.test(inventoryItem(slot)) ? slot : -1;
      } else {
         return -1;
      }
   }

   private boolean isChestEmpty(ChestMenu menu) {
      for (int i = 0; i < menu.getRowCount() * 9; i++) {
         ItemStack stack = menu.getSlot(i).getItem();
         if (!stack.isEmpty() && isStealable(stack) && this.isWorthStealing(menu, stack) && this.isBestItemInChest(menu, stack)) {
            return false;
         }
      }

      return true;
   }

   private boolean isWorthStealing(ChestMenu menu, ItemStack stack) {
      if (!InventoryCleaner.isSpecialWeapon(stack) && !InventoryCleaner.isSharpAxe(stack)) {
         for (int i = 0; i < menu.getRowCount() * 9; i++) {
            ItemStack other = menu.getSlot(i).getItem();
            if (InventoryUtils.isArmor(stack) && InventoryUtils.isArmor(other)) {
               Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
               if (equippable == null) {
                  return true;
               }

               EquipmentSlot slot = equippable.slot();
               float score = armorScore(stack);
               if (wornArmorScore(slot) >= score) {
                  return false;
               }

               return !(score < bestArmorScoreIn(slot));
            }

            if (InventoryUtils.isSword(stack) && InventoryUtils.isSword(other)) {
               if (InventoryCleaner.weaponContainerScore(other) > InventoryCleaner.weaponContainerScore(stack)) {
                  return false;
               }
            } else {
               boolean same = InventoryUtils.isPickaxe(stack) && InventoryUtils.isPickaxe(other)
                  || stack.getItem() instanceof AxeItem && other.getItem() instanceof AxeItem
                  || stack.getItem() instanceof ShovelItem && other.getItem() instanceof ShovelItem;
               if (same && InventoryCleaner.toolScore(other) > InventoryCleaner.toolScore(stack)) {
                  return false;
               }
            }
         }

         return true;
      } else {
         return true;
      }
   }

   public boolean isBestItemInChest(ChestMenu menu, ItemStack stack) {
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

   public List<Integer> getStealableChestSlots(ChestMenu menu) {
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

   public boolean isStealable(ItemStack stack) {
      Item item = stack.getItem();
      if (stack.isEmpty() || item == Items.BOOK || item == Items.BOOKSHELF || item == Items.WRITABLE_BOOK) {
         return false;
      }

      if (InventoryCleaner.isSpecialWeapon(stack) || InventoryCleaner.isSharpAxe(stack)) {
         return true;
      }

      if (InventoryUtils.isArmor(stack)) {
         Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
         if (equippable == null) {
            return true;
         }

         return !(armorScore(stack) <= bestArmorScoreIn(equippable.slot()));
      }

      if (InventoryUtils.isSword(stack)) {
         return !(InventoryCleaner.weaponContainerScore(stack)
            <= maxInventoryScore(InventoryCleaner::isSwordStack, InventoryCleaner::weaponContainerScore));
      }

      if (InventoryUtils.isPickaxe(stack)) {
         return !(InventoryCleaner.toolScore(stack) <= maxInventoryScore(InventoryCleaner::isPickaxeStack, stack2 -> (double)InventoryCleaner.toolScore(stack2)));
      }

      if (item instanceof AxeItem) {
         return !(InventoryCleaner.toolScore(stack) <= maxInventoryScore(InventoryCleaner::isPlainAxe, stack2 -> (double)InventoryCleaner.toolScore(stack2)));
      }

      if (item instanceof ShovelItem) {
         return !(InventoryCleaner.toolScore(stack) <= maxInventoryScore(InventoryCleaner::isShovel, stack2 -> (double)InventoryCleaner.toolScore(stack2)));
      }

      if (item instanceof CrossbowItem) {
         return !(InventoryCleaner.crossbowScore(stack)
            <= maxInventoryScore(InventoryCleaner::isCrossbow, stack2 -> (double)InventoryCleaner.crossbowScore(stack2)));
      }

      if (item instanceof BowItem) {
         float weighted = InventoryCleaner.bowWeightedScore(stack);
         if (weighted > 10.0F && InventoryCleaner.isPlainStack(stack)) {
            return !(weighted <= maxInventoryScore(InventoryCleaner::isBow, InventoryCleaner::bowWeightedScore));
         }

         float power = InventoryCleaner.powerBowScore(stack);
         if (power > 10.0F && InventoryCleaner.isPlainStack(stack)) {
            return !(power <= maxInventoryScore(InventoryCleaner::isBow, InventoryCleaner::powerBowScore));
         }
      }

      if (item == Items.COMPASS) {
         return getStream().noneMatch(other -> other.getItem() == item);
      } else if (item == Items.WATER_BUCKET && countOf(item) >= getInvManager().getKeepWaterBuckets()) {
         return false;
      } else if (item == Items.LAVA_BUCKET && countOf(item) >= getInvManager().getKeepLavaBuckets()) {
         return false;
      } else if (item instanceof BlockItem
         && !InventoryCleaner.isPlaceableBlock(stack)
         && getStream().filter(InventoryCleaner::isNonTntBlock).mapToInt(ItemStack::getCount).sum() + stack.getCount()
            >= InventoryCleaner.getMaxBlockSize()) {
         return false;
      } else if (item == Items.ARROW && countOf(item) + stack.getCount() >= InventoryCleaner.getMaxArrowSize()) {
         return false;
      } else if (item instanceof FishingRodItem && countOf(Items.FISHING_ROD) >= 1) {
         return false;
      } else {
         boolean projectiles = InventoryCleaner.isProjectileStack(stack)
            && countOf(Items.SNOWBALL) + countOf(Items.EGG) + stack.getCount() < getInvManager().getMaxEggsSnowballs()
            && getInvManager().isKeepProjectiles();
         if (projectiles) {
            return true;
         }

         return !(item instanceof WrittenBookItem)
            && !(item instanceof WritableBookItem)
            && !(item instanceof ExperienceBottleItem)
            && !(item instanceof FireworkRocketItem)
            && item != Items.CHEST
            && item != Items.ANVIL
            && item != Items.ENCHANTING_TABLE
            && item != Items.COBWEB
            && item != Items.WHEAT_SEEDS
            && item != Items.BEETROOT_SEEDS
            && item != Items.MELON_SEEDS
            && item != Items.PUMPKIN_SEEDS
            && item != Items.TORCHFLOWER_SEEDS
            && item != Items.FLINT_AND_STEEL;
      }
   }

   private static Stream<ItemStack> getStream() {
      return Stream.concat(Access.getInventoryItems(mc.player.getInventory()).stream(), armorItems().stream());
   }

   private static List<ItemStack> armorItems() {
      return List.of(
         mc.player.getInventory().getItem(36),
         mc.player.getInventory().getItem(37),
         mc.player.getInventory().getItem(38),
         mc.player.getInventory().getItem(39)
      );
   }

   private static float maxInventoryScore(Predicate<ItemStack> predicate, ToDoubleFunction<ItemStack> score) {
      return (float)getStream().filter(predicate).mapToDouble(score).max().orElse(0.0);
   }

   private static int countOf(Item item) {
      return getStream().filter(stack -> stack.getItem() == item).mapToInt(ItemStack::getCount).sum();
   }

   private static int containerCount(Item item) {
      int total = 0;

      for (Slot slot : mc.player.containerMenu.slots) {
         if (slot.container != mc.player.getInventory() && slot.getItem().getItem() == item) {
            total += slot.getItem().getCount();
         }
      }

      return total;
   }

   private static InventoryCleaner getInvManager() {
      return (InventoryCleaner)Nilore.getInstance().getModuleManager().getModule(InventoryCleaner.class);
   }

   private static ItemStack bestContainerStack(Predicate<ItemStack> predicate, ToDoubleFunction<ItemStack> score) {
      ItemStack best = null;
      double bestScore = Double.NEGATIVE_INFINITY;

      for (Slot slot : mc.player.containerMenu.slots) {
         if (slot.container != mc.player.getInventory()) {
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty() && predicate.test(stack)) {
               double value = score.applyAsDouble(stack);
               if (value > bestScore) {
                  bestScore = value;
                  best = stack;
               }
            }
         }
      }

      return best;
   }

   private static ItemStack bestStack(Predicate<ItemStack> predicate, ToDoubleFunction<ItemStack> score) {
      ItemStack best = null;
      double bestScore = Double.NEGATIVE_INFINITY;

      for (ItemStack stack : Access.getInventoryItems(mc.player.getInventory())) {
         if (!stack.isEmpty() && predicate.test(stack)) {
            double value = score.applyAsDouble(stack);
            if (value > bestScore) {
               bestScore = value;
               best = stack;
            }
         }
      }

      return best;
   }

   private static int findContainerSlot(ItemStack stack) {
      if (stack != null) {
         for (Slot slot : mc.player.containerMenu.slots) {
            if (slot.container != mc.player.getInventory() && !slot.getItem().isEmpty() && slot.getItem().equals(stack)) {
               return slot.index;
            }
         }
      }

      return -1;
   }

   private static int findContainerSlot(Item item) {
      if (item == null) {
         return -1;
      }

      for (Slot slot : mc.player.containerMenu.slots) {
         if (slot.container != mc.player.getInventory() && !slot.getItem().isEmpty() && slot.getItem().getItem().equals(item)) {
            return slot.index;
         }
      }

      return -1;
   }

   private static int findContainerOrHotbarSlot(Item item) {
      int slot = findContainerSlot(item);
      if (slot != -1) {
         return slot;
      }

      int index = firstSlotOf(item);
      return index == -1 ? -1 : containerSlot(index);
   }

   private static int firstSlotOf(Item item) {
      List<ItemStack> items = Access.getInventoryItems(mc.player.getInventory());
      for (int i = 0; i < items.size(); i++) {
         if (!items.get(i).isEmpty() && items.get(i).getItem() == item) {
            return i;
         }
      }

      return -1;
   }

   private static int indexOf(ItemStack stack) {
      if (stack != null) {
         List<ItemStack> items = Access.getInventoryItems(mc.player.getInventory());
         for (int i = 0; i < items.size(); i++) {
            if (items.get(i) == stack) {
               return i;
            }
         }
      }

      return -1;
   }

   private static ItemStack inventoryItem(int index) {
      List<ItemStack> items = Access.getInventoryItems(mc.player.getInventory());
      return index >= 0 && index < items.size() ? items.get(index) : ItemStack.EMPTY;
   }

   private static int containerSlot(int index) {
      if (index < 0) {
         return -1;
      }

      int size = mc.player.containerMenu.slots.size();
      return index < 9 ? size - 9 + index : size - 45 + index;
   }

   private static int slotOf(FloatValue value) {
      return (int)(value.getCurrentValue() - 1.0F);
   }

   private static int findEmptySlot() {
      for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
         if (i != 8 && mc.player.getInventory().getItem(i).isEmpty()) {
            return i;
         }
      }

      return -1;
   }

   private static boolean swapSlot(int syncId, int slot, int hotbar) {
      if (mc.gameMode != null && mc.player != null && hotbar >= 0 && hotbar <= 8) {
         clickSlot(syncId, slot, hotbar, ClickType.SWAP);
         if (mc.player.containerMenu == null) {
            return false;
         }

         Slot target = mc.player.containerMenu.getSlot(slot);
         if (target != null && !target.getItem().isEmpty()) {
            clickSlot(syncId, slot, 0, ClickType.QUICK_MOVE);
         }

         return true;
      } else {
         return false;
      }
   }

   private static float armorScore(ItemStack stack) {
      if (stack != null && !stack.isEmpty()) {
         float score = 0.0F;
         if (InventoryUtils.isArmor(stack)) {
            score += InventoryUtils.getArmorValue(stack);
         }

         score += EnchantmentUtils.computeInt(Enchantments.PROTECTION, stack);
         return score;
      } else {
         return 0.0F;
      }
   }

   private static float wornArmorScore(EquipmentSlot slot) {
      ItemStack stack = mc.player.getItemBySlot(slot);
      return stack.isEmpty() ? 0.0F : armorScore(stack);
   }

   private static float bestArmorScoreIn(EquipmentSlot slot) {
      return (float)getStream()
         .filter(stack -> InventoryUtils.isArmor(stack) && armorSlotOf(stack) == slot)
         .mapToDouble(ChestStealer::armorScore)
         .max()
         .orElse(0.0);
   }

   private static EquipmentSlot armorSlotOf(ItemStack stack) {
      Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
      return equippable == null ? null : equippable.slot();
   }

   private static float bowScore(InventoryCleaner invManager, ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return 0.0F;
      } else if (stack.getItem() instanceof CrossbowItem) {
         return InventoryCleaner.crossbowScore(stack);
      } else if (!(stack.getItem() instanceof BowItem)) {
         return 0.0F;
      } else if (invManager.preferBow.isCurrentMode("Power Bow")) {
         return InventoryCleaner.powerBowScore(stack);
      } else {
         return invManager.preferBow.isCurrentMode("Punch Bow")
            ? InventoryCleaner.punchBowScore(stack)
            : Math.max(InventoryCleaner.powerBowScore(stack), InventoryCleaner.punchBowScore(stack));
      }
   }

   private static boolean isSplittable(ItemStack stack) {
      return !stack.isEmpty() && stack.getCount() < stack.getMaxStackSize();
   }

   private static boolean isBetterStack(ItemStack stack, ItemStack other) {
      return other.isEmpty() || other.getItem() != stack.getItem() || stack.getCount() > other.getCount();
   }

   public BlockHitResult raycastHit() {
      if (mc.player != null && mc.level != null) {
         Rotation currentRotation = RotationManager.getCurrentRotation();
         Vec3 cameraPos = mc.player.getEyePosition(1.0F);
         Vec3 lookVec = mc.player.getViewVector(1.0F);
         if (currentRotation != null) {
            float yawCos = (float)Math.cos(-currentRotation.getYaw() * (float)(Math.PI / 180.0));
            float yawSin = (float)Math.sin(-currentRotation.getYaw() * (float)(Math.PI / 180.0));
            float pitchCos = (float)Math.cos(currentRotation.getPitch() * (float)(Math.PI / 180.0));
            float pitchSin = (float)Math.sin(currentRotation.getPitch() * (float)(Math.PI / 180.0));
            lookVec = new Vec3(yawSin * pitchCos, -pitchSin, yawCos * pitchCos);
         }

         Vec3 step = lookVec.scale(0.1);

         for (int i = 0; i <= 45; i++) {
            BlockPos pos = new BlockPos((int)Math.floor(cameraPos.x), (int)Math.floor(cameraPos.y), (int)Math.floor(cameraPos.z));
            var block = mc.level.getBlockState(pos).getBlock();
            if ((block instanceof ChestBlock || block instanceof EnderChestBlock || block instanceof ShulkerBoxBlock)
               && cameraPos.x >= pos.getX() + 0.1
               && cameraPos.x <= pos.getX() + 0.9
               && cameraPos.y >= pos.getY() + 0.1
               && cameraPos.y <= pos.getY() + 0.9
               && cameraPos.z >= pos.getZ() + 0.1
               && cameraPos.z <= pos.getZ() + 0.9) {
               return BlockLookUtils.raycast(mc.player.getYRot(), mc.player.getXRot());
            }

            cameraPos = cameraPos.add(step);
         }

         return null;
      } else {
         return null;
      }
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

   private record Entry(int sourceSlot, int targetSlot, Mode type, ItemStack stack) {
   }

   private enum Mode {
      MOVE_TO_INVENTORY,
      MOVE_TO_OFFHAND,
      QUICK_MOVE,
      SWAP_TO_HOTBAR
   }
}
