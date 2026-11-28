package tech.nilore.modules.impl.render.atmosphere;

public final class ColorGlide {
   private float red;
   private float green;
   private float blue;
   private float strength;
   private float fog = 1.0F;
   private boolean started;

   public void update(float dt, int color, float amount, float fogFactor) {
      float k = 1.0F - (float)Math.exp(-dt * 3.2F);
      boolean snap = !this.started || this.strength < 0.002F && amount > 0.0F;
      this.started = true;
      float tr = ((color >> 16) & 0xFF) / 255.0F;
      float tg = ((color >> 8) & 0xFF) / 255.0F;
      float tb = (color & 0xFF) / 255.0F;
      if (snap) {
         this.red = tr;
         this.green = tg;
         this.blue = tb;
      } else {
         this.red = this.red + (tr - this.red) * k;
         this.green = this.green + (tg - this.green) * k;
         this.blue = this.blue + (tb - this.blue) * k;
      }

      this.strength = this.strength + (amount - this.strength) * k;
      this.fog = this.fog + (fogFactor - this.fog) * k;
      if (Math.abs(this.strength - amount) < 1.0E-4F) {
         this.strength = amount;
      }

      if (Math.abs(this.fog - fogFactor) < 1.0E-4F) {
         this.fog = fogFactor;
      }
   }

   public boolean active() {
      return this.strength > 0.002F;
   }

   public float fogFactor() {
      return this.fog;
   }

   public boolean fogChanged() {
      return Math.abs(this.fog - 1.0F) > 0.002F;
   }

   public void reset() {
      this.strength = 0.0F;
      this.fog = 1.0F;
   }

   public void tint(float cr, float cg, float cb, float[] out, float amount) {
      float lum = 0.2126F * cr + 0.7152F * cg + 0.0722F * cb;
      float tl = Math.max(0.05F, 0.2126F * this.red + 0.7152F * this.green + 0.0722F * this.blue);
      float k = lum / tl;
      float tr = Math.min(1.0F, this.red * k);
      float tg = Math.min(1.0F, this.green * k);
      float tb = Math.min(1.0F, this.blue * k);
      float s = clamp01(this.strength * amount);
      out[0] = cr + (tr - cr) * s;
      out[1] = cg + (tg - cg) * s;
      out[2] = cb + (tb - cb) * s;
   }

   private static float clamp01(float value) {
      return value < 0.0F ? 0.0F : (value > 1.0F ? 1.0F : value);
   }
}
