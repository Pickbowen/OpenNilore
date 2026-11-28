package tech.nilore.modules.impl.render.targethud;

public final class Easings {
   public static final Easing LINEAR = t -> t;
   public static final Easing EASE_IN_POW2 = t -> t * t;
   public static final Easing EASE_OUT_POW2 = t -> 1.0 - Math.pow(1.0 - t, 2.0);
   public static final Easing EASE_IN_POW3 = t -> t * t * t;
   public static final Easing EASE_OUT_POW3 = t -> 1.0 - Math.pow(1.0 - t, 3.0);
   public static final Easing EASE_IN_POW4 = t -> t * t * t * t;
   public static final Easing EASE_OUT_POW4 = t -> 1.0 - Math.pow(1.0 - t, 4.0);
   public static final Easing EASE_IN_POW5 = t -> t * t * t * t * t;
   public static final Easing EASE_OUT_POW5 = t -> 1.0 - Math.pow(1.0 - t, 5.0);
   public static final Easing EASE_OUT_ELASTIC = t -> {
      if (t == 0.0 || t == 1.0) {
         return t;
      }
      double period = 0.3;
      double s = period / 4.0;
      return Math.pow(2.0, -10.0 * t) * Math.sin((t - s) * (Math.PI * 2.0) / period) + 1.0;
   };

   private Easings() {
   }

   public interface Easing {
      double ease(double t);
   }
}
