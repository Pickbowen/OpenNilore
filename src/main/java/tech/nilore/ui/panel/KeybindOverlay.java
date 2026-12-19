package tech.nilore.ui.panel;

import java.awt.Color;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.Nilore;
import tech.nilore.modules.Module;
import tech.nilore.ui.panel.render.FontPresets;
import tech.nilore.ui.panel.render.FontRenderer;
import tech.nilore.ui.panel.render.GlHelper;
import tech.nilore.ui.panel.render.LerpUtil;
import tech.nilore.ui.panel.render.PanelKeys;
import tech.nilore.ui.panel.render.RenderUtil;
import tech.nilore.ui.panel.render.Renderer;
import tech.nilore.ui.panel.render.TextGlow;

public class KeybindOverlay {
   private static final Color OVERLAY_BG_COLOR = new Color(124, 124, 124, 13);
   private boolean isActive = false;
   private Module targetModule = null;
   private float alpha = 0.0F;
   private long startTime = 0L;

   public void startBinding(Module module) {
      this.targetModule = module;
      this.isActive = true;
      this.startTime = System.currentTimeMillis();
   }

   public void cancel() {
      this.isActive = false;
      this.targetModule = null;
   }

   public boolean isVisible() {
      return this.isActive && this.alpha > 0.01F;
   }

   public void render(GuiGraphics guiGraphics, int screenWidth, int screenHeight, float scale) {
      if (!this.isActive && this.alpha <= 0.005F) {
         return;
      }

      this.updateAlpha();
      if (this.alpha <= 0.005F) {
         return;
      }

      try {
         this.drawBackground(guiGraphics, screenWidth, screenHeight);
         float boxWidth = 400.0F * scale;
         float boxHeight = 180.0F * scale;
         int boxX = (int)(((float)screenWidth - boxWidth) / 2.0F);
         int boxY = (int)(((float)screenHeight - boxHeight) / 2.0F);
         this.drawGlow(guiGraphics, boxX, boxY, boxWidth, boxHeight, scale);
         this.drawContent(guiGraphics, boxX, boxY, boxWidth, scale);
      } catch (Exception exception) {
         // Defensive like the original.
      }
   }

   public boolean onKeyPress(int keyCode, int scanCode, int modifiers) {
      if (!this.isVisible()) {
         return false;
      }

      if (keyCode == 256) {
         if (this.targetModule != null) {
            this.targetModule.setKey(0);
            Nilore.getInstance().getFileManager().save();
            PanelClickGui.panelClickGui.addToast(this.targetModule.getName() + " keybind cleared");
         }

         this.cancel();
         return true;
      }

      if (this.targetModule != null && keyCode != -1) {
         this.targetModule.setKey(keyCode);
         Nilore.getInstance().getFileManager().save();
         String keyName = PanelKeys.nameOf(keyCode);
         PanelClickGui.panelClickGui.addToast(this.targetModule.getName() + " bound to " + keyName.toUpperCase());
         this.cancel();
         return true;
      }

      return false;
   }

   private void updateAlpha() {
      this.alpha = this.isActive ? LerpUtil.lerp(this.alpha, 1.0F, 0.08F) : LerpUtil.lerp(this.alpha, 0.0F, 0.08F);
   }

   private void drawBackground(GuiGraphics guiGraphics, int screenWidth, int screenHeight) {
      Color color = new Color(OVERLAY_BG_COLOR.getRed(), OVERLAY_BG_COLOR.getGreen(), OVERLAY_BG_COLOR.getBlue(), (int)((float)OVERLAY_BG_COLOR.getAlpha() * this.alpha));
      RenderUtil.drawRoundedRect(guiGraphics.pose(), 0.0F, 0.0F, (float)screenWidth, (float)screenHeight, 0.0F, color.getRGB());
   }

   private void drawGlow(GuiGraphics guiGraphics, int boxX, int boxY, float boxWidth, float boxHeight, float scale) {
      TextGlow.drawBackground(guiGraphics.pose(), (float)boxX, (float)boxY, boxWidth, boxHeight, 12.0F * scale, this.alpha);
   }

