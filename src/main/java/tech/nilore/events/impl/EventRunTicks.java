package tech.nilore.events.impl;

import tech.nilore.events.api.events.Event;
import tech.nilore.events.api.types.EventType;

public class EventRunTicks implements Event {
   private final EventType type;

   public EventType getType() {
      return this.type;
   }

   public EventRunTicks(EventType type) {
      this.type = type;
   }
}
