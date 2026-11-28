package tech.nilore.modules.impl.render.arraylist;

import java.awt.Color;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.renderer.GradientTheme;

public final class ArrayListRowRenderer {
   public static final String CUSTOM_THEME = "Custom";
   public static final float TEXT_PADDING = 1.5F;

   private ArrayListRowRenderer() {
   }

   public static float rowWidth(float textWidth) {
      return textWidth + TEXT_PADDING * 2.0F;
   }

   public static double position(long time, int speed, int rowIndex, int offsetStep) {
      int safeSpeed = Math.max(1, speed);
      double cycle = (double)time / (safeSpeed * 1000.0);
      // Spread short lists across the palette instead of clustering on one stop.
      double rowOffset = (double)rowIndex * offsetStep / 180.0;
      double position = cycle + rowOffset;
      return position - Math.floor(position);
   }

   public static int rowColor(int rowIndex, String themeName, int speed, int offsetStep, float saturation, float brightness, int customColor1, int customColor2) {
      return rowColorAt(position(System.currentTimeMillis(), speed, rowIndex, offsetStep), themeName, saturation, brightness, customColor1, customColor2);
   }

   public static int rowColorAt(double position, String themeName, float saturation, float brightness, int customColor1, int customColor2) {
      double wrapped = position - Math.floor(position);
      if (CUSTOM_THEME.equals(themeName)) {
         double progress = 1.0 - Math.abs(2.0 * wrapped - 1.0);
         return interpolate(customColor1, customColor2, progress);
      }

      Color themeColor = GradientTheme.fromName(themeName).getColorAt(wrapped, 100.0F, brightness);
      float[] hsb = Color.RGBtoHSB(themeColor.getRed(), themeColor.getGreen(), themeColor.getBlue(), null);
      float saturationScale = Math.max(0.0F, Math.min(1.0F, saturation / 100.0F));
      // Keep each theme's relative softness while restoring vivid HUD text.
      hsb[1] = (0.70F + hsb[1] * 0.30F) * saturationScale;
      return Color.HSBtoRGB(hsb[0], hsb[1], hsb[2]);
   }

   public static int packColor(float red, float green, float blue) {
      return 0xFF000000 | (clampChannel(red) << 16) | (clampChannel(green) << 8) | clampChannel(blue);
   }

   public static int interpolate(int colorA, int colorB, double progress) {
      double inverse = 1.0 - progress;
      int red = (int)((double)(colorA >> 16 & 0xFF) * inverse + (double)(colorB >> 16 & 0xFF) * progress);
      int green = (int)((double)(colorA >> 8 & 0xFF) * inverse + (double)(colorB >> 8 & 0xFF) * progress);
      int blue = (int)((double)(colorA & 0xFF) * inverse + (double)(colorB & 0xFF) * progress);
      int alpha = (int)((double)(colorA >> 24 & 0xFF) * inverse + (double)(colorB >> 24 & 0xFF) * progress);
      return (alpha & 0xFF) << 24 | (red & 0xFF) << 16 | (green & 0xFF) << 8 | blue & 0xFF;
   }

   public static int backgroundColor(int rgb, float alphaScale) {
      int alpha = clampChannel(alphaScale * 255.0F);
      return alpha << 24 | rgb & 0xFFFFFF;
   }

   public static void drawRow(GuiGraphics guiGraphics, float x, float y, float width, float height, float radius, int color) {
      if (width <= 0.0F || height <= 0.0F) {
         return;
      }

      if (radius <= 0.0F) {
         RenderUtils.fillBound(guiGraphics, x, y, width, height, color);
      } else {
         RenderUtils.drawRoundedRect(guiGraphics, x, y, width, height, radius, color);
      }
   }

   private static int clampChannel(float value) {
      return Math.max(0, Math.min(255, Math.round(value)));
   }
}
