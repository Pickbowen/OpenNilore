package tech.nilore.modules.impl.move;

import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action;
import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventUpdate;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.PacketUtils;
import tech.nilore.utils.movement.MovementFreezeManager;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;

@ModuleInfo(
   name = "Stuck",
   description = "Stuck in air!",
   category = Category.MOVEMENT
)
public class Stuck extends Module {
   public final BooleanValue disableScaffold = ValueBuilder.create(this, "Disable Scaffold")
      .setDefaultBooleanValue(false)
      .build()
      .getBooleanValue();
   public final BooleanValue infinite = ValueBuilder.create(this, "Infinite")
      .setDefaultBooleanValue(false)
      .build()
      .getBooleanValue();

   @Override
   public void onEnable() {
      if (this.disableScaffold.getCurrentValue() && Nilore.getInstance() != null) {
         Module scaffold = Nilore.getInstance().getModuleManager().getModule(Scaffold.class);
         if (scaffold != null && scaffold.isEnabled()) {
            scaffold.setEnabled(false);
         }
      }
   }

   @EventTarget
   public void onUpdate(EventUpdate event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      int noPositionMoveTicks = PacketUtils.noPositionMoveTicks;
      if (this.infinite.getCurrentValue() && noPositionMoveTicks % 60 == 0) {
         mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, Action.START_FALL_FLYING));
      }

      if ((this.infinite.getCurrentValue() || noPositionMoveTicks < 19)
         && !MovementFreezeManager.activeValue
         && mc.player.getDeltaMovement() != null) {
         MovementFreezeManager.performAction();
      }
   }
}
