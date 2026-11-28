package tech.nilore.modules.impl.render.watermark;

import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.apache.commons.io.output.ByteArrayOutputStream;
import org.lwjgl.BufferUtils;
import tech.nilore.utils.renderer.text.Font;
import tech.nilore.utils.renderer.text.TextQuadRenderState;
import tech.nilore.utils.Resources;

public final class WmFont {
   private final Font font;
   private final String glyph;
   private final int raster;
   private float alpha = 1.0F;

   public WmFont(String resource, int size, int codePoint, int textureSize, String name) {
      byte[] bytes = read(resource);
      ByteBuffer buffer = BufferUtils.createByteBuffer(bytes.length);
      buffer.put(bytes);
      buffer.flip();
      this.font = new Font(buffer, size, codePoint, codePoint, textureSize, name);
      this.raster = size;
      this.glyph = new String(Character.toChars(codePoint));
   }

   private static byte[] read(String resource) {
      try (InputStream in = Resources.open(resource)) {
         if (in == null) {
            throw new RuntimeException("Font not found: " + resource);
         }

         ByteArrayOutputStream out = new ByteArrayOutputStream();
         byte[] chunk = new byte[1024];

         int read;
         while ((read = in.read(chunk)) != -1) {
            out.write(chunk, 0, read);
         }

         return out.toByteArray();
      } catch (IOException e) {
         throw new RuntimeException("Failed to read font: " + resource, e);
      }
   }

   public void setAlpha(float alpha) {
      this.alpha = alpha;
   }

   public float width() {
      return (float)this.font.getWidth(this.glyph);
   }

   /** Width in screen units for the given draw size, independent of raster size. */
   public float widthAt(float size) {
      return this.width() * (size / (float)this.raster);
   }

   public float height() {
      return (float)this.font.getHeight();
   }

   public double scale(float size) {
      return (double)(size / (float)this.raster);
   }

   public void render(GuiGraphics guiGraphics, double x, double y, Color color, boolean shadow, double scale) {
      Identifier atlas = this.font.getTextureLocation();
      if (guiGraphics == null || atlas == null || scale == 0.0) {
         return;
      }

      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft == null || minecraft.getTextureManager() == null) {
         return;
      }

      AbstractTexture texture = minecraft.getTextureManager().getTexture(atlas);
      TextQuadRenderState state = TextQuadRenderState.build(
         this.font, texture.getTextureView(), texture.getSampler(), guiGraphics, this.glyph, x, y, color, shadow, scale, this.alpha
      );
      if (state == null) {
         return;
      }

      guiGraphics.submitGuiElementRenderState(state);
   }

   public void render(GuiGraphics guiGraphics, double x, double y, float size, int color, boolean shadow) {
      this.render(guiGraphics, x, y, new Color(color, true), shadow, this.scale(size));
   }

   public void renderCentered(GuiGraphics guiGraphics, double x, double centerY, float size, int color) {
      double scale = this.scale(size);
      this.render(guiGraphics, x, centerY - (double)this.font.getHeight() * scale / 2.0, new Color(color, true), false, scale);
   }

   public void renderGradient(GuiGraphics guiGraphics, double x, double y, float size, int topColor, int bottomColor, int bands) {
      double scale = this.scale(size);
      float height = (float)((double)this.font.getHeight() * scale);
      float width = (float)((double)this.font.getWidth(this.glyph) * scale);
      if (height <= 0.0F || width <= 0.0F || bands <= 0) {
         return;
      }

      int start = (int)Math.floor(y);
      int span = (int)Math.ceil(y + (double)height) - start;
      if (span <= 0) {
         return;
      }

      int left = (int)Math.floor(x);
      int right = (int)Math.ceil(x + (double)width);

      for (int i = 0; i < bands; i++) {
         int bandTop = start + Math.round((float)span * (float)i / (float)bands);
         int bandBottom = start + Math.round((float)span * (float)(i + 1) / (float)bands);
         if (bandBottom <= bandTop) {
            continue;
         }

         float position = ((float)i + 0.5F) / (float)bands;
         int color = WmDraw.mix(topColor, bottomColor, position);
         guiGraphics.enableScissor(left, bandTop, right, bandBottom);
         this.render(guiGraphics, x, y, new Color(color, true), false, scale);
         guiGraphics.disableScissor();
      }
   }
}
