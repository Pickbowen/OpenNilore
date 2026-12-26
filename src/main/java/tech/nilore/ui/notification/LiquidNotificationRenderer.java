package tech.nilore.ui.notification;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.awt.Color;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2f;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.renderer.Fonts;

final class LiquidNotificationRenderer {
   static final float HEIGHT = 34.0F;
   static final float TITLE_SCALE = 0.32F;
   static final float ICON_SCALE = 0.5F;
   private static final float MIN_WIDTH = 130.0F;
   private static final float MAX_WIDTH = 240.0F;
   private static final float TEXT_X = 35.0F;
   private static final float TEXT_RIGHT = 12.0F;
   private static final float ICON_X = 18.0F;
   private static final float INSET = 0.0F;
   private static final int SURFACE = 0xFF101722;
   private static final int ON_SURFACE = 0xFFF4F6FA;
   private static final int ICON_INFO = 0xE88E;
   private static final int ICON_SUCCESS = 0xE5CA;
   private static final int ICON_WARNING = 0xE002;
   private static final int ICON_ERROR = 0xE001;
   private static final int ARC_SAMPLES = 20;
   private static final int WAVE_ROWS = 64;
   private static final float[] CREST_COLUMNS = {-1.2F, -0.5F, 0.0F, 0.5F, 1.2F};

   private LiquidNotificationRenderer() {
   }

   static float width(String message) {
      float text = Fonts.harmony.getWidth(message == null ? "" : message, TITLE_SCALE);
      return Math.min(MAX_WIDTH, Math.max(MIN_WIDTH, TEXT_X + text + TEXT_RIGHT));
   }

   static String icon(NotificationLevel level) {
      int cp = switch (level) {
         case SUCCESS -> ICON_SUCCESS;
         case WARNING -> ICON_WARNING;
         case ERROR -> ICON_ERROR;
         default -> ICON_INFO;
      };
      return new String(Character.toChars(cp));
   }

