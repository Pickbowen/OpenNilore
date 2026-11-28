package tech.nilore.modules.impl.move;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.datafixers.util.Pair;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;
import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventPacket;
import tech.nilore.events.impl.EventSlowdown;
import tech.nilore.events.impl.EventUpdate;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.move.Scaffold;
import tech.nilore.utils.NetworkUtils;

@ModuleInfo(
   name = "NoSlow",
   description = "Prevents slowdown from items",
   category = Category.MOVEMENT
)
public class NoSlow extends Module {
   public static NoSlow INSTANCE;
   public static boolean releaseItemSent;
   private final Queue<Packet<ClientGamePacketListener>> inboundQueue = new ArrayDeque<>();
   private InteractionHand useHand = InteractionHand.MAIN_HAND;
   private InteractionHand lastUseHand = InteractionHand.MAIN_HAND;
   private InteractionHand pendingUseHand;
   private boolean didSwapHand;
   private boolean shouldReleaseItem;
   private int swapInitSlot;
   private int releaseTicksRemaining;
   private int pendingUseCount;
   private boolean isBlinking;
   private int blinkTicks;
   private int blinkDuration;
   private Step step = Step.NONE;
   private boolean hasSwapped = false;
   private boolean swapInArmed = false;
   private int noUseTicks = 0;
   private boolean bowActive;
   private boolean bowDelay;
   private boolean foodDelay;
   private boolean foodSwapping;
   private boolean useSuppressed;
   private boolean forwardReleased;
   private int forwardRestoreTicks;
   private final Queue<Packet<?>> cached = new ConcurrentLinkedQueue<>();
   private int predictedSequence;

   public NoSlow() {
      INSTANCE = this;
   }

   @Override
   public void onEnable() {
      releaseItemSent = false;
      this.releaseTicksRemaining = 0;
      this.reset();
      this.stopBlink();
      this.bowActive = false;
      this.bowDelay = false;
      this.foodDelay = false;
      this.foodSwapping = false;
      this.useSuppressed = false;
      this.forwardReleased = false;
      this.forwardRestoreTicks = 0;
      super.onEnable();
   }

   @Override
   public void onDisable() {
      this.release();
      this.stopBlink();
      releaseItemSent = false;
      this.didSwapHand = false;
      this.shouldReleaseItem = false;
      this.pendingUseHand = null;
      this.releaseTicksRemaining = 0;
      this.bowActive = false;
      this.bowDelay = false;
      this.foodDelay = false;
      this.foodSwapping = false;
      this.useSuppressed = false;
      this.forwardReleased = false;
      this.forwardRestoreTicks = 0;
      this.restoreForwardKeyState();
      this.restoreUseKeyState();
      super.onDisable();
   }

   public static boolean isHandling() {
      NoSlow noSlow = INSTANCE;
      return noSlow != null && (noSlow.step != Step.NONE || noSlow.bowActive || noSlow.foodDelay);
   }

   @EventTarget
   public void onSlowdown(EventSlowdown event) {
      if (mc.player == null || !mc.player.isUsingItem()) {
         return;
      }

      ItemStack stack = mc.player.getUseItem();
      if (stack.isEmpty()) {
         return;
      }

      if (this.isEatOrDrink(stack) && !this.isStew(stack)) {
         if (mc.player.getUsedItemHand() != InteractionHand.MAIN_HAND || !mc.player.getOffhandItem().isEmpty()) {
            return;
         }

         event.setSlowdown(false);
         mc.player.setSprinting(true);
         if (!this.foodDelay) {
            this.foodDelay = true;
            this.inboundQueue.clear();
         }

         return;
      }

      if (this.bowActive) {
         event.setSlowdown(false);
         mc.player.setSprinting(true);
      }
   }

