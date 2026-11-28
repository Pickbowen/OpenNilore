package tech.nilore.utils;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventClientChat;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventRespawn;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientChatEvent;

public class EventWrapper {
   @SubscribeEvent
   public void onClientChat(ClientChatEvent e) {
      EventClientChat event = new EventClientChat(e.getMessage());
      Nilore.getInstance().getEventManager().call(event);
      if (event.isCancelled()) {
         e.setCanceled(true);
      }
   }

   @EventTarget
   public void onMotion(EventMotion e) {
      if (e.getType() == EventType.PRE && Minecraft.getInstance().player.tickCount <= 1) {
         Nilore.getInstance().getEventManager().call(new EventRespawn());
      }
   }
}
