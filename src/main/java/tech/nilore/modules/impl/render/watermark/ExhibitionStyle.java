package tech.nilore.modules.impl.render.watermark;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.Nilore;
import tech.nilore.modules.Module;
import tech.nilore.modules.impl.render.HUD;
import tech.nilore.modules.impl.render.Watermark;
import tech.nilore.modules.impl.render.arraylist.ArrayListRowRenderer;

public final class ExhibitionStyle {
   private static final float MARGIN = 8.0F;
   private static final int BRACKET_COLOR = 0xFF9E9E9E;
   private static final int CONTENT_COLOR = 0xFFFFFFFF;
   private static final double TEXT_SPREAD = 0.5;

   private double position(int offset, int glyphWidth, int totalWidth) {
      HUD hud = hud();
      double cycle = hud == null
         ? 0.0
         : ArrayListRowRenderer.position(
            System.currentTimeMillis(), (int)hud.rainbowSpeed.getCurrentValue(), 0, 0);
      double horizontal = (offset + glyphWidth * 0.5) / Math.max(1, totalWidth) * TEXT_SPREAD;
      double position = cycle + horizontal;
      return position - Math.floor(position);
   }

   private int theme(int offset, int glyphWidth, int totalWidth) {
      HUD hud = hud();
      if (hud == null) {
         return CONTENT_COLOR;
      }
      if (!hud.rainbow.getCurrentValue()) {
         return CONTENT_COLOR;
      }
      return ArrayListRowRenderer.rowColorAt(
         position(offset, glyphWidth, totalWidth),
         hud.gradientTheme.getCurrentMode(),
         hud.gradientSaturation.getCurrentValue(),
         hud.gradientBrightness.getCurrentValue(),
         ArrayListRowRenderer.packColor(
            hud.customColor1R.getCurrentValue(), hud.customColor1G.getCurrentValue(), hud.customColor1B.getCurrentValue()),
         ArrayListRowRenderer.packColor(
            hud.customColor2R.getCurrentValue(), hud.customColor2G.getCurrentValue(), hud.customColor2B.getCurrentValue())
      );
   }

   private int leftColor(int offset, int glyphWidth, int totalWidth) {
      return this.theme(offset, glyphWidth, totalWidth);
   }

   private static HUD hud() {
      try {
         Module module = Nilore.getInstance().getModuleManager().getModule(HUD.class);
         return module instanceof HUD hud ? hud : null;
      } catch (RuntimeException e) {
         return null;
      }
   }

   public void render(GuiGraphics guiGraphics, Watermark module, List<BlurRect> blurRects) {
      Minecraft minecraft = Minecraft.getInstance();
      String name = Nilore.CLIENT_NAME;
      String fpsText = minecraft.getFps() + "fps";
      int ping = WmDraw.ping();
      String pingText = ping + "ms";
      int x = (int)MARGIN;
      int y = (int)MARGIN;
      int cursor = x;
      Font font = minecraft.font;
      int nameWidth = font.width(name);
      int gradientWidth = Math.max(nameWidth + 1, 180);
      for (int i = 0; i < name.length();) {
         int next = i + Character.charCount(name.codePointAt(i));
         String character = name.substring(i, next);
         int glyphWidth = font.width(character);
         guiGraphics.drawString(font, character, cursor, y, this.leftColor(cursor - x, glyphWidth, gradientWidth), false);
         cursor += glyphWidth;
         i = next;
      }

      guiGraphics.drawString(minecraft.font, " ", cursor, y, BRACKET_COLOR, false);
      cursor += minecraft.font.width(" ");
      boolean showFps = module.showFps.getCurrentValue();
      boolean showMs = module.showMs.getCurrentValue() && ping >= 0;
      if (showFps) {
         guiGraphics.drawString(minecraft.font, "[", cursor, y, BRACKET_COLOR, false);
         cursor += minecraft.font.width("[");
         guiGraphics.drawString(minecraft.font, fpsText, cursor, y, CONTENT_COLOR, false);
         cursor += minecraft.font.width(fpsText);
      }

      if (showFps && showMs) {
         guiGraphics.drawString(minecraft.font, "][", cursor, y, BRACKET_COLOR, false);
         cursor += minecraft.font.width("][");
      } else if (showFps) {
         guiGraphics.drawString(minecraft.font, "]", cursor, y, BRACKET_COLOR, false);
      }

      if (showMs) {
         if (!showFps) {
            guiGraphics.drawString(minecraft.font, "[", cursor, y, BRACKET_COLOR, false);
            cursor += minecraft.font.width("[");
         }

         guiGraphics.drawString(minecraft.font, pingText, cursor, y, CONTENT_COLOR, false);
         cursor += minecraft.font.width(pingText);
         guiGraphics.drawString(minecraft.font, "]", cursor, y, BRACKET_COLOR, false);
      }
   }
}
