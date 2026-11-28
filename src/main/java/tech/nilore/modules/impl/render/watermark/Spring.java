package tech.nilore.modules.impl.render.watermark;

public final class Spring {
   private final float stiffness;
   private final float mass;
   private final float damping;
   private float target;
   private float current;
   private float velocity;

   public Spring(float stiffness, float mass, float damping, float initial) {
      this.stiffness = stiffness;
      this.mass = mass;
      this.damping = damping;
      this.current = initial;
      this.target = initial;
   }

   public void reset(float value) {
      this.current = value;
      this.target = value;
      this.velocity = 0.0F;
   }

   public void target(float value) {
      this.target = value;
   }

   public float value() {
      return this.current;
   }

   public void update(float delta) {
      if (delta <= 0.0F) {
         return;
      }

      float force = -this.stiffness * (this.current - this.target) - this.damping * this.velocity;
      this.velocity += force / this.mass * delta;
      this.current += this.velocity * delta;
   }
}
