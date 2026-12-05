package tech.nilore.modules.impl.move;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventDisableRotation;
import tech.nilore.events.impl.EventGlobalPacket;
import tech.nilore.events.impl.EventPositionItem;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.events.impl.EventSlowdown;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.network.ServerPacketManager;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;

/**
 * Removes the item-use movement slowdown.
 *
 * <p>The client only knows that a use is in progress after it sends the use packet; the server keys
 * its own slowdown off that packet, so the flag is set on the outgoing side and cleared when the
 * release leaves. While the flag is up the hold queue is armed, which is what lets the release be
 * timed against the server tick instead of the local one.</p>
 */
@ModuleInfo(
   name = "NoSlow",
   description = "Removes item use slowdown",
   category = Category.MOVEMENT
)
public class NoSlow extends Module {
   public static volatile boolean activeValue;

   public final BooleanValue old = ValueBuilder.create(this, "Old").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue bowNoSlow = ValueBuilder.create(this, "Bow No Slow").setDefaultBooleanValue(true).build().getBooleanValue();

   private boolean skipNext;
   private boolean flushPending;

   @Override
   public void onDisable() {
      this.reset();
   }

   private void reset() {
      this.skipNext = false;
      this.flushPending = false;
      if (activeValue) {
         activeValue = false;
         ServerPacketManager.setActive(false);
      }
   }

   @EventTarget
   public void onSlowdown(EventSlowdown event) {
      if (mc.player == null || this.old.getCurrentValue()) {
         return;
      }

      if (activeValue
         && !this.skipNext
         && !isValidItemEx(mc.player.getUseItem())
         && this.isValid(mc.player.getUseItem().getUseAnimation())) {
         event.setSlowdown(false);
         mc.player.setSprinting(true);
      }
   }

   /** A click that lands on a block is a placement, not an item use, so the server never slows it. */
   @EventTarget
   public void onPositionItem(EventPositionItem event) {
      if (!event.isCancelled()) {
         this.skipNext = true;
      }
   }

   @EventTarget
   public void onPacket(EventGlobalPacket event) {
      if (event.getType() != EventType.SEND || mc.player == null || this.old.getCurrentValue()) {
         return;
      }

      Packet<?> packet = event.getPacket();
      if (packet instanceof ServerboundPlayerActionPacket action) {
         if (action.getAction() == Action.RELEASE_USE_ITEM && activeValue) {
            this.flushPending = true;
         }
         return;
      }

      if (!(packet instanceof ServerboundUseItemPacket use)) {
         return;
      }

      ItemStack stack = mc.player.getItemInHand(use.getHand());
      if (stack.getItem() instanceof CrossbowItem || isValidItemEx(stack)) {
         return;
      }

      if (!this.isValid(stack.getUseAnimation())) {
         return;
      }

      activeValue = true;
      ServerPacketManager.performAction();
   }

   /**
    * Scaffold takes over the click that was keeping the use open, so nothing will ever send the
    * release this flag waits for. Reference clears it here; without the clear the flag stays up for
    * the rest of the session and every consumer of {@code !NoSlow.activeValue} — Velocity's knockback
    * hold among them — stays blocked.
    */
   @EventTarget
   public void onDisableRotation(EventDisableRotation event) {
      if (this.old.getCurrentValue() || !activeValue || mc.player == null) {
         return;
      }

      Module module = Nilore.getInstance().getModuleManager().getModule(Scaffold.class);
      if (module instanceof Scaffold scaffold && scaffold.isEnabled()) {
         ServerPacketManager.performActionImpl();
         activeValue = false;
      }
   }

   @EventTarget
   public void onTick(EventRunTicks event) {
      if (event.getType() != EventType.PRE || mc.player == null || this.old.getCurrentValue()) {
         return;
      }

      this.skipNext = false;

      if (this.flushPending) {
         activeValue = false;
         ServerPacketManager.setActive(false);
         this.flushPending = false;
      }
   }

   private boolean isValid(ItemUseAnimation useAction) {
      return switch (useAction) {
         case EAT, DRINK, SPEAR -> true;
         case BOW, CROSSBOW -> this.bowNoSlow.getCurrentValue();
         default -> false;
      };
   }

   private static boolean isValidItemEx(ItemStack stack) {
      return stack.is(Items.MUSHROOM_STEW) || stack.is(Items.RABBIT_STEW)
         || stack.is(Items.BEETROOT_SOUP) || stack.is(Items.SUSPICIOUS_STEW);
   }

   public static boolean isUsingBow(Player player) {
      return player != null && (player.getUseItem().getItem() instanceof BowItem
         || player.getUseItem().getItem() instanceof CrossbowItem);
   }
}
