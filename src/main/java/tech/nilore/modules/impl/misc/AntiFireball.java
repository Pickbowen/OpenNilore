package tech.nilore.modules.impl.misc;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.combat.Velocity;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import java.util.Optional;
import java.util.stream.StreamSupport;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;

@ModuleInfo(
   name = "AntiFireball",
   description = "Prevents fireballs from damaging you",
   category = Category.MISC
)
public class AntiFireball extends Module {
   public final BooleanValue antiVelocity = ValueBuilder.create(this, "Anti Velocity")
      .setDefaultBooleanValue(false)
      .build()
      .getBooleanValue();
   public final BooleanValue ignoreSelf = ValueBuilder.create(this, "Ignore Self")
      .setDefaultBooleanValue(true)
      .build()
      .getBooleanValue();
   private boolean velocityEnabledByModule;

   private boolean isValidFireball(Entity entity) {
      return entity instanceof LargeFireball fireball
         && mc.player.distanceTo(entity) < 6.0F
         && (!this.ignoreSelf.getCurrentValue() || fireball.getOwner() != mc.player);
   }

   @EventTarget
   public void onMotion(EventMotion event) {
      if (event.getType() != EventType.PRE || mc.player == null || mc.level == null) {
         return;
      }

      Optional<LargeFireball> fireball = StreamSupport.<Entity>stream(mc.level.entitiesForRendering().spliterator(), true)
         .filter(this::isValidFireball)
         .map(entity -> (LargeFireball)entity)
         .findFirst();
      Module velocityModule = Nilore.getInstance().getModuleManager().getModule(Velocity.class);
      boolean velocityEnabled = velocityModule != null && velocityModule.isEnabled();
      if (fireball.isEmpty()) {
         if (velocityEnabled && this.velocityEnabledByModule) {
            velocityModule.setEnabled(false);
            this.velocityEnabledByModule = false;
         }

         return;
      }

      if (this.antiVelocity.getCurrentValue()) {
         if (!velocityEnabled) {
            velocityModule.setEnabled(true);
            this.velocityEnabledByModule = true;
         }
      } else if (mc.gameMode != null) {
         mc.gameMode.attack(mc.player, fireball.get());
         mc.player.swing(InteractionHand.MAIN_HAND);
      }
   }
}
