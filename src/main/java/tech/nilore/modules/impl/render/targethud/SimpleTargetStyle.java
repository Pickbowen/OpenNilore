package tech.nilore.modules.impl.render.targethud;

import java.awt.Color;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.modules.impl.render.NameProtect;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.renderer.Fonts;

public class SimpleTargetStyle extends TargetStyle {
   private static final Color COLOR_PANEL_BG = new Color(0, 0, 0, 70);
   private static final Color COLOR_HEALTH_BG = new Color(0, 0, 0, 90);
   private static final Color COLOR_HEALTH_BAR = new Color(255, 255, 255);
   private static final Color COLOR_HEALTH_BAR2 = new Color(255, 255, 255);
   private static final Color COLOR_HEALTH_LAG = new Color(150, 30, 30, 120);
   private static final float NAME_FONT_PX = 11.0F;
   private static final float SUB_FONT_PX = 10.0F;

   private final SmoothTimer scaleAnim = new SmoothTimer();
   private final SmoothTimer fadeAnim;
   private final SmoothTimer slideAnim;
   private final SmoothTimer contentAnim;
   private LivingEntity currentTarget;
   private int lastHurtTime;
   private boolean visible = false;
   private long lastActiveTime = 0L;

   public SimpleTargetStyle() {
      super("Simple");
      this.scaleAnim.setCurrentValue(1.0);
      this.fadeAnim = new SmoothTimer();
      this.fadeAnim.setCurrentValue(0.0);
      this.slideAnim = new SmoothTimer();
      this.slideAnim.setCurrentValue(5.0);
      this.contentAnim = new SmoothTimer();
      this.contentAnim.setCurrentValue(0.0);
   }

