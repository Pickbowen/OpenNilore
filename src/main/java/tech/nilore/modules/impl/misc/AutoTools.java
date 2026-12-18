package tech.nilore.modules.impl.misc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.RedStoneOreBlock;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventAttack;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventPacket;
import tech.nilore.events.impl.EventUpdateHeldItem;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.AttackTracker;
import tech.nilore.utils.EnchantmentUtils;
import tech.nilore.utils.InventoryUtils;
import tech.nilore.utils.PacketUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;

@ModuleInfo(
   name = "AutoTools",
   description = "Automatically switches to the best tool for the job",
   category = Category.MISC
)
public class AutoTools extends Module {
   public final BooleanValue autoWeapon = ValueBuilder.create(this, "AutoWeapon").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue shieldBreak = ValueBuilder.create(this, "ShieldBreak").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue maceOnFall = ValueBuilder.create(this, "Mace on Fall").setDefaultBooleanValue(true).build().getBooleanValue();
   public final FloatValue maceFallDistance = ValueBuilder.create(this, "Mace Fall Distance")
      .setDefaultFloatValue(4.0F)
      .setMinFloatValue(2.0F)
      .setMaxFloatValue(10.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   public final BooleanValue checkGoldenAxe = ValueBuilder.create(this, "Check Golden Axe").setDefaultBooleanValue(true).build().getBooleanValue();
   public final BooleanValue spoofItem = ValueBuilder.create(this, "Spoof Item").setDefaultBooleanValue(true).build().getBooleanValue();
   public final FloatValue returnDelay = ValueBuilder.create(this, "Return Delay")
      .setDefaultFloatValue(2.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(10.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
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
   private int currentToolSlot = -1;
   private int returnDelayTicks;
   private int switchTicks;
   private boolean shieldBreakPerformed;
   private boolean shieldBreakPacketSent;
   private boolean miningToolSwitched;
   private BlockPos lastTarget;

   public void performActionEx() {
      if (this.autoWeapon.getCurrentValue() && mc.player != null && !isValidItemEx(mc.player.getMainHandItem())) {
         if (this.maceOnFall.getCurrentValue() && mc.player.fallDistance > this.maceFallDistance.getCurrentValue()) {
            int slot = this.computeMace();
            if (slot != -1) {
               mc.player.getInventory().setSelectedSlot(slot);
               return;
            }
         }

         int slot = this.computeIntEx();
         if (slot != -1) {
            mc.player.getInventory().setSelectedSlot(slot);
         }
      }
   }

   public int getMacePriority() {
      return this.maceOnFall.getCurrentValue()
            && mc.player != null
            && mc.player.getMainHandItem().getItem() instanceof MaceItem
            && MaceItem.canSmashAttack(mc.player)
         ? 1
         : 0;
   }

   private int computeMace() {
      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (!stack.isEmpty() && stack.getItem() instanceof MaceItem) {
            return i;
         }
      }

      return -1;
   }

   private int computeIntEx() {
      int best = -1;
      float bestDamage = -1.0F;

      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (!stack.isEmpty()) {
            float damage;
            if (InventoryUtils.isSword(stack)) {
               damage = InventoryUtils.getSwordDamage(stack);
            } else {
               if (!(stack.getItem() instanceof AxeItem) || isWeaponItem(stack) || !isSelectable(stack)) {
                  continue;
               }

               damage = this.computeFloat(stack);
            }

            if (damage > bestDamage) {
               bestDamage = damage;
               best = i;
            }
         }
      }

      return best;
   }

   private int computeIntAlt() {
      int best = -1;
      float bestDamage = 0.0F;

      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (stack.getItem() instanceof AxeItem) {
            float damage = this.computeFloat(stack);
            if (!(bestDamage > damage)) {
               bestDamage = damage;
               best = i;
            }
         }
      }

      return best;
   }

   private float computeFloat(ItemStack stack) {
      float damage = 0.0F;
      if (isSelectable(stack)) {
         double base = mc.player.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
            ? mc.player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE)
            : 0.0;
         damage = (float)stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
            .compute(Attributes.ATTACK_DAMAGE, base, EquipmentSlot.MAINHAND);
      }