   static void render(GuiGraphics graphics, float x, float y, float w, float h, float alpha, float progress,
                      float phase, int accent, NotificationLevel level, String message) {
      float radius = Math.min(w, h) * 0.5F;
      float cx = x + w * 0.5F;
      float cy = y + h * 0.5F;
      int surface = SURFACE;
      int highlight = mix(ON_SURFACE, accent, 0.25F);
      int fill = mix(surface, accent, 0.58F * 0.74F);

      RenderUtils.drawRoundedRect(graphics, x, y, w, h, radius, withAlpha(surface, 0.89F * alpha));

      Mesh mesh = new Mesh();
      float halfW = w * 0.5F;
      float halfH = h * 0.5F;
      float innerHalfW = (w - INSET * 2.0F) * 0.5F;
      float innerHalfH = (h - INSET * 2.0F) * 0.5F;
      float innerRadius = Math.min(innerHalfW, innerHalfH);
      float fraction = clamp(progress);
      float amplitude = Math.min(halfH / 16.0F, 1.5F);
      float live = smoothstep(0.0F, 0.025F, fraction);
      int fillColor = withAlpha(fill, 0.97F * alpha);
      int highlightColor = highlight;

      float[] edge = new float[WAVE_ROWS + 1];
      float[] rightClip = new float[WAVE_ROWS + 1];
      float[] leftClip = new float[WAVE_ROWS + 1];
      float[] walls = new float[WAVE_ROWS + 1];
      for (int row = 0; row <= WAVE_ROWS; row++) {
         float f = (float)row / (float)WAVE_ROWS;
         float py = -innerHalfH + f * innerHalfH * 2.0F;
         float v = clamp(0.5F + py / (2.0F * halfH));
         float wall = (float)Math.pow(Math.abs(v - 0.5F) * 2.0F, 3.0);
         float ripple = amplitude * (1.55F * (float)Math.sin(v * 4.7F + phase)
            + 0.55F * (float)Math.sin(v * 11.0F - 2.0F * phase) + 1.30F * wall);
         float liquidEdge = lerp(-halfW - 2.0F, halfW * 0.94F, fraction) + ripple;
         float chord = (float)Math.sqrt(Math.max(0.0F, innerRadius * innerRadius - py * py));
         float span = innerHalfW - innerRadius;
         leftClip[row] = cx - span - chord;
         rightClip[row] = cx + span + chord;
         edge[row] = cx - liquidEdge;
         walls[row] = wall;
      }

      for (int row = 0; row < WAVE_ROWS; row++) {
         float y0 = cy - innerHalfH + (float)row / (float)WAVE_ROWS * innerHalfH * 2.0F;
         float y1 = cy - innerHalfH + (float)(row + 1) / (float)WAVE_ROWS * innerHalfH * 2.0F;
         float left0 = Math.max(leftClip[row], edge[row]);
         float left1 = Math.max(leftClip[row + 1], edge[row + 1]);
         float right0 = rightClip[row];
         float right1 = rightClip[row + 1];
         if (left0 < right0 && left1 < right1 && fraction > 0.0F) {
            mesh.quad(left0, y0, left1, y1, right1, y1, right0, y0,
               fillColor, fillColor, fillColor, fillColor);
         }
      }

      if (live > 0.001F) {
         for (int row = 0; row < WAVE_ROWS; row++) {
            float y0 = cy - innerHalfH + (float)row / (float)WAVE_ROWS * innerHalfH * 2.0F;
            float y1 = cy - innerHalfH + (float)(row + 1) / (float)WAVE_ROWS * innerHalfH * 2.0F;
            float e0 = edge[row];
            float e1 = edge[row + 1];
            if (e0 < leftClip[row] - 1.5F || e0 > rightClip[row] + 1.5F) {
               continue;
            }
            for (int column = 0; column < CREST_COLUMNS.length - 1; column++) {
               float o0 = CREST_COLUMNS[column];
               float o1 = CREST_COLUMNS[column + 1];
               float x00 = Mth.clamp(e0 + o0, leftClip[row], rightClip[row]);
               float x01 = Mth.clamp(e0 + o1, leftClip[row], rightClip[row]);
               float x10 = Mth.clamp(e1 + o0, leftClip[row + 1], rightClip[row + 1]);
               float x11 = Mth.clamp(e1 + o1, leftClip[row + 1], rightClip[row + 1]);
               int c00 = withAlpha(highlightColor, crestWeight(o0, walls[row], live) * alpha);
               int c01 = withAlpha(highlightColor, crestWeight(o1, walls[row], live) * alpha);
               int c11 = withAlpha(highlightColor, crestWeight(o1, walls[row + 1], live) * alpha);
               int c10 = withAlpha(highlightColor, crestWeight(o0, walls[row + 1], live) * alpha);
               if (((c00 | c01 | c11 | c10) >>> 24) == 0) {
                  continue;
               }
               mesh.quad(x00, y0, x10, y1, x11, y1, x01, y0, c00, c10, c11, c01);
            }
         }
      }

      mesh.flush(graphics);

      float iconWidth = Fonts.materialIcons.getWidth(icon(level), ICON_SCALE);
      float iconHeight = (float)Fonts.materialIcons.getHeight(false, ICON_SCALE);
      float textHeight = (float)Fonts.harmony.getHeight(true, TITLE_SCALE);
      Fonts.materialIcons.setAlpha(clamp(alpha));
      Fonts.materialIcons.render(graphics, icon(level), x + ICON_X - iconWidth * 0.5F, y + (h - iconHeight) * 0.5F,
         new Color(withAlpha(accent, 1.0F), true), false, ICON_SCALE);
      Fonts.materialIcons.setAlpha(1.0F);
      String text = truncate(message == null ? "" : message, TITLE_SCALE, w - TEXT_X - TEXT_RIGHT);
      Fonts.harmony.setAlpha(clamp(alpha));
      Fonts.harmony.render(graphics, text, x + TEXT_X, y + (h - textHeight) * 0.5F,
         new Color(withAlpha(ON_SURFACE, 1.0F), true), true, TITLE_SCALE);
      Fonts.harmony.setAlpha(1.0F);
   }

   static String truncate(String text, float scale, float maxWidth) {
      if (text == null || text.isEmpty() || Fonts.harmony.getWidth(text, scale) <= maxWidth + 0.05F) {
         return text;
      }
      String ellipsis = "...";
      float budget = maxWidth - Fonts.harmony.getWidth(ellipsis, scale);
      if (budget <= 0.0F) {
         return ellipsis;
      }
      int low = 0;
      int high = text.length();
      while (low < high) {
         int mid = low + high + 1 >> 1;
         if (Fonts.harmony.getWidth(text.substring(0, mid), scale) <= budget) {
            low = mid;
         } else {
            high = mid - 1;
         }
      }
      return text.substring(0, low) + ellipsis;
   }

   private static float crestWeight(float offset, float wall, float live) {
      float line = (float)Math.exp(-Math.abs(offset) / 0.38F);
      float focus = (float)Math.exp(-Math.abs(offset) * 0.36F);
      float weight = 0.68F * line + 0.18F * focus * (0.65F + wall);
      return Math.min(0.82F, weight) * live;
   }