   @Override
   public void render(EventRender2D event, LivingEntity livingEntity, SmoothTimer healthAnim, SmoothTimer healthLagAnim, float healthPct, float x, float y) {
      boolean hasTarget = livingEntity != null;
      long now = System.currentTimeMillis();
      boolean targetChanged = false;
      if (hasTarget) {
         this.lastActiveTime = now;
         if (this.currentTarget != livingEntity) {
            this.currentTarget = livingEntity;
            targetChanged = true;
         }
      }

      boolean shouldShow = hasTarget || now - this.lastActiveTime < 300L;
      if (shouldShow != this.visible || (shouldShow && this.fadeAnim.getValueF() <= 0.01F)) {
         this.visible = shouldShow;
         if (this.visible) {
            this.fadeAnim.animate(1.0, 0.35, Easings.EASE_OUT_POW3);
            this.slideAnim.setCurrentValue(5.0);
            this.slideAnim.setStartTime(0L);
            this.contentAnim.setCurrentValue(0.0);
            this.contentAnim.setStartTime(0L);
            this.scaleAnim.setCurrentValue(1.0);
            this.scaleAnim.animate(1.0, 0.0);
         } else {
            this.fadeAnim.animate(0.0, 0.15, Easings.EASE_IN_POW3);
            this.slideAnim.animate(5.0, 0.15, Easings.EASE_IN_POW3);
            this.contentAnim.animate(0.0, 0.15, Easings.EASE_IN_POW3);
         }
      } else if (targetChanged && this.visible) {
         this.fadeAnim.animate(1.0, 0.35, Easings.EASE_OUT_POW3);
         this.slideAnim.setCurrentValue(5.0);
         this.slideAnim.setStartTime(0L);
         this.contentAnim.setCurrentValue(0.0);
         this.contentAnim.setStartTime(0L);
         this.scaleAnim.setCurrentValue(1.0);
         this.scaleAnim.animate(1.0, 0.0);
      }

      this.fadeAnim.tick();
      if (this.fadeAnim.isAnimating() && this.visible) {
         if (this.fadeAnim.getProgress() >= 0.08 && this.slideAnim.getStartTime() == 0L) {
            this.slideAnim.animate(0.0, 0.3, Easings.EASE_OUT_POW3);
         }
         if (this.fadeAnim.getProgress() >= 0.15 && this.contentAnim.getStartTime() == 0L) {
            this.contentAnim.animate(1.0, 0.4, Easings.EASE_OUT_POW3);
         }
      }

      if (this.slideAnim.getStartTime() != 0L) {
         this.slideAnim.tick();
      }
      if (this.contentAnim.getStartTime() != 0L) {
         this.contentAnim.tick();
      }

      float fade = this.fadeAnim.getValueF();
      if (fade <= 0.01F) {
         return;
      }

      LivingEntity target = this.currentTarget;
      if (target == null) {
         return;
      }

      float contentX = x + 4.0F + 30.0F + 4.0F;
      float contentWidth = 120.0F - (contentX - x) - 3.0F;
      float nameY = y + 3.0F;
      float nameAscent = (float)Fonts.harmony.getHeight(true, (double)fontScale(NAME_FONT_PX));
      float belowNameY = nameY + nameAscent + 4.0F;
      GuiGraphics guiGraphics = event.getGuiGraphics();

      setBlurBounds(x, y, 120.0F, 38.0F, 5.0F);
      RenderUtils.drawRoundedRect(guiGraphics, x, y, 120.0F, 38.0F, 5.0F, withAlpha(COLOR_PANEL_BG, fade).getRGB());

      if (hasTarget && livingEntity.hurtTime > this.lastHurtTime) {
         this.scaleAnim.setCurrentValue(0.7F);
         this.scaleAnim.animate(1.0, 1.5, Easings.EASE_OUT_ELASTIC);
      }
      if (hasTarget) {
         this.lastHurtTime = livingEntity.hurtTime;
      }

      this.scaleAnim.tick();
      float scaleValue = this.scaleAnim.getValueF();
      float minScale = Math.max(0.7F, fade);
      float combinedScale = scaleValue * minScale;
      float headSize = 30.0F * combinedScale;
      float headX = x + 4.0F + (30.0F - headSize) / 2.0F;
      float headY = y + (38.0F - headSize) / 2.0F;
      if (target instanceof AbstractClientPlayer player) {
         HeadRenderer.drawHead(guiGraphics, player, headX, headY, headSize, fade, 5.0F * combinedScale, withAlpha(COLOR_PANEL_BG, fade).getRGB());
      }

      float slideOff = this.slideAnim.getValueF();
      String displayName = target == mc.player ? NameProtect.getName(target.getName().getString()) : target.getName().getString();
      String displayHealth = "HP: " + (int)Math.ceil((double)target.getHealth());
      Fonts.harmony.render(
         guiGraphics,
         displayName,
         (double)contentX,
         (double)(nameY + 1.0F + slideOff),
         new Color(1.0F, 1.0F, 1.0F, Math.min(255.0F, 255.0F * fade) / 255.0F),
         true,
         (double)fontScale(NAME_FONT_PX)
      );
      Fonts.opensans.render(
         guiGraphics,
         displayHealth,
         (double)contentX,
         (double)(nameY + 12.0F + slideOff),
         new Color(1.0F, 1.0F, 1.0F, Math.min(80.0F, 80.0F * fade) / 255.0F),
         true,
         (double)fontScale(SUB_FONT_PX)
      );

      float healthY = belowNameY + 10.0F;
      float healthH = 3.0F;
      float healthW = contentWidth - 2.0F;
      RenderUtils.drawRoundedRect(guiGraphics, contentX, healthY, healthW, healthH, 3.0F, withAlpha(COLOR_HEALTH_BG, fade).getRGB());

      float lagWidth = healthLagAnim.getValueF() * healthW;
      RenderUtils.drawRoundedRect(guiGraphics, contentX, healthY, lagWidth, healthH, 3.0F, new Color(191, 64, 78, (int)((float)COLOR_HEALTH_LAG.getAlpha() * fade)).getRGB());

      float contentVal = this.contentAnim.getValueF();
      float barWidth = healthAnim.getValueF() * healthW * contentVal;
      RenderUtils.drawGradientRoundedRect(
         guiGraphics,
         contentX,
         healthY,
         barWidth,
         healthH,
         3.0F,
         tint(COLOR_HEALTH_BAR, fade).getRGB(),
         tint(COLOR_HEALTH_BAR2, fade).getRGB()
      );
   }
}
