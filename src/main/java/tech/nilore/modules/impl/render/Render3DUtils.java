package tech.nilore.modules.impl.render;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.PerspectiveProjectionMatrixBuffer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

public final class Render3DUtils {
   private static Matrix4f levelProjection;
   private static ProjectionType levelProjectionType = ProjectionType.PERSPECTIVE;
   private static PerspectiveProjectionMatrixBuffer projectionBuffer;

   private Render3DUtils() {
   }

   private static Minecraft mc() {
      return Minecraft.getInstance();
   }

   public static void register() {
      NeoForge.EVENT_BUS.register(new LevelProjectionListener());
   }

   public static void setLevelProjection(Matrix4f matrix, ProjectionType type) {
      if (matrix == null) {
         return;
      }

      levelProjection = new Matrix4f(matrix);
      levelProjectionType = type;
   }

   private static PerspectiveProjectionMatrixBuffer projectionBuffer() {
      if (projectionBuffer == null) {
         projectionBuffer = new PerspectiveProjectionMatrixBuffer("nilore-3d");
      }

      return projectionBuffer;
   }

   public static MultiBufferSource.BufferSource bufferSource() {
      return mc().renderBuffers().bufferSource();
   }

   public static void filledBox(PoseStack stack, AABB box, float red, float green, float blue, float alpha) {
      MultiBufferSource.BufferSource source = mc().renderBuffers().bufferSource();
      VertexConsumer consumer = source.getBuffer(EspRenderTypes.filledBox());
      withLevelProjection(() -> {
         Matrix4f matrix = stack.last().pose();
         float minX = (float)box.minX;
         float minY = (float)box.minY;
         float minZ = (float)box.minZ;
         float maxX = (float)box.maxX;
         float maxY = (float)box.maxY;
         float maxZ = (float)box.maxZ;
         quad(consumer, matrix, minX, minY, minZ, maxX, minY, minZ, maxX, minY, maxZ, minX, minY, maxZ, red, green, blue, alpha);
         quad(consumer, matrix, minX, maxY, minZ, minX, maxY, maxZ, maxX, maxY, maxZ, maxX, maxY, minZ, red, green, blue, alpha);
         quad(consumer, matrix, minX, minY, minZ, minX, maxY, minZ, maxX, maxY, minZ, maxX, minY, minZ, red, green, blue, alpha);
         quad(consumer, matrix, maxX, minY, minZ, maxX, maxY, minZ, maxX, maxY, maxZ, maxX, minY, maxZ, red, green, blue, alpha);
         quad(consumer, matrix, minX, minY, maxZ, maxX, minY, maxZ, maxX, maxY, maxZ, minX, maxY, maxZ, red, green, blue, alpha);
         quad(consumer, matrix, minX, minY, minZ, minX, minY, maxZ, minX, maxY, maxZ, minX, maxY, minZ, red, green, blue, alpha);
         source.endLastBatch();
      });
   }

   public static void outlinedBox(PoseStack stack, AABB box, float red, float green, float blue, float alpha) {
      MultiBufferSource.BufferSource source = mc().renderBuffers().bufferSource();
      VertexConsumer consumer = source.getBuffer(EspRenderTypes.outlinedBox());
      withLevelProjection(() -> {
         PoseStack.Pose pose = stack.last();
         float minX = (float)box.minX;
         float minY = (float)box.minY;
         float minZ = (float)box.minZ;
         float maxX = (float)box.maxX;
         float maxY = (float)box.maxY;
         float maxZ = (float)box.maxZ;
         line(consumer, pose, minX, minY, minZ, maxX, minY, minZ, red, green, blue, alpha);
         line(consumer, pose, maxX, minY, minZ, maxX, minY, maxZ, red, green, blue, alpha);
         line(consumer, pose, maxX, minY, maxZ, minX, minY, maxZ, red, green, blue, alpha);
         line(consumer, pose, minX, minY, maxZ, minX, minY, minZ, red, green, blue, alpha);
         line(consumer, pose, minX, minY, minZ, minX, maxY, minZ, red, green, blue, alpha);
         line(consumer, pose, maxX, minY, minZ, maxX, maxY, minZ, red, green, blue, alpha);
         line(consumer, pose, maxX, minY, maxZ, maxX, maxY, maxZ, red, green, blue, alpha);
         line(consumer, pose, minX, minY, maxZ, minX, maxY, maxZ, red, green, blue, alpha);
         line(consumer, pose, minX, maxY, minZ, maxX, maxY, minZ, red, green, blue, alpha);
         line(consumer, pose, maxX, maxY, minZ, maxX, maxY, maxZ, red, green, blue, alpha);
         line(consumer, pose, maxX, maxY, maxZ, minX, maxY, maxZ, red, green, blue, alpha);
         line(consumer, pose, minX, maxY, maxZ, minX, maxY, minZ, red, green, blue, alpha);
         source.endLastBatch();
      });
   }

