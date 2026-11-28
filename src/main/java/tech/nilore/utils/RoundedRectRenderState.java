package tech.nilore.utils;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2f;

public final class RoundedRectRenderState implements GuiElementRenderState {
   private final float[] inner;
   private final float[] outer;
   private final Matrix3x2f pose;
   private final int startColor;
   private final int endColor;
   private final boolean vertical;
   private final float gradientStart;
   private final float gradientLength;
   @Nullable
   private final ScreenRectangle scissorArea;
   @Nullable
   private final ScreenRectangle bounds;

   public RoundedRectRenderState(float[] perimeter, Matrix3x2f pose, int color, @Nullable ScreenRectangle scissorArea) {
      this(perimeter, pose, color, color, false, 0.0F, 1.0F, scissorArea);
   }

   public RoundedRectRenderState(
      float[] perimeter, Matrix3x2f pose, int startColor, int endColor, boolean vertical,
      float gradientStart, float gradientLength, @Nullable ScreenRectangle scissorArea
   ) {
      this.pose = pose;
      this.startColor = startColor;
      this.endColor = endColor;
      this.vertical = vertical;
      this.gradientStart = gradientStart;
      this.gradientLength = Math.max(0.001F, gradientLength);
      this.scissorArea = scissorArea;
      float scaleX = (float)Math.hypot(pose.m00(), pose.m01());
      float scaleY = (float)Math.hypot(pose.m10(), pose.m11());
      float guiScale = (float)Minecraft.getInstance().getWindow().getGuiScale();
      float halfPixel = 0.5F / Math.max(0.001F, guiScale * Math.max(scaleX, scaleY));
      this.inner = perimeter;
      this.outer = offsetPerimeter(perimeter, halfPixel);
      this.bounds = computeBounds(this.outer, pose, scissorArea);
   }

   /** Offset a convex contour, retaining one matching vertex at every corner. */
   public static float[] offsetPerimeter(float[] perimeter, float distance) {
      int count = perimeter.length / 2;
      float area = 0.0F;
      float minX = Float.MAX_VALUE;
      float minY = Float.MAX_VALUE;
      float maxX = -Float.MAX_VALUE;
      float maxY = -Float.MAX_VALUE;
      for (int i = 0; i < count; i++) {
         minX = Math.min(minX, perimeter[i * 2]);
         minY = Math.min(minY, perimeter[i * 2 + 1]);
         maxX = Math.max(maxX, perimeter[i * 2]);
         maxY = Math.max(maxY, perimeter[i * 2 + 1]);
      }
      // Animated bars can shrink below a physical pixel without reversing the inner contour.
      distance = Math.max(distance, -0.45F * Math.min(maxX - minX, maxY - minY));
      for (int i = 0; i < count; i++) {
         int next = (i + 1) % count;
         area += perimeter[i * 2] * perimeter[next * 2 + 1] - perimeter[next * 2] * perimeter[i * 2 + 1];
      }
      float orientation = area >= 0.0F ? 1.0F : -1.0F;
      float[] result = new float[perimeter.length];
      for (int i = 0; i < count; i++) {
         int previous = (i + count - 1) % count;
         int next = (i + 1) % count;
         float x = perimeter[i * 2];
         float y = perimeter[i * 2 + 1];
         float dx0 = x - perimeter[previous * 2];
         float dy0 = y - perimeter[previous * 2 + 1];
         float dx1 = perimeter[next * 2] - x;
         float dy1 = perimeter[next * 2 + 1] - y;
         float length0 = Math.max(1.0E-6F, (float)Math.hypot(dx0, dy0));
         float length1 = Math.max(1.0E-6F, (float)Math.hypot(dx1, dy1));
         float nx0 = orientation * dy0 / length0;
         float ny0 = -orientation * dx0 / length0;
         float nx1 = orientation * dy1 / length1;
         float ny1 = -orientation * dx1 / length1;
         float denominator = Math.max(0.25F, 1.0F + nx0 * nx1 + ny0 * ny1);
         result[i * 2] = x + distance * (nx0 + nx1) / denominator;
         result[i * 2 + 1] = y + distance * (ny0 + ny1) / denominator;
      }
      return result;
   }

