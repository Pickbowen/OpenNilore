package tech.nilore.events.impl;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import tech.nilore.events.api.events.callables.EventCancellable;

/**
 * Fired right before the {@code useItem} branch of a right-click pass for one hand.
 *
 * <p>Cancelling it keeps the hand's block/entity interaction and only drops the plain item use, so
 * a module can swap an eat/throw for its own packet without disturbing the block path.</p>
 */
public class EventItemUse extends EventCancellable {
   private final InteractionHand hand;
   private final ItemStack stack;

   public EventItemUse(InteractionHand hand, ItemStack stack) {
      this.hand = hand;
      this.stack = stack;
   }

   public InteractionHand getHand() {
      return this.hand;
   }

   public ItemStack getStack() {
      return this.stack;
   }
}