   private void drawContent(GuiGraphics guiGraphics, int boxX, int boxY, float boxWidth, float scale) {
      Renderer.renderConsumer(drawContext -> {
         int alphaByte = (int)(255.0F * this.alpha);
         FontRenderer titleFont = FontPresets.axiformaBold(24.0F * scale);
         String title = "KEYBIND";
         float titleWidth = GlHelper.getStringWidth(title, titleFont);
         float titleX = (float)boxX + (boxWidth - titleWidth) / 2.0F;
         float titleY = (float)boxY + 45.0F * scale;
         int titleColor = alphaByte << 24 | 0xFFFFFF;
         TextGlow.drawGlowText(title, titleX, titleY, titleFont, titleColor, titleColor, 10.0F * scale);
         if (this.targetModule != null) {
            FontRenderer textFont = FontPresets.axiformaRegular(18.0F * scale);
            String text = "Module: " + this.targetModule.getName();
            float textWidth = GlHelper.getStringWidth(text, textFont);
            float textX = (float)boxX + (boxWidth - textWidth) / 2.0F;
            float textY = (float)boxY + 75.0F * scale;
            int textColor = alphaByte << 24 | 0xFFFFFF;
            GlHelper.drawText(text, textX, textY, textFont, textColor);
         }

         FontRenderer promptFont = FontPresets.axiformaRegular(16.0F * scale);
         String prompt = "Press any key to bind";
         float promptWidth = GlHelper.getStringWidth(prompt, promptFont);
         float promptX = (float)boxX + (boxWidth - promptWidth) / 2.0F;
         float promptY = (float)boxY + 105.0F * scale;
         int promptColor = alphaByte << 24 | 0xCCCCCC;
         GlHelper.drawText(prompt, promptX, promptY, promptFont, promptColor);
         this.drawAnimatedDots(boxX, (int)((float)boxY + 125.0F * scale), (int)boxWidth, alphaByte, scale);
         FontRenderer cancelFont = FontPresets.axiformaRegular(14.0F * scale);
         String cancelText = "Press ESC to cancel";
         float cancelWidth = GlHelper.getStringWidth(cancelText, cancelFont);
         float cancelX = (float)boxX + (boxWidth - cancelWidth) / 2.0F;
         float cancelY = (float)boxY + 155.0F * scale;
         int cancelColor = alphaByte << 24 | 0xCCCCCC;
         GlHelper.drawText(cancelText, cancelX, cancelY, cancelFont, cancelColor);
      });
   }

   private void drawAnimatedDots(int boxX, int dotsY, int boxWidth, int alphaByte, float scale) {
      FontRenderer dotFont = FontPresets.axiformaBold(20.0F * scale);
      String dot = "\u2022";
      float dotWidth = GlHelper.getStringWidth(dot, dotFont);
      float totalWidth = dotWidth * 3.0F + 20.0F * scale;
      float startX = (float)boxX + ((float)boxWidth - totalWidth) / 2.0F;
      int dotColor = alphaByte << 24 | 0xFFFFFF;
      long elapsed = System.currentTimeMillis() - this.startTime;
      long cycleTime = elapsed % 1400L;
      for (int i = 0; i < 3; ++i) {
         float dotX = startX + (float)i * (dotWidth + 10.0F * scale);
         long dotStart = (long)i * 150L;
         long dotEnd = dotStart + 300L;
         float verticalOffset = 0.0F;
         if (cycleTime >= dotStart && cycleTime <= dotEnd) {
            float progress = (float)(cycleTime - dotStart) / 300.0F;
            float angle = progress * (float)Math.PI;
            verticalOffset = (float)(Math.sin(angle) * 6.0 * (double)scale);
         }

         float drawY = (float)dotsY - verticalOffset;
         GlHelper.drawText(dot, dotX, drawY, dotFont, dotColor);
      }
   }

   public Module getTargetModule() {
      return this.targetModule;
   }
}
