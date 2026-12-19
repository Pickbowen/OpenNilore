package tech.nilore.ui.panel;

import java.awt.Color;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.modules.Category;
import tech.nilore.ui.panel.render.FontPresets;
import tech.nilore.ui.panel.render.FontRenderer;
import tech.nilore.ui.panel.render.GlHelper;
import tech.nilore.ui.panel.render.LerpUtil;
import tech.nilore.ui.panel.render.Renderer;
import tech.nilore.ui.panel.render.TextGlow;

public class CategoryBar {
   private static final Map<Category, String> CATEGORY_ICONS = new HashMap<>();
   private final Map<Category, Float> hoverAnimations = new HashMap<>();
   private Category selectedCategory = Category.COMBAT;

   public void render(GuiGraphics guiGraphics, int originX, int originY, int mouseX, int mouseY, float scale, float alpha) {
      try {
         int iconSize = (int)(20.0F * scale);
         int iconSpacing = (int)(25.0F * scale);
         int verticalOffset = (int)(80.0F * scale);
         float iconFontSize = 24.0F * scale;
         // Right-align the icon strip: its last icon ends 10*scale inside the 600*scale panel,
         // independent of how many categories Nilore defines.
         int baseX = originX + (int)(600.0F * scale) - (int)(10.0F * scale) - this.getTotalWidth(scale);
         int baseY = originY + verticalOffset - (int)(60.0F * scale);
         Category[] categories = Category.values();
         Renderer.renderConsumer(drawContext -> {
            FontRenderer iconFont = FontPresets.materialIcons(iconFontSize);
            for (int i = 0; i < categories.length; ++i) {
               Category category = categories[i];
               String iconString = CATEGORY_ICONS.get(category);
               if (iconString == null) {
                  continue;
               }

               int iconX = baseX + i * iconSpacing;
               int iconY = baseY;
               this.updateCategoryHover(category, iconX, iconY, mouseX, mouseY, iconSize);
               int categoryColor = this.getCategoryColor(category);
               if (category == this.selectedCategory) {
                  int glowColor = new Color(255, 255, 255, (int)(150.0F * alpha)).getRGB();
                  TextGlow.drawGlowText(iconString, iconX, iconY, iconFont, this.applyAlpha(categoryColor, alpha), glowColor, 8.0F * scale);
               } else {
                  GlHelper.drawText(iconString, iconX, iconY, iconFont, this.applyAlpha(categoryColor, alpha));
               }
            }
         });
      } catch (Exception exception) {
         // Decorative bar; never let a font issue break the screen.
      }
   }

   private int applyAlpha(int color, float alpha) {
      int origAlpha = color >> 24 & 0xFF;
      int newAlpha = (int)((float)origAlpha * alpha);
      return newAlpha << 24 | color & 0xFFFFFF;
   }

   private void updateCategoryHover(Category category, int iconX, int iconY, int mouseX, int mouseY, int iconSize) {
      float current = this.hoverAnimations.getOrDefault(category, 0.0F);
      boolean hovered = this.isMouseOverCategory(iconX, iconY, mouseX, mouseY, iconSize);
      this.hoverAnimations.put(category, LerpUtil.lerp(current, hovered ? 1.0F : 0.0F, 0.12F));
   }

   private int getCategoryColor(Category category) {
      if (category == this.selectedCategory) {
         return -1;
      }

      float hoverAmount = this.hoverAnimations.getOrDefault(category, 0.0F);
      return this.lerpColor(-7829368, -3355444, hoverAmount);
   }

   private int lerpColor(int fromColor, int toColor, float t) {
      float inv = 1.0F - t;
      int aFrom = fromColor >> 24 & 0xFF;
      int rFrom = fromColor >> 16 & 0xFF;
      int gFrom = fromColor >> 8 & 0xFF;
      int bFrom = fromColor & 0xFF;
      int aTo = toColor >> 24 & 0xFF;
      int rTo = toColor >> 16 & 0xFF;
      int gTo = toColor >> 8 & 0xFF;
      int bTo = toColor & 0xFF;
      int a = (int)((float)aFrom * inv + (float)aTo * t);
      int r = (int)((float)rFrom * inv + (float)rTo * t);
      int g = (int)((float)gFrom * inv + (float)gTo * t);
      int b = (int)((float)bFrom * inv + (float)bTo * t);
      return a << 24 | r << 16 | g << 8 | b;
   }

   private boolean isMouseOverCategory(int iconX, int iconY, int mouseX, int mouseY, int iconSize) {
      int halfSize = iconSize / 2;
      return mouseX >= iconX && mouseX <= iconX + iconSize && mouseY >= iconY - halfSize && mouseY <= iconY + halfSize;
   }

   public boolean onMouseClick(int originX, int originY, int mouseX, int mouseY, float scale) {
      int iconSize = (int)(20.0F * scale);
      int iconSpacing = (int)(25.0F * scale);
      int verticalOffset = (int)(80.0F * scale);
      // Right-align the icon strip: its last icon ends 10*scale inside the 600*scale panel,
      // independent of how many categories Nilore defines.
      int baseX = originX + (int)(600.0F * scale) - (int)(10.0F * scale) - this.getTotalWidth(scale);
      int baseY = originY + verticalOffset - (int)(60.0F * scale);
      Category[] categories = Category.values();
      for (int i = 0; i < categories.length; ++i) {
         int iconX = baseX + i * iconSpacing;
         int iconY = baseY;
         if (this.isMouseOverCategory(iconX, iconY, mouseX, mouseY, iconSize)) {
            this.selectedCategory = categories[i];
            return true;
         }
      }

      return false;
   }

   public Category getSelectedCategory() {
      return this.selectedCategory;
   }

   public void setSelectedCategory(Category category) {
      this.selectedCategory = category;
   }

   public boolean isMouseOverAnyCategory(int originX, int originY, int mouseX, int mouseY, float scale) {
      int iconSize = (int)(20.0F * scale);
      int iconSpacing = (int)(25.0F * scale);
      int verticalOffset = (int)(80.0F * scale);
      // Right-align the icon strip: its last icon ends 10*scale inside the 600*scale panel,
      // independent of how many categories Nilore defines.
      int baseX = originX + (int)(600.0F * scale) - (int)(10.0F * scale) - this.getTotalWidth(scale);
      int baseY = originY + verticalOffset - (int)(60.0F * scale);
      Category[] categories = Category.values();
      for (int i = 0; i < categories.length; ++i) {
         int iconX = baseX + i * iconSpacing;
         int iconY = baseY;
         if (this.isMouseOverCategory(iconX, iconY, mouseX, mouseY, iconSize)) {
            return true;
         }
      }

      return false;
   }

   public int getTotalWidth(float scale) {
      int iconSize = (int)(20.0F * scale);
      int iconSpacing = (int)(25.0F * scale);
      return (Category.values().length - 1) * iconSpacing + iconSize;
   }

   public int getCategoryHeight(float scale) {
      return (int)(20.0F * scale);
   }

   static {
      CATEGORY_ICONS.put(Category.COMBAT, "\uE074");
      CATEGORY_ICONS.put(Category.MOVEMENT, "\uE511");
      CATEGORY_ICONS.put(Category.RENDER, "\uE8F4");
      CATEGORY_ICONS.put(Category.MISC, "\uE24D");
   }
}
