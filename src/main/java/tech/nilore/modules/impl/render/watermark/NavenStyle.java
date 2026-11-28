package tech.nilore.modules.impl.render.watermark;

import java.awt.Color;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import tech.nilore.Version;
import tech.nilore.modules.impl.render.HUD;
import tech.nilore.modules.impl.render.Watermark;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.utils.renderer.text.CustomTextRenderer;

public final class NavenStyle {
   private static final int PANEL_X = 5;
   private static final int PANEL_Y = 5;
   private static final float WIDTH_PADDING = 14.0F;
   private static final float HEIGHT_PADDING = 8.0F;
   private static final float RADIUS = 5.0F;
   private static final int HEADER_HEIGHT = 3;
   public static final int HEADER_LIGHT = 0xFFBC5452;
   private static final float TEXT_X = 12.0F;
   private static final float TEXT_Y = 10.0F;
   private static final SimpleDateFormat CLOCK = new SimpleDateFormat("HH:mm:ss");

   public void render(GuiGraphics guiGraphics, Watermark module, List<BlurRect> blurRects) {
      Minecraft minecraft = Minecraft.getInstance();
      CustomTextRenderer font = Fonts.opensans;
      double scale = (double)module.watermarkSize.getCurrentValue();
      String text = "Nilore | " + Version.getVersion() + " | 1.21.11 | " + minecraft.getFps() + " FPS | " + CLOCK.format(new Date());
      float width = (float)font.getWidth(text, scale) + WIDTH_PADDING;
      float panelHeight = (float)font.getHeight(true, scale) + HEIGHT_PADDING;
      blurRects.add(new BlurRect(PANEL_X, PANEL_Y, width, panelHeight, RADIUS));

      int right = Mth.ceil(PANEL_X + width + 1.0F);
      int headerBottom = PANEL_Y + HEADER_HEIGHT;
      int bottom = Mth.ceil(PANEL_Y + panelHeight + 1.0F);
      guiGraphics.enableScissor(PANEL_X - 1, PANEL_Y - 1, right, headerBottom);
      try {
         RenderUtils.drawGradientRoundedRect(guiGraphics, PANEL_X, PANEL_Y, width, panelHeight, RADIUS, HEADER_LIGHT, HUD.headerColor);
      } finally {
         guiGraphics.disableScissor();
      }

      guiGraphics.enableScissor(PANEL_X - 1, headerBottom, right, bottom);
      try {
         RenderUtils.drawRoundedRect(guiGraphics, PANEL_X, PANEL_Y, width, panelHeight, RADIUS, HUD.bodyColor);
      } finally {
         guiGraphics.disableScissor();
      }
      font.render(guiGraphics, text, (double)TEXT_X, (double)TEXT_Y, Color.WHITE, true, scale);
   }
}
