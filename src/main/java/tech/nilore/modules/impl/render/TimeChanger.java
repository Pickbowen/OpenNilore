package tech.nilore.modules.impl.render;

import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventPacket;
import tech.nilore.events.impl.EventUpdate;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;

@ModuleInfo(
   name = "TimeChanger",
   description = "Change the time, weather and ambience of the world",
   category = Category.RENDER
)
public class TimeChanger extends Module {
   public static TimeChanger INSTANCE;
   private final ModeValue timeMode = ValueBuilder.create(this, "Time")
      .setModes("Day", "Sunset", "Night", "Custom", "Vanilla")
      .setDefaultModeIndex(4)
      .build()
      .getModeValue();
   private final FloatValue customTime = ValueBuilder.create(this, "Custom Time")
      .setDefaultFloatValue(15000.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(24000.0F)
      .setFloatStep(100.0F)
      .setVisibility(() -> this.timeMode.isCurrentMode("Custom"))
      .build()
      .getFloatValue();
   private final ModeValue weatherMode = ValueBuilder.create(this, "Weather")
      .setModes("Clear", "Rain", "Thunder", "Snowy", "Vanilla")
      .setDefaultModeIndex(4)
      .build()
      .getModeValue();
   private final FloatValue rainDensity = ValueBuilder.create(this, "Rain Density")
      .setDefaultFloatValue(100.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(100.0F)
      .setFloatStep(5.0F)
      .setVisibility(() -> !this.weatherMode.isCurrentMode("Clear") && !this.weatherMode.isCurrentMode("Vanilla"))
      .build()
      .getFloatValue();
   private final ModeValue particleType = ValueBuilder.create(this, "Particles")
      .setModes("Snow", "Cherry", "Ash", "None")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();
   private final FloatValue spawnRate = ValueBuilder.create(this, "Spawn Rate")
      .setDefaultFloatValue(40.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(200.0F)
      .setFloatStep(1.0F)
      .setVisibility(() -> !this.particleType.isCurrentMode("None"))
      .build()
      .getFloatValue();
   private final FloatValue radius = ValueBuilder.create(this, "Radius")
      .setDefaultFloatValue(16.0F)
      .setMinFloatValue(2.0F)
      .setMaxFloatValue(32.0F)
      .setFloatStep(1.0F)
      .setVisibility(() -> !this.particleType.isCurrentMode("None"))
      .build()
      .getFloatValue();
   private final FloatValue height = ValueBuilder.create(this, "Height")
      .setDefaultFloatValue(10.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(24.0F)
      .setFloatStep(1.0F)
      .setVisibility(() -> !this.particleType.isCurrentMode("None"))
      .build()
      .getFloatValue();
   private final FloatValue drift = ValueBuilder.create(this, "Drift")
      .setDefaultFloatValue(30.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(100.0F)
      .setFloatStep(5.0F)
      .setVisibility(() -> !this.particleType.isCurrentMode("None"))
      .build()
      .getFloatValue();
   private float pending;

   public TimeChanger() {
      INSTANCE = this;
   }

   public static boolean isSnowy() {
      return INSTANCE != null && INSTANCE.isEnabled() && "Snowy".equals(INSTANCE.weatherMode.getCurrentMode());
   }

   @Override
   public void onEnable() {
      this.pending = 0.0F;
   }

   @EventTarget
   public void onUpdate(EventUpdate event) {
      if (mc.level == null) {
         return;
      }

      this.applyTime();
      this.applyWeather();
      if (mc.player != null) {
         this.spawnParticles();
      }
   }

   @EventTarget
   public void onPacket(EventPacket event) {
      if (event.getType() != EventType.RECEIVE || mc.level == null) {
         return;
      }

      if (event.getPacket() instanceof ClientboundSetTimePacket && !"Vanilla".equals(this.timeMode.getCurrentMode())) {
         event.setCancelled(true);
         return;
      }

      if (event.getPacket() instanceof ClientboundGameEventPacket gameEvent && !"Vanilla".equals(this.weatherMode.getCurrentMode())) {
         ClientboundGameEventPacket.Type type = gameEvent.getEvent();
         if (type == ClientboundGameEventPacket.START_RAINING
            || type == ClientboundGameEventPacket.STOP_RAINING
            || type == ClientboundGameEventPacket.RAIN_LEVEL_CHANGE
            || type == ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE) {
            event.setCancelled(true);
         }
      }
   }

   private void applyTime() {
      String time = this.timeMode.getCurrentMode();
      if ("Vanilla".equals(time)) {
         return;
      }

      long dayTime = switch (time) {
         case "Day" -> 1000L;
         case "Sunset" -> 13000L;
         case "Night" -> 18000L;
         case "Custom" -> (long)this.customTime.getCurrentValue();
         default -> 0L;
      };
      mc.level.setTimeFromServer(mc.level.getGameTime(), dayTime, false);
   }

   private void applyWeather() {
      String weather = this.weatherMode.getCurrentMode();
      if ("Vanilla".equals(weather)) {
         return;
      }

      float density = this.rainDensity.getCurrentValue() / 100.0F;
      switch (weather) {
         case "Clear" -> {
            mc.level.rainLevel = 0.0F;
            mc.level.oRainLevel = 0.0F;
            mc.level.thunderLevel = 0.0F;
            mc.level.oThunderLevel = 0.0F;
         }
         case "Rain" -> {
            mc.level.rainLevel = density;
            mc.level.oRainLevel = density;
            mc.level.thunderLevel = 0.0F;
            mc.level.oThunderLevel = 0.0F;
         }
         case "Thunder" -> {
            mc.level.rainLevel = density;
            mc.level.oRainLevel = density;
            mc.level.thunderLevel = 1.0F;
            mc.level.oThunderLevel = 1.0F;
         }
         case "Snowy" -> {
            mc.level.rainLevel = density;
            mc.level.oRainLevel = density;
            mc.level.thunderLevel = 0.0F;
            mc.level.oThunderLevel = 0.0F;
         }
      }
   }

   private void spawnParticles() {
      String mode = this.particleType.getCurrentMode();
      if ("None".equals(mode)) {
         this.pending = 0.0F;
         return;
      }

      ParticleOptions particle;
      float scale;
      float density;
      switch (mode) {
         case "Cherry" -> {
            particle = ParticleTypes.CHERRY_LEAVES;
            scale = 1.0F;
            density = 1.0F;
         }
         case "Ash" -> {
            particle = ParticleTypes.ASH;
            scale = 2.0F;
            density = 2.0F;
         }
         default -> {
            particle = ParticleTypes.SNOWFLAKE;
            scale = 1.0F;
            density = 1.0F;
         }
      }

      this.pending += this.spawnRate.getCurrentValue() * density / 20.0F;
      int count = (int)this.pending;
      this.pending -= count;
      if (count <= 0) {
         return;
      }

      float spawnRadius = this.radius.getCurrentValue();
      float spawnHeight = this.height.getCurrentValue();
      float spread = this.drift.getCurrentValue() / 100.0F;

      for (int i = 0; i < count; i++) {
         double angle = Math.random() * Math.PI * 2.0;
         double distance = spawnRadius * Math.sqrt(Math.random());
         double x = mc.player.getX() + Math.cos(angle) * distance;
         double z = mc.player.getZ() + Math.sin(angle) * distance;
         double y = mc.player.getY() + 0.5 + Math.random() * spawnHeight;
         double vx = (Math.random() - 0.5) * spread;
         double vz = (Math.random() - 0.5) * spread;
         double vy = -0.02 - Math.random() * 0.05;
         Particle spawned = mc.particleEngine.createParticle(particle, x, y, z, vx, vy, vz);
         if (spawned != null) {
            spawned.scale(scale);
         }
      }
   }
}
