package tech.nilore.modules.impl.render.watermark;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.Nilore;
import tech.nilore.Version;
import tech.nilore.modules.impl.render.Watermark;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.utils.renderer.text.CustomTextRenderer;

public final class DynamicIslandStyle {
   private static final float CONTENT_HEIGHT = 25.0F;
   private static final float WIDTH_PADDING = 30.0F;
   private static final float HEIGHT_PADDING = 3.0F;
   private static final float RADIUS = 12.0F;
   private static final float TOP_MARGIN = 25.0F;
   private static final float ANCHOR_SIZE = 25.0F;
   private static final int BACKGROUND = 0x28000000;
   private static final int PRIMARY = 0xFFAAAAAA;
   private static final int SHADOW = 0x64000000;
   private static final float MARK_SIZE = 36.0F;
   private static final float SUB_SIZE = 12.0F;
   private static final float SEPARATOR_GAP = 12.0F;
   private static final float MIN_TEXT_WIDTH = 40.0F;
   private static final float MAX_DELTA = 0.033333335F;
   private final WmFont mark = new WmFont("/assets/nilore/fonts/nilore_mark.ttf", 36, 78, 256, "watermark_island_mark");
   private final Spring widthSpring = new Spring(300.0F, 1.2F, 20.0F, 170.0F);
   private final Spring heightSpring = new Spring(300.0F, 1.2F, 20.0F, CONTENT_HEIGHT);
   private long lastFrame;

   public void render(GuiGraphics guiGraphics, Watermark module, List<BlurRect> blurRects) {
      Minecraft minecraft = Minecraft.getInstance();
      CustomTextRenderer font = Fonts.opensans;
      long now = System.currentTimeMillis();
      boolean first = this.lastFrame == 0L;
      if (first) {
         this.lastFrame = now;
      }

      float delta = Math.min((float)(now - this.lastFrame) / 1000.0F, MAX_DELTA);
      this.lastFrame = now;
      String line1 = Nilore.CLIENT_NAME + " " + Version.getVersion();
      String line2 = WmDraw.server() + " | " + WmDraw.ping() + "ms";
      float line1Width = WmDraw.width(font, line1, SUB_SIZE);
      float line2Width = WmDraw.width(font, line2, SUB_SIZE);
      float separatorWidth = WmDraw.width(font, "|", SUB_SIZE);
      float markWidth = this.mark.width();
      float textWidth = Math.max(MIN_TEXT_WIDTH, Math.max(line1Width, line2Width));
      float contentWidth = markWidth + SEPARATOR_GAP * 2.0F + separatorWidth + SEPARATOR_GAP * 2.0F + textWidth;
      this.widthSpring.target(contentWidth);
      this.heightSpring.target(CONTENT_HEIGHT);
      if (first) {
         this.widthSpring.reset(contentWidth);
         this.heightSpring.reset(CONTENT_HEIGHT);
      }

      this.widthSpring.update(delta);
      this.heightSpring.update(delta);
      float islandWidth = Math.max(0.0F, this.widthSpring.value() + WIDTH_PADDING);
      float islandHeight = Math.max(0.0F, this.heightSpring.value() + HEIGHT_PADDING);
      float islandX = ((float)minecraft.getWindow().getGuiScaledWidth() - islandWidth) / 2.0F;
      float anchorCenterY = TOP_MARGIN + ANCHOR_SIZE / 2.0F;
      float islandY = anchorCenterY - islandHeight / 2.0F;
      blurRects.add(new BlurRect(islandX, islandY, islandWidth, islandHeight, RADIUS));
      RenderUtils.drawRoundedRect(guiGraphics, islandX, islandY, islandWidth, islandHeight, RADIUS, BACKGROUND);
      float drawX = islandX + (islandWidth - contentWidth) / 2.0F - 1.0F;
      float centerY = islandY + islandHeight / 2.0F + 1.0F;
      this.mark.renderCentered(guiGraphics, (double)drawX, (double)centerY, MARK_SIZE, 0xFFFFFFFF);
      drawX += markWidth + SEPARATOR_GAP;
      this.label(guiGraphics, font, "|", drawX, centerY, PRIMARY);
      drawX += separatorWidth + SEPARATOR_GAP;
      float lineHeight = WmDraw.line(SUB_SIZE);
      float blockTop = centerY - lineHeight;
      this.label(guiGraphics, font, line1, drawX, blockTop + lineHeight / 2.0F, 0xFFFFFFFF);
      this.label(guiGraphics, font, line2, drawX, blockTop + lineHeight * 1.5F + 1.0F, PRIMARY);
   }

   private void label(GuiGraphics guiGraphics, CustomTextRenderer font, String text, float x, float centerY, int color) {
      float height = WmDraw.height(font, SUB_SIZE);
      WmDraw.text(guiGraphics, font, text, (double)(x + 0.5F), (double)(centerY - height / 2.0F + 0.5F), SUB_SIZE, SHADOW, false);
      WmDraw.text(guiGraphics, font, text, (double)x, (double)(centerY - height / 2.0F), SUB_SIZE, color, false);
   }
}