   private static void quad(
      VertexConsumer consumer,
      Matrix4f matrix,
      float x0, float y0, float z0,
      float x1, float y1, float z1,
      float x2, float y2, float z2,
      float x3, float y3, float z3,
      float red, float green, float blue, float alpha
   ) {
      consumer.addVertex(matrix, x0, y0, z0).setColor(red, green, blue, alpha);
      consumer.addVertex(matrix, x1, y1, z1).setColor(red, green, blue, alpha);
      consumer.addVertex(matrix, x2, y2, z2).setColor(red, green, blue, alpha);
      consumer.addVertex(matrix, x3, y3, z3).setColor(red, green, blue, alpha);
   }

   private static void line(
      VertexConsumer consumer,
      PoseStack.Pose pose,
      float x0, float y0, float z0,
      float x1, float y1, float z1,
      float red, float green, float blue, float alpha
   ) {
      float dx = x1 - x0;
      float dy = y1 - y0;
      float dz = z1 - z0;
      float length = (float)Math.sqrt(dx * dx + dy * dy + dz * dz);
      float nx = length > 0.0F ? dx / length : 1.0F;
      float ny = length > 0.0F ? dy / length : 0.0F;
      float nz = length > 0.0F ? dz / length : 0.0F;
      consumer.addVertex(pose, x0, y0, z0).setColor(red, green, blue, alpha).setNormal(pose, nx, ny, nz).setLineWidth(1.0F);
      consumer.addVertex(pose, x1, y1, z1).setColor(red, green, blue, alpha).setNormal(pose, nx, ny, nz).setLineWidth(1.0F);
   }

   public static void lineStrip(PoseStack stack, List<Vec3> points, Vec3 camera, float red, float green, float blue, float alpha, double width) {
      if (points.size() < 2) {
         return;
      }

      MultiBufferSource.BufferSource source = mc().renderBuffers().bufferSource();
      VertexConsumer consumer = source.getBuffer(EspRenderTypes.lineStrip(width));
      Matrix4f matrix = stack.last().pose();
      withLevelProjection(() -> {
         for (Vec3 point : points) {
            consumer.addVertex(matrix, (float)(point.x - camera.x), (float)(point.y - camera.y), (float)(point.z - camera.z))
               .setColor(red, green, blue, alpha);
         }

         source.endLastBatch();
      });
   }

   public static void drawMesh(RenderType renderType, VertexFormat.Mode mode, VertexFormat format, Consumer<VertexConsumer> writer) {
      BufferBuilder buffer = Tesselator.getInstance().begin(mode, format);
      writer.accept(buffer);
      MeshData mesh = buffer.build();
      if (mesh == null) {
         return;
      }

      withLevelProjection(() -> renderType.draw(mesh));
   }

   private static void withLevelProjection(Runnable draw) {
      GpuBufferSlice saved = RenderSystem.getProjectionMatrixBuffer();
      ProjectionType savedType = RenderSystem.getProjectionType();
      Matrix4f level = levelProjection;

      if (level != null) {
         RenderSystem.setProjectionMatrix(projectionBuffer().getBuffer(level), levelProjectionType);
      }

      try {
         draw.run();
      } finally {
         if (level != null && saved != null) {
            RenderSystem.setProjectionMatrix(saved, savedType);
         }
      }
   }

   private static void captureLevelProjection() {
      GpuBufferSlice slice = RenderSystem.getProjectionMatrixBuffer();
      if (slice != null) {
         levelProjectionType = RenderSystem.getProjectionType();
      }
   }

   public static void captureProjectionNow() {
      if (RenderSystem.getProjectionType() != ProjectionType.PERSPECTIVE) {
         return;
      }

      captureLevelProjection();
   }

   public static final class LevelProjectionListener {
      @SubscribeEvent
      public void onLevelStage(RenderLevelStageEvent.AfterLevel event) {
         captureLevelProjection();
      }
   }
}
