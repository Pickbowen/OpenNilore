package tech.nilore.events.impl;

import net.minecraft.network.protocol.Packet;
import tech.nilore.events.api.events.Event;

/** Published once for every inbound packet the hold queue accepts. */
public class EventServerPacket implements Event {
   private final Packet<?> packet;

   public EventServerPacket(Packet<?> packet) {
      this.packet = packet;
   }

   public Packet<?> getPacket() {
      return this.packet;
   }
}
