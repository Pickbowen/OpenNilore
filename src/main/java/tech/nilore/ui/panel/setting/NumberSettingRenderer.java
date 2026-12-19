package tech.nilore.ui.panel.setting;

import java.awt.Color;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.ui.panel.PanelClickGui;
import tech.nilore.ui.panel.render.FontPresets;
import tech.nilore.ui.panel.render.FontRenderer;
import tech.nilore.ui.panel.render.GlHelper;
import tech.nilore.ui.panel.render.RenderUtil;
import tech.nilore.ui.panel.render.TextGlow;
import tech.nilore.values.Value;
import tech.nilore.values.impl.FloatValue;

/**
 * Renders a Nilore {@link FloatValue} as Zen's numeric widget: [-] value [+], with the pencil
 * icon switching the value into direct keyboard editing.
 */
public class NumberSettingRenderer implements SettingRenderer {
   private static FloatValue editingNumberSetting;
   private static String editingText = "";
   private static long lastInputTime;
   private final Map<FloatValue, Long> editIconTimers = new HashMap<>();
   private final Map<FloatValue, Boolean> plusButtonHover = new HashMap<>();
   private final Map<FloatValue, Boolean> minusButtonHover = new HashMap<>();
   private final Map<FloatValue, Boolean> editIconHover = new HashMap<>();

   @Override
   public int render(GuiGraphics guiGraphics, Value setting, int x, int y, int width, int mouseX, int mouseY, float alpha, float scale) {
      if (!(setting instanceof FloatValue numberSetting)) {
         return 0;
      }

      boolean editing = numberSetting == editingNumberSetting;
      int rowHeight = Math.round(24.0F * scale);
      int sidePadding = Math.round(12.0F * scale);
      int innerPadding = Math.round(8.0F * scale);
      FontRenderer valueFont = FontPresets.axiformaBold(14.0F * scale);
      String valueText = editing ? editingText : this.formatValue(numberSetting.getCurrentValue());
      float valueWidth = GlHelper.getStringWidth(valueText, valueFont);
      int widgetWidth = sidePadding * 2 + (int)valueWidth + innerPadding * 2 - Math.round(2.0F * scale);
      int widgetX = x + width - widgetWidth;
      int widgetHeight = rowHeight - Math.round(14.0F * scale);
      float centerY = (float)y + (float)rowHeight / 2.0F;
      int widgetY = Math.round(centerY - (float)widgetHeight / 2.0F);
      int iconSize = Math.round(16.0F * scale);
      int iconGap = Math.round(4.0F * scale);
      int iconX = widgetX - iconSize - iconGap;
      int iconY = Math.round(centerY - (float)iconSize / 2.0F);
      this.updateHoverStates(numberSetting, mouseX, mouseY, widgetX, widgetY, widgetWidth, sidePadding, widgetHeight, iconX, iconY, iconSize);
      this.drawNumberWidget(guiGraphics, numberSetting, x, y, width, widgetX, widgetY, widgetWidth, widgetHeight, iconX, iconY, editing, alpha, scale);
      return rowHeight;
   }

   @Override
   public boolean onClick(Value setting, int x, int y, int width, int mouseX, int mouseY, int button, float scale) {
      if (!(setting instanceof FloatValue numberSetting) || button != 0) {
         return false;
      }

      int rowHeight = Math.round(24.0F * scale);
      int sidePadding = Math.round(12.0F * scale);
      int innerPadding = Math.round(8.0F * scale);
      FontRenderer valueFont = FontPresets.axiformaBold(14.0F * scale);
      String valueText = this.formatValue(numberSetting.getCurrentValue());
      float valueWidth = GlHelper.getStringWidth(valueText, valueFont);
      int widgetWidth = sidePadding * 2 + (int)valueWidth + innerPadding * 2 - Math.round(2.0F * scale);
      int widgetX = x + width - widgetWidth;
      int widgetHeight = rowHeight - Math.round(14.0F * scale);
      float centerY = (float)y + (float)rowHeight / 2.0F;
      int widgetY = Math.round(centerY - (float)widgetHeight / 2.0F);
      int iconSize = Math.round(16.0F * scale);
      int iconGap = Math.round(4.0F * scale);
      int iconX = widgetX - iconSize - iconGap;
      int iconY = Math.round(centerY - (float)iconSize / 2.0F);
      if (mouseX >= iconX && mouseX <= iconX + iconSize && mouseY >= iconY && mouseY <= iconY + iconSize) {
         this.startEditing(numberSetting);
         return true;
      }

      if (mouseX >= widgetX && mouseX <= widgetX + widgetWidth && mouseY >= widgetY && mouseY <= widgetY + widgetHeight) {
         if (mouseX < widgetX + sidePadding) {
            this.decrementValue(numberSetting);
         } else if (mouseX > widgetX + widgetWidth - sidePadding) {
            this.incrementValue(numberSetting);
         }

         return true;
      }

      return false;
   }

   public static void clearEditing() {
      cancelEdit();
   }

