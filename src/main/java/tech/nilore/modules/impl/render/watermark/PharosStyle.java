package tech.nilore.modules.impl.render.watermark;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.Nilore;
import tech.nilore.modules.impl.render.Watermark;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.utils.renderer.text.CustomTextRenderer;

public final class PharosStyle {
   private static final float MARGIN = 8.0F;
   private static final float TITLE_SIZE = 36.0F;
   private static final float FPS_SIZE = 20.0F;
   private static final float PAD_X = 6.0F;
   private static final float PAD_Y = 4.0F;
   private static final float BASE_OFFSET = 5.0F;
   private static final float FPS_LIFT = 7.0F;
   private static final int TEXT_COLOR = 0xFFFFFFFF;
   private static final int FPS_COLOR = 0xFFFFFFFB;

   public void render(GuiGraphics guiGraphics, Watermark module, List<BlurRect> blurRects) {
      Minecraft minecraft = Minecraft.getInstance();
      CustomTextRenderer font = Fonts.opensans;
      float baseX = MARGIN - BASE_OFFSET;
      float baseY = MARGIN;
      float titleX = baseX + PAD_X;
      float titleY = baseY + PAD_Y + WmDraw.cap(TITLE_SIZE);
      WmDraw.text(guiGraphics, font, Nilore.CLIENT_NAME, (double)titleX, (double)titleY, TITLE_SIZE, TEXT_COLOR, false);
      String fps = String.valueOf(minecraft.getFps());
      float fpsX = baseX + PAD_X;
      float fpsY = titleY + WmDraw.cap(TITLE_SIZE) - FPS_LIFT + WmDraw.cap(FPS_SIZE);
      WmDraw.text(guiGraphics, font, fps, (double)fpsX, (double)fpsY, FPS_SIZE, FPS_COLOR, false);
   }
}
