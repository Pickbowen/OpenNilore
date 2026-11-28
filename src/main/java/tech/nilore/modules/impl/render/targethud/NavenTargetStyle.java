package tech.nilore.modules.impl.render.targethud;

import java.awt.Color;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.modules.impl.render.HUD;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.StencilUtils;
import tech.nilore.utils.renderer.Fonts;

public class NavenTargetStyle extends TargetStyle {
   private static final float PANEL_HEIGHT = 30.0F;
   private static final float PANEL_RADIUS = 5.0F;
   private static final float BAR_HEIGHT = 3.0F;
   private static final float MIN_PANEL_WIDTH = 60.0F;
   private static final float NAME_SCALE = 0.35F;
   private static final float MEASURE_SCALE = 0.4F;
   private static final Color BODY_COLOR = new Color(HUD.bodyColor, true);
   private static final Color HEADER_COLOR = new Color(HUD.headerColor, true);

   private final SmoothTimer fadeAnim;
   private LivingEntity currentTarget;

   public NavenTargetStyle() {
      super("Naven");
      this.fadeAnim = new SmoothTimer();
      this.fadeAnim.setCurrentValue(1.0);
   }

   @Override
   public void render(EventRender2D event, LivingEntity target, SmoothTimer healthAnim, SmoothTimer healthLagAnim, float healthPct, float x, float y) {
      if (target == null) {
         this.currentTarget = null;
         this.fadeAnim.setCurrentValue(0.0);
         return;
      }

      if (this.currentTarget != target) {
         this.currentTarget = target;
         this.fadeAnim.setCurrentValue(0.0);
         this.fadeAnim.animate(1.0, 0.2, Easings.EASE_OUT_POW3);
      }

      this.fadeAnim.tick();
      float fade = this.fadeAnim.getValueF();
      if (fade <= 0.01F) {
         return;
      }

      GuiGraphics guiGraphics = event.getGuiGraphics();
      String targetName = target.getName().getString() + (target.isBaby() ? " (Baby)" : "");
      float width = Math.max(Fonts.harmony.getWidth(targetName, (double)MEASURE_SCALE) + 10.0F, MIN_PANEL_WIDTH);
      float healthRatio = target.getMaxHealth() > 0.0F ? target.getHealth() / target.getMaxHealth() : 0.0F;
      int bodyColor = withAlpha(BODY_COLOR, fade).getRGB();
      int headerColor = withAlpha(HEADER_COLOR, fade).getRGB();

      setBlurBounds(x, y, width, PANEL_HEIGHT, PANEL_RADIUS);
      RenderUtils.drawRoundedRect(guiGraphics, x, y, width, PANEL_HEIGHT, PANEL_RADIUS, bodyColor);

      StencilUtils.write(false);
      RenderUtils.drawRoundedRect(guiGraphics, x, y, width, PANEL_HEIGHT, PANEL_RADIUS, bodyColor);
      StencilUtils.erase(true);
      RenderUtils.fillBound(guiGraphics, x, y, width * Math.max(0.0F, Math.min(1.0F, healthRatio)), BAR_HEIGHT, headerColor);
      StencilUtils.dispose();

      int textColor = new Color(255, 255, 255, (int)(255.0F * fade)).getRGB();
      Fonts.harmony.render(guiGraphics, targetName, (double)(x + 5.0F), (double)(y + 6.0F), new Color(textColor, true), true, (double)NAME_SCALE);
      String healthText = "HP: "
         + Math.round(target.getHealth())
         + (target.getAbsorptionAmount() > 0.0F ? "+" + Math.round(target.getAbsorptionAmount()) : "");
      Fonts.harmony.render(guiGraphics, healthText, (double)(x + 5.0F), (double)(y + 17.0F), new Color(textColor, true), true, (double)NAME_SCALE);
   }
}
