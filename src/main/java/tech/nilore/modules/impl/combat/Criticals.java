package tech.nilore.modules.impl.combat;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventClientTick;
import tech.nilore.events.impl.EventMoveInput;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;

@ModuleInfo(
   name = "Criticals",
   description = "Critical Hit Target",
   category = Category.COMBAT
)
public class Criticals extends Module {
   public static int fallTicks;
   public static boolean stopSprint;

   @EventTarget
   public void onClientTick(EventClientTick event) {
      if (mc.player == null) {
         return;
      }

      if (mc.player.fallDistance <= 0.0F) {
         fallTicks = 0;
      } else {
         fallTicks++;
         if (Aura.targets != null && !Aura.targets.isEmpty() && Velocity.count <= 0 && fallTicks == 1) {
            stopSprint = true;
         }
      }
   }

   @EventTarget(-128)
   public void onMoveInput(EventMoveInput event) {
      if (!stopSprint) {
         return;
      }

      stopSprint = false;
      event.setForward(0.0F);
   }

   @Override
   public void onDisable() {
      fallTicks = 0;
      stopSprint = false;
   }
}
