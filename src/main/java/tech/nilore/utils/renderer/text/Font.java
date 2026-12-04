package tech.nilore.utils.renderer.text;

import tech.nilore.asm.patch.access.Access;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.Color;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.BufferUtils;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTTPackContext;
import org.lwjgl.stb.STBTTPackedchar;
import org.lwjgl.stb.STBTruetype;
import org.lwjgl.system.MemoryStack;

public class Font {
   private final int height;
   private final float scale;
   private final float ascent;
   private final Map<Integer, CharData> glyphs = new HashMap<>();
   private final int textureSize;
   private final Map<String, Double> widthCache = new HashMap<>();
   private Identifier guiTextureLocation;

   public Font(ByteBuffer buffer, int height, int from, int to, int textureSize, String name) {
      this(buffer, height, textureSize, 2, name, from, to);
   }

   public Font(ByteBuffer buffer, int height, int textureSize, int oversample, String name, int... ranges) {
      this.height = height;
      this.textureSize = textureSize;
      STBTTFontinfo fontInfo = STBTTFontinfo.create();
      STBTruetype.stbtt_InitFont(fontInfo, buffer);
      ByteBuffer bitmap = BufferUtils.createByteBuffer(textureSize * textureSize);
      STBTTPackContext packContext = STBTTPackContext.create();
      STBTruetype.stbtt_PackBegin(packContext, bitmap, textureSize, textureSize, 0, 1);
      STBTruetype.stbtt_PackSetOversampling(packContext, oversample, oversample);

      for (int i = 0; i + 1 < ranges.length; i += 2) {
         int from = ranges[i];
         int count = ranges[i + 1] - from + 1;
         if (count <= 0) {
            continue;
         }

         STBTTPackedchar.Buffer packed = STBTTPackedchar.create(count);
         if (!STBTruetype.stbtt_PackFontRange(packContext, buffer, 0, (float)height, from, packed)) {
            System.err.println("[Nilore] Font atlas overflow at 0x" + Integer.toHexString(from) + ": " + name);
         }

         for (int glyph = 0; glyph < count; glyph++) {
            this.glyphs.put(from + glyph, read(packed.get(glyph), textureSize));
         }
      }

      STBTruetype.stbtt_PackEnd(packContext);
      this.scale = STBTruetype.stbtt_ScaleForPixelHeight(fontInfo, (float)height);

      try (MemoryStack stack = MemoryStack.stackPush()) {
         IntBuffer ascent = stack.mallocInt(1);
         STBTruetype.stbtt_GetFontVMetrics(fontInfo, ascent, null, null);
         this.ascent = (float)ascent.get(0);
      }

      if (name != null) {
         this.guiTextureLocation = this.registerGuiTexture(name, bitmap, textureSize);
      }
   }

   private static CharData read(STBTTPackedchar packed, int textureSize) {
      float ipw = 1.0F / (float)textureSize;
      float iph = 1.0F / (float)textureSize;
      return new CharData(
         packed.xoff(),
         packed.yoff(),
         packed.xoff2(),
         packed.yoff2(),
         packed.x0() * ipw,
         packed.y0() * iph,
         packed.x1() * ipw,
         packed.y1() * iph,
         packed.xadvance()
      );
   }

   private Identifier registerGuiTexture(String name, ByteBuffer bitmap, int size) {
      NativeImage image = null;

      try {
         Minecraft minecraft = Minecraft.getInstance();
         if (minecraft == null || minecraft.getTextureManager() == null) {
            System.err.println("[Nilore] Cannot register font atlas texture - texture manager unavailable: " + name);
            return null;
         }

         image = new NativeImage(NativeImage.Format.RGBA, size, size, false);
         long pixels = (Long)Access.get(image, "pixels");
         ByteBuffer source = bitmap.duplicate();
         source.clear();

         for (int i = 0; i < size * size; i++) {
            int coverage = source.get(i) & 255;
            org.lwjgl.system.MemoryUtil.memPutInt(pixels + (long)i * 4L, coverage << 24 | 16777215);
         }

         Identifier location = Identifier.fromNamespaceAndPath("nilore", "font/" + name);
         DynamicTexture texture = new DynamicTexture(() -> "nilore-font-" + name, image);
         image = null;
         minecraft.getTextureManager().register(location, texture);
         return location;
      } catch (Throwable var8) {
         if (image != null) {
            image.close();
         }

         System.err.println("[Nilore] Failed to register font atlas texture " + name + ": " + var8);
         var8.printStackTrace(System.err);
         return null;
      }
   }

   public Identifier getTextureLocation() {
      return this.guiTextureLocation;
   }

   public int getTextureSize() {
      return this.textureSize;
   }

   public boolean has(int codePoint) {
      CharData data = this.glyphs.get(codePoint);
      return data != null && data.xAdvance > 0.0F;
   }