   public static boolean onKeyPress(int keyCode, int scanCode, int modifiers) {
      if (editingNumberSetting == null) {
         return false;
      }

      if (keyCode == 257 || keyCode == 335) {
         commitEdit();
         return true;
      }

      if (keyCode == 256) {
         cancelEdit();
         return true;
      }

      if (keyCode == 259 && !editingText.isEmpty()) {
         editingText = editingText.substring(0, editingText.length() - 1);
         lastInputTime = System.currentTimeMillis();
         return true;
      }

      return false;
   }

   public static boolean onCharTyped(char c) {
      if (editingNumberSetting == null) {
         return false;
      }

      if (Character.isDigit(c) || c == '.' || c == '-' && editingText.isEmpty()) {
         if (c == '.' && editingText.contains(".")) {
            return true;
         }

         editingText = editingText + c;
         lastInputTime = System.currentTimeMillis();
         return true;
      }

      return false;
   }

   @Override
   public void onMouseMove(double mouseX, double mouseY) {
   }

   @Override
   public void onMouseRelease(double mouseX, double mouseY, int button) {
   }

   private void startEditing(FloatValue numberSetting) {
      editingNumberSetting = numberSetting;
      editingText = "";
      lastInputTime = System.currentTimeMillis();
   }

   private static void commitEdit() {
      if (editingNumberSetting == null || editingText.isEmpty()) {
         cancelEdit();
         return;
      }

      try {
         double parsed = Double.parseDouble(editingText);
         double min = editingNumberSetting.getMinValue();
         double max = editingNumberSetting.getMaxValue();
         parsed = Math.max(min, Math.min(max, parsed));
         applyValueStatic(editingNumberSetting, parsed);
         PanelClickGui.panelClickGui.addToast(editingNumberSetting.getName() + " set to " + String.format(Locale.US, "%.1f", parsed));
      } catch (NumberFormatException numberFormatException) {
         PanelClickGui.panelClickGui.addToast("Invalid input, edit cancelled");
      }

      cancelEdit();
   }

   private static void cancelEdit() {
      editingNumberSetting = null;
      editingText = "";
   }

   private int applyAlpha(int color, float alpha) {
      int origAlpha = color >> 24 & 0xFF;
      int newAlpha = (int)((float)origAlpha * alpha);
      return newAlpha << 24 | color & 0xFFFFFF;
   }

