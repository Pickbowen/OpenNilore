package tech.nilore.utils.renderer.text;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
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
import tech.nilore.utils.Resources;

public class CustomTextRenderer {
   private static float alpha = 1.0F;

   private final Font font;
   private CustomTextRenderer fallback;

   public CustomTextRenderer(String name, int size, int textureSize, int oversample, int... ranges) {
      this(name, ".ttf", size, textureSize, oversample, ranges);
   }

   public CustomTextRenderer(String name, String extension, int size, int textureSize, int oversample, int... ranges) {
      InputStream in = Resources.open("/assets/nilore/fonts/" + name + extension);
      if (in == null) {
         throw new RuntimeException("Font not found: " + name);
      }

      byte[] bytes;
      try {
         ByteArrayOutputStream out = new ByteArrayOutputStream();
         byte[] buffer = new byte[1024];
         int len;
         while ((len = in.read(buffer)) != -1) {
            out.write(buffer, 0, len);
         }
         bytes = out.toByteArray();
      } catch (IOException e) {
         throw new RuntimeException("Failed to read font: " + name, e);
      }

      ByteBuffer buffer = BufferUtils.createByteBuffer(bytes.length).put(bytes);
      ((java.nio.Buffer)buffer).flip();
      this.font = new Font(buffer, size, textureSize, oversample, name, ranges);
   }

   public void setFallback(CustomTextRenderer fallback) {
      this.fallback = fallback;
   }

   public void setAlpha(float value) {
      alpha = value;
   }

   public float getWidth(String text, double scale) {
      return (float)this.getWidth(text, false, scale);
   }

   public double getWidth(String text, boolean shadow, double scale) {
      if (text == null || text.isEmpty()) {
         return 0.0;
      }

      CustomTextRenderer renderer = this.select(text);
      return (renderer.font.getWidth(text) + (double)(shadow ? 0.5F : 0.0F)) * scale;
   }

   public double getHeight(boolean shadow, double scale) {
      return (this.font.getHeight() + (double)(shadow ? 0.5F : 0.0F)) * scale;
   }

   public double render(GuiGraphics guiGraphics, String text, double x, double y, Color color, boolean shadow, double scale) {
      if (text == null || text.isEmpty()) {
         return x;
      }

      return this.select(text).submit(guiGraphics, text, x, y, color, shadow, scale);
   }

   private CustomTextRenderer select(String text) {
      if (this.canRender(text) || this.fallback == null) {
         return this;
      }

      return this.fallback.canRender(text) ? this.fallback : this;
   }

   private boolean canRender(String text) {
      for (int i = 0; i < text.length(); i++) {
         int cp = text.codePointAt(i);
         if (Character.charCount(cp) == 2) {
            i++;
         }

         if (cp == 167 && i + 1 < text.length()) {
            i++;
            continue;
         }

         if (!this.font.has(cp)) {
            return false;
         }
      }

      return true;
   }

   private double submit(GuiGraphics guiGraphics, String text, double x, double y, Color color, boolean shadow, double scale) {
      double width = this.font.getWidth(text) * scale;
      Identifier atlas = this.font.getTextureLocation();
      if (guiGraphics == null || atlas == null || scale == 0.0) {
         return width;
      }

      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft == null || minecraft.getTextureManager() == null) {
         return width;
      }

      AbstractTexture texture = minecraft.getTextureManager().getTexture(atlas);
      TextQuadRenderState state = TextQuadRenderState.build(
         this.font, texture.getTextureView(), sampler(), guiGraphics, text, x, y, color, shadow, scale, alpha
      );
      if (state != null) {
         guiGraphics.submitGuiElementRenderState(state);
      }

      return x + width;
   }

   private static GpuSampler sampler() {
      return RenderSystem.getSamplerCache()
         .getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, false);
   }
}
