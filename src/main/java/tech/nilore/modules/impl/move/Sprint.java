package tech.nilore.modules.impl.move;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.combat.Aura;

@ModuleInfo(
   name = "Sprint",
   description = "Automatically sprints",
   category = Category.MOVEMENT
)
public class Sprint extends Module {
   @EventTarget
   public void onState(EventRunTicks event) {
      if (event.getType() == EventType.POST || mc.player == null) {
         return;
      }

      if (Aura.sprintStopTicks > 0) {
         return;
      }

      mc.options.keySprint.setDown(true);
      mc.options.toggleSprint().set(false);
   }

   @Override
   public void onDisable() {
      if (mc.getWindow() == null) {
         return;
      }

      mc.options.keySprint.setDown(
         com.mojang.blaze3d.platform.InputConstants.isKeyDown(mc.getWindow(), mc.options.keySprint.getKey().getValue()));
   }
}
