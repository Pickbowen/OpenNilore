package tech.nilore.events.impl;

import net.minecraft.client.multiplayer.ClientLevel;
import tech.nilore.events.api.events.Event;

/**
 * Fired from the HEAD of {@code Minecraft.updateLevelInEngines(ClientLevel)} — the one-argument
 * overload the client uses when it swaps its {@link ClientLevel} on join and on dimension change.
 *
 * <p>Kept apart from {@link EventRespawn} on purpose: the respawn event fires on the first ticks of
 * a fresh {@code LocalPlayer}, so it misses a dimension change (same player instance) alike.
 * Per-world state such as the held knockback packet would survive one.</p>
 *
 * <p>Note the disconnect path calls the two-argument overload directly, so it does not pass through
 * here; that is also true of the reference project, and no per-world state has to be dropped once
 * the connection is gone.</p>
 */
public class EventClientWorld implements Event {
   private final ClientLevel level;

   public EventClientWorld(ClientLevel level) {
      this.level = level;
   }

   public ClientLevel getLevel() {
      return this.level;
   }
}
