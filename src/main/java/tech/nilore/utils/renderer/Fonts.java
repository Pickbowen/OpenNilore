package tech.nilore.utils.renderer;

import tech.nilore.utils.renderer.text.CustomTextRenderer;
import java.awt.FontFormatException;
import java.io.IOException;

public class Fonts {
   public static CustomTextRenderer opensans;
   public static CustomTextRenderer harmony;
   public static CustomTextRenderer icons;
   public static CustomTextRenderer materialIcons;
   public static CustomTextRenderer axiforma;
   public static CustomTextRenderer axiformaBold;

   public static void loadFonts() throws IOException, FontFormatException {
      opensans = new CustomTextRenderer("opensans", 32, 2048, 2, 0x20, 0xFF, 0x2000, 0x206F);
      harmony = new CustomTextRenderer("harmony", 32, 8192, 1, 0x20, 0x7E, 0x2000, 0x206F, 0x3000, 0x303F, 0x4E00, 0x9FFF, 0xFF00, 0xFFEF);
      icons = new CustomTextRenderer("icon", 32, 512, 2, 59648, 59652);
      materialIcons = new CustomTextRenderer("material_icons", 32, 512, 2, 0xE001, 0xE002, 0xE5CA, 0xE5CA, 0xE798, 0xE798, 0xE88E, 0xE88E);
      axiforma = new CustomTextRenderer("axiforma_regular", 32, 2048, 2, 0x20, 0x7E);
      axiformaBold = new CustomTextRenderer("axiforma_bold", 32, 2048, 2, 0x20, 0x7E);
      opensans.setFallback(harmony);
   }
}
