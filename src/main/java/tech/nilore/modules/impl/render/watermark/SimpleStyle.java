package tech.nilore.modules.impl.render.watermark;

import java.util.List;
import java.util.Locale;
import java.text.SimpleDateFormat;
import java.util.Date;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.modules.impl.render.Watermark;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.utils.renderer.text.CustomTextRenderer;

public final class SimpleStyle {
   private static final float MARGIN = 6.16F;
   private static final float TEXT_SIZE = 11.088F;
   private static final float PAD_X = 8.624F;
   private static final float PAD_Y = 4.928F;
   private static final float GROUP_GAP = 14.168F;
   private static final float UNIT_GAP = 2.464F;
   private static final float MIN_HEIGHT = 20.944F;
   private static final int PANEL_TOP = 0x6B000000;
   private static final int PANEL_BOTTOM = 0x52000000;
   private static final int EDGE_COLOR = 0x24FFFFFF;
   private static final int VALUE_COLOR = 0xFFFFFFFF;
   private static final int UNIT_COLOR = 0xFFAAAAAA;
   private static final SimpleDateFormat CLOCK_TIME = new SimpleDateFormat("hh:mm", Locale.US);
   private static final SimpleDateFormat CLOCK_SUFFIX = new SimpleDateFormat("a", Locale.US);

   public void render(GuiGraphics guiGraphics, Watermark module, List<BlurRect> blurRects) {
      Minecraft minecraft = Minecraft.getInstance();
      CustomTextRenderer font = Fonts.opensans;
      int ping = WmDraw.ping();
      Date now = new Date();
      String[] values = {
         "nilore.dev",
         CLOCK_TIME.format(now),
         Integer.toString(Math.max(0, minecraft.getFps())),
         ping < 0 ? "--" : Integer.toString(ping)
      };
      String[] units = {"", CLOCK_SUFFIX.format(now), "fps", "ms"};
      float[] valueWidths = new float[values.length];
      float[] unitWidths = new float[units.length];
      float contentWidth = 0.0F;

      for (int i = 0; i < values.length; i++) {
         valueWidths[i] = WmDraw.width(font, values[i], TEXT_SIZE);
         unitWidths[i] = WmDraw.width(font, units[i], TEXT_SIZE);
         contentWidth += valueWidths[i];
         if (!units[i].isEmpty()) {
            contentWidth += UNIT_GAP + unitWidths[i];
         }
      }

      contentWidth += GROUP_GAP * 3.0F;
      float textHeight = WmDraw.height(font, TEXT_SIZE);
      float boxHeight = Math.max(textHeight + PAD_Y * 2.0F, MIN_HEIGHT);
      float boxWidth = contentWidth + PAD_X * 2.0F;
      float radius = boxHeight * 0.5F;
      blurRects.add(new BlurRect(MARGIN, MARGIN, boxWidth, boxHeight, radius));
      RenderUtils.drawRoundedRect(guiGraphics, MARGIN, MARGIN, boxWidth, boxHeight, radius, EDGE_COLOR);
      RenderUtils.drawGradientRoundedRect(
         guiGraphics, MARGIN + 0.28F, MARGIN + 0.28F, boxWidth - 0.56F, boxHeight - 0.56F, radius - 0.21F, PANEL_TOP, PANEL_BOTTOM);

      float centerY = MARGIN + boxHeight * 0.5F;
      float cursorX = MARGIN + PAD_X;
      for (int i = 0; i < values.length; i++) {
         centered(guiGraphics, font, values[i], cursorX, centerY, VALUE_COLOR);
         cursorX += valueWidths[i];
         if (!units[i].isEmpty()) {
            cursorX += UNIT_GAP;
            centered(guiGraphics, font, units[i], cursorX, centerY, UNIT_COLOR);
            cursorX += unitWidths[i];
         }

         if (i < values.length - 1) {
            cursorX += GROUP_GAP;
         }
      }
   }

   private static void centered(GuiGraphics guiGraphics, CustomTextRenderer font, String text, float x, float centerY, int color) {
      float height = WmDraw.height(font, TEXT_SIZE);
      WmDraw.text(
         guiGraphics, font, text, Math.rint((double)x), Math.rint((double)(centerY - height * 0.5F)), TEXT_SIZE, color, false);
   }
}
