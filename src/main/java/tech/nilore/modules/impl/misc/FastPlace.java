package tech.nilore.modules.impl.misc;

import tech.nilore.asm.patch.access.Access;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.FloatValue;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;

@ModuleInfo(
   name = "FastPlace",
   description = "快速放方块",
   category = Category.MISC
)
public class FastPlace extends Module {
   public FloatValue speed = ValueBuilder.create(this, "Speed")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(4.0F)
      .build()
      .getFloatValue();

   @EventTarget
   public void onMotion(EventMotion e) {
      if (e.getType() == EventType.PRE && mc.player != null) {
         Item main = mc.player.getMainHandItem().getItem();
         Item off = mc.player.getOffhandItem().getItem();
         if (main instanceof BlockItem || off instanceof BlockItem) {
            Access.set(mc, "rightClickDelay", Math.min((Integer)Access.get(mc, "rightClickDelay"), (int)this.speed.getCurrentValue()));
         }
      }
   }
}
