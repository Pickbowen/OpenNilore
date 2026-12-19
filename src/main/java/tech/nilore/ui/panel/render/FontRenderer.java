package tech.nilore.ui.panel.render;

import java.awt.Color;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.utils.renderer.text.CustomTextRenderer;

/**
 * Adapter that gives Nilore's {@link CustomTextRenderer} the sizing contract the Zen panel
 * layout was written against.
 *
 * <p>Zen uses AWT fonts derived at {@code size / 2} GUI pixels. Nilore rasterises every TTF at
 * 32px and scales at draw time, so a Zen {@code size} maps to a render scale of
 * {@code size / (2 * 32)}.</p>
 */
public final class FontRenderer {
   private static final float BASE_RASTER_SIZE = 32.0F;
   private final CustomTextRenderer renderer;
   private final float size;
   private final float drawScale;

   public FontRenderer(CustomTextRenderer renderer, float size) {
      this.renderer = renderer;
      this.size = size;
      this.drawScale = size / (2.0F * BASE_RASTER_SIZE);
   }

   public float getSize() {
      return this.size;
   }

   public float getWidth(String text) {
      if (text == null || text.isEmpty() || this.renderer == null) {
         return 0.0F;
      }

      return this.renderer.getWidth(text, (double)this.drawScale);
   }

   public GlyphMetrics getMetrics() {
      // The panel vertically centres text with "centerY - capHeight / 2". Our draw() treats y as
      // the top of the ascent line, so the visual centre of capitals sits at y + size/4; exposing
      // size/2 as the centring metric keeps every label optically centred in its row.
      return new GlyphMetrics(this.size * 0.5F);
   }

   /**
    * Draws a single line with its top edge at {@code y} and returns the x position after the text.
    */
   public float draw(GuiGraphics guiGraphics, String text, float x, float y, int color) {
      if (text == null || text.isEmpty() || this.renderer == null || guiGraphics == null) {
         return x;
      }

      this.renderer.render(guiGraphics, text, (double)x, (double)y, new Color(color, true), false, (double)this.drawScale);
      return x + this.getWidth(text);
   }
}
