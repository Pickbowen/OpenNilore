package tech.nilore.utils.renderer;

import java.awt.Color;

public enum GradientTheme {
   RAINBOW("Rainbow"),
   AURORA("Aurora"),
   SUNSET("Sunset"),
   OCEAN("Ocean"),
   COTTON("Cotton Candy"),
   LAVENDER("Lavender"),
   PEACH("Peach"),
   MINT("Mint"),
   CYBER("Cyberpunk"),
   DRIFT("Drift"),
   CUSTOM("Custom");

   private final String displayName;

   GradientTheme(String displayName) {
      this.displayName = displayName;
   }

   public String getDisplayName() {
      return this.displayName;
   }

   public float[][] getHSBColors() {
      return switch (this) {
         case RAINBOW -> new float[][]{
            {0.00F, 0.50F, 1.0F},
            {0.17F, 0.50F, 1.0F},
            {0.33F, 0.50F, 1.0F},
            {0.50F, 0.50F, 1.0F},
            {0.67F, 0.50F, 1.0F},
            {0.83F, 0.50F, 1.0F},
            {1.00F, 0.50F, 1.0F}
         };
         case AURORA -> new float[][]{
            {0.45F, 0.70F, 1.0F},
            {0.52F, 0.60F, 1.0F},
            {0.72F, 0.55F, 0.95F},
            {0.82F, 0.50F, 0.90F},
            {0.90F, 0.55F, 0.95F},
            {0.45F, 0.70F, 1.0F}
         };
         case SUNSET -> new float[][]{
            {0.98F, 0.70F, 1.0F},
            {0.05F, 0.75F, 1.0F},
            {0.12F, 0.65F, 1.0F},
            {0.15F, 0.50F, 1.0F},
            {0.95F, 0.55F, 0.95F},
            {0.98F, 0.70F, 1.0F}
         };
         case OCEAN -> new float[][]{
            {0.57F, 0.80F, 0.90F},
            {0.53F, 0.70F, 0.95F},
            {0.50F, 0.60F, 1.0F},
            {0.47F, 0.55F, 0.95F},
            {0.43F, 0.50F, 0.90F},
            {0.57F, 0.80F, 0.90F}
         };
         case COTTON -> new float[][]{
            {0.92F, 0.40F, 1.0F},
            {0.88F, 0.35F, 1.0F},
            {0.80F, 0.30F, 1.0F},
            {0.70F, 0.35F, 1.0F},
            {0.60F, 0.40F, 1.0F},
            {0.92F, 0.40F, 1.0F}
         };
         case LAVENDER -> new float[][]{
            {0.75F, 0.50F, 0.90F},
            {0.78F, 0.45F, 0.95F},
            {0.82F, 0.40F, 1.0F},
            {0.85F, 0.35F, 1.0F},
            {0.80F, 0.45F, 0.95F},
            {0.75F, 0.50F, 0.90F}
         };
         case PEACH -> new float[][]{
            {0.05F, 0.50F, 1.0F},
            {0.08F, 0.45F, 1.0F},
            {0.10F, 0.40F, 1.0F},
            {0.98F, 0.45F, 1.0F},
            {0.95F, 0.50F, 1.0F},
            {0.05F, 0.50F, 1.0F}
         };
         case MINT -> new float[][]{
            {0.42F, 0.55F, 0.95F},
            {0.45F, 0.50F, 1.0F},
            {0.48F, 0.45F, 1.0F},
            {0.50F, 0.40F, 0.95F},
            {0.47F, 0.50F, 1.0F},
            {0.42F, 0.55F, 0.95F}
         };
         case CYBER -> new float[][]{
            {0.85F, 0.75F, 1.0F},
            {0.90F, 0.70F, 1.0F},
            {0.95F, 0.65F, 0.95F},
            {0.55F, 0.75F, 1.0F},
            {0.50F, 0.70F, 1.0F},
            {0.85F, 0.75F, 1.0F}
         };
         case CUSTOM -> new float[0][];
         case DRIFT -> new float[][]{
            {0.60F, 0.65F, 0.90F},
            {0.65F, 0.55F, 0.95F},
            {0.70F, 0.50F, 1.0F},
            {0.75F, 0.55F, 0.95F},
            {0.68F, 0.60F, 0.90F},
            {0.60F, 0.65F, 0.90F}
         };
      };
   }

   private static double smoothstep(double t) {
      return t * t * (3.0 - 2.0 * t);
   }

   public Color getColorAt(double position, float saturationScale, float brightnessScale) {
      float[][] colors = this.getHSBColors();
      if (colors.length == 0) {
         return Color.WHITE;
      }

      position = position % 1.0;
      if (position < 0) {
         position += 1.0;
      }

      double scaledPos = position * (colors.length - 1);
      int index = (int)Math.floor(scaledPos);
      double fraction = scaledPos - index;
      fraction = smoothstep(fraction);
      if (index >= colors.length - 1) {
         float[] c = colors[colors.length - 1];
         return Color.getHSBColor(c[0], c[1] * saturationScale / 100.0F, c[2] * brightnessScale / 100.0F);
      }

      float[] c1 = colors[index];
      float[] c2 = colors[index + 1];
      float hue1 = c1[0];
      float hue2 = c2[0];
      float hueDiff = hue2 - hue1;
      if (Math.abs(hueDiff) > 0.5F) {
         if (hueDiff > 0) {
            hue1 += 1.0F;
         } else {
            hue2 += 1.0F;
         }
      }

      float hue = (float)(hue1 + (hue2 - hue1) * fraction) % 1.0F;
      float sat = (float)(c1[1] + (c2[1] - c1[1]) * fraction);
      float bri = (float)(c1[2] + (c2[2] - c1[2]) * fraction);
      sat = Math.min(1.0F, sat * saturationScale / 100.0F);
      bri = Math.min(1.0F, bri * brightnessScale / 100.0F);
      return Color.getHSBColor(hue, sat, bri);
   }

   public static GradientTheme fromName(String name) {
      for (GradientTheme theme : values()) {
         if (theme.getDisplayName().equalsIgnoreCase(name)) {
            return theme;
         }
      }

      return RAINBOW;
   }

   public static String[] getNames() {
      GradientTheme[] themes = values();
      String[] names = new String[themes.length];

      for (int i = 0; i < themes.length; i++) {
         names[i] = themes[i].getDisplayName();
      }

      return names;
   }
}