   @EventTarget
   public void onTick(EventUpdate event) {
      if (mc.player == null) {
         this.release();
         this.stopBlink();
         return;
      }

      if (this.useSuppressed) {
         if (this.isKeyPhysicallyDown(mc.options.keyUse)) {
            this.releaseUseKey();
         } else {
            this.useSuppressed = false;
         }
      }

      if (this.step == Step.EATING && mc.player.isUsingItem() && mc.player.getUseItemRemainingTicks() <= 1) {
         this.forwardReleased = true;
      }

      if (this.forwardReleased) {
         boolean hold = mc.player.isUsingItem() || this.hasSwapped && !mc.player.isDeadOrDying();
         if (hold) {
            this.forwardRestoreTicks = 0;
            this.releaseForwardKey();
         } else if (++this.forwardRestoreTicks >= 1) {
            this.forwardReleased = false;
            this.forwardRestoreTicks = 0;
            this.restoreForwardKeyState();
         }
      }

      if ((this.step != Step.NONE || this.bowActive || this.foodDelay) && (this.scaffoldActive() || mc.player.getMainHandItem().is(Items.ENDER_PEARL))) {
         this.release();
         return;
      }

      if (this.isBlinking) {
         this.blinkTicks++;
      }

      if (this.bowActive && (mc.player.getUseItem().isEmpty() || !this.isBowLike(mc.player.getUseItem().getUseAnimation()))) {
         this.bowActive = false;
         this.bowDelay = false;
         this.flushInboundQueue();
      }

      if (this.foodDelay && !mc.player.isUsingItem()) {
         this.foodDelay = false;
         this.flushInboundQueue();
      }

      if (this.step != Step.NONE && this.step != Step.EATING) {
         mc.options.keyUse.setDown(false);
      }

      if (this.step == Step.NONE) {
         if (mc.player.isUsingItem() && mc.options.keyUse.isDown() && this.drivesHandSwap(mc.player.getUseItem().getUseAnimation())) {
            if (isLookingAtInteractableBlock()) {
               return;
            }

            InteractionHand hand = mc.player.getUsedItemHand();
            if (hand == InteractionHand.OFF_HAND || hand == InteractionHand.MAIN_HAND && mc.player.getOffhandItem().isEmpty()) {
               this.step = Step.ARMED;
               mc.options.keyUse.setDown(false);
               if (mc.player.containerMenu != mc.player.inventoryMenu) {
                  mc.getConnection().send(new ServerboundContainerClosePacket(mc.player.containerMenu.containerId));
               }
            }
         }
      } else if (this.step == Step.EATING) {
         if (mc.player.isUsingItem()) {
            this.noUseTicks = 0;
         } else {
            this.noUseTicks++;
            this.release();
         }
      } else {
         this.noUseTicks = 0;
      }

      if (this.releaseTicksRemaining > 0) {
         this.releaseUseKey();
         this.releaseTicksRemaining--;
         if (this.releaseTicksRemaining == 0) {
            this.restoreUseKeyState();
         }
      }

      if (this.pendingUseHand != null) {
         this.startUseItem(this.pendingUseHand, this.pendingUseCount);
         this.pendingUseHand = null;
         this.pendingUseCount = 0;
      }

      if (this.isBlinking && this.blinkTicks >= this.blinkDuration) {
         this.finishBlink();
         return;
      }

      if (this.didSwapHand && !this.isBlinking) {
         if (this.useHand != this.lastUseHand) {
            this.sendSwapOffhand();
         }

         releaseItemSent = true;
         this.didSwapHand = false;
         this.shouldReleaseItem = false;
         this.releaseTicksRemaining = 1;
         this.releaseUseKey();
         NetworkUtils.sendPacketNoEvent(
            new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN)
         );
         return;
      }

