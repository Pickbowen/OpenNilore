package tech.nilore.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResult.Fail;
import net.minecraft.world.InteractionResult.Success;
import net.minecraft.world.InteractionResult.SwingSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult.Type;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.events.impl.EventItemUse;
import tech.nilore.events.impl.EventRightClick;
import tech.nilore.modules.impl.misc.Disabler;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;

/**
 * Replacement body for {@code Minecraft.startUseItem}, mirroring the Southside reference.
 *
 * <p>Two things differ from vanilla, and both exist to keep the server's view of one tick
 * self-consistent:</p>
 *
 * <ol>
 *   <li>The whole pass is cancellable ({@link EventRightClick}) and the plain item branch of each
 *       hand is cancellable separately ({@link EventItemUse}), so a module suppresses a use without
 *       reimplementing the interact order.</li>
 *   <li>Before each {@code gameMode} call the player's own yaw/pitch are temporarily set to
 *       the tick's aimed angle (see {@code MultiPlayerGameModePatch}, which calls
 *       {@link #applyInteractRotation(Player)} around {@code useItem}). Vanilla builds {@code ServerboundUseItemPacket}
 *       from {@code player.getYRot()/getXRot()}, so the packet leaves with the exact angle the
 *       tick's movement packet will carry — Grim's {@code BadPacketsJ} requires that equality and
 *       compares it with exact float equality. The previous rotation is restored as soon as the
 *       call returns, before anything else can observe the borrowed angle.</li>
 * </ol>
 *
 * <p>Order is vanilla's: entity interaction, then block interaction, then plain item use, per hand,
 * with the same early returns (world border, disabled item, {@link Fail}).</p>
 */
public final class ItemUseDispatcher {
   private static final Minecraft mc = Minecraft.getInstance();

   private static float savedYaw;
   private static float savedPitch;
   private static boolean rotationApplied;
   /** Angle announced by this tick's first interaction; reused by every later packet of the tick. */
   private static Rotation interactRotation;

   private ItemUseDispatcher() {
   }

   public static boolean isValid() {
      if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
         return false;
      }
      EventRightClick event = new EventRightClick();
      Nilore.getInstance().getEventManager().call(event);
      return event.isCancelled();
   }

   public static boolean isValid(InteractionHand hand, ItemStack stack) {
      if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
         return false;
      }
      EventItemUse event = new EventItemUse(hand, stack);
      Nilore.getInstance().getEventManager().call(event);
      return event.isCancelled();
   }

   public static void performAction() {
      if (mc.player == null || mc.level == null || mc.gameMode == null) {
         return;
      }
      if (isValid() || mc.gameMode.isDestroying()) {
         return;
      }

      Access.set(mc, "rightClickDelay", 4);
      if (mc.player.isHandsBusy()) {
         return;
      }

      for (InteractionHand hand : InteractionHand.values()) {
         ItemStack stack = mc.player.getItemInHand(hand);
         if (!stack.isItemEnabled(mc.level.enabledFeatures())) {
            return;
         }

         if (interact(hand, stack)) {
            return;
         }

         if (stack.isEmpty() || isValid(hand, stack)) {
            continue;
         }

         InteractionResult result = mc.gameMode.useItem(mc.player, hand);
         if (result instanceof Success success) {
            if (success.swingSource() == SwingSource.CLIENT) {
               mc.player.swing(hand);
            }
            mc.gameRenderer.itemInHandRenderer.itemUsed(hand);
            return;
         }
      }
   }

   /** Entity and block branches of vanilla's loop; {@code true} means the pass is finished. */
   private static boolean interact(InteractionHand hand, ItemStack stack) {
      if (mc.hitResult == null) {
         return false;
      }

      if (mc.hitResult.getType() == Type.ENTITY && mc.hitResult instanceof EntityHitResult hit) {
         Entity entity = hit.getEntity();
         if (!mc.level.getWorldBorder().isWithinBounds(entity.blockPosition())) {
            return true;
         }

         InteractionResult result = mc.gameMode.interactAt(mc.player, entity, hit, hand);
         if (!result.consumesAction()) {
            result = mc.gameMode.interact(mc.player, entity, hand);
         }

         if (result instanceof Success success) {
            if (success.swingSource() == SwingSource.CLIENT) {
               mc.player.swing(hand);
            }
            return true;
         }
      }

      if (mc.hitResult.getType() == Type.BLOCK && mc.hitResult instanceof BlockHitResult hit) {
         int count = stack.getCount();
         InteractionResult result = mc.gameMode.useItemOn(mc.player, hand, hit);

         if (result instanceof Success success) {
            if (success.swingSource() == SwingSource.CLIENT) {
               mc.player.swing(hand);
               if (!stack.isEmpty() && (stack.getCount() != count || mc.player.hasInfiniteMaterials())) {
                  mc.gameRenderer.itemInHandRenderer.itemUsed(hand);
               }
            }
            return true;
         }

         if (result instanceof Fail) {
            return true;
         }
      }

      return false;
   }

   /**
    * Reference hook, run at the head of {@code MultiPlayerGameMode.useItem} / {@code useItemOn}.
    *
    * <p>Vanilla builds {@code ServerboundUseItemPacket} from {@code player.getYRot()/getXRot()}
    * inside {@code startPrediction}, so the silent angle has to sit on the player for the duration of
    * the call: that is the only way the packet and the tick's movement packet carry one identical
    * value (Grim's {@code BadPacketsJ} compares them with exact float equality). The interaction also
    * sees the aimed angle, and {@code Disabler.activeData} keeps the movement packet untouched while
    * the window is open.</p>
    */
   public static void applyInteractRotation(Player player) {
      if (player == null || !(player == mc.player)) {
         return;
      }

      // One angle per tick for every interaction packet: the main hand, the offhand fallback and any
      // module that calls gameMode.useItem directly must all announce the same value, otherwise the
      // consecutive-use-item branch of BadPacketsJ flags on the second packet.
      if (!Disabler.isInteractWindowOpen() || interactRotation == null) {
         Rotation active = RotationManager.getActiveRotation();
         float reference = RotationManager.lastSentYaw(active.getYaw());
         interactRotation = new Rotation(
                 Disabler.normalizeYawDiff(active.getYaw(), reference),
                 Mth.clamp(active.getPitch(), -90.0F, 90.0F));
      }

      if (rotationApplied) {
         return;
      }

      savedYaw = player.getYRot();
      savedPitch = player.getXRot();
      rotationApplied = true;

      player.setYRot(interactRotation.getYaw());
      player.setXRot(interactRotation.getPitch());
      Disabler.postDelayPackets(true);
   }

   public static Rotation pendingInteractRotation() {
      return interactRotation;
   }

   public static void clearInteractRotation() {
      interactRotation = null;
   }

   public static ServerboundUseItemPacket forceInteractRotation(ServerboundUseItemPacket packet) {
      if (interactRotation == null) {
         return packet;
      }

      InteractionHand hand = (InteractionHand) Access.get(packet, "hand");
      int sequence = (Integer) Access.get(packet, "sequence");
      return new ServerboundUseItemPacket(hand, sequence, interactRotation.getYaw(), interactRotation.getPitch());
   }

   public static void restoreInteractRotation(Player player) {
      if (player == null || !(player == mc.player) || !rotationApplied) {
         return;
      }

      rotationApplied = false;
      player.setYRot(savedYaw);
      player.setXRot(savedPitch);
      // The movement packet of this tick is written after the interaction call, so the window closes
      // at the end of the tick, not here.
      Disabler.requestCloseInteractWindow();
   }
}
