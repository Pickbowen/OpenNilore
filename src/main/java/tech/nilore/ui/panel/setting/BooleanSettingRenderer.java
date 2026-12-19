package tech.nilore.ui.panel.setting;

import java.awt.Color;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.ui.panel.PanelClickGui;
import tech.nilore.ui.panel.render.FontPresets;
import tech.nilore.ui.panel.render.FontRenderer;
import tech.nilore.ui.panel.render.LerpUtil;
import tech.nilore.ui.panel.render.RenderUtil;
import tech.nilore.ui.panel.render.TextGlow;
import tech.nilore.values.Value;
import tech.nilore.values.impl.BooleanValue;

public class BooleanSettingRenderer implements SettingRenderer {
   private static final int COLOR_ON = new Color(76, 175, 80, 180).getRGB();
   private static final int COLOR_OFF = new Color(158, 158, 158, 150).getRGB();
   private final Map<BooleanValue, Boolean> hoverStates = new HashMap<>();
   private final Map<BooleanValue, Float> toggleAnimations = new HashMap<>();
   private final Map<BooleanValue, Float> hoverAnimations = new HashMap<>();

   @Override
   public int render(GuiGraphics guiGraphics, Value setting, int x, int y, int width, int mouseX, int mouseY, float alpha, float scale) {
      if (!(setting instanceof BooleanValue booleanSetting)) {
         return 0;
      }

      int rowHeight = Math.round(24.0F * scale);
      int toggleH = Math.round(10.0F * scale);
      int rightPadding = Math.round(5.0F * scale);
      float toggleAnim = this.toggleAnimations.getOrDefault(booleanSetting, booleanSetting.getCurrentValue() ? 1.0F : 0.0F);
      float toggleTarget = booleanSetting.getCurrentValue() ? 1.0F : 0.0F;
      toggleAnim = Math.abs(toggleTarget - toggleAnim) > 0.01F ? LerpUtil.smoothLerp(toggleAnim, toggleTarget, 0.25F) : toggleTarget;
      this.toggleAnimations.put(booleanSetting, toggleAnim);
      int toggleWidth = toggleH * 2;
      int toggleX = x + width - toggleWidth - rightPadding;
      int toggleY = y + (rowHeight - toggleH) / 2;
      this.updateHoverState(booleanSetting, toggleX, toggleY, mouseX, mouseY, toggleH);
      float hoverAnim = this.hoverAnimations.getOrDefault(booleanSetting, 0.0F);
      float hoverTarget = this.hoverStates.getOrDefault(booleanSetting, false) ? 1.0F : 0.0F;
      hoverAnim = Math.abs(hoverTarget - hoverAnim) > 0.01F ? LerpUtil.smoothLerp(hoverAnim, hoverTarget, 0.3F) : hoverTarget;
      this.hoverAnimations.put(booleanSetting, hoverAnim);
      FontRenderer nameFont = FontPresets.axiformaRegular(14.0F * scale);
      float nameY = (float)y + (float)rowHeight / 2.0F - nameFont.getMetrics().capHeight() / 2.0F;
      TextGlow.drawGlowText(booleanSetting.getName(), (float)x, nameY, nameFont, this.applyAlpha(-1, alpha), this.applyAlpha(new Color(255, 255, 255, 120).getRGB(), alpha), 6.0F * scale);
      this.drawToggle(guiGraphics, toggleX, toggleY, toggleAnim, hoverAnim, alpha, scale);
      return rowHeight;
   }

   private int applyAlpha(int color, float alpha) {
      int origAlpha = color >> 24 & 0xFF;
      int newAlpha = (int)((float)origAlpha * alpha);
      return newAlpha << 24 | color & 0xFFFFFF;
   }

