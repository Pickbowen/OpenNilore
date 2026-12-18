package tech.nilore.modules.impl.move;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventStuckInBlock;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.MovementUtils;
import net.minecraft.world.level.block.Blocks;

@ModuleInfo(
   name = "FastWeb",
   description = "Fast Web",
   category = Category.MOVEMENT,
   hidden = true
)
public class FastWeb extends Module {
   @EventTarget
   public void onBlockState(EventStuckInBlock event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      if (event.getState().getBlock() != Blocks.COBWEB) {
         return;
      }

      if (MovementUtils.isValid()) {
         double d = MovementUtils.countData >= 2 ? 0.5 : 0.35F;
         double d2 = Math.toRadians(MovementUtils.getProgress());
         double d3 = -Math.sin(d2);
         double d4 = Math.cos(d2);
         double dist = Math.sqrt(d3 * d3 + d4 * d4);
         if (dist > 0.0) {
            d3 /= dist;
            d4 /= dist;
         }

         mc.player.setDeltaMovement(d3 * d, mc.player.getDeltaMovement().y, d4 * d);
      } else {
         MovementUtils.performAction();
      }

      mc.player.setDeltaMovement(
         mc.player.getDeltaMovement().x, mc.options.keyJump.isDown() ? 1.4 : -3.6, mc.player.getDeltaMovement().z
      );
   }
}