      int sharpness = EnchantmentUtils.computeInt(Enchantments.SHARPNESS, stack);
      return sharpness > 0 ? damage + 1.25F * sharpness : damage;
   }

   @EventTarget
   public void onUpdateHeldItem(EventUpdateHeldItem e) {
      if (mc.player == null) {
         return;
      }

      boolean spoof = this.spoofItem.getCurrentValue() || this.switchBack.getCurrentValue() && this.silent.getCurrentValue();
      if (spoof && e.getHand() == InteractionHand.MAIN_HAND && this.previousSlot != -1) {
         ItemStack stack = mc.player.getInventory().getItem(this.previousSlot);
         if (!stack.isEmpty()) {
            e.setItem(stack);
         }
      }
   }

   @EventTarget
   public void onAttack(EventAttack event) {
      if (mc.player == null || mc.gameMode == null || event.getType() != EventType.PRE) {
         return;
      }

      if (this.shieldBreak.getCurrentValue()) {
         int slot = this.computeIntAlt();
         if (event.getTarget() instanceof Player player && isValidTarget(player) && slot != -1) {
            this.currentToolSlot = slot;
         }

         if (this.currentToolSlot != -1 && this.currentToolSlot == slot) {
            this.previousSlot = mc.player.getInventory().getSelectedSlot();
            mc.player.getInventory().setSelectedSlot(this.currentToolSlot);
         }

         if (slot != -1 && mc.player.getMainHandItem() == mc.player.getInventory().getItem(slot)) {
            event.setCancelled(true);
            if (!this.performShieldBreak(event)) {
               return;
            }
         }
      }

      if (event.getTarget() instanceof Player) {
         this.performActionEx();
      }
   }

   private boolean performShieldBreak(EventAttack event) {
      for (int i = 0; i < 2; i++) {
         if (getMissTime() > 0) {
            return false;
         }

         if (mc.hitResult == null) {
            if (mc.gameMode.hasMissTime()) {
               setMissTime(10);
            }

            return false;
         }

         mc.getConnection().send(new ServerboundSetCarriedItemPacket(mc.player.getInventory().getSelectedSlot()));
         PacketUtils.sendPacket(ServerboundInteractPacket.createAttackPacket(event.getTarget(), mc.player.isShiftKeyDown()));
         mc.player.attack(event.getTarget());
         mc.player.resetAttackStrengthTicker();
         mc.player.swing(InteractionHand.MAIN_HAND);
         AttackTracker.INSTANCE.performAction();
         this.shieldBreakPerformed = true;
      }

      return true;
   }

   private static int getMissTime() {
      Object value = Access.get(mc, "missTime");
      return value instanceof Integer integer ? integer : 0;
   }

   private static void setMissTime(int ticks) {
      Access.set(mc, "missTime", ticks);
   }

   @EventTarget
   public void onPacket(EventPacket event) {
      if (mc.player != null
         && this.shieldBreak.getCurrentValue()
         && event.getType() == EventType.SEND
         && event.getPacket() instanceof ServerboundInteractPacket interact
         && isAttackPacket(interact)) {
         int slot = this.computeIntAlt();
         if (slot != -1 && mc.player.getMainHandItem() == mc.player.getInventory().getItem(slot)) {
            this.shieldBreakPacketSent = true;
         }
      }
   }

   private static boolean isAttackPacket(ServerboundInteractPacket packet) {
      try {
         Object action = Access.get(packet, "action");
         return action != null && action.toString().contains("ATTACK");
      } catch (Exception e) {
         return true;
      }
   }

   @EventTarget
   public void onMotion(EventMotion e) {
      if (mc.player == null || mc.gameMode == null) {
         return;
      }

      if (this.shieldBreak.getCurrentValue() && this.shieldBreakPerformed && this.shieldBreakPacketSent) {
         this.performActionImpl();
         this.previousSlot = -1;
         this.currentToolSlot = -1;
         this.shieldBreakPerformed = false;
         this.shieldBreakPacketSent = false;
      }

      if (e.getType() == EventType.POST) {
         if (mc.gameMode.isDestroying()) {
            this.switchTicks = 0;
            return;
         }

         if (this.miningToolSwitched || this.previousSlot != -1) {
            if (++this.returnDelayTicks >= (int)this.returnDelay.getCurrentValue()) {
               if (this.switchBack.getCurrentValue()) {
                  this.performActionImpl();
               }

               this.previousSlot = -1;
               this.currentToolSlot = -1;
               this.returnDelayTicks = 0;
               this.switchTicks = 0;
               this.lastTarget = null;
               this.miningToolSwitched = false;
            }
         }

         return;
      }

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
         this.currentToolSlot = bestSlot;
         this.miningToolSwitched = true;
         this.returnDelayTicks = 0;
         mc.player.getInventory().setSelectedSlot(bestSlot);
         this.switchTicks = 0;
         this.lastTarget = null;
      }
   }

   private void performActionImpl() {
      if (this.previousSlot != -1 && mc.player != null) {
         mc.player.getInventory().setSelectedSlot(this.previousSlot);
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

         if (this.checkGoldenAxe.getCurrentValue() && isWeaponItem(itemStack)) {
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

   private static boolean isSelectable(ItemStack stack) {
      return !stack.isEmpty() && !isWeaponItem(stack);
   }

   private static boolean isValidTarget(Player player) {
      return player.isBlocking()
         && (player.getMainHandItem().getItem() instanceof ShieldItem || player.getOffhandItem().getItem() instanceof ShieldItem);
   }

   private static boolean isWeaponItem(ItemStack itemStack) {
      if (itemStack.isEmpty()) {
         return false;
      }

      if (itemStack.getHoverName().getString().contains("一刀")) {
         return true;
      }

      if (itemStack.getComponents() != null && itemStack.getComponents().toString().contains("一刀")) {
         return true;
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

   private static boolean isValidItemEx(ItemStack stack) {
      return !stack.isEmpty()
         && (
            stack.getItem() == Items.END_CRYSTAL
               || stack.getItem() == Items.ENCHANTED_GOLDEN_APPLE
               || isWeaponItem(stack)
               || stack.getItem() == Items.SLIME_BALL && !stack.has(DataComponents.CUSTOM_NAME)
         );
   }
}
