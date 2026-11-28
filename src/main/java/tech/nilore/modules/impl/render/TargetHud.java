package tech.nilore.modules.impl.render;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.world.entity.LivingEntity;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventHandlePacket;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.events.impl.EventShader;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.combat.Aura;
import tech.nilore.modules.impl.render.targethud.Easings;
import tech.nilore.modules.impl.render.targethud.SmoothTimer;
import tech.nilore.modules.impl.render.targethud.TargetStyle;
import tech.nilore.utils.RenderUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.ModeValue;

@ModuleInfo(
   name = "TargetHud",
   description = "Renders a HUD for your current target",
   category = Category.RENDER
)
public class TargetHud extends Module {
   public static final Map<String, AtomicInteger> playerHealthMap = new HashMap<>();
   private final SmoothTimer healthAnim = new SmoothTimer();
   private final SmoothTimer healthLagAnim = new SmoothTimer();
   ModeValue styleMode = ValueBuilder.create(this, "Mode")
      .setModes("Exhibition", "Naven", "Simple")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();

   public TargetHud() {
      TargetStyle.initStyles();
   }

   @EventTarget
   public void onPacket(EventHandlePacket event) {
      Packet<?> packet = event.getPacket();
      if (packet instanceof ClientboundSetScorePacket scorePacket) {
         String objective = scorePacket.objectiveName();
         if (mc.level != null
            && mc.player != null
            && ("belowHealth".equals(objective) || "health".equals(objective))
            && !scorePacket.owner().equals(mc.player.getGameProfile().name())) {
            playerHealthMap.computeIfAbsent(scorePacket.owner(), key -> new AtomicInteger()).set(scorePacket.score());
         }
      }
   }

   @EventTarget
   public void onShader(EventShader event) {
      if (event.getType() != EventType.BLUR && event.getType() != EventType.BLUR_TARGETHUD) {
         return;
      }

      float[] bounds = TargetStyle.getBlurBounds();
      if (bounds[2] <= 0.0F || bounds[3] <= 0.0F) {
         return;
      }

      RenderUtils.drawRoundedRect(event.getStack(), bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], Integer.MIN_VALUE);
   }

   @EventTarget
   public void onRender(EventRender2D event) {
      if (mc.level == null || mc.player == null) {
         return;
      }

      for (AbstractClientPlayer player : mc.level.players()) {
         if (player == mc.player || !playerHealthMap.containsKey(player.getName().getString())) {
            continue;
         }

         player.setHealth((float)Math.max(1, playerHealthMap.get(player.getName().getString()).get()));
      }

      LivingEntity target = null;
      if (mc.screen instanceof ChatScreen) {
         target = mc.player;
      } else if (Aura.aimingTarget instanceof LivingEntity living) {
         target = living;
      }

      if (target != null) {
         float currentHealth = Math.min(target.getHealth(), 20.0F);
         float maxHealth = Math.min(target.getMaxHealth(), 20.0F);
         float ratio = maxHealth > 0.0F ? currentHealth / maxHealth : 0.0F;
         this.healthAnim.animate(ratio, 0.5, Easings.EASE_OUT_POW4);
         this.healthLagAnim.animate(ratio, 1.5, Easings.EASE_OUT_POW5);
      }

      this.healthAnim.tick();
      this.healthLagAnim.tick();

      TargetStyle style = TargetStyle.getByName(this.styleMode.getCurrentMode());
      if (style == null) {
         return;
      }

      float healthPct = target != null && target.getMaxHealth() > 0.0F
         ? Math.min(target.getHealth(), 20.0F) / Math.min(target.getMaxHealth(), 20.0F)
         : 0.0F;
      float x = (float)mc.getWindow().getGuiScaledWidth() / 2.0F + 10.0F;
      float y = (float)mc.getWindow().getGuiScaledHeight() / 2.0F + 10.0F;
      TargetStyle.clearBlurBounds();
      style.render(event, target, this.healthAnim, this.healthLagAnim, healthPct, x, y);
   }
}