   private void drawNumberWidget(GuiGraphics guiGraphics, FloatValue numberSetting, int x, int y, int width, int widgetX, int widgetY, int widgetWidth, int widgetHeight, int iconX, int iconY, boolean editing, float alpha, float scale) {
      float rowHeight = 24.0F * scale;
      float centerY = (float)y + rowHeight / 2.0F;
      FontRenderer nameFont = FontPresets.axiformaRegular(14.0F * scale);
      FontRenderer valueFont = FontPresets.axiformaBold(14.0F * scale);
      FontRenderer signFont = FontPresets.axiformaBold(12.0F * scale);
      float nameY = centerY - nameFont.getMetrics().capHeight() / 2.0F;
      TextGlow.drawGlowText(numberSetting.getName(), (float)x, nameY, nameFont, this.applyAlpha(-1, alpha), this.applyAlpha(new Color(255, 255, 255, 120).getRGB(), alpha), 8.0F * scale);
      this.drawEditIcon(guiGraphics, iconX, iconY, numberSetting, alpha, scale);
      int sidePadding = Math.round(12.0F * scale);
      RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)widgetX, (float)widgetY, (float)widgetWidth, (float)widgetHeight, 5.0F * scale, this.applyAlpha(0x50F5F5F5, alpha));
      int middleX = widgetX + sidePadding;
      int middleWidth = widgetWidth - sidePadding * 2;
      RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)middleX, (float)widgetY, (float)middleWidth, (float)widgetHeight, 0.0F, this.applyAlpha(1086900424, alpha));
      float widgetCenterY = (float)widgetY + (float)widgetHeight / 2.0F;
      float signY = widgetCenterY - signFont.getMetrics().capHeight() / 2.0F;
      int minusColor = this.minusButtonHover.getOrDefault(numberSetting, false) ? new Color(255, 255, 255).getRGB() : -1;
      GlHelper.drawText("-", (float)widgetX + (float)sidePadding / 2.0F - GlHelper.getStringWidth("-", signFont) / 2.0F, signY, signFont, this.applyAlpha(minusColor, alpha));
      int plusColor = this.plusButtonHover.getOrDefault(numberSetting, false) ? new Color(255, 255, 255).getRGB() : -1;
      GlHelper.drawText("+", (float)widgetX + (float)widgetWidth - (float)sidePadding + (float)sidePadding / 2.0F - GlHelper.getStringWidth("+", signFont) / 2.0F, signY, signFont, this.applyAlpha(plusColor, alpha));
      String displayText = editing ? editingText : this.formatValue(numberSetting.getCurrentValue());
      if (editing && displayText.isEmpty()) {
         displayText = "0";
      }

      float displayWidth = GlHelper.getStringWidth(displayText, valueFont);
      float displayX = (float)widgetX + (float)widgetWidth / 2.0F - displayWidth / 2.0F;
      float displayY = widgetCenterY - valueFont.getMetrics().capHeight() / 2.0F;
      if (editing) {
         long now = System.currentTimeMillis();
         float cyclePos = (float)(now % 1000L) / 1000.0F;
         float sineWave = (float)(Math.sin((double)cyclePos * Math.PI * 2.0) * 0.5 + 0.5);
         int textAlpha = (int)(255.0F * (0.6F + sineWave * 0.4F) * alpha);
         int textColor = textAlpha << 24 | 0xFFFFFF;
         GlHelper.drawText(displayText, displayX, displayY, valueFont, textColor);
         float caretX = displayX + displayWidth + 2.0F * scale;
         int caretAlpha = (int)(255.0F * sineWave * alpha);
         int caretColor = caretAlpha << 24 | 0xFFFFFF;
         float caretHeight = valueFont.getMetrics().capHeight();
         RenderUtil.drawFilledRect(guiGraphics.pose(), caretX, displayY, Math.max(1.0F, (float)Math.round(scale)), caretHeight, caretColor);
      } else {
         int glowColor = new Color(255, 255, 255, 120).getRGB();
         TextGlow.drawGlowText(displayText, displayX, displayY, valueFont, this.applyAlpha(-1, alpha), this.applyAlpha(glowColor, alpha), 6.0F * scale);
      }
   }

   private void drawEditIcon(GuiGraphics guiGraphics, int iconX, int iconY, FloatValue numberSetting, float alpha, float scale) {
      boolean hovered = this.editIconHover.getOrDefault(numberSetting, false);
      long timerStart = this.editIconTimers.getOrDefault(numberSetting, 0L);
      long sinceChange = System.currentTimeMillis() - timerStart;
      int iconSize = Math.round(16.0F * scale);
      float progress = Math.min(1.0F, (float)sinceChange / 200.0F);
      if (!hovered) {
         progress = 1.0F - progress;
      }

      int iconColor = RenderUtil.lerpColorHSB(-5197648, -1, progress);
      FontRenderer iconFont = FontPresets.materialIcons((float)iconSize);
      String iconText = "\uE3C9";
      float iconTextWidth = GlHelper.getStringWidth(iconText, iconFont);
      float drawX = (float)iconX + ((float)iconSize - iconTextWidth) / 2.0F;
      float drawY = (float)iconY + (float)iconSize / 2.0F - iconFont.getMetrics().capHeight() / 2.0F;
      GlHelper.drawText(iconText, drawX, drawY, iconFont, this.applyAlpha(iconColor, alpha));
   }

   private void incrementValue(FloatValue numberSetting) {
      double current = numberSetting.getCurrentValue();
      double max = numberSetting.getMaxValue();
      double newValue = Math.min(max, current + numberSetting.getStep());
      applyValue(numberSetting, newValue);
      PanelClickGui.panelClickGui.addToast(numberSetting.getName() + " set to " + this.formatValue((float)newValue));
   }

   private void decrementValue(FloatValue numberSetting) {
      double current = numberSetting.getCurrentValue();
      double min = numberSetting.getMinValue();
      double newValue = Math.max(min, current - numberSetting.getStep());
      applyValue(numberSetting, newValue);
      PanelClickGui.panelClickGui.addToast(numberSetting.getName() + " set to " + this.formatValue((float)newValue));
   }

   private void applyValue(FloatValue numberSetting, double value) {
      numberSetting.setCurrentValue((float)value);
   }

   private static void applyValueStatic(FloatValue numberSetting, double value) {
      numberSetting.setCurrentValue((float)value);
   }

   private void updateHoverStates(FloatValue numberSetting, int mouseX, int mouseY, int widgetX, int widgetY, int widgetWidth, int sidePadding, int widgetHeight, int iconX, int iconY, int iconSize) {
      boolean overWidget = mouseX >= widgetX && mouseX <= widgetX + widgetWidth && mouseY >= widgetY && mouseY <= widgetY + widgetHeight;
      this.minusButtonHover.put(numberSetting, overWidget && mouseX < widgetX + sidePadding);
      this.plusButtonHover.put(numberSetting, overWidget && mouseX > widgetX + widgetWidth - sidePadding);
      boolean iconHovered = mouseX >= iconX && mouseX <= iconX + iconSize && mouseY >= iconY && mouseY <= iconY + iconSize;
      if (iconHovered != this.editIconHover.getOrDefault(numberSetting, false)) {
         this.editIconHover.put(numberSetting, iconHovered);
         this.editIconTimers.put(numberSetting, System.currentTimeMillis());
      }
   }

   private String formatValue(float value) {
      return String.format(Locale.US, "%.1f", (double)value);
   }

   @Override
   public boolean supports(Value setting) {
      return setting instanceof FloatValue;
   }

   @Override
   public int getHeight(Value setting, float scale) {
      return Math.round(24.0F * scale);
   }
}
