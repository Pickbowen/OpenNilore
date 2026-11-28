package tech.nilore.modules.impl.move;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventSprint;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;

@ModuleInfo(
   name = "Sprint",
   description = "Automatically sprints",
   category = Category.MOVEMENT
)
public class Sprint extends Module {
   @EventTarget
   public void onSprint(EventSprint event) {
      if (mc.player == null || mc.screen != null) {
         return;
      }

      if (tech.nilore.modules.impl.combat.Aura.consumeSprintKeyHoldOff()) {
         mc.options.keySprint.setDown(false);
         return;
      }

      if (tech.nilore.modules.impl.combat.Aura.noSprint) {
         mc.options.keySprint.setDown(false);
         return;
      }

      if (tech.nilore.modules.impl.combat.Velocity.gotKB && tech.nilore.modules.impl.combat.Velocity.attack > 0) {
         if (mc.options.keyShift.isDown() || mc.player.input.keyPresses.shift()) {
            mc.options.keySprint.setDown(false);
            if (mc.player.isSprinting()) {
               mc.player.setSprinting(false);
            }
            return;
         }

         mc.options.keySprint.setDown(true);
         return;
      }

      if (!this.canSprint()) {
         mc.options.keySprint.setDown(false);
         if (mc.player.isSprinting()) {
            mc.player.setSprinting(false);
         }
         return;
      }

      mc.options.toggleSprint().set(false);
      mc.options.keySprint.setDown(true);
   }

   private boolean canSprint() {
      if (mc.player == null || mc.player.isUsingItem()) {
         return false;
      }

      var input = mc.player.input;
      if (mc.options.keyShift.isDown() || input == null || input.keyPresses.shift()) {
         return false;
      }

      return input.keyPresses.forward();
   }

   @Override
   public void onDisable() {
      boolean physicallyDown = com.mojang.blaze3d.platform.InputConstants.isKeyDown(
         mc.getWindow(), mc.options.keySprint.getKey().getValue()
      );
      mc.options.keySprint.setDown(physicallyDown);
   }
}
