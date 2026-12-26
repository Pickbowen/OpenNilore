package tech.nilore.modules.impl.render.watermark;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2f;

public final class RoundedSkinRenderState implements GuiElementRenderState {
   private static final int CORNER_SEGMENTS = 32;
   private static final int POINTS = 4 * (CORNER_SEGMENTS + 1);
   private static final float[] UNIT_ARCS = buildUnitArcs();

   private final float x;
   private final float y;
   private final float size;
   private final float radius;
   private final float feather;
   private final float faceU;
   private final float faceV;
   private final float faceSize;
   private final float textureSize;
   private final int alpha;
   private final boolean renderHat;
   private final Matrix3x2f pose;
   private final TextureSetup textureSetup;
   @Nullable
   private final ScreenRectangle scissorArea;
   @Nullable
   private final ScreenRectangle bounds;

   public RoundedSkinRenderState(GuiGraphics guiGraphics, AbstractTexture skin, float x, float y, float size, float radius, float feather) {
      this(guiGraphics, skin, x, y, size, radius, feather, 8.0F, 8.0F, 8.0F, 64.0F, 1.0F, true);
   }

   public RoundedSkinRenderState(GuiGraphics guiGraphics, AbstractTexture skin, float x, float y, float size, float radius, float feather,
         float faceU, float faceV, float faceSize, float textureSize, float alpha) {
      this(guiGraphics, skin, x, y, size, radius, feather, faceU, faceV, faceSize, textureSize, alpha, false);
   }

   public RoundedSkinRenderState(GuiGraphics guiGraphics, AbstractTexture skin, float x, float y, float size, float radius, float feather,
         float faceU, float faceV, float faceSize, float textureSize, float alpha, boolean renderHat) {
      this.x = x;
      this.y = y;
      this.size = size;
      this.radius = radius;
      this.feather = feather;
      this.faceU = faceU;
      this.faceV = faceV;
      this.faceSize = faceSize;
      this.textureSize = textureSize;
      this.alpha = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
      this.renderHat = renderHat;
      this.pose = new Matrix3x2f(guiGraphics.pose());
      this.textureSetup = TextureSetup.singleTexture(skin.getTextureView(), skin.getSampler());
      this.scissorArea = guiGraphics.peekScissorStack();
      int left = Mth.floor(x);
      int top = Mth.floor(y);
      ScreenRectangle rectangle = new ScreenRectangle(left, top, Mth.ceil(x + size) - left, Mth.ceil(y + size) - top)
         .transformMaxBounds(this.pose);
      this.bounds = this.scissorArea == null ? rectangle : this.scissorArea.intersection(rectangle);
   }

   @Override
   public void buildVertices(VertexConsumer consumer) {
      this.layer(consumer, this.faceU);
      if (this.renderHat) {
         this.layer(consumer, this.faceU + 32.0F);
      }
   }

   private void layer(VertexConsumer consumer, float uStart) {
      float center = this.size / 2.0F;
      float innerRadius = this.radius - this.feather;
      float far = this.size - this.radius;
      float previousX = this.radius;
      float previousY = far;
      float previousDx = UNIT_ARCS[(POINTS - 1) * 2];
      float previousDy = UNIT_ARCS[(POINTS - 1) * 2 + 1];

      for (int i = 0; i < POINTS; i++) {
         int corner = i / (CORNER_SEGMENTS + 1);
         float cornerX = corner == 0 || corner == 3 ? this.radius : far;
         float cornerY = corner < 2 ? this.radius : far;
         float dx = UNIT_ARCS[i * 2];
         float dy = UNIT_ARCS[i * 2 + 1];
         float fromX = previousX + previousDx * innerRadius;
         float fromY = previousY + previousDy * innerRadius;
         float toX = cornerX + dx * innerRadius;
         float toY = cornerY + dy * innerRadius;

         // The GUI pipeline uses quads; the central fan uses one degenerate vertex per triangle.
         this.vertex(consumer, center, center, uStart, 0xFFFFFFFF);
         this.vertex(consumer, toX, toY, uStart, 0xFFFFFFFF);
         this.vertex(consumer, fromX, fromY, uStart, 0xFFFFFFFF);
         this.vertex(consumer, center, center, uStart, 0xFFFFFFFF);

         this.vertex(consumer, fromX, fromY, uStart, 0xFFFFFFFF);
         this.vertex(consumer, toX, toY, uStart, 0xFFFFFFFF);
         this.vertex(consumer, cornerX + dx * this.radius, cornerY + dy * this.radius, uStart, 0x00FFFFFF);
         this.vertex(consumer, previousX + previousDx * this.radius, previousY + previousDy * this.radius, uStart, 0x00FFFFFF);

         previousX = cornerX;
         previousY = cornerY;
         previousDx = dx;
         previousDy = dy;
      }
   }

   private void vertex(VertexConsumer consumer, float vx, float vy, float uStart, int color) {
      // Keep texture sampling inside the face or hat tile, even with minification filtering.
      float u = (uStart + 0.5F + vx * (this.faceSize - 1.0F) / this.size) / this.textureSize;
      float v = (this.faceV + 0.5F + vy * (this.faceSize - 1.0F) / this.size) / this.textureSize;
      int tinted = (color & 0x00FFFFFF) | ((color >>> 24) * this.alpha / 255 << 24);
      consumer.addVertexWith2DPose(this.pose, this.x + vx, this.y + vy).setUv(u, v).setColor(tinted);
   }

   private static float[] buildUnitArcs() {
      float[] unitArcs = new float[POINTS * 2];
      for (int corner = 0; corner < 4; corner++) {
         for (int step = 0; step <= CORNER_SEGMENTS; step++) {
            double angle = (corner - 2 + (double)step / CORNER_SEGMENTS) * Math.PI / 2.0;
            int index = (corner * (CORNER_SEGMENTS + 1) + step) * 2;
            unitArcs[index] = (float)Math.cos(angle);
            unitArcs[index + 1] = (float)Math.sin(angle);
         }
      }
      return unitArcs;
   }

   @Override
   public RenderPipeline pipeline() {
      return RenderPipelines.GUI_TEXTURED;
   }

   @Override
   public TextureSetup textureSetup() {
      return this.textureSetup;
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