      if (this.shouldReleaseItem && mc.player.isUsingItem() && this.canSwapHands()) {
         this.shouldReleaseItem = false;
         this.startUseItemDefault(mc.player.getUsedItemHand());
      }
   }

   @EventTarget
   public void onMotion(EventMotion event) {
      if (event.getType() == EventType.PRE && this.isBlinking && this.blinkTicks >= this.blinkDuration && !this.didSwapHand) {
         this.stopBlink();
      }
   }

   @EventTarget
   public void onPacket(EventPacket event) {
      if (mc.player == null) {
         return;
      }

      boolean incoming = event.getType() == EventType.RECEIVE;
      if (incoming && this.shouldQueuePacket(event.getPacket())) {
         event.setCancelled(true);
         return;
      }

      Packet<?> packet = event.getPacket();
      if (!incoming) {
         if (packet instanceof ServerboundPlayerActionPacket action && action.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM) {
            if (this.bowActive) {
               this.bowActive = false;
               this.bowDelay = false;
               this.flushInboundQueue();
            }
         }
      } else {
         if (this.step != Step.NONE && packet instanceof ClientboundPingPacket) {
            event.setCancelled(true);
            this.queueInboundPacket(packet);
            if (this.step == Step.ARMED && !this.swapInArmed) {
               this.swapInArmed = true;
               this.hasSwapped = true;
               mc.getConnection()
                  .send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
            }
         }

         if (this.step != Step.NONE && packet instanceof ClientboundSetEntityMotionPacket motion && mc.player != null && motion.getId() == mc.player.getId()) {
            event.setCancelled(true);
            this.queueInboundPacket(packet);
         }

         if (this.step == Step.ARMED && this.swapInArmed && packet instanceof ClientboundContainerSetSlotPacket) {
            this.swapInArmed = false;
            mc.options.keyUse.setDown(true);
            this.step = Step.EATING;
         }

         if (this.step != Step.NONE && !this.foodSwapping && this.step != Step.EATING && packet instanceof ClientboundPlayerPositionPacket) {
            this.release();
         }
      }

      if (event.getPacket() instanceof ServerboundPlayerActionPacket actionPacket
         && actionPacket.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM) {
         this.blinkTicks = Math.max(this.blinkTicks, 1);
      }

      if (event.getPacket() instanceof ServerboundUseItemOnPacket useOnPacket
         && this.didSwapHand
         && useOnPacket.getHand() == this.useHand
         && mc.player.getInventory().getSelectedSlot() == this.swapInitSlot) {
         InteractionHand other = useOnPacket.getHand() == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
         NetworkUtils.sendPacketNoEvent(new ServerboundUseItemOnPacket(other, useOnPacket.getHitResult(), useOnPacket.getSequence()));
      }

      if (event.getPacket() instanceof ServerboundUseItemPacket usePacket) {
         if (this.didSwapHand || this.releaseTicksRemaining > 0 || this.foodSwapping) {
            event.setCancelled(true);
         } else {
            ItemStack handStack = mc.player.getItemInHand(usePacket.getHand());
            if (this.shouldFoodSwap(usePacket.getHand(), handStack)) {
               this.foodSwapping = true;
               event.setCancelled(true);
               this.sendSwapOffhand();
               NetworkUtils.sendPacketNoEvent(new ServerboundUseItemPacket(InteractionHand.OFF_HAND, usePacket.getSequence(), mc.player.getYRot(), mc.player.getXRot()));
               this.step = Step.EATING;
               this.hasSwapped = true;
               this.noUseTicks = 0;
               return;
            }

            if (this.isBowLike(handStack.getUseAnimation())) {
               this.handleBowUseItem(handStack);
            }
         }
      }
   }

   private boolean scaffoldActive() {
      for (Module module : Nilore.getInstance().getModuleManager().getModules()) {
         if (module instanceof Scaffold && module.isEnabled()) {
            return true;
         }
      }

      return false;
   }

   private void startUseItem(InteractionHand hand, int count) {
      if (mc.player == null) {
         return;
      }

      if (isLookingAtInteractableBlock()) {
         return;
      }

      this.didSwapHand = true;
      this.lastUseHand = hand;
      this.swapInitSlot = mc.player.getInventory().getSelectedSlot();
      this.useHand = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
      this.sendSwapOffhand();
      if (count > 0) {
         NetworkUtils.sendPacketNoEvent(new ServerboundUseItemPacket(this.useHand, count, mc.player.getYRot(), mc.player.getXRot()));
      } else {
         NetworkUtils.sendPacketNoEvent(new ServerboundUseItemPacket(this.useHand, this.predictedSequence++, mc.player.getYRot(), mc.player.getXRot()));
      }

      this.startBlink(2);
   }

   private void startUseItemDefault(InteractionHand hand) {
      this.startUseItem(hand, 0);
   }

   private void finishBlink() {
      this.shouldReleaseItem = false;
      if (this.isBlinking && this.didSwapHand && mc.player != null) {
         if (this.useHand != this.lastUseHand) {
            this.sendSwapOffhand();
         }

         releaseItemSent = true;
         this.didSwapHand = false;
         this.releaseTicksRemaining = 1;
         this.releaseUseKey();
         NetworkUtils.sendPacketNoEvent(
            new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN)
         );
      }
   }

   private boolean canSwapHands() {
      if (mc.player == null) {
         return false;
      }

      ItemStack mainHand = mc.player.getMainHandItem();
      ItemStack offHand = mc.player.getOffhandItem();
      if (mainHand.isEmpty() || offHand.isEmpty()) {
         return true;
      }

      if (mainHand.getItem() == Items.ENCHANTED_GOLDEN_APPLE && offHand.getItem() == Items.GOLDEN_APPLE) {
         return false;
      }

      if (offHand.getItem() == Items.ENCHANTED_GOLDEN_APPLE && mainHand.getItem() == Items.GOLDEN_APPLE) {
         return false;
      }

      return mainHand.getItem() != offHand.getItem();
   }

   public static boolean isBlocking(Minecraft minecraft) {
      return INSTANCE != null && INSTANCE.isBlockingInternal(minecraft);
   }

   private boolean isBlockingInternal(Minecraft minecraft) {
      if (!this.isEnabled()) {
         return false;
      }

      if (minecraft == null || minecraft.player == null || minecraft.hitResult == null) {
         return false;
      }

      if (minecraft.hitResult.getType() != HitResult.Type.BLOCK) {
         return false;
      }

      for (InteractionHand hand : InteractionHand.values()) {
         if (this.isUsable(minecraft.player.getItemInHand(hand).getUseAnimation())) {
            return true;
         }
      }

      return false;
   }

   public static boolean isDesyncing() {
      return isActive();
   }

   public static boolean isProcessing() {
      return INSTANCE != null && INSTANCE.step != Step.NONE;
   }

   public static boolean isActive() {
      if (INSTANCE == null) {
         return false;
      }

      return INSTANCE.step != Step.NONE
         || INSTANCE.bowActive
         || INSTANCE.foodDelay
         || INSTANCE.foodSwapping
         || INSTANCE.didSwapHand
         || INSTANCE.releaseTicksRemaining > 0;
   }

   private void reset() {
      this.step = Step.NONE;
      this.hasSwapped = false;
      this.swapInArmed = false;
      this.noUseTicks = 0;
      this.foodDelay = false;
      this.foodSwapping = false;
      this.cached.clear();
   }

   private void release() {
      if (this.step == Step.NONE && this.cached.isEmpty() && !this.hasSwapped && !this.foodDelay) {
         return;
      }

      boolean ate = this.step == Step.EATING;
      this.step = Step.NONE;
      this.noUseTicks = 0;
      this.swapInArmed = false;
      this.foodDelay = false;
      this.foodSwapping = false;
      if (mc.player == null || mc.getConnection() == null) {
         this.cached.clear();
         this.inboundQueue.clear();
         return;
      }

      while (!this.cached.isEmpty()) {
         mc.getConnection().send(this.cached.poll());
      }

      this.flushInboundQueue();
      if (this.hasSwapped) {
         this.sendSwapOffhand();
         this.hasSwapped = false;
         if (ate) {
            this.useSuppressed = true;
            this.releaseUseKey();
         }
      }
   }

   private boolean isUsable(ItemUseAnimation action) {
      return action == ItemUseAnimation.EAT || action == ItemUseAnimation.DRINK || action == ItemUseAnimation.SPEAR;
   }

   private boolean shouldFoodSwap(InteractionHand hand, ItemStack stack) {
      if (hand != InteractionHand.MAIN_HAND) {
         return false;
      }

      if (this.foodSwapping) {
         return false;
      }

      if (!mc.player.getOffhandItem().isEmpty()) {
         return false;
      }

      if (stack.isEmpty() || !this.isEatOrDrink(stack)) {
         return false;
      }

      ItemUseAnimation anim = stack.getUseAnimation();
      if (anim == ItemUseAnimation.BLOCK || this.isBowLike(anim)) {
         return false;
      }

      if (this.isStew(stack)) {
         return false;
      }

      if (this.isLookingAtInteractableBlock()) {
         return false;
      }

      if (this.isConsumable(mc.player.getMainHandItem()) && this.isConsumable(mc.player.getOffhandItem())) {
         return false;
      }

      return this.canSwapHands();
   }

   private boolean isConsumable(ItemStack stack) {
      if (stack.isEmpty()) {
         return false;
      }

      ItemUseAnimation anim = stack.getUseAnimation();
      return anim == ItemUseAnimation.EAT || anim == ItemUseAnimation.DRINK;
   }

   private boolean drivesHandSwap(ItemUseAnimation action) {
      return action == ItemUseAnimation.SPEAR;
   }

   private boolean isLookingAtInteractableBlock() {
      return isLookingAtInteractableBlock(mc);
   }

   public static boolean isLookingAtInteractableBlock(Minecraft minecraft) {
      if (minecraft == null || minecraft.player == null || minecraft.level == null) {
         return false;
      }

      if (!(minecraft.hitResult instanceof BlockHitResult blockHit)) {
         return false;
      }

      BlockPos pos = blockHit.getBlockPos();
      BlockState state = minecraft.level.getBlockState(pos);
      if (state.is(BlockTags.DOORS)
         || state.is(BlockTags.FENCE_GATES)
         || state.is(BlockTags.BUTTONS)
         || state.is(BlockTags.TRAPDOORS)
         || state.is(BlockTags.SHULKER_BOXES)
         || state.is(BlockTags.ANVIL)
         || state.is(BlockTags.BEDS)
         || state.is(BlockTags.CAMPFIRES)) {
         return true;
      }

      Block block = state.getBlock();
      return block == Blocks.CHEST
         || block == Blocks.TRAPPED_CHEST
         || block == Blocks.FURNACE
         || block == Blocks.BLAST_FURNACE
         || block == Blocks.SMOKER
         || block == Blocks.BARREL
         || block == Blocks.ENDER_CHEST
         || block == Blocks.BREWING_STAND
         || block == Blocks.HOPPER
         || block == Blocks.DISPENSER
         || block == Blocks.DROPPER
         || block == Blocks.JUKEBOX
         || block == Blocks.NOTE_BLOCK
         || block == Blocks.LEVER
         || block == Blocks.REPEATER
         || block == Blocks.COMPARATOR
         || block == Blocks.DAYLIGHT_DETECTOR
         || block == Blocks.CAKE
         || block == Blocks.COMPOSTER
         || block == Blocks.BEEHIVE
         || block == Blocks.BEE_NEST
         || block == Blocks.RESPAWN_ANCHOR
         || block == Blocks.GRINDSTONE
         || block == Blocks.STONECUTTER
         || block == Blocks.CARTOGRAPHY_TABLE
         || block == Blocks.LOOM
         || block == Blocks.SMITHING_TABLE
         || block == Blocks.LECTERN
         || block == Blocks.BELL
         || block == Blocks.SWEET_BERRY_BUSH
         || block == Blocks.CRAFTING_TABLE
         || block == Blocks.ENCHANTING_TABLE;
   }

   private boolean isEatOrDrink(ItemStack stack) {
      if (stack.isEmpty()) {
         return false;
      }

      ItemUseAnimation anim = stack.getUseAnimation();
      Item item = stack.getItem();
      return anim == ItemUseAnimation.EAT || anim == ItemUseAnimation.DRINK || item instanceof PotionItem;
   }

   private boolean isBowLike(ItemUseAnimation anim) {
      return anim == ItemUseAnimation.BOW || anim == ItemUseAnimation.CROSSBOW || anim == ItemUseAnimation.SPEAR;
   }

   private boolean isStew(ItemStack stack) {
      if (stack.isEmpty()) {
         return false;
      }

      Item item = stack.getItem();
      return item == Items.MUSHROOM_STEW || item == Items.RABBIT_STEW || item == Items.BEETROOT_SOUP || item == Items.SUSPICIOUS_STEW;
   }

   private void handleBowUseItem(ItemStack stack) {
      if (stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack)) {
         this.shouldReleaseItem = false;
         return;
      }

      if (this.isStew(stack)) {
         this.shouldReleaseItem = false;
         return;
      }

      if (this.isLookingAtInteractableBlock()) {
         this.shouldReleaseItem = false;
         return;
      }

      this.shouldReleaseItem = false;
      this.bowActive = true;
      this.bowDelay = true;
   }

   private void sendSwapOffhand() {
      NetworkUtils.sendPacketNoEvent(
         new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN)
      );
   }

   private void startBlink(int duration) {
      if (!this.isBlinking) {
         this.blinkTicks = 0;
      }

      this.isBlinking = true;
      this.blinkDuration = duration;
   }

   private void stopBlink() {
      this.flushInboundQueue();
      this.isBlinking = false;
      this.blinkTicks = 0;
      this.blinkDuration = 0;
   }

   private boolean shouldQueuePacket(Packet<?> packet) {
      if ((!this.isBlinking && !this.bowDelay && !this.foodDelay) || packet == null || mc.level == null || mc.getConnection() == null) {
         return false;
      }

      if (packet instanceof ClientboundPlayerPositionPacket || packet instanceof ClientboundLoginPacket || packet instanceof ClientboundRespawnPacket) {
         boolean foodEat = this.foodDelay || this.foodSwapping || this.step == Step.EATING;
         if (!foodEat || !(packet instanceof ClientboundPlayerPositionPacket)) {
            this.stopBlink();
         }

         return false;
      }

      if (packet instanceof ClientboundEntityEventPacket evt) {
         Entity entity = evt.getEntity(mc.level);
         if (entity != null && (entity != mc.player || evt.getEventId() != 2)) {
            return false;
         }
      }

      if (!this.isBlinkablePacket(packet)) {
         return false;
      }

      this.queueInboundPacket(packet);
      return true;
   }

   private void queueInboundPacket(Packet<?> packet) {
      this.inboundQueue.add((Packet<ClientGamePacketListener>)packet);
   }

   private void flushInboundQueue() {
      if (mc == null || mc.getConnection() == null) {
         this.inboundQueue.clear();
         return;
      }

      while (!this.inboundQueue.isEmpty()) {
         Packet<ClientGamePacketListener> packet = this.inboundQueue.poll();

         try {
            packet.handle(mc.getConnection());
         } catch (Exception exception) {
            this.inboundQueue.clear();
            NetworkUtils.LOGGER.error("Failed to flush packet", exception);
            return;
         }
      }
   }

   private boolean isBlinkablePacket(Packet<?> packet) {
      if (packet instanceof ClientboundSetEntityMotionPacket motion) {
         return mc.player != null && motion.getId() == mc.player.getId();
      }

      if (packet instanceof ClientboundContainerSetSlotPacket slotPacket) {
         return slotPacket.getSlot() == 45 || slotPacket.getContainerId() == 0;
      }

      if (packet instanceof ClientboundSetEquipmentPacket equipmentPacket) {
         for (Pair<EquipmentSlot, ItemStack> slot : equipmentPacket.getSlots()) {
            if (slot.getFirst() == EquipmentSlot.OFFHAND) {
               return true;
            }
         }
      }

      return false;
   }

   private void releaseUseKey() {
      mc.options.keyUse.setDown(false);

      while (mc.options.keyUse.consumeClick()) {
      }
   }

   private void restoreUseKeyState() {
      if (mc != null && mc.options != null && mc.getWindow() != null) {
         mc.options.keyUse.setDown(!this.useSuppressed && this.isKeyPhysicallyDown(mc.options.keyUse));
      }
   }

   private void releaseForwardKey() {
      if (mc != null && mc.options != null) {
         mc.options.keyUp.setDown(false);
      }
   }

   private void restoreForwardKeyState() {
      if (mc != null && mc.options != null && mc.getWindow() != null) {
         mc.options.keyUp.setDown(this.isKeyPhysicallyDown(mc.options.keyUp));
      }
   }

   private boolean isKeyPhysicallyDown(KeyMapping key) {
      if (mc == null || mc.getWindow() == null || key == null) {
         return false;
      }

      com.mojang.blaze3d.platform.Window window = mc.getWindow();
      return key.getKey().getType() == InputConstants.Type.MOUSE
         ? GLFW.glfwGetMouseButton(window.handle(), key.getKey().getValue()) == 1
         : InputConstants.isKeyDown(window, key.getKey().getValue());
   }

   private enum Step {
      NONE,
      ARMED,
      EATING
   }
}
