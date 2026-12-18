package tech.nilore.modules.impl.misc;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventPacket;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.combat.Aura;
import tech.nilore.modules.impl.move.Scaffold;
import tech.nilore.ui.ClickGUI;
import tech.nilore.ui.notification.Notification;
import tech.nilore.ui.notification.NotificationLevel;
import tech.nilore.utils.InventoryUtils;
import tech.nilore.utils.MoveUtils;
import tech.nilore.utils.NetworkUtils;
import tech.nilore.utils.TimeHelper;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PlayerHeadItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.WritableBookItem;
import net.minecraft.world.item.WrittenBookItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import org.apache.commons.lang3.tuple.Pair;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.utils.EnchantmentUtils;

@ModuleInfo(
   name = "InventoryManager",
   description = "Automatically manage your inventory",
   category = Category.MISC
)
public class InventoryCleaner extends Module {
   private static final TimeHelper timer = new TimeHelper();
   private int actionCooldown = 999;
   private final FloatValue delay = ValueBuilder.create(this, "Delay (ms)")
      .setDefaultFloatValue(110.0F)
      .setFloatStep(10.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(500.0F)
      .build()
      .getFloatValue();
   ModeValue offhandItems = ValueBuilder.create(this, "Offhand Items")
      .setModes("None", "Golden Apple", "Projectile", "Fishing Rod", "Block")
      .build()
      .getModeValue();
   BooleanValue autoArmor = ValueBuilder.create(this, "Auto Armor").setDefaultBooleanValue(true).build().getBooleanValue();
   BooleanValue inventoryOnly = ValueBuilder.create(this, "Inventory Only").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue pauseOnKillAura = ValueBuilder.create(this, "Pause On KillAura").setDefaultBooleanValue(true).build().getBooleanValue();
   BooleanValue switchSword = ValueBuilder.create(this, "Switch Sword").setDefaultBooleanValue(true).build().getBooleanValue();
   FloatValue swordSlot = ValueBuilder.create(this, "Sword Slot")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(9.0F)
      .setVisibility(() -> this.switchSword.getCurrentValue())
      .build()
      .getFloatValue();
   BooleanValue switchBlock = ValueBuilder.create(this, "Switch Block")
      .setVisibility(() -> !this.offhandItems.isCurrentMode("Block"))
      .setDefaultBooleanValue(true)
      .build()
      .getBooleanValue();
   FloatValue blockSlot = ValueBuilder.create(this, "Block Slot")
      .setDefaultFloatValue(2.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(9.0F)
      .setVisibility(() -> this.switchBlock.getCurrentValue() && !this.offhandItems.isCurrentMode("Block"))
      .build()
      .getFloatValue();
   FloatValue maxBlockSize = ValueBuilder.create(this, "Max Block Size")
      .setDefaultFloatValue(256.0F)
      .setFloatStep(64.0F)
      .setMinFloatValue(64.0F)
      .setMaxFloatValue(512.0F)
      .setVisibility(() -> this.switchBlock.getCurrentValue())
      .build()
      .getFloatValue();
   BooleanValue switchPickaxe = ValueBuilder.create(this, "Switch Pickaxe").setDefaultBooleanValue(true).build().getBooleanValue();
   FloatValue pickaxeSlot = ValueBuilder.create(this, "Pickaxe Slot")
      .setDefaultFloatValue(3.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(9.0F)
      .setVisibility(() -> this.switchPickaxe.getCurrentValue())
      .build()
      .getFloatValue();
   BooleanValue switchAxe = ValueBuilder.create(this, "Switch Axe").setDefaultBooleanValue(true).build().getBooleanValue();
   FloatValue axeSlot = ValueBuilder.create(this, "Axe Slot")
      .setDefaultFloatValue(4.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(9.0F)
      .setVisibility(() -> this.switchAxe.getCurrentValue())
      .build()
      .getFloatValue();
   BooleanValue switchBow = ValueBuilder.create(this, "Switch Bow or Crossbow").setDefaultBooleanValue(true).build().getBooleanValue();
   FloatValue bowSlot = ValueBuilder.create(this, "Bow Slot")
      .setDefaultFloatValue(5.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(9.0F)
      .setVisibility(() -> this.switchBow.getCurrentValue())
      .build()
      .getFloatValue();
   ModeValue preferBow = ValueBuilder.create(this, "Bow Priority")
      .setModes("Crossbow", "Power Bow", "Punch Bow")
      .setVisibility(() -> this.switchBow.getCurrentValue())
      .build()
      .getModeValue();
   FloatValue maxArrowSize = ValueBuilder.create(this, "Max Arrow Size")
      .setDefaultFloatValue(256.0F)
      .setFloatStep(64.0F)
      .setMinFloatValue(64.0F)
      .setMaxFloatValue(512.0F)
      .setVisibility(() -> this.switchBow.getCurrentValue())
      .build()
      .getFloatValue();
   BooleanValue switchWaterBucket = ValueBuilder.create(this, "Switch Water Bucket").setDefaultBooleanValue(true).build().getBooleanValue();
   FloatValue waterBucketSlot = ValueBuilder.create(this, "Water Bucket Slot")
      .setDefaultFloatValue(6.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(9.0F)
      .setVisibility(() -> this.switchWaterBucket.getCurrentValue())
      .build()
      .getFloatValue();
   BooleanValue switchEnderPearl = ValueBuilder.create(this, "Switch Ender Pearl").setDefaultBooleanValue(true).build().getBooleanValue();
   FloatValue enderPearlSlot = ValueBuilder.create(this, "Ender Pearl Slot")
      .setDefaultFloatValue(7.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(9.0F)
      .setVisibility(() -> this.switchEnderPearl.getCurrentValue())
      .build()
      .getFloatValue();
   BooleanValue switchFireball = ValueBuilder.create(this, "Switch Fireball").setDefaultBooleanValue(true).build().getBooleanValue();
   FloatValue fireballSlot = ValueBuilder.create(this, "Fireball Slot")
      .setDefaultFloatValue(8.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(9.0F)
      .setVisibility(() -> this.switchFireball.getCurrentValue())
      .build()
      .getFloatValue();
   BooleanValue switchGoldenApple = ValueBuilder.create(this, "Switch Golden Apple")
      .setVisibility(() -> !this.offhandItems.isCurrentMode("Golden Apple"))
      .setDefaultBooleanValue(true)
      .build()
      .getBooleanValue();
   FloatValue goldenAppleSlot = ValueBuilder.create(this, "Golden Apple Slot")
      .setDefaultFloatValue(9.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(9.0F)
      .setVisibility(() -> this.switchGoldenApple.getCurrentValue() && !this.offhandItems.isCurrentMode("Golden Apple"))
      .build()
      .getFloatValue();
   BooleanValue throwItems = ValueBuilder.create(this, "Throw Items").setDefaultBooleanValue(true).build().getBooleanValue();
   FloatValue waterBucketCount = ValueBuilder.create(this, "Keep Water Buckets")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(5.0F)
      .setVisibility(() -> this.throwItems.getCurrentValue())
      .build()
      .getFloatValue();
   FloatValue lavaBucketCount = ValueBuilder.create(this, "Keep Lava Buckets")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(5.0F)
      .setVisibility(() -> this.throwItems.getCurrentValue())
      .build()
      .getFloatValue();
   BooleanValue keepProjectile = ValueBuilder.create(this, "Keep Eggs & Snowballs").setDefaultBooleanValue(true).build().getBooleanValue();
   BooleanValue switchProjectile = ValueBuilder.create(this, "Switch Eggs & Snowballs")
      .setDefaultBooleanValue(false)
      .setVisibility(() -> this.keepProjectile.getCurrentValue() && !this.offhandItems.isCurrentMode("Projectile"))
      .build()
      .getBooleanValue();
   FloatValue projectileSlot = ValueBuilder.create(this, "Eggs & Snowballs Slot")
      .setDefaultFloatValue(9.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(9.0F)
      .setVisibility(() -> this.switchProjectile.getCurrentValue() && this.keepProjectile.getCurrentValue() && !this.offhandItems.isCurrentMode("Projectile"))
      .build()
      .getFloatValue();
   FloatValue maxProjectileSize = ValueBuilder.create(this, "Max Eggs & Snowballs Size")
      .setDefaultFloatValue(64.0F)
      .setFloatStep(16.0F)
      .setMinFloatValue(16.0F)
      .setMaxFloatValue(256.0F)
      .setVisibility(() -> this.keepProjectile.getCurrentValue())
      .build()
      .getFloatValue();
   BooleanValue switchRod = ValueBuilder.create(this, "Switch Rod")
      .setVisibility(() -> !this.offhandItems.isCurrentMode("Fishing Rod"))
      .setDefaultBooleanValue(false)
      .build()
      .getBooleanValue();
   FloatValue rodSlot = ValueBuilder.create(this, "Rod Slot")
      .setDefaultFloatValue(9.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(9.0F)
      .setVisibility(() -> this.switchRod.getCurrentValue() && !this.offhandItems.isCurrentMode("Fishing Rod"))
      .build()
      .getFloatValue();
   int noMoveTicks = 0;
   private static final EquipmentSlot[] ARMOR_SLOTS = new EquipmentSlot[]{
      EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD
   };
   private boolean clickOffHand = false;
   private boolean inventoryOpen = false;

   public static int getMaxBlockSize() {
      return (int)((InventoryCleaner)Nilore.getInstance().getModuleManager().getModule(InventoryCleaner.class)).maxBlockSize.getCurrentValue();
   }

   public static boolean shouldKeepProjectile() {
      return ((InventoryCleaner)Nilore.getInstance().getModuleManager().getModule(InventoryCleaner.class)).keepProjectile.getCurrentValue();
   }

   public static int getMaxProjectileSize() {
      return (int)((InventoryCleaner)Nilore.getInstance().getModuleManager().getModule(InventoryCleaner.class)).maxProjectileSize.getCurrentValue();
   }

   public static int getMaxArrowSize() {
      return (int)((InventoryCleaner)Nilore.getInstance().getModuleManager().getModule(InventoryCleaner.class)).maxArrowSize.getCurrentValue();
   }

   public static int getWaterBucketCount() {
      return (int)((InventoryCleaner)Nilore.getInstance().getModuleManager().getModule(InventoryCleaner.class)).waterBucketCount.getCurrentValue();
   }

   public static int getLavaBucketCount() {
      return (int)((InventoryCleaner)Nilore.getInstance().getModuleManager().getModule(InventoryCleaner.class)).lavaBucketCount.getCurrentValue();
   }

   FloatValue keepCobweb = ValueBuilder.create(this, "Keep Cobweb")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(10.0F)
      .setVisibility(() -> this.throwItems.getCurrentValue())
      .build()
      .getFloatValue();

   public boolean isItemUseful(ItemStack stack) {
      if (stack.isEmpty()) {
         return false;
      } else if (InventoryUtils.isGodItem(stack)) {
         return true;
      } else if (stack.getDisplayName().getString().contains("点击使用")) {
         return true;
      } else if (InventoryUtils.isArmor(stack)) {
         EquipmentSlot armorSlot = InventoryUtils.getEquipmentSlot(stack);
         float protection = InventoryUtils.getProtection(stack);
         if (InventoryUtils.getCurrentArmorScore(armorSlot) >= protection) {
            return false;
         } else {
            float bestArmor = InventoryUtils.getBestArmorScore(armorSlot);
            return !(protection < bestArmor);
         }
      } else if (InventoryUtils.isSword(stack)) {
         return InventoryUtils.getBestSword() == stack;
      } else if (InventoryUtils.isPickaxe(stack)) {
         return InventoryUtils.getBestPickaxe() == stack;
      } else if (InventoryUtils.isAxe(stack) && !InventoryUtils.isSharpnessAxe(stack)) {
         return InventoryUtils.getBestAxe() == stack;
      } else if (InventoryUtils.isShovel(stack)) {
         return InventoryUtils.getBestShovel() == stack;
      } else if (stack.getItem() instanceof CrossbowItem) {
         return InventoryUtils.getBestCrossbow() == stack;
      } else if (stack.getItem() instanceof BowItem && InventoryUtils.isPunchBow(stack)) {
         return InventoryUtils.getBestPunchBow() == stack;
      } else if (stack.getItem() instanceof BowItem && InventoryUtils.isPowerBow(stack)) {
         return InventoryUtils.getBestPowerBow() == stack;
      } else if (stack.getItem() instanceof BowItem && InventoryUtils.getItemCount(Items.BOW) > 1) {
         return false;
      } else if (stack.getItem() == Items.WATER_BUCKET && InventoryUtils.getItemCount(Items.WATER_BUCKET) > getWaterBucketCount()) {
         return false;
      } else if (stack.getItem() == Items.LAVA_BUCKET && InventoryUtils.getItemCount(Items.LAVA_BUCKET) > getLavaBucketCount()) {
         return false;
      } else if (stack.getItem() instanceof FishingRodItem && InventoryUtils.getItemCount(Items.FISHING_ROD) > 1) {
         return false;
      } else if ((stack.getItem() == Items.SNOWBALL || stack.getItem() == Items.EGG) && !shouldKeepProjectile()) {
         return false;
      } else {
         return InventoryUtils.isPlantableSeed(stack) ? false : InventoryUtils.isCommonItemUseful(stack);
      }
   }

   @EventTarget
   public void onPacket(EventPacket e) {
      if (e.getType() == EventType.SEND) {
         if (e.getPacket() instanceof ServerboundContainerClosePacket) {
            this.inventoryOpen = false;
         }

         if (this.inventoryOpen && !this.inventoryOnly.getCurrentValue()) {
            if (e.getPacket() instanceof ServerboundMovePlayerPacket) {
               if (MoveUtils.isMoving()) {
                  mc.getConnection().send(new ServerboundContainerClosePacket(mc.player.inventoryMenu.containerId));
               }
            } else if (e.getPacket() instanceof ServerboundUseItemOnPacket
               || e.getPacket() instanceof ServerboundUseItemPacket
               || e.getPacket() instanceof ServerboundInteractPacket
               || e.getPacket() instanceof ServerboundPlayerActionPacket) {
               mc.getConnection().send(new ServerboundContainerClosePacket(mc.player.inventoryMenu.containerId));
            }
         }
      }
   }

   private boolean checkConfig() {
      List<Pair<BooleanValue, FloatValue>> pairs = new ArrayList<>();
      if (!this.keepProjectile.getCurrentValue()) {
         this.switchProjectile.setCurrentValue(false);
      }

      pairs.add(Pair.of(this.switchSword, this.swordSlot));
      pairs.add(Pair.of(this.switchPickaxe, this.pickaxeSlot));
      pairs.add(Pair.of(this.switchAxe, this.axeSlot));
      pairs.add(Pair.of(this.switchBow, this.bowSlot));
      pairs.add(Pair.of(this.switchWaterBucket, this.waterBucketSlot));
      pairs.add(Pair.of(this.switchEnderPearl, this.enderPearlSlot));
      pairs.add(Pair.of(this.switchFireball, this.fireballSlot));
      if (!this.offhandItems.isCurrentMode("Golden Apple")) {
         pairs.add(Pair.of(this.switchGoldenApple, this.goldenAppleSlot));
      }

      if (!this.offhandItems.isCurrentMode("Projectile")) {
         pairs.add(Pair.of(this.switchProjectile, this.projectileSlot));
      }

      if (!this.offhandItems.isCurrentMode("Fishing Rod")) {
         pairs.add(Pair.of(this.switchRod, this.rodSlot));
      }

      if (!this.offhandItems.isCurrentMode("Block")) {
         pairs.add(Pair.of(this.switchBlock, this.blockSlot));
      }

      Set<Integer> usedSlot = new HashSet<>();

      for (Pair<BooleanValue, FloatValue> pair : pairs) {
         if (((BooleanValue)pair.getKey()).getCurrentValue()) {
            int targetSlot = (int)(((FloatValue)pair.getValue()).getCurrentValue() - 1.0F);
            if (usedSlot.contains(targetSlot)) {
               return false;
            }

            usedSlot.add(targetSlot);
         }
      }

      return true;
   }

   public boolean shouldPauseForAction() {
      if (mc.player == null) {
         return true;
      }

      if (InventoryUtils.shouldDisableFeatures()) {
         return true;
      }

      if (ChestStealer.isWorking()) {
         return true;
      }

      if (Nilore.getInstance().getModuleManager().getModule(Scaffold.class).isEnabled()) {
         return true;
      }

      if (mc.player.isUsingItem()) {
         return true;
      }

      if (this.pauseOnKillAura.getCurrentValue() && Aura.target != null) {
         return true;
      }

      return this.inventoryOnly.getCurrentValue() && !(mc.screen instanceof InventoryScreen);
   }

   private void click(int slotId, int button, ClickType clickType) {
      if (!this.inventoryOnly.getCurrentValue() && mc.player.isSprinting()) {
         return;
      }

      mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, slotId, button, clickType, mc.player);
   }

   public static void appendSilentClose(int containerId) {
      if (mc.player == null || mc.screen != null || mc.getConnection() == null) {
         return;
      }

      InventoryCleaner inventory = (InventoryCleaner)Nilore.getInstance().getModuleManager().getModule(InventoryCleaner.class);
      if (!inventory.isEnabled() || inventory.inventoryOnly.getCurrentValue()) {
         return;
      }

      NetworkUtils.sendPacketNoEvent(new ServerboundContainerClosePacket(containerId));
      inventory.inventoryOpen = false;
      inventory.actionCooldown = 0;
   }

   @EventTarget
   public void onMotionEnd(EventMotion e) {
      if (e.getType() != EventType.POST || mc.player == null) {
         return;
      }

      if (this.inventoryOpen) {
         this.inventoryOpen = false;
         this.actionCooldown = 0;
      } else {
         this.actionCooldown++;
      }
   }

   @EventTarget
   public void onMotion(EventMotion e) {
      if (e.getType() == EventType.PRE) {
         if (!(mc.screen instanceof ClickGUI) && !this.checkConfig()) {
            Notification notification = new Notification(
               NotificationLevel.ERROR, "Duplicate slot config in Inventory Manager! Please check your config!", 8000L
            );
            Nilore.getInstance().getNotificationManager().addNotification(notification);
            this.toggle();
            return;
         }

         if (InventoryUtils.shouldDisableFeatures()) {
            return;
         }

         if (MoveUtils.isMoving()) {
            this.noMoveTicks = 0;
         } else {
            this.noMoveTicks++;
         }

         if (this.shouldPauseForAction()) {
            this.clickOffHand = false;
            return;
         }

         if (mc.screen instanceof AbstractContainerScreen container && container.getMenu().containerId != mc.player.inventoryMenu.containerId) {
            return;
         }

         if (!this.inventoryOnly.getCurrentValue() && mc.player.isSprinting()) {
            return;
         }

         if (this.autoArmor.getCurrentValue()) {
            for (int i = 0; i < ARMOR_SLOTS.length; i++) {
               ItemStack stack = mc.player.getItemBySlot(ARMOR_SLOTS[i]);
               if (InventoryUtils.isArmor(stack)) {
                  EquipmentSlot armorSlot = InventoryUtils.getEquipmentSlot(stack);
                  if (!stack.isEmpty()
                     && timer.delay(this.delay.getCurrentValue())
                     && InventoryUtils.getBestArmorScore(armorSlot) > InventoryUtils.getProtection(stack)) {
                     this.click(4 + (4 - i), 1, ClickType.THROW);
                     this.inventoryOpen = true;
                     timer.reset();
                  }
               }
            }

            for (int ix = 0; ix < Inventory.INVENTORY_SIZE; ix++) {
               ItemStack stack = mc.player.getInventory().getItem(ix);
               if (!stack.isEmpty() && InventoryUtils.isArmor(stack)) {
                  EquipmentSlot armorSlot = InventoryUtils.getEquipmentSlot(stack);
                  float currentItemScore = InventoryUtils.getProtection(stack);
                  boolean isBestItem = InventoryUtils.getBestArmorScore(armorSlot) == currentItemScore;
                  boolean isBetterItem = InventoryUtils.getCurrentArmorScore(armorSlot) < currentItemScore;
                  if (isBestItem && isBetterItem && timer.delay(this.delay.getCurrentValue())) {
                     if (ix < 9) {
                        this.click(ix + 36, 0, ClickType.QUICK_MOVE);
                     } else {
                        this.click(ix, 0, ClickType.QUICK_MOVE);
                     }

                     this.inventoryOpen = true;
                     timer.reset();
                  }
               }
            }
         }

         if (this.clickOffHand && timer.delay(this.delay.getCurrentValue())) {
            this.click(45, 0, ClickType.PICKUP);
            this.inventoryOpen = true;
            this.clickOffHand = false;
            timer.reset();
         }

         if (this.offhandItems.isCurrentMode("Golden Apple")) {
            ItemStack offHand = mc.player.getItemBySlot(EquipmentSlot.OFFHAND);
            int slot = InventoryUtils.getItemSlot(Items.GOLDEN_APPLE);
            if (slot != -1 && timer.delay(this.delay.getCurrentValue())) {
               if (offHand.getItem() == Items.GOLDEN_APPLE) {
                  ItemStack goldenAppleStack = mc.player.getInventory().getItem(slot);
                  if (offHand.getCount() + goldenAppleStack.getCount() <= 64) {
                     if (slot < 9) {
                        this.click(slot + 36, 0, ClickType.PICKUP);
                     } else {
                        this.click(slot, 0, ClickType.PICKUP);
                     }

                     this.inventoryOpen = true;
                     this.clickOffHand = true;
                     timer.reset();
                  }
               } else {
                  this.swapOffHand(slot);
               }
            }
         } else if (this.offhandItems.isCurrentMode("Projectile")) {
            ItemStack offHand = mc.player.getItemBySlot(EquipmentSlot.OFFHAND);
            ItemStack bestProjectile = InventoryUtils.getBestProjectile();
            if (bestProjectile != null) {
               int slot = InventoryUtils.getItemStackSlot(bestProjectile);
               boolean shouldSwap = false;
               if (offHand.getItem() != Items.EGG && offHand.getItem() != Items.SNOWBALL) {
                  shouldSwap = true;
               } else if (offHand.getCount() < bestProjectile.getCount()) {
                  shouldSwap = true;
               }

               if (shouldSwap && slot != -1 && timer.delay(this.delay.getCurrentValue())) {
                  this.swapOffHand(slot);
               }
            }
         } else if (this.offhandItems.isCurrentMode("Fishing Rod")) {
            ItemStack offHand = mc.player.getItemBySlot(EquipmentSlot.OFFHAND);
            int slotx = InventoryUtils.getItemSlot(Items.FISHING_ROD);
            if (slotx != -1 && timer.delay(this.delay.getCurrentValue()) && offHand.getItem() != Items.FISHING_ROD) {
               this.swapOffHand(slotx);
            }
         } else if (this.offhandItems.isCurrentMode("Block")) {
            ItemStack offHand = mc.player.getItemBySlot(EquipmentSlot.OFFHAND);
            ItemStack bestBlock = InventoryUtils.getBestBlock();
            if (bestBlock != null) {
               int slotx = InventoryUtils.getItemStackSlot(bestBlock);
               boolean shouldSwapx = false;
               if (Scaffold.isValidStack(offHand)) {
                  if (offHand.getCount() < bestBlock.getCount()) {
                     shouldSwapx = true;
                  }
               } else {
                  shouldSwapx = true;
               }

               if (shouldSwapx && slotx != -1 && timer.delay(this.delay.getCurrentValue())) {
                  this.swapOffHand(slotx);
               }
            }
         }

         if (this.switchGoldenApple.getCurrentValue() && !this.offhandItems.isCurrentMode("Golden Apple")) {
            this.swapItem((int)(this.goldenAppleSlot.getCurrentValue() - 1.0F), Items.GOLDEN_APPLE);
         }

         if (this.switchBlock.getCurrentValue()) {
            int blockSlot = (int)(this.blockSlot.getCurrentValue() - 1.0F);
            ItemStack currentBlock = mc.player.getInventory().getItem(blockSlot);
            ItemStack bestBlock = InventoryUtils.getBestBlock();
            if (bestBlock != null
               && (bestBlock.getCount() > currentBlock.getCount() || !Scaffold.isValidStack(currentBlock))
               && !this.offhandItems.isCurrentMode("Block")) {
               this.swapItem(blockSlot, bestBlock);
            }

            if ((float)InventoryUtils.getBlockCountInInventory() > this.maxBlockSize.getCurrentValue()) {
               ItemStack worstBlock = InventoryUtils.getWorstBlock();
               this.throwItem(worstBlock);
            }
         }

         if (this.switchSword.getCurrentValue()) {
            int slotxx = (int)(this.swordSlot.getCurrentValue() - 1.0F);
            ItemStack currentSword = mc.player.getInventory().getItem(slotxx);
            ItemStack bestSword = InventoryUtils.getBestSword();
            ItemStack bestShapeAxe = InventoryUtils.getBestShapeAxe();
            if (InventoryUtils.getAxeDamage(bestShapeAxe) > InventoryUtils.getSwordDamage(bestSword)) {
               bestSword = bestShapeAxe;
            }

            if (bestSword != null) {
               float currentDamage = InventoryUtils.isSword(currentSword)
                  ? InventoryUtils.getSwordDamage(currentSword)
                  : InventoryUtils.getAxeDamage(currentSword);
               float bestWeaponDamage = InventoryUtils.isSword(bestSword)
                  ? InventoryUtils.getSwordDamage(bestSword)
                  : InventoryUtils.getAxeDamage(bestSword);
               if (bestWeaponDamage > currentDamage) {
                  this.swapItem(slotxx, bestSword);
               }
            }
         }

         if (this.switchPickaxe.getCurrentValue()) {
            int slotxxx = (int)(this.pickaxeSlot.getCurrentValue() - 1.0F);
            ItemStack bestPickaxe = InventoryUtils.getBestPickaxe();
            ItemStack currentPickaxe = mc.player.getInventory().getItem(slotxxx);
            if (bestPickaxe != null
               && InventoryUtils.isPickaxe(bestPickaxe)
               && (InventoryUtils.getToolScore(bestPickaxe) > InventoryUtils.getToolScore(currentPickaxe) || !InventoryUtils.isPickaxe(currentPickaxe))
               )
             {
               this.swapItem(slotxxx, bestPickaxe);
            }
         }

         if (this.switchAxe.getCurrentValue()) {
            int slotxxx = (int)(this.axeSlot.getCurrentValue() - 1.0F);
            ItemStack bestAxe = InventoryUtils.getBestAxe();
            ItemStack currentAxe = mc.player.getInventory().getItem(slotxxx);
            if (bestAxe != null
               && InventoryUtils.isAxe(bestAxe)
               && (InventoryUtils.getToolScore(bestAxe) > InventoryUtils.getToolScore(currentAxe) || !InventoryUtils.isAxe(currentAxe))) {
               this.swapItem(slotxxx, bestAxe);
            }
         }

         if (this.switchRod.getCurrentValue() && !this.offhandItems.isCurrentMode("Fishing Rod")) {
            int slotxxx = (int)(this.rodSlot.getCurrentValue() - 1.0F);
            ItemStack bestRod = InventoryUtils.getFishingRod();
            ItemStack currentRod = mc.player.getInventory().getItem(slotxxx);
            if (!(currentRod.getItem() instanceof FishingRodItem)) {
               this.swapItem(slotxxx, bestRod);
            }
         }

         if (this.switchBow.getCurrentValue()) {
            int slotxxx = (int)(this.bowSlot.getCurrentValue() - 1.0F);
            ItemStack currentBow = mc.player.getInventory().getItem(slotxxx);
            ItemStack bestBow;
            float bestBowScore;
            float currentBowScore;
            if (this.preferBow.isCurrentMode("Crossbow")) {
               bestBow = InventoryUtils.getBestCrossbow();
               bestBowScore = InventoryUtils.getCrossbowScore(bestBow);
               currentBowScore = InventoryUtils.getCrossbowScore(currentBow);
            } else if (this.preferBow.isCurrentMode("Power Bow")) {
               bestBow = InventoryUtils.getBestPowerBow();
               bestBowScore = InventoryUtils.getPowerBowScore(bestBow);
               currentBowScore = InventoryUtils.getPowerBowScore(currentBow);
            } else {
               bestBow = InventoryUtils.getBestPunchBow();
               bestBowScore = InventoryUtils.getPunchBowScore(bestBow);
               currentBowScore = InventoryUtils.getPunchBowScore(currentBow);
            }

            if (bestBow == null) {
               bestBow = InventoryUtils.getBestCrossbow();
               bestBowScore = InventoryUtils.getCrossbowScore(bestBow);
               currentBowScore = InventoryUtils.getCrossbowScore(currentBow);
            }

            if (bestBow == null) {
               bestBow = InventoryUtils.getBestPowerBow();
               bestBowScore = InventoryUtils.getPowerBowScore(bestBow);
               currentBowScore = InventoryUtils.getPowerBowScore(currentBow);
            }

            if (bestBow == null) {
               bestBow = InventoryUtils.getBestPunchBow();
               bestBowScore = InventoryUtils.getPunchBowScore(bestBow);
               currentBowScore = InventoryUtils.getPunchBowScore(currentBow);
            }

            if (bestBow != null && bestBowScore > currentBowScore) {
               this.swapItem(slotxxx, bestBow);
            }

            if ((float)InventoryUtils.getItemCount(Items.ARROW) > this.maxArrowSize.getCurrentValue()) {
               ItemStack worstArrow = InventoryUtils.getWorstArrow();
               this.throwItem(worstArrow);
            }
         }

         if (this.switchEnderPearl.getCurrentValue()) {
            this.swapItem((int)(this.enderPearlSlot.getCurrentValue() - 1.0F), Items.ENDER_PEARL);
         }

         if (this.switchWaterBucket.getCurrentValue()) {
            this.swapItem((int)(this.waterBucketSlot.getCurrentValue() - 1.0F), Items.WATER_BUCKET);
         }

         if (this.switchFireball.getCurrentValue()) {
            this.swapItem((int)(this.fireballSlot.getCurrentValue() - 1.0F), Items.FIRE_CHARGE);
         }

         if (this.keepProjectile.getCurrentValue()) {
            if ((float)(InventoryUtils.getItemCount(Items.EGG) + InventoryUtils.getItemCount(Items.SNOWBALL)) > this.maxProjectileSize.getCurrentValue()) {
               ItemStack worstProjectile = InventoryUtils.getWorstProjectile();
               this.throwItem(worstProjectile);
            }

            if (this.switchProjectile.getCurrentValue() && !this.offhandItems.isCurrentMode("Projectile")) {
               int projectileSlot = (int)(this.projectileSlot.getCurrentValue() - 1.0F);
               if (InventoryUtils.getItemCount(Items.EGG) > 0) {
                  this.swapItem(projectileSlot, Items.EGG);
               } else if (InventoryUtils.getItemCount(Items.SNOWBALL) > 0) {
                  this.swapItem(projectileSlot, Items.SNOWBALL);
               }
            }
         }

         if (this.throwItems.getCurrentValue()) {
            List<Integer> slots = IntStream.range(0, Inventory.INVENTORY_SIZE).boxed().collect(Collectors.toList());
            Collections.shuffle(slots);

            for (Integer slotxxxx : slots) {
               ItemStack stack = mc.player.getInventory().getItem(slotxxxx);
               if (!stack.isEmpty() && !this.isItemUseful(stack)) {
                  this.throwItem(stack);
               }
            }
         }
      }
   }

   private void swapOffHand(int slot) {
      if (slot < 9) {
         this.click(slot + 36, 40, ClickType.SWAP);
      } else {
         this.click(slot, 40, ClickType.SWAP);
      }

      this.inventoryOpen = true;
      timer.reset();
   }

   private void throwItem(ItemStack item) {
      if (InventoryUtils.isItemValid(item) && timer.delay(this.delay.getCurrentValue())) {
         int itemSlot = InventoryUtils.getItemStackSlot(item);
         if (itemSlot != -1) {
            if (itemSlot < 9) {
               this.click(itemSlot + 36, 1, ClickType.THROW);
            } else {
               this.click(itemSlot, 1, ClickType.THROW);
            }

            this.inventoryOpen = true;
            timer.reset();
         }
      }
   }

   private void swapItem(int targetSlot, ItemStack bestItem) {
      ItemStack currentSlot = mc.player.getInventory().getItem(targetSlot);
      if (InventoryUtils.isItemValid(currentSlot) && bestItem != currentSlot && timer.delay(this.delay.getCurrentValue())) {
         int bestItemSlot = InventoryUtils.getItemStackSlot(bestItem);
         if (bestItemSlot != -1) {
            if (bestItemSlot < 9) {
               this.click(bestItemSlot + 36, targetSlot, ClickType.SWAP);
            } else {
               this.click(bestItemSlot, targetSlot, ClickType.SWAP);
            }

            this.inventoryOpen = true;
            timer.reset();
         }
      }
   }

   private void swapItem(int targetSlot, Item item) {
      ItemStack currentSlot = mc.player.getInventory().getItem(targetSlot);
      if (InventoryUtils.isItemValid(currentSlot) && timer.delay(this.delay.getCurrentValue())) {
         int bestItemSlot = InventoryUtils.getItemSlot(item);
         if (bestItemSlot != -1) {
            ItemStack bestItemStack = mc.player.getInventory().getItem(bestItemSlot);
            if (currentSlot.getItem() != item || currentSlot.getItem() == item && currentSlot.getCount() < bestItemStack.getCount()) {
               if (bestItemSlot < 9) {
                  this.click(bestItemSlot + 36, targetSlot, ClickType.SWAP);
               } else {
                  this.click(bestItemSlot, targetSlot, ClickType.SWAP);
               }

               this.inventoryOpen = true;
               timer.reset();
            }
         }
      }
   }

   public Set<Integer> getSet() {
      HashSet<Integer> set = new HashSet<>();
      if (!this.isEnabled()) {
         return set;
      }

      addSlot(set, this.switchSword.getCurrentValue(), this.swordSlot);
      addSlot(set, this.switchBlock.getCurrentValue(), this.blockSlot);
      addSlot(set, this.switchPickaxe.getCurrentValue(), this.pickaxeSlot);
      addSlot(set, this.switchAxe.getCurrentValue(), this.axeSlot);
      addSlot(set, this.switchBow.getCurrentValue(), this.bowSlot);
      addSlot(set, this.switchWaterBucket.getCurrentValue(), this.waterBucketSlot);
      addSlot(set, this.switchEnderPearl.getCurrentValue(), this.enderPearlSlot);
      addSlot(set, this.switchFireball.getCurrentValue(), this.fireballSlot);
      addSlot(set, this.switchGoldenApple.getCurrentValue() && !this.offhandItems.isCurrentMode("Golden Apple"), this.goldenAppleSlot);
      addSlot(
         set,
         this.switchProjectile.getCurrentValue() && this.keepProjectile.getCurrentValue() && !this.offhandItems.isCurrentMode("Projectile"),
         this.projectileSlot
      );
      addSlot(set, this.switchRod.getCurrentValue() && !this.offhandItems.isCurrentMode("Fishing Rod"), this.rodSlot);
      return set;
   }

   private static void addSlot(Set<Integer> set, boolean enabled, FloatValue value) {
      if (enabled) {
         set.add((int)value.getCurrentValue() - 1);
      }
   }

   public boolean isValidEx() {
      return this.checkConfig();
   }

   public boolean isKeepProjectiles() {
      return this.keepProjectile.getCurrentValue();
   }

   public int getKeepWaterBuckets() {
      return (int)this.waterBucketCount.getCurrentValue();
   }

   public int getKeepLavaBuckets() {
      return (int)this.lavaBucketCount.getCurrentValue();
   }

   public int getKeepCobweb() {
      return (int)this.keepCobweb.getCurrentValue();
   }

   public int getMaxEggsSnowballs() {
      return (int)this.maxProjectileSize.getCurrentValue();
   }

   public boolean isValidSlotStack(ItemStack stack) {
      Item item = stack.getItem();
      if (stack.isEmpty() || item == Items.BOOK || item == Items.BOOKSHELF || item == Items.WRITABLE_BOOK) {
         return false;
      }

      if (isSpecialWeapon(stack)) {
         return true;
      }

      if (stack.getHoverName().getString().contains("点击使用")) {
         return false;
      }

      if (InventoryUtils.isArmor(stack)) {
         Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
         if (equippable == null) {
            return true;
         }

         float score = armorScore(stack);
         return equippedArmorScore(equippable.slot()) < score && !(score < bestArmorScoreOf(equippable.slot()));
      }

      if (InventoryUtils.isSword(stack)) {
         return bestStack(InventoryCleaner::isSwordStack, InventoryCleaner::weaponScore) == stack;
      }

      if (InventoryUtils.isPickaxe(stack)) {
         return bestStack(InventoryCleaner::isPickaxeStack, stack2 -> toolScore(stack2)) == stack;
      }

      if (item instanceof AxeItem && !isSharpAxe(stack)) {
         return bestStack(InventoryCleaner::isPlainAxe, stack2 -> toolScore(stack2)) == stack;
      }

      if (item instanceof ShovelItem) {
         return bestStack(InventoryCleaner::isShovel, stack2 -> toolScore(stack2)) == stack;
      }

      if (item instanceof HoeItem) {
         return false;
      }

      if (item instanceof CrossbowItem) {
         return bestStack(InventoryCleaner::isCrossbow, stack2 -> crossbowScore(stack2)) == stack;
      }

      if (item instanceof BowItem) {
         return isWorthBow(stack);
      }

      if ((item != Items.WATER_BUCKET || countOf(item) <= (int)this.waterBucketCount.getCurrentValue())
         && (item != Items.LAVA_BUCKET || countOf(item) <= (int)this.lavaBucketCount.getCurrentValue())
         && (item != Items.COBWEB || countOf(item) <= (int)this.keepCobweb.getCurrentValue())
         && (!(item instanceof FishingRodItem) || countOf(Items.FISHING_ROD) <= 1)) {
         if ((item == Items.SNOWBALL || item == Items.EGG) && !this.keepProjectile.getCurrentValue()) {
            return false;
         } else if (item == Items.TNT) {
            return true;
         } else {
            return !(item instanceof BlockItem blockItem
                  && (
                     blockItem.getBlock() instanceof SlabBlock
                        || blockItem.getBlock() instanceof FlowerBlock
                        || blockItem.getBlock() instanceof PressurePlateBlock
                        || blockItem.getBlock() instanceof StairBlock
                  ))
               && item != Items.PRISMARINE_SHARD
               && item != Items.GRAVEL
               && item != Items.FLINT
               && !(item instanceof WrittenBookItem)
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
      } else {
         return false;
      }
   }

   private static boolean isWorthBow(ItemStack stack) {
      if (isPlainStack(stack)) {
         if (punchBowScore(stack) > 10.0F && bestStack(InventoryCleaner::isBow, InventoryCleaner::punchBowScore) == stack) {
            return true;
         }

         if (powerBowScore(stack) > 10.0F && bestStack(InventoryCleaner::isBow, InventoryCleaner::powerBowScore) == stack) {
            return true;
         }

         if (bowWeightedScore(stack) > 10.0F && bestStack(InventoryCleaner::isBow, InventoryCleaner::bowWeightedScore) == stack) {
            return true;
         }
      }

      return countOf(Items.BOW) <= 1;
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

   private static int countOf(Item item) {
      return getStream().filter(stack -> stack.getItem() == item).mapToInt(ItemStack::getCount).sum();
   }

   private static ItemStack bestStack(Predicate<ItemStack> predicate, ToDoubleFunction<ItemStack> score) {
      return getStream().filter(predicate).max(Comparator.comparingDouble(score)).orElse(null);
   }

   private static float bestArmorScoreOf(EquipmentSlot slot) {
      return getStream()
         .filter(stack -> InventoryUtils.isArmor(stack) && armorSlotOf(stack) == slot)
         .map(InventoryCleaner::armorScore)
         .max(Float::compareTo)
         .orElse(0.0F);
   }

   private static float equippedArmorScore(EquipmentSlot slot) {
      ItemStack stack = mc.player.getItemBySlot(slot);
      return stack.isEmpty() ? 0.0F : armorScore(stack);
   }

   private static EquipmentSlot armorSlotOf(ItemStack stack) {
      Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
      return equippable == null ? null : equippable.slot();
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

   public static float weaponScore(ItemStack stack) {
      if (stack != null && !stack.isEmpty()) {
         float score = 0.0F;
         if (InventoryUtils.isSword(stack)) {
            score += attackDamage(stack);
         }

         int sharpness = EnchantmentUtils.computeInt(Enchantments.SHARPNESS, stack);
         if (sharpness > 0) {
            score += 1.25F * sharpness;
         }

         return score;
      } else {
         return 0.0F;
      }
   }

   public static float sharpAxeScore(ItemStack stack) {
      if (stack != null && !stack.isEmpty()) {
         float score = 0.0F;
         if (stack.getItem() instanceof AxeItem && isSharpAxe(stack)) {
            score += attackDamage(stack);
         }

         int sharpness = EnchantmentUtils.computeInt(Enchantments.SHARPNESS, stack);
         if (sharpness > 0) {
            score += 1.25F * sharpness;
         }

         return score;
      } else {
         return 0.0F;
      }
   }

   public static float attackDamage(ItemStack stack) {
      double base = mc.player.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
         ? mc.player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE)
         : 0.0;
      return (float)stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
         .compute(Attributes.ATTACK_DAMAGE, base, EquipmentSlot.MAINHAND);
   }

   public static int toolScore(ItemStack stack) {
      if (stack != null && !stack.isEmpty() && !isSpecialWeapon(stack) && !isSharpAxe(stack)) {
         float speed;
         if (InventoryUtils.isPickaxe(stack)) {
            speed = stack.getDestroySpeed(Blocks.STONE.defaultBlockState());
         } else if (stack.getItem() instanceof AxeItem) {
            speed = stack.getDestroySpeed(Blocks.OAK_LOG.defaultBlockState());
         } else if (stack.getItem() instanceof ShovelItem) {
            speed = stack.getDestroySpeed(Blocks.DIRT.defaultBlockState());
         } else {
            return 0;
         }

         int efficiency = EnchantmentUtils.computeInt(Enchantments.EFFICIENCY, stack);
         if (efficiency > 0) {
            speed += efficiency * 0.0075F;
         }

         return (int)(speed * 100.0F);
      } else {
         return 0;
      }
   }

   public static int crossbowScore(ItemStack stack) {
      if (stack != null && !stack.isEmpty() && stack.getItem() instanceof CrossbowItem) {
         int score = EnchantmentUtils.computeInt(Enchantments.QUICK_CHARGE, stack);
         score += EnchantmentUtils.computeInt(Enchantments.MULTISHOT, stack);
         score += EnchantmentUtils.computeInt(Enchantments.PIERCING, stack);
         return score * 100;
      } else {
         return 0;
      }
   }

   public static float powerBowScore(ItemStack stack) {
      if (stack != null && !stack.isEmpty() && stack.getItem() instanceof BowItem) {
         float score = 10.0F;
         score += EnchantmentUtils.computeInt(Enchantments.PUNCH, stack) / 10.0F;
         score += EnchantmentUtils.computeInt(Enchantments.INFINITY, stack);
         score += EnchantmentUtils.computeInt(Enchantments.FLAME, stack);
         score += EnchantmentUtils.computeInt(Enchantments.POWER, stack);
         return score + (float)stack.getDamageValue() / stack.getMaxDamage();
      } else {
         return 0.0F;
      }
   }

   public static float punchBowScore(ItemStack stack) {
      if (stack != null && !stack.isEmpty() && stack.getItem() instanceof BowItem) {
         float score = 10.0F;
         score += EnchantmentUtils.computeInt(Enchantments.PUNCH, stack);
         score += EnchantmentUtils.computeInt(Enchantments.INFINITY, stack);
         score += EnchantmentUtils.computeInt(Enchantments.FLAME, stack);
         score += EnchantmentUtils.computeInt(Enchantments.POWER, stack) / 10.0F;
         return score + (float)stack.getDamageValue() / stack.getMaxDamage();
      } else {
         return 0.0F;
      }
   }

   public static float bowWeightedScore(ItemStack stack) {
      if (stack != null && !stack.isEmpty() && stack.getItem() instanceof BowItem) {
         float score = 10.0F;
         score += EnchantmentUtils.computeInt(Enchantments.FLAME, stack) * 2.0F;
         score += EnchantmentUtils.computeInt(Enchantments.INFINITY, stack);
         score += EnchantmentUtils.computeInt(Enchantments.POWER, stack) / 10.0F;
         score += EnchantmentUtils.computeInt(Enchantments.PUNCH, stack) / 10.0F;
         return score + (float)stack.getDamageValue() / stack.getMaxDamage();
      } else {
         return 0.0F;
      }
   }

   public static boolean isSpecialWeapon(ItemStack stack) {
      if (stack.isEmpty()) {
         return false;
      }

      Item item = stack.getItem();
      return item instanceof AxeItem
            && item == Items.GOLDEN_AXE
            && EnchantmentUtils.computeInt(Enchantments.SHARPNESS, stack) > 100
         || item == Items.SLIME_BALL && EnchantmentUtils.computeInt(Enchantments.KNOCKBACK, stack) > 1
         || item == Items.TOTEM_OF_UNDYING
         || item == Items.END_CRYSTAL;
   }

   public static boolean isSharpAxe(ItemStack stack) {
      if (!stack.isEmpty() && stack.getItem() instanceof AxeItem) {
         int sharpness = EnchantmentUtils.computeInt(Enchantments.SHARPNESS, stack);
         return sharpness >= 8 && sharpness < 50;
      } else {
         return false;
      }
   }

   public static boolean isPlainStack(ItemStack stack) {
      if (!stack.isEmpty() && !(stack.getItem() instanceof PlayerHeadItem)) {
         String name = stack.getHoverName().getString();
         return !name.contains("Click")
            && !name.contains("Right")
            && !name.contains("点击")
            && !name.contains("Teleport")
            && !name.contains("使用")
            && !name.contains("传送")
            && !name.contains("再来");
      } else {
         return false;
      }
   }

   public static boolean isFullBlock(ItemStack stack) {
      if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem) {
         BlockGetter world = mc.level != null ? mc.level : EmptyBlockGetter.INSTANCE;
         return blockItem.getBlock().defaultBlockState().isCollisionShapeFullBlock(world, BlockPos.ZERO)
            && !Scaffold.invalidBlocks.contains(blockItem.getBlock())
            && isPlainStack(stack);
      } else {
         return false;
      }
   }

   public static boolean isNonTntBlock(ItemStack stack) {
      return !stack.isEmpty() && stack.getItem() instanceof BlockItem && !stack.getItem().equals(Items.TNT) && isFullBlock(stack);
   }

   public static boolean isPlaceableBlock(ItemStack stack) {
      return stack != null
         && !stack.isEmpty()
         && stack.getItem() instanceof BlockItem blockItem
         && (
            !blockItem.getBlock().defaultBlockState().isCollisionShapeFullBlock((BlockGetter)(mc.level != null ? mc.level : EmptyBlockGetter.INSTANCE), BlockPos.ZERO)
               || Scaffold.invalidBlocks.contains(blockItem.getBlock())
         );
   }

   public static boolean isSwordStack(ItemStack stack) {
      return InventoryUtils.isSword(stack);
   }

   public static boolean isPickaxeStack(ItemStack stack) {
      return InventoryUtils.isPickaxe(stack) && isPlainStack(stack);
   }

   public static boolean isPlainAxe(ItemStack stack) {
      return !stack.isEmpty() && stack.getItem() instanceof AxeItem && !isSharpAxe(stack) && isPlainStack(stack);
   }

   public static boolean isShovel(ItemStack stack) {
      return !stack.isEmpty() && stack.getItem() instanceof ShovelItem && isPlainStack(stack);
   }

   public static boolean isBow(ItemStack stack) {
      return !stack.isEmpty() && stack.getItem() instanceof BowItem && isPlainStack(stack);
   }

   public static boolean isCrossbow(ItemStack stack) {
      return !stack.isEmpty() && stack.getItem() instanceof CrossbowItem && isPlainStack(stack);
   }

   public static boolean isArrow(ItemStack stack) {
      return !stack.isEmpty() && stack.getItem() instanceof net.minecraft.world.item.ArrowItem && isPlainStack(stack);
   }

   public static boolean isFishingRod(ItemStack stack) {
      return !stack.isEmpty() && stack.getItem() instanceof FishingRodItem && isPlainStack(stack);
   }

   public static boolean isProjectileStack(ItemStack stack) {
      return !stack.isEmpty() && (stack.getItem() == Items.EGG || stack.getItem() == Items.SNOWBALL) && isPlainStack(stack);
   }

   public static double weaponContainerScore(ItemStack stack) {
      return stack == null ? 0.0 : weaponScore(stack);
   }

   public static double swordContainerScore(ItemStack stack) {
      return stack != null && InventoryUtils.isSword(stack) ? weaponScore(stack) : 0.0;
   }

   public static double sharpAxeContainerScore(ItemStack stack) {
      return stack == null ? 0.0 : sharpAxeScore(stack);
   }
}
