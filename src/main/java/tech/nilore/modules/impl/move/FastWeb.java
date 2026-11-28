package tech.nilore.modules.impl.move;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventMoveInput;
import tech.nilore.events.impl.EventStuckInBlock;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

@ModuleInfo(
   name = "FastWeb",
   description = "Allows you to walk faster on cobwebs",
   category = Category.MOVEMENT,
   hidden = true
)
public class FastWeb extends Module {
   private int playerInWebTick;
   private int ticksInWeb;

   @EventTarget
   public void onMotion(EventMotion event) {
      if (event.getType() == EventType.POST && this.playerInWebTick < mc.player.tickCount) {
         this.ticksInWeb = 0;
      }
   }

   @EventTarget
   public void onJump(EventMoveInput event) {
      if (this.ticksInWeb > 1) {
         event.setJump(false);
      }
   }

   @EventTarget
   public void onStuck(EventStuckInBlock event) {
      if (event.getState().getBlock() == Blocks.COBWEB) {
         this.playerInWebTick = mc.player.tickCount;
         this.ticksInWeb++;
         if (this.ticksInWeb > 5) {
            Vec3 newSpeed = new Vec3(0.88, 1.88, 0.88);
            event.setStuckSpeedMultiplier(newSpeed);
         }
      }
   }
}