   public double getWidth(String string) {
      Double cached = this.widthCache.get(string);
      if (cached != null) {
         return cached;
      }

      double width = 0.0;

      for (int i = 0; i < string.length(); i++) {
         int cp = codePointAt(string, i);
         if (Character.isHighSurrogate(string.charAt(i)) && cp > 0xFFFF) {
            i++;
         }

         if (cp == 167 && i + 1 < string.length()) {
            char ctrl = string.charAt(i + 1);
            if ((ctrl == 'x' || ctrl == 'X') && isLegacyHexColorSequence(string, i)) {
               i += 13;
            } else {
               i++;
            }
         } else {
            CharData data = this.glyphs.get(cp);
            if (data != null) {
               width += (double)data.xAdvance;
            }
         }
      }

      this.widthCache.put(string, width);
      return width;
   }

   public double getHeight() {
      return (double)this.height;
   }

   public interface VertexSink {
      void vertex(double x, double y, double u, double v, int argb);
   }

   public double emit(VertexSink sink, String string, double x, double y, Color color, double scale, boolean shadow, float alpha) {
      Color currentColor = color;
      y += (double)(this.ascent * this.scale) * scale;
      double ratio = guiScale();

      for (int i = 0; i < string.length(); i++) {
         int cp = codePointAt(string, i);
         if (Character.isHighSurrogate(string.charAt(i)) && cp > 0xFFFF) {
            i++;
         }

         if (cp == 167 && i + 1 < string.length()) {
            char ctrl = string.charAt(i + 1);
            if ((ctrl == 'x' || ctrl == 'X') && isLegacyHexColorSequence(string, i)) {
               if (!shadow) {
                  int rgb = parseLegacyHexColor(string, i);
                  if (rgb != -1) {
                     currentColor = new Color(rgb);
                  }
               }

               i += 13;
               continue;
            }

            ChatFormatting byCode = ChatFormatting.getByCode(ctrl);
            if (byCode != null && !shadow) {
               if (byCode == ChatFormatting.RESET) {
                  currentColor = color;
               } else if (byCode.isColor()) {
                  currentColor = new Color(byCode.getColor());
               }
            }

            i++;
            continue;
         }

         CharData data = this.glyphs.get(cp);
         if (data == null) {
            continue;
         }

         int argb = toArgb(currentColor, alpha);
         double left = snap(x + (double)data.x0 * scale, ratio);
         double right = snap(x + (double)data.x1 * scale, ratio);
         double top = snap(y + (double)data.y0 * scale, ratio);
         double bottom = snap(y + (double)data.y1 * scale, ratio);
         if (right <= left || bottom <= top) {
            left = x + (double)data.x0 * scale;
            right = x + (double)data.x1 * scale;
            top = y + (double)data.y0 * scale;
            bottom = y + (double)data.y1 * scale;
         }

         sink.vertex(left, top, (double)data.u0, (double)data.v0, argb);
         sink.vertex(left, bottom, (double)data.u0, (double)data.v1, argb);
         sink.vertex(right, bottom, (double)data.u1, (double)data.v1, argb);
         sink.vertex(right, top, (double)data.u1, (double)data.v0, argb);
         x += (double)data.xAdvance * scale;
      }

      return x;
   }

   private static int codePointAt(String string, int index) {
      char first = string.charAt(index);
      if (Character.isHighSurrogate(first) && index + 1 < string.length()) {
         char second = string.charAt(index + 1);
         if (Character.isLowSurrogate(second)) {
            return Character.toCodePoint(first, second);
         }
      }

      return first;
   }

   private static double snap(double value, double ratio) {
      return Math.round(value * ratio) / ratio;
   }

   private static double guiScale() {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft == null || minecraft.getWindow() == null) {
         return 1.0;
      }

      return Math.max(1.0, (double)minecraft.getWindow().getGuiScale());
   }

   private static int toArgb(Color color, float alpha) {
      int a = Math.round((float)color.getAlpha() * alpha);
      a = Math.max(0, Math.min(255, a));
      return a << 24 | color.getRed() << 16 | color.getGreen() << 8 | color.getBlue();
   }

   private static boolean isLegacyHexColorSequence(String string, int startIndex) {
      if (startIndex + 13 >= string.length()) {
         return false;
      }

      if (string.charAt(startIndex) != 167) {
         return false;
      }

      char x = string.charAt(startIndex + 1);
      if (x != 'x' && x != 'X') {
         return false;
      }

      for (int pair = 0; pair < 6; pair++) {
         int sectionIndex = startIndex + 2 + pair * 2;
         if (string.charAt(sectionIndex) != 167) {
            return false;
         }

         char hexDigit = string.charAt(sectionIndex + 1);
         if (Character.digit(hexDigit, 16) == -1) {
            return false;
         }
      }

      return true;
   }

   private static int parseLegacyHexColor(String string, int startIndex) {
      if (!isLegacyHexColorSequence(string, startIndex)) {
         return -1;
      }

      int rgb = 0;

      for (int i = 0; i < 6; i++) {
         int digit = Character.digit(string.charAt(startIndex + 3 + i * 2), 16);
         rgb = rgb << 4 | digit;
      }

      return rgb;
   }
}
