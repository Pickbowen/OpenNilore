package tech.nilore.modules.impl.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

public final class EspRenderTypes {
   public static final RenderPipeline FILLED_BOX_PIPELINE = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
      .withLocation(Identifier.fromNamespaceAndPath("nilore", "pipeline/esp_filled_box"))
      .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)
      .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
      .withDepthWrite(false)
      .withCull(false)
      .build();
   public static final RenderPipeline OUTLINED_BOX_PIPELINE = RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
      .withLocation(Identifier.fromNamespaceAndPath("nilore", "pipeline/esp_outlined_box"))
      .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
      .withDepthWrite(false)
      .build();
   public static final RenderPipeline LINE_STRIP_PIPELINE = RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
      .withLocation(Identifier.fromNamespaceAndPath("nilore", "pipeline/esp_line_strip"))
      .withVertexShader("core/position_color")
      .withFragmentShader("core/position_color")
      .withBlend(BlendFunction.TRANSLUCENT)
      .withCull(false)
      .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.DEBUG_LINE_STRIP)
      .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
      .withDepthWrite(false)
      .build();
   public static final RenderPipeline TRIANGLE_STRIP_PIPELINE = RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
      .withLocation(Identifier.fromNamespaceAndPath("nilore", "pipeline/esp_triangle_strip"))
      .withVertexShader("core/position_color")
      .withFragmentShader("core/position_color")
      .withBlend(BlendFunction.TRANSLUCENT)
      .withCull(false)
      .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.TRIANGLE_STRIP)
      .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
      .withDepthWrite(false)
      .build();
   public static final RenderPipeline TEXTURED_QUADS_PIPELINE = RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
      .withLocation(Identifier.fromNamespaceAndPath("nilore", "pipeline/esp_textured_quads"))
      .withVertexShader("core/position_tex_color")
      .withFragmentShader("core/position_tex_color")
      .withSampler("Sampler0")
      .withBlend(BlendFunction.TRANSLUCENT)
      .withCull(false)
      .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS)
      .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
      .withDepthWrite(false)
      .build();
   private static final Map<Double, RenderType> LINE_STRIP_TYPES = new HashMap<>();
   private static final Map<Identifier, RenderType> TEXTURED_QUADS_TYPES = new HashMap<>();
   private static RenderType triangleStrip;
   private static RenderType filledBox;
   private static RenderType outlinedBox;

   private EspRenderTypes() {
   }

   public static void registerPipelines(RegisterRenderPipelinesEvent event) {
      event.registerPipeline(FILLED_BOX_PIPELINE);
      event.registerPipeline(OUTLINED_BOX_PIPELINE);
      event.registerPipeline(LINE_STRIP_PIPELINE);
      event.registerPipeline(TRIANGLE_STRIP_PIPELINE);
      event.registerPipeline(TEXTURED_QUADS_PIPELINE);
   }

   public static RenderType filledBox() {
      RenderType type = filledBox;
      if (type == null) {
         filledBox = type = RenderType.create(
            "nilore_esp_filled_box", RenderSetup.builder(FILLED_BOX_PIPELINE).bufferSize(1536).createRenderSetup()
         );
      }

      return type;
   }

   public static RenderType outlinedBox() {
      RenderType type = outlinedBox;
      if (type == null) {
         outlinedBox = type = RenderType.create(
            "nilore_esp_outlined_box", RenderSetup.builder(OUTLINED_BOX_PIPELINE).bufferSize(1536).createRenderSetup()
         );
      }

      return type;
   }

   public static RenderType lineStrip(double width) {
      return LINE_STRIP_TYPES.computeIfAbsent(
         width,
         w -> RenderType.create(
            "nilore_esp_line_strip", RenderSetup.builder(LINE_STRIP_PIPELINE).bufferSize(1536).createRenderSetup()
         )
      );
   }

   public static RenderType triangleStrip() {
      RenderType type = triangleStrip;
      if (type == null) {
         triangleStrip = type = RenderType.create(
            "nilore_esp_triangle_strip", RenderSetup.builder(TRIANGLE_STRIP_PIPELINE).bufferSize(16384).createRenderSetup()
         );
      }

      return type;
   }

   public static RenderType texturedQuads(Identifier texture) {
      return TEXTURED_QUADS_TYPES.computeIfAbsent(
         texture,
         t -> RenderType.create(
            "nilore_esp_textured_quads",
            RenderSetup.builder(TEXTURED_QUADS_PIPELINE).withTexture("Sampler0", t, () -> RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)).bufferSize(1536).createRenderSetup()
         )
      );
   }
}