   private static float estimateRadius(float[] perimeter) {
      if (perimeter.length < 10) {
         return Math.max(0.5F, Math.min(Math.abs(perimeter[2] - perimeter[0]), Math.abs(perimeter[3] - perimeter[1])) * 0.5F);
      }
      float minX = Float.MAX_VALUE;
      float minY = Float.MAX_VALUE;
      float maxX = -Float.MAX_VALUE;
      float maxY = -Float.MAX_VALUE;
      for (int i = 0; i < perimeter.length; i += 2) {
         minX = Math.min(minX, perimeter[i]);
         minY = Math.min(minY, perimeter[i + 1]);
         maxX = Math.max(maxX, perimeter[i]);
         maxY = Math.max(maxY, perimeter[i + 1]);
      }
      float radius = Math.min(maxX - minX, maxY - minY) * 0.5F;
      return Math.max(0.5F, radius);
   }

   @Nullable
   private static ScreenRectangle computeBounds(float[] perimeter, Matrix3x2f pose, @Nullable ScreenRectangle scissorArea) {
      if (perimeter.length < 6) {
         return null;
      }
      float minX = Float.MAX_VALUE;
      float minY = Float.MAX_VALUE;
      float maxX = -Float.MAX_VALUE;
      float maxY = -Float.MAX_VALUE;
      for (int i = 0; i < perimeter.length; i += 2) {
         minX = Math.min(minX, perimeter[i]);
         minY = Math.min(minY, perimeter[i + 1]);
         maxX = Math.max(maxX, perimeter[i]);
         maxY = Math.max(maxY, perimeter[i + 1]);
      }
      ScreenRectangle rectangle = new ScreenRectangle(
         Mth.floor(minX), Mth.floor(minY), Mth.ceil(maxX) - Mth.floor(minX), Mth.ceil(maxY) - Mth.floor(minY)
      ).transformMaxBounds(pose);
      return scissorArea != null ? scissorArea.intersection(rectangle) : rectangle;
   }

   @Override
   public void buildVertices(VertexConsumer consumer) {
      int count = this.inner.length / 2;
      if (count < 3) {
         return;
      }
      float centerX = 0.0F;
      float centerY = 0.0F;
      for (int i = 0; i < count; i++) {
         centerX += this.inner[i * 2];
         centerY += this.inner[i * 2 + 1];
      }
      centerX /= count;
      centerY /= count;
      for (int i = 0; i < count; i++) {
         int next = (i + 1) % count;
         vertex(consumer, centerX, centerY, false);
         vertex(consumer, this.inner[i * 2], this.inner[i * 2 + 1], false);
         vertex(consumer, this.inner[next * 2], this.inner[next * 2 + 1], false);
         vertex(consumer, centerX, centerY, false);
         vertex(consumer, this.inner[i * 2], this.inner[i * 2 + 1], false);
         vertex(consumer, this.outer[i * 2], this.outer[i * 2 + 1], true);
         vertex(consumer, this.outer[next * 2], this.outer[next * 2 + 1], true);
         vertex(consumer, this.inner[next * 2], this.inner[next * 2 + 1], false);
      }
   }

   private void vertex(VertexConsumer consumer, float x, float y, boolean transparent) {
      float position = this.vertical ? y : x;
      float ratio = Mth.clamp((position - this.gradientStart) / this.gradientLength, 0.0F, 1.0F);
      int color = interpolateColor(this.startColor, this.endColor, ratio);
      consumer.addVertexWith2DPose(this.pose, x, y).setColor(transparent ? color & 0xFFFFFF : color);
   }

   public static int interpolateColor(int from, int to, float ratio) {
      int result = 0;
      for (int shift = 0; shift <= 24; shift += 8) {
         int a = from >>> shift & 0xFF;
         int b = to >>> shift & 0xFF;
         result |= Math.round(a + (b - a) * ratio) << shift;
      }
      return result;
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
      return this.scissorArea;
   }

   @Nullable
   @Override
   public ScreenRectangle bounds() {
      return this.bounds;
   }
}
