package tech.nilore.events.impl;

import tech.nilore.events.api.events.callables.EventCancellable;

/**
 * Fired right before the sprint command packet is chosen, i.e. inside
 * {@code LocalPlayer.sendPosition} at the same point vanilla calls
 * {@code sendIsSprintingIfNeeded}.
 *
 * <p>Reference {@code SprintingEvent}: the carrier is the sprint state that is about to be compared
 * against {@code wasSprinting}. A listener may either cancel the whole packet — the server keeps
 * whatever it was told last — or rewrite {@link #setSprinting} so a different state is announced.
 * That is the only point where keep-sprint can decide what the server believes, because the vanilla
 * method compares the two states and sends only when they differ.</p>
 *
 * <p>Distinct from {@link EventSprint}, which fires once per client tick at the head of
 * {@code LocalPlayer.tick} and carries no cancellation. That one is the per-tick hook AutoClicker
 * drives its click from; this one is the packet gate.</p>
 */
public class EventSprinting extends EventCancellable {
   private boolean sprinting;

   public EventSprinting(boolean sprinting) {
      this.sprinting = sprinting;
   }

   public boolean isSprinting() {
      return this.sprinting;
   }

   public void setSprinting(boolean sprinting) {
      this.sprinting = sprinting;
   }
}