   private void drawToggle(GuiGraphics guiGraphics, int toggleX, int toggleY, float onFactor, float hoverFactor, float alpha, float scale) {
      int unit = Math.round(10.0F * scale);
      int toggleWidth = unit * 2;
      int toggleHeight = unit;
      int trackColor = this.lerpColor(COLOR_OFF, COLOR_ON, onFactor);
      if (hoverFactor > 0.0F) {
         trackColor = this.brightenColor(trackColor, 1.0F + 0.3F * hoverFactor);
      }

      if (onFactor > 0.01F) {
         int overlayColor = new Color(76, 175, 80, (int)(70.0F * onFactor)).getRGB();
         RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)toggleX - scale, (float)toggleY - scale, (float)toggleWidth + 2.0F * scale, (float)toggleHeight + 2.0F * scale, (float)toggleHeight / 2.0F, this.applyAlpha(overlayColor, alpha));
      }

      RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)toggleX, (float)toggleY, (float)toggleWidth, (float)toggleHeight, (float)toggleHeight / 2.0F, this.applyAlpha(trackColor, alpha));
      int knobInset = Math.round(2.0F * scale);
      int knobSize = toggleHeight - knobInset * 2;
      int knobX = toggleX + knobInset + Math.round((float)(toggleWidth - knobSize - knobInset * 2) * onFactor);
      int knobY = toggleY + knobInset;
      if (hoverFactor > 0.0F) {
         int highlightAlpha = (int)(50.0F * hoverFactor);
         int highlightColor = highlightAlpha << 24 | 0xFFFFFF;
         RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)(knobX - 1), (float)(knobY - 1), (float)(knobSize + 2), (float)(knobSize + 2), (float)(knobSize + 2) / 2.0F, this.applyAlpha(highlightColor, alpha));
      }

      RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)knobX, (float)knobY, (float)knobSize, (float)knobSize, (float)knobSize / 2.0F, this.applyAlpha(-1, alpha));
   }

   private void updateHoverState(BooleanValue booleanSetting, int toggleX, int toggleY, int mouseX, int mouseY, int toggleHeight) {
      boolean hovered = mouseX >= toggleX && mouseX <= toggleX + toggleHeight * 2 && mouseY >= toggleY && mouseY <= toggleY + toggleHeight;
      this.hoverStates.put(booleanSetting, hovered);
   }

   private int brightenColor(int color, float factor) {
      int a = color >> 24 & 0xFF;
      int r = Math.min(255, (int)((float)(color >> 16 & 0xFF) * factor));
      int g = Math.min(255, (int)((float)(color >> 8 & 0xFF) * factor));
      int b = Math.min(255, (int)((float)(color & 0xFF) * factor));
      return a << 24 | r << 16 | g << 8 | b;
   }

   private int lerpColor(int fromColor, int toColor, float t) {
      int aFrom = fromColor >> 24 & 0xFF;
      int rFrom = fromColor >> 16 & 0xFF;
      int gFrom = fromColor >> 8 & 0xFF;
      int bFrom = fromColor & 0xFF;
      int aTo = toColor >> 24 & 0xFF;
      int rTo = toColor >> 16 & 0xFF;
      int gTo = toColor >> 8 & 0xFF;
      int bTo = toColor & 0xFF;
      int a = (int)((float)aFrom + (float)(aTo - aFrom) * t);
      int r = (int)((float)rFrom + (float)(rTo - rFrom) * t);
      int g = (int)((float)gFrom + (float)(gTo - gFrom) * t);
      int b = (int)((float)bFrom + (float)(bTo - bFrom) * t);
      return a << 24 | r << 16 | g << 8 | b;
   }

   @Override
   public boolean onClick(Value setting, int x, int y, int width, int mouseX, int mouseY, int button, float scale) {
      if (!(setting instanceof BooleanValue booleanSetting)) {
         return false;
      }

      int rowHeight = Math.round(24.0F * scale);
      int toggleH = Math.round(10.0F * scale);
      int rightPadding = Math.round(5.0F * scale);
      int toggleWidth = toggleH * 2;
      int toggleX = x + width - toggleWidth - rightPadding;
      int toggleY = y + (rowHeight - toggleH) / 2;
      if (button == 0 && mouseX >= toggleX && mouseX <= toggleX + toggleWidth && mouseY >= toggleY && mouseY <= toggleY + toggleH) {
         boolean newValue = !booleanSetting.getCurrentValue();
         booleanSetting.setCurrentValue(newValue);
         String stateLabel = newValue ? "On" : "Off";
         PanelClickGui.panelClickGui.addToast(booleanSetting.getName() + " is " + stateLabel);
         return true;
      }

      return false;
   }

   @Override
   public boolean supports(Value setting) {
      return setting instanceof BooleanValue;
   }

   @Override
   public int getHeight(Value setting, float scale) {
      return Math.round(24.0F * scale);
   }

   @Override
   public void onMouseRelease(double mouseX, double mouseY, int button) {
   }
}
