package tech.nilore.modules.impl.render;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;

@ModuleInfo(
   name = "NoRender",
   description = "Disables rendering",
   category = Category.RENDER
)
public class NoRender extends Module {
   public BooleanValue disableEffects = ValueBuilder.create(this, "Disable Effects").setDefaultBooleanValue(true).build().getBooleanValue();
   public BooleanValue potions = ValueBuilder.create(this, "Potions").setDefaultBooleanValue(false).build().getBooleanValue();
   public BooleanValue noArmorStands = ValueBuilder.create(this, "NoArmorStands").setDefaultBooleanValue(false).build().getBooleanValue();
   public BooleanValue armor = ValueBuilder.create(this, "Armor").setDefaultBooleanValue(false).build().getBooleanValue();
   public BooleanValue explosions = ValueBuilder.create(this, "Explosions").setDefaultBooleanValue(false).build().getBooleanValue();
   public BooleanValue breakParticles = ValueBuilder.create(this, "BreakParticles").setDefaultBooleanValue(false).build().getBooleanValue();
   public BooleanValue bossbar = ValueBuilder.create(this, "Bossbar").setDefaultBooleanValue(false).build().getBooleanValue();
   public BooleanValue fishingHook = ValueBuilder.create(this, "Fishing Hook").setDefaultBooleanValue(true).build().getBooleanValue();

   @EventTarget
   public void onTick(EventRunTicks event) {
      if (event.getType() != EventType.PRE) {
         return;
      }

      if (mc.player == null || mc.level == null) {
         return;
      }

      boolean hidePotions = this.potions.getCurrentValue();
      boolean hideStands = this.noArmorStands.getCurrentValue();
      if (!hidePotions && !hideStands) {
         return;
      }

      List<Entity> targets = new ArrayList<>();

      for (Entity entity : mc.level.entitiesForRendering()) {
         if (hidePotions && isThrownPotion(entity) || hideStands && entity instanceof ArmorStand) {
            targets.add(entity);
         }
      }

      for (Entity entity : targets) {
         mc.level.removeEntity(entity.getId(), Entity.RemovalReason.KILLED);
      }
   }

   private static boolean isThrownPotion(Entity entity) {
      return entity.getType() == EntityType.SPLASH_POTION || entity.getType() == EntityType.LINGERING_POTION;
   }
}
