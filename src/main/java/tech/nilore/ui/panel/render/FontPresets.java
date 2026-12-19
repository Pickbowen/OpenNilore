package tech.nilore.ui.panel.render;

import tech.nilore.utils.renderer.text.CustomTextRenderer;

/**
 * Fonts used by the Zen-style panel. The TTF files live in this project's own
 * {@code assets/nilore/fonts} directory and are read through Nilore's regular resource path.
 */
public final class FontPresets {
   private static final int[] AXIFORMA_RANGES = new int[]{0x20, 0xFF, 0x2022, 0x2022};
   private static final int[] MUSEO_RANGES = new int[]{0x20, 0xFF};
   /**
    * Material icon code points referenced by the panel components. This list is a plain list of
    * glyphs; {@link #singleGlyphRanges(int...)} expands it into the [start, end] pairs expected
    * by {@link CustomTextRenderer}.
    */
   private static final int[] MATERIAL_ICON_POINTS = new int[]{
      0xE074, 0xE24D, 0xE312, 0xE313, 0xE3C9, 0xE511, 0xE5CD,
      0xE5D3, 0xE7FD, 0xE894, 0xE8B6, 0xE8B8, 0xE8F4
   };
   private static final int[] MATERIAL_ICON_RANGES = singleGlyphRanges(MATERIAL_ICON_POINTS);

   /** Turns a list of code points into one [cp, cp] range per glyph. */
   private static int[] singleGlyphRanges(int... codePoints) {
      int[] ranges = new int[codePoints.length * 2];
      for (int i = 0; i < codePoints.length; i++) {
         ranges[i * 2] = codePoints[i];
         ranges[i * 2 + 1] = codePoints[i];
      }

      return ranges;
   }

   /** Global size boost for every panel font (labels, titles and icons alike). */
   private static final float SIZE_BOOST = 3.0F;

   private static CustomTextRenderer axiformaRegular;
   private static CustomTextRenderer axiformaBold;
   private static CustomTextRenderer museoSans;
   private static CustomTextRenderer materialIcons;

   private FontPresets() {
   }

   private static synchronized CustomTextRenderer axiformaRegularBase() {
      if (axiformaRegular == null) {
         axiformaRegular = new CustomTextRenderer("axiforma_regular", 32, 2048, 2, AXIFORMA_RANGES);
      }

      return axiformaRegular;
   }

   private static synchronized CustomTextRenderer axiformaBoldBase() {
      if (axiformaBold == null) {
         axiformaBold = new CustomTextRenderer("axiforma_bold", 32, 2048, 2, AXIFORMA_RANGES);
      }

      return axiformaBold;
   }

   private static synchronized CustomTextRenderer museoSansBase() {
      if (museoSans == null) {
         museoSans = new CustomTextRenderer("museo_sans_900", 32, 2048, 2, MUSEO_RANGES);
      }

      return museoSans;
   }

   private static synchronized CustomTextRenderer materialIconsBase() {
      if (materialIcons == null) {
         // Distinct resource/atlas name: the shared Fonts.materialIcons owns "material_icons"
         // with a different (potion-only) atlas layout, and registering the same name here
         // would replace its texture and break existing displays such as EffectDisplay.
         materialIcons = new CustomTextRenderer("panel_icons", 32, 1024, 2, MATERIAL_ICON_RANGES);
      }

      return materialIcons;
   }

   public static FontRenderer axiformaRegular(float size) {
      return new FontRenderer(axiformaRegularBase(), size + SIZE_BOOST);
   }

   public static FontRenderer axiformaBold(float size) {
      return new FontRenderer(axiformaBoldBase(), size + SIZE_BOOST);
   }

   public static FontRenderer museoSans(float size) {
      return new FontRenderer(museoSansBase(), size + SIZE_BOOST);
   }

   public static FontRenderer materialIcons(float size) {
      return new FontRenderer(materialIconsBase(), size + SIZE_BOOST);
   }
}