   private static int mix(int from, int to, float t) {
      t = clamp(t);
      int a = Math.round(Mth.lerp(t, from >>> 24 & 0xFF, to >>> 24 & 0xFF));
      int r = Math.round(Mth.lerp(t, from >> 16 & 0xFF, to >> 16 & 0xFF));
      int g = Math.round(Mth.lerp(t, from >> 8 & 0xFF, to >> 8 & 0xFF));
      int b = Math.round(Mth.lerp(t, from & 0xFF, to & 0xFF));
      return a << 24 | r << 16 | g << 8 | b;
   }

   private static int withAlpha(int color, float alpha) {
      return Math.round(clamp(alpha) * 255.0F) << 24 | color & 0xFFFFFF;
   }

   private static float lerp(float from, float to, float t) {
      return from + (to - from) * t;
   }

   private static float smoothstep(float edge0, float edge1, float value) {
      float t = clamp((value - edge0) / Math.max(0.0001F, edge1 - edge0));
      return t * t * (3.0F - 2.0F * t);
   }

   private static float clamp(float value) {
      return Math.max(0.0F, Math.min(1.0F, value));
   }

   private static final class Mesh {
      private float[] positions = new float[512];
      private int[] colors = new int[256];
      private int vertices;
      private int positionCount;

      private void quad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3,
                        int c0, int c1, int c2, int c3) {
         this.vertex(x0, y0, c0);
         this.vertex(x1, y1, c1);
         this.vertex(x2, y2, c2);
         this.vertex(x3, y3, c3);
      }

      private void vertex(float x, float y, int color) {
         if ((this.vertices + 1) * 2 > this.positions.length) {
            float[] grownPositions = new float[this.positions.length * 2];
            System.arraycopy(this.positions, 0, grownPositions, 0, this.positionCount);
            this.positions = grownPositions;
            int[] grownColors = new int[this.colors.length * 2];
            System.arraycopy(this.colors, 0, grownColors, 0, this.vertices);
            this.colors = grownColors;
         }
         this.positions[this.positionCount++] = x;
         this.positions[this.positionCount++] = y;
         this.colors[this.vertices++] = color;
      }

      private void flush(GuiGraphics graphics) {
         if (this.vertices == 0) {
            return;
         }
         Matrix3x2f pose = new Matrix3x2f(graphics.pose());
         graphics.submitGuiElementRenderState(new State(
            pose, graphics.peekScissorStack(), this.positions, this.colors, this.vertices
         ));
      }
   }

   private static final class State implements GuiElementRenderState {
      private final Matrix3x2f pose;
      @Nullable
      private final ScreenRectangle scissor;
      @Nullable
      private final ScreenRectangle bounds;
      private final float[] positions;
      private final int[] colors;
      private final int vertices;

      private State(Matrix3x2f pose, @Nullable ScreenRectangle scissor, float[] positions, int[] colors, int vertices) {
         this.pose = pose;
         this.scissor = scissor;
         this.positions = positions;
         this.colors = colors;
         this.vertices = vertices;
         float minX = Float.MAX_VALUE;
         float minY = Float.MAX_VALUE;
         float maxX = -Float.MAX_VALUE;
         float maxY = -Float.MAX_VALUE;
         for (int i = 0; i < vertices * 2; i += 2) {
            minX = Math.min(minX, positions[i]);
            minY = Math.min(minY, positions[i + 1]);
            maxX = Math.max(maxX, positions[i]);
            maxY = Math.max(maxY, positions[i + 1]);
         }
         ScreenRectangle rectangle = new ScreenRectangle(
            Mth.floor(minX), Mth.floor(minY), Mth.ceil(maxX) - Mth.floor(minX), Mth.ceil(maxY) - Mth.floor(minY)
         ).transformMaxBounds(pose);
         this.bounds = scissor != null ? scissor.intersection(rectangle) : rectangle;
      }

      @Override
      public void buildVertices(VertexConsumer consumer) {
         for (int i = 0; i < this.vertices; i++) {
            consumer.addVertexWith2DPose(this.pose, this.positions[i * 2], this.positions[i * 2 + 1])
               .setColor(this.colors[i]);
         }
      }

      @Override
      public RenderPipeline pipeline() {
         return RenderPipelines.GUI;
      }

      @Override
      public TextureSetup textureSetup() {
         return TextureSetup.noTexture();
      }

      @Nullable
      @Override
      public ScreenRectangle scissorArea() {
         return this.scissor;
      }

      @Nullable
      @Override
      public ScreenRectangle bounds() {
         return this.bounds;
      }
   }
}
