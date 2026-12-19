package tech.nilore.ui.panel.render;

import java.awt.Color;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.utils.RenderUtils;

/**
 * Subset of Zen's RenderUtil used by the panel, backed by Nilore's 1.21.11 primitives.
 * The pose argument is the caller's {@code guiGraphics.pose()} (a Matrix3x2fStack); it is kept
 * only for source compatibility with the Zen call sites and rendering always uses the active
 * canvas' own GuiGraphics/pose stack.
 */
public final class RenderUtil {
   private RenderUtil() {
   }

   public static void drawRoundedRect(Object pose, float x, float y, float width, float height, float radius, int color) {
      GuiGraphics guiGraphics = canvasGraphics();
      if (guiGraphics != null) {
         RenderUtils.drawRoundedRect(guiGraphics, x, y, width, height, radius, color);
      }
   }

   public static void drawFilledRect(Object pose, float x, float y, float width, float height, int color) {
      GuiGraphics guiGraphics = canvasGraphics();
      if (guiGraphics != null) {
         RenderUtils.fill(guiGraphics, x, y, x + width, y + height, color);
      }
   }

   public static int lerpColorHSB(int colorA, int colorB, float progress) {
      float[] hsbA = new float[3];
      float[] hsbB = new float[3];
      Color.RGBtoHSB(colorA >> 16 & 0xFF, colorA >> 8 & 0xFF, colorA & 0xFF, hsbA);
      Color.RGBtoHSB(colorB >> 16 & 0xFF, colorB >> 8 & 0xFF, colorB & 0xFF, hsbB);
      float hue = hsbA[0] + (hsbB[0] - hsbA[0]) * progress;
      float saturation = hsbA[1] + (hsbB[1] - hsbA[1]) * progress;
      float brightness = hsbA[2] + (hsbB[2] - hsbA[2]) * progress;
      int alpha = (int)((float)(colorA >> 24 & 0xFF) + (float)((colorB >> 24 & 0xFF) - (colorA >> 24 & 0xFF)) * progress);
      return alpha << 24 | Color.HSBtoRGB(hue, saturation, brightness) & 0xFFFFFF;
   }

   private static GuiGraphics canvasGraphics() {
      DrawContext context = Renderer.getCanvas();
      return context == null ? null : context.getGuiGraphics();
   }
}
