package tech.nilore.modules.impl.render.watermark;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.Nilore;
import tech.nilore.Version;
import tech.nilore.modules.impl.render.Watermark;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.utils.renderer.GradientTheme;
import tech.nilore.utils.renderer.text.CustomTextRenderer;

public final class SimpleStyle {
   private static final float MARGIN = 8.0F;
   private static final float TEXT_SIZE = 24.0F;
   private static final int TEXT_COLOR = 0xFFFFFFFF;
   private static final int SEPARATOR_COLOR = 0xFF9E9E9E;
   private static final int TEXT_SHADOW_COLOR = 0x64000000;
   private static final int TINT_COLOR = 0x3C000000;
   private static final float PAD_X = 7.0F;
   private static final float PAD_Y = 4.0F;
   private static final float RADIUS = 6.0F;
   private static final float TEXT_RISE = 11.5F;

   public void render(GuiGraphics guiGraphics, Watermark module, List<BlurRect> blurRects) {
      Minecraft minecraft = Minecraft.getInstance();
      CustomTextRenderer font = Fonts.opensans;
      String clientName = Nilore.CLIENT_NAME;
      String version = Version.getVersion();
      String fpsText = minecraft.getFps() + "FPS";
      String separator = " | ";
      float nameWidth = WmDraw.width(font, clientName, TEXT_SIZE);
      float separatorWidth = WmDraw.width(font, separator, TEXT_SIZE);
      float versionWidth = WmDraw.width(font, version, TEXT_SIZE);
      float fpsWidth = WmDraw.width(font, fpsText, TEXT_SIZE);
      float lineHeight = WmDraw.line(TEXT_SIZE);
      float boxWidth = PAD_X * 2.0F + nameWidth + separatorWidth * 2.0F + versionWidth + fpsWidth;
      float boxHeight = lineHeight + PAD_Y * 2.0F;
      float x = MARGIN;
      float y = MARGIN;
      blurRects.add(new BlurRect(x, y, boxWidth, boxHeight, RADIUS));
      RenderUtils.drawRoundedRect(guiGraphics, x, y, boxWidth, boxHeight, RADIUS, TINT_COLOR);
      float textY = y + (boxHeight - lineHeight) / 2.0F + TEXT_RISE;
      float cursorX = x + PAD_X;
      int length = clientName.length();

      for (int i = 0; i < length; i++) {
         String character = String.valueOf(clientName.charAt(i));
         float position = length <= 1 ? 0.0F : (float)i / (float)(length - 1);
         int color = GradientTheme.RAINBOW.getColorAt((double)position, 90.0F, 100.0F).getRGB();
         WmDraw.text(guiGraphics, font, character, (double)cursorX, (double)textY, TEXT_SIZE, color, false);
         cursorX += WmDraw.width(font, character, TEXT_SIZE);
      }

      cursorX = this.drawPart(guiGraphics, font, separator, cursorX, textY, SEPARATOR_COLOR);
      cursorX = this.drawPart(guiGraphics, font, version, cursorX, textY, TEXT_COLOR);
      cursorX = this.drawPart(guiGraphics, font, separator, cursorX, textY, SEPARATOR_COLOR);
      this.drawPart(guiGraphics, font, fpsText, cursorX, textY, TEXT_COLOR);
   }

   private float drawPart(GuiGraphics guiGraphics, CustomTextRenderer font, String text, float x, float y, int color) {
      WmDraw.text(guiGraphics, font, text, (double)(x + 0.5F), (double)(y + 0.5F), TEXT_SIZE, TEXT_SHADOW_COLOR, false);
      WmDraw.text(guiGraphics, font, text, (double)x, (double)y, TEXT_SIZE, color, false);
      return x + WmDraw.width(font, text, TEXT_SIZE);
   }
}
