package tech.nilore.ui.panel.render;

import java.awt.Color;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.utils.RenderUtils;

/**
 * Zen draws its panels as a dark rounded card plus a faint white rounded overlay. The text
 * "glow" in Zen is a plain text draw, so it maps directly onto the adapter font renderer.
 */
public final class TextGlow {
   private TextGlow() {
   }

   public static void drawBackground(Object pose, float x, float y, float width, float height, float radius, float alpha) {
      DrawContext context = Renderer.getCanvas();
      if (context == null) {
         return;
      }

      GuiGraphics guiGraphics = context.getGuiGraphics();
      int darkAlpha = clampAlpha(150.0F * alpha);
      int lightAlpha = clampAlpha(35.0F * alpha);
      RenderUtils.drawRoundedRect(guiGraphics, x, y, width, height, radius, new Color(24, 24, 24, darkAlpha).getRGB());
      RenderUtils.drawRoundedRect(guiGraphics, x, y, width, height, radius, new Color(255, 255, 255, lightAlpha).getRGB());
   }

   public static float drawGlowText(String text, float x, float y, FontRenderer fontRenderer, int color, int glowColor, float radius) {
      return GlHelper.drawText(text, x, y, fontRenderer, color);
   }

   private static int clampAlpha(float value) {
      return Math.max(0, Math.min(255, Math.round(value)));
   }
}
