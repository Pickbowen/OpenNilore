package tech.nilore.ui.panel;

import java.awt.Color;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.ui.panel.render.FontPresets;
import tech.nilore.ui.panel.render.FontRenderer;
import tech.nilore.ui.panel.render.GlHelper;
import tech.nilore.ui.panel.render.LerpUtil;
import tech.nilore.ui.panel.render.RenderUtil;
import tech.nilore.ui.panel.render.Renderer;
import tech.nilore.ui.panel.render.TextGlow;

public class ScaleSwitchOverlay {
   private static final Color OVERLAY_BG_COLOR = new Color(124, 124, 124, 13);
   private boolean isActive = false;
   private float alpha = 0.0F;
   private long startTime = 0L;
   private float fromScale = 1.0F;
   private float toScale = 1.0F;

   public void show(float fromScale, float toScale) {
      this.fromScale = fromScale;
      this.toScale = toScale;
      this.isActive = true;
      this.startTime = System.currentTimeMillis();
   }

   public void hide() {
      this.isActive = false;
   }

   public boolean isShowing() {
      return this.isActive;
   }

   public boolean isFullyShown() {
      return this.isActive && this.alpha >= 1.0F;
   }

   public boolean isFullyHidden() {
      return !this.isActive && this.alpha <= 0.0F;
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
         if (alphaByte <= 0) {
            return;
         }

         FontRenderer titleFont = FontPresets.axiformaBold(24.0F * scale);
         String title = "Waiting";
         float titleWidth = GlHelper.getStringWidth(title, titleFont);
         float titleX = (float)boxX + (boxWidth - titleWidth) / 2.0F;
         float titleY = (float)boxY + 45.0F * scale;
         int titleColor = alphaByte << 24 | 0xFFFFFF;
         TextGlow.drawGlowText(title, titleX, titleY, titleFont, titleColor, titleColor, 10.0F * scale);
         FontRenderer descFont = FontPresets.axiformaRegular(18.0F * scale);
         String description = String.format(Locale.US, "Switching scale from %.0f%% to %.0f%%", this.fromScale * 100.0F, this.toScale * 100.0F);
         float descWidth = GlHelper.getStringWidth(description, descFont);
         float descX = (float)boxX + (boxWidth - descWidth) / 2.0F;
         float descY = (float)boxY + 75.0F * scale;
         int descColor = alphaByte << 24 | 0xCCCCCC;
         GlHelper.drawText(description, descX, descY, descFont, descColor);
         this.drawAnimatedDots(boxX, (int)((float)boxY + 115.0F * scale), (int)boxWidth, alphaByte, scale);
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
}
