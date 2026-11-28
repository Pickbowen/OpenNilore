package tech.nilore.modules.impl.render;

import net.minecraft.client.renderer.state.SkyRenderState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.render.atmosphere.ColorGlide;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;

@ModuleInfo(
   name = "Atmosphere",
   description = "Tints fog and sky and stretches the fog distance.",
   category = Category.RENDER
)
public class Atmosphere extends Module {
   private static final float DEFAULT_DT = 0.05F;
   private static final float MAX_DT = 0.1F;
   private final ColorGlide glide = new ColorGlide();
   private final float[] tintOut = new float[3];
   private final float[] skyOut = new float[3];
   private final BooleanValue atmosphere;
   private final FloatValue tintRed;
   private final FloatValue tintGreen;
   private final FloatValue tintBlue;
   private final FloatValue tintStrength;
   private final FloatValue fogDistance;
   private long lastFrameNanos;
   private boolean frameTimed;

   public Atmosphere() {
      this.atmosphere = ValueBuilder.create(this, "Atmosphere")
         .setDefaultBooleanValue(true)
         .build()
         .getBooleanValue();
      this.tintRed = ValueBuilder.create(this, "Tint Red")
         .setDefaultFloatValue(79.0F)
         .setMinFloatValue(0.0F)
         .setMaxFloatValue(255.0F)
         .setFloatStep(1.0F)
         .setVisibility(() -> this.atmosphere.getCurrentValue())
         .build()
         .getFloatValue();
      this.tintGreen = ValueBuilder.create(this, "Tint Green")
         .setDefaultFloatValue(216.0F)
         .setMinFloatValue(0.0F)
         .setMaxFloatValue(255.0F)
         .setFloatStep(1.0F)
         .setVisibility(() -> this.atmosphere.getCurrentValue())
         .build()
         .getFloatValue();
      this.tintBlue = ValueBuilder.create(this, "Tint Blue")
         .setDefaultFloatValue(255.0F)
         .setMinFloatValue(0.0F)
         .setMaxFloatValue(255.0F)
         .setFloatStep(1.0F)
         .setVisibility(() -> this.atmosphere.getCurrentValue())
         .build()
         .getFloatValue();
      this.tintStrength = ValueBuilder.create(this, "Tint Strength")
         .setDefaultFloatValue(45.0F)
         .setMinFloatValue(0.0F)
         .setMaxFloatValue(100.0F)
         .setFloatStep(5.0F)
         .setVisibility(() -> this.atmosphere.getCurrentValue())
         .build()
         .getFloatValue();
      this.fogDistance = ValueBuilder.create(this, "Fog Distance")
         .setDefaultFloatValue(1.0F)
         .setMinFloatValue(0.25F)
         .setMaxFloatValue(3.0F)
         .setFloatStep(0.05F)
         .setVisibility(() -> this.atmosphere.getCurrentValue())
         .build()
         .getFloatValue();
   }

   @Override
   public void onEnable() {
      this.glide.reset();
      this.frameTimed = false;
      NeoForge.EVENT_BUS.register(this);
   }

   @Override
   public void onDisable() {
      NeoForge.EVENT_BUS.unregister(this);
      this.glide.reset();
      this.frameTimed = false;
   }

   @SubscribeEvent
   public void onRenderFrame(RenderFrameEvent.Pre event) {
      this.step(this.frameDelta());
      if (mc.level == null) {
         this.glide.reset();
      }
   }

   private float frameDelta() {
      long now = System.nanoTime();
      float delta = DEFAULT_DT;
      if (this.frameTimed) {
         delta = (now - this.lastFrameNanos) / 1.0E9F;
         if (!(delta > 0.0F) || delta > MAX_DT) {
            delta = DEFAULT_DT;
         }
      }

      this.lastFrameNanos = now;
      this.frameTimed = true;
      return delta;
   }

   private void step(float delta) {
      if (mc.level == null) {
         return;
      }

      boolean on = this.atmosphere.getCurrentValue();
      this.glide
         .update(
            delta,
            this.tint(),
            on ? this.tintStrength.getCurrentValue() / 100.0F : 0.0F,
            on ? this.fogDistance.getCurrentValue() : 1.0F
         );
   }

   private int tint() {
      int red = Math.round(this.tintRed.getCurrentValue());
      int green = Math.round(this.tintGreen.getCurrentValue());
      int blue = Math.round(this.tintBlue.getCurrentValue());
      return 0xFF000000 | (red & 0xFF) << 16 | (green & 0xFF) << 8 | (blue & 0xFF);
   }

   @SubscribeEvent
   public void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
      if (!this.glide.active()) {
         return;
      }

      FogType type = event.getCamera().getFluidInCamera();
      if (type == FogType.WATER || type == FogType.LAVA) {
         return;
      }

      if (mc.player != null && (mc.player.isInWater() || mc.player.isInLava())) {
         return;
      }

      this.glide.tint(event.getRed(), event.getGreen(), event.getBlue(), this.tintOut, 1.0F);
      event.setRed(this.tintOut[0]);
      event.setGreen(this.tintOut[1]);
      event.setBlue(this.tintOut[2]);
   }

   @SubscribeEvent
   public void onRenderFog(ViewportEvent.RenderFog event) {
      float factor = this.glide.fogChanged() ? this.glide.fogFactor() : 1.0F;
      if (factor == 1.0F) {
         return;
      }

      event.scaleNearPlaneDistance(factor);
      event.scaleFarPlaneDistance(factor);
   }

   @SubscribeEvent
   public void onExtractLevelRenderState(ExtractLevelRenderStateEvent event) {
      if (!this.glide.active()) {
         return;
      }

      SkyRenderState state = event.getRenderState().skyRenderState;
      if (state == null || state.skybox == DimensionType.Skybox.NONE) {
         return;
      }

      int color = state.skyColor;
      if ((color >>> 24) == 0) {
         return;
      }

      this.glide
         .tint(
            ((color >> 16) & 0xFF) / 255.0F,
            ((color >> 8) & 0xFF) / 255.0F,
            (color & 0xFF) / 255.0F,
            this.skyOut,
            1.0F
         );
      state.skyColor = (color & 0xFF000000)
         | (channel(this.skyOut[0]) << 16)
         | (channel(this.skyOut[1]) << 8)
         | channel(this.skyOut[2]);
   }

   private static int channel(float value) {
      int channel = Math.round(value * 255.0F);
      return channel < 0 ? 0 : (channel > 255 ? 255 : channel);
   }
}
