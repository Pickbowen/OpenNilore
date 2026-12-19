package tech.nilore.ui.panel.render;

/** Frame-step interpolation helpers used by the panel animations (same behaviour as Zen). */
public final class LerpUtil {
   private static long lastTime = 0L;
   private static float delta = 1.0F;

   private LerpUtil() {
   }

   public static void reset() {
      lastTime = 0L;
      delta = 1.0F;
   }

   public static void update() {
      lastTime = System.nanoTime();
      delta = 1.0F;
   }

   public static float lerp(float current, float target, float speed) {
      float step = speed * delta;
      if (current < target) {
         return Math.min(target, current + step);
      } else {
         return Math.max(target, current - step);
      }
   }

   public static float smoothLerp(float start, float end, float progress) {
      return start + (end - start) * ease(progress);
   }

   public static float ease(float progress) {
      if (progress <= 0.0F) {
         return 0.0F;
      } else {
         return progress >= 1.0F ? 1.0F : (float)(1.0 - Math.pow(1.0F - progress, delta));
      }
   }
}
