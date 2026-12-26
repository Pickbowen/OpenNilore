package tech.nilore.modules.impl.render.watermark;

public record BlurRect(float x, float y, float width, float height, float radius, boolean glow) {
   public BlurRect(float x, float y, float width, float height, float radius) {
      this(x, y, width, height, radius, false);
   }
}
