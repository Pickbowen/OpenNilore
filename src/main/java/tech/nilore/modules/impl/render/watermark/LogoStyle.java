package tech.nilore.modules.impl.render.watermark;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.modules.impl.render.Watermark;
import tech.nilore.utils.renderer.GradientTheme;

public final class LogoStyle {
   private static final String LOGO = "N";
   private static final float LOGO_SIZE = 96.0F;
   private static final float LOGO_X = -2.0F;
   private static final float LOGO_Y = 18.0F;
   private static final int BANDS = 24;
   private final WmFont mark = new WmFont("/assets/nilore/fonts/nilore_mark.ttf", 96, 78, 512, "watermark_logo_mark");

   public void render(GuiGraphics guiGraphics, Watermark module, List<BlurRect> blurRects) {
      int topColor = GradientTheme.RAINBOW.getColorAt(0.0, 90.0F, 100.0F).getRGB();
      int bottomColor = GradientTheme.RAINBOW.getColorAt(1.0, 90.0F, 100.0F).getRGB();
      this.mark.renderGradient(guiGraphics, (double)LOGO_X, (double)(LOGO_Y + WmDraw.cap(LOGO_SIZE)), LOGO_SIZE, topColor, bottomColor, BANDS);
   }
}
