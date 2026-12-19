package tech.nilore.ui.panel;

import java.awt.Color;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.Nilore;
import tech.nilore.modules.Module;
import tech.nilore.ui.panel.render.FontPresets;
import tech.nilore.ui.panel.render.FontRenderer;
import tech.nilore.ui.panel.render.GlHelper;
import tech.nilore.ui.panel.render.LerpUtil;
import tech.nilore.ui.panel.render.Rectangle;
import tech.nilore.ui.panel.render.RenderUtil;
import tech.nilore.ui.panel.render.Renderer;
import tech.nilore.ui.panel.render.TextGlow;
import tech.nilore.ui.panel.setting.SettingRenderer;
import tech.nilore.ui.panel.setting.SettingRendererRegistry;
import tech.nilore.values.Value;

/** Right-hand settings card of the Zen-style panel. Shows the module last opened via right click. */
public class SettingsPanel {
   public enum AnimationState {
      NONE, FADE_IN, FADE_OUT, SWITCHING
   }

   private static final int PANEL_BG_COLOR = new Color(255, 255, 255, 20).getRGB();
   private static final int TOGGLE_ON_COLOR = new Color(76, 175, 80).getRGB();
   private static final int TOGGLE_OFF_COLOR = new Color(158, 158, 158).getRGB();
   private Module currentModule;
   private boolean isToggleHovered = false;
   private float enabledAlpha = 0.0F;
   private float toggleHoverAlpha = 0.0F;
   private float scrollOffset = 0.0F;
   private float scrollTarget = 0.0F;
   private float totalContentHeight = 0.0F;
   private boolean isDraggingScrollbar = false;
   private float scrollbarDragStartY = 0.0F;
   private float scrollOffsetAtDragStart = 0.0F;
   private float scrollbarAlpha = 0.0F;
   private long lastScrollTime = 0L;
   private Module prevModule;
   private AnimationState animationState = AnimationState.NONE;
   private float transitionProgress = 0.0F;
   private float lastScale = 1.0F;

   private static List<Value> settingsOf(Module module) {
      return module == null ? List.of() : Nilore.getInstance().getValueManager().getValuesByHasValue(module);
   }

   public void render(GuiGraphics guiGraphics, int originX, int originY, int mouseX, int mouseY, Module module, float scale, float alpha) {
      if (Math.abs(scale - this.lastScale) > 0.001F) {
         this.rescaleScroll(scale);
         this.lastScale = scale;
      }

      if (this.currentModule != module) {
         if (this.currentModule != null) {
            this.prevModule = this.currentModule;
            this.animationState = AnimationState.FADE_OUT;
            this.transitionProgress = 0.0F;
         } else if (module != null) {
            this.animationState = AnimationState.FADE_IN;
            this.transitionProgress = 0.0F;
            this.prevModule = null;
         }

         this.currentModule = module;
         this.scrollOffset = 0.0F;
         this.scrollTarget = 0.0F;
      }

      if (this.animationState != AnimationState.NONE) {
         this.transitionProgress = LerpUtil.smoothLerp(this.transitionProgress, 1.0F, 0.22F);
         if (this.transitionProgress > 0.99F) {
            this.transitionProgress = 1.0F;
            if (this.animationState == AnimationState.FADE_OUT) {
               this.prevModule = null;
               if (this.currentModule != null) {
                  this.animationState = AnimationState.FADE_IN;
                  this.transitionProgress = 0.0F;
               } else {
                  this.animationState = AnimationState.NONE;
               }
            } else {
               this.animationState = AnimationState.NONE;
            }
         }
      }

      if (this.currentModule == null && this.animationState == AnimationState.NONE) {
         return;
      }

      this.scrollOffset = Math.abs(this.scrollOffset - this.scrollTarget) > 0.01F ? LerpUtil.smoothLerp(this.scrollOffset, this.scrollTarget, 0.35F) : this.scrollTarget;
      float enabledTarget = this.currentModule != null && this.currentModule.isEnabled() ? 1.0F : 0.0F;
      this.enabledAlpha = Math.abs(enabledTarget - this.enabledAlpha) > 0.01F ? LerpUtil.smoothLerp(this.enabledAlpha, enabledTarget, 0.28F) : enabledTarget;
      try {
         int panelWidth = (int)(405.0F * scale);
         int marginX = (int)(20.0F * scale);
         int marginY = (int)(20.0F * scale);
         int baseSize = (int)(400.0F * scale);
         int headerHeight = (int)(30.0F * scale);
         int bottomPadding = (int)(10.0F * scale);
         int panelX = originX + (int)(600.0F * scale) - panelWidth - marginX + (int)(8.0F * scale);
         int panelY = originY + marginY + (int)(23.0F * scale);
         int panelHeight = baseSize - 2 * marginX - (int)(20.0F * scale);
         int toggleHeight = (int)(12.0F * scale);
         int toggleRightPadding = (int)(15.0F * scale);
         int toggleX = panelX + panelWidth - toggleHeight * 2 - toggleRightPadding;
         int toggleY = panelY + (headerHeight - toggleHeight) / 2;
         this.checkToggleHover(toggleX, toggleY, mouseX, mouseY, toggleHeight);
         float toggleHoverTarget = this.isToggleHovered ? 1.0F : 0.0F;
         this.toggleHoverAlpha = Math.abs(toggleHoverTarget - this.toggleHoverAlpha) > 0.01F ? LerpUtil.smoothLerp(this.toggleHoverAlpha, toggleHoverTarget, 0.35F) : toggleHoverTarget;
         RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)panelX, (float)panelY, (float)panelWidth, (float)panelHeight, 4.0F * scale, this.applyAlpha(PANEL_BG_COLOR, alpha));
         this.renderToggleButton(guiGraphics, toggleX, toggleY, this.enabledAlpha, this.toggleHoverAlpha, this.currentModule != null && this.currentModule.isEnabled(), scale, alpha);
         Renderer.renderConsumer(drawContext -> {
            this.calculateTotalHeight(this.currentModule, scale);
            drawContext.save();
            drawContext.clip(Rectangle.ofXYWH((float)panelX, (float)panelY, (float)panelWidth, (float)panelHeight));
            Module renderModule = this.animationState == AnimationState.FADE_OUT ? this.prevModule : this.currentModule;
            float titleAlpha = this.animationState == AnimationState.FADE_OUT ? (1.0F - this.transitionProgress) * alpha : alpha;
            if (renderModule != null) {
               FontRenderer titleFont = FontPresets.axiformaBold(20.0F * scale);
               String title = renderModule.getName();
               if (renderModule.isEnabled()) {
                  int glowColor = this.applyAlpha(new Color(255, 255, 255, 150).getRGB(), titleAlpha);
                  TextGlow.drawGlowText(title, (float)panelX + 10.0F * scale, (float)panelY + 10.0F * scale, titleFont, this.applyAlpha(-1, titleAlpha), glowColor, 12.0F * scale);
               } else {
                  GlHelper.drawText(title, (float)panelX + 10.0F * scale, (float)panelY + 10.0F * scale, titleFont, this.applyAlpha(-1, titleAlpha));
               }
            }

            drawContext.restore();
            drawContext.save();
            // Body is clipped below the header, matching Zen's stencil-masked settings region.
            drawContext.clip(Rectangle.ofXYWH((float)panelX, (float)(panelY + headerHeight), (float)panelWidth, (float)(panelHeight - headerHeight)));
            float slideY = 0.0F;
            float bodyAlpha = alpha;
            Module bodyModule;
            if (this.animationState == AnimationState.FADE_OUT && this.prevModule != null) {
               bodyModule = this.prevModule;
               slideY = this.transitionProgress * 30.0F * scale;
               bodyAlpha = (1.0F - this.transitionProgress) * alpha;
            } else if (this.animationState == AnimationState.FADE_IN && this.currentModule != null) {
               bodyModule = this.currentModule;
               slideY = (1.0F - this.transitionProgress) * -30.0F * scale;
               bodyAlpha = this.transitionProgress * alpha;
            } else {
               bodyModule = this.currentModule;
            }

            if (bodyModule != null && bodyAlpha > 0.01F) {
               drawContext.translate(0.0F, slideY);
               List<Value> settings = settingsOf(bodyModule);
               if (!settings.isEmpty()) {
                  int settingY = panelY + headerHeight - (int)this.scrollOffset;
                  for (Value setting : settings) {
                     if (!setting.isVisible()) {
                        continue;
                     }

                     int dy = SettingRendererRegistry.getInstance().render(guiGraphics, setting, panelX + (int)(10.0F * scale), settingY, panelWidth - (int)(20.0F * scale), mouseX, mouseY, bodyAlpha, scale);
                     settingY += dy;
                  }
               } else {
                  String description = this.getModuleDescription(bodyModule);
                  if (description != null && !description.isEmpty()) {
                     FontRenderer descFont = FontPresets.axiformaRegular(12.0F * scale);
                     this.renderWrappedText(description, panelX + (int)(10.0F * scale), (int)((float)(panelY + headerHeight) + 10.0F * scale), panelWidth - (int)(20.0F * scale), descFont, -5592406, bodyAlpha, scale);
                  }
               }
            }

            drawContext.restore();
         });
         int contentHeight = baseSize - 2 * marginX - (int)(20.0F * scale);
         float visibleHeight = (float)(contentHeight - headerHeight - bottomPadding);
         if (this.totalContentHeight > visibleHeight) {
            float maxScroll = this.totalContentHeight - visibleHeight;
            if (this.scrollOffset > maxScroll) {
               this.scrollOffset = maxScroll;
               this.scrollTarget = maxScroll;
            }

            if (this.scrollTarget > maxScroll) {
               this.scrollTarget = maxScroll;
            }
         } else {
            this.scrollOffset = 0.0F;
            this.scrollTarget = 0.0F;
         }

         this.renderScrollbar(guiGraphics, panelX, panelY, panelHeight, scale, alpha);
      } catch (Exception exception) {
         // Defensive like the original.
      }
   }

   private void renderScrollbar(GuiGraphics guiGraphics, int panelX, int panelY, int panelHeight, float scale, float alpha) {
      int headerHeight = (int)(30.0F * scale);
      int bottomPadding = (int)(10.0F * scale);
      float visibleHeight = (float)(panelHeight - headerHeight - bottomPadding);
      float targetAlpha;
      if (this.totalContentHeight <= visibleHeight) {
         targetAlpha = 0.0F;
      } else {
         long sinceScroll = System.currentTimeMillis() - this.lastScrollTime;
         if (this.isDraggingScrollbar || sinceScroll < 500L) {
            targetAlpha = 1.0F;
         } else if (sinceScroll < 1000L) {
            long fadeMs = sinceScroll - 500L;
            targetAlpha = 1.0F - (float)fadeMs / 500.0F;
         } else {
            targetAlpha = 0.0F;
         }
      }

      this.scrollbarAlpha = Math.abs(this.scrollbarAlpha - targetAlpha) > 0.01F ? LerpUtil.smoothLerp(this.scrollbarAlpha, targetAlpha, 0.35F) : targetAlpha;
      if (this.scrollbarAlpha <= 0.01F) {
         return;
      }

      float maxScroll = this.totalContentHeight - visibleHeight;
      if (maxScroll <= 0.0F) {
         return;
      }

      float thumbHeight = Math.max(20.0F * scale, visibleHeight / this.totalContentHeight * visibleHeight);
      float thumbY = (float)(panelY + headerHeight) + this.scrollOffset / maxScroll * (visibleHeight - thumbHeight);
      int thumbX = panelX + (int)(405.0F * scale) - (int)(4.0F * scale) - 2;
      float thumbWidth = 4.0F * scale;
      int thumbColor = new Color(1.0F, 1.0F, 1.0F, this.scrollbarAlpha * alpha).getRGB();
      RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)thumbX, thumbY, thumbWidth, thumbHeight, thumbWidth / 2.0F, thumbColor);
   }

   private void checkToggleHover(int toggleX, int toggleY, int mouseX, int mouseY, int toggleHeight) {
      this.isToggleHovered = mouseX >= toggleX && mouseX <= toggleX + toggleHeight * 2 && mouseY >= toggleY && mouseY <= toggleY + toggleHeight;
   }

   private void renderToggleButton(GuiGraphics guiGraphics, int toggleX, int toggleY, float enabledFactor, float hoverFactor, boolean enabled, float scale, float alpha) {
      int unit = (int)(12.0F * scale);
      int toggleWidth = unit * 2;
      int toggleHeight = unit;
      int trackColor = this.lerpColor(TOGGLE_OFF_COLOR, TOGGLE_ON_COLOR, enabledFactor);
      if (hoverFactor > 0.0F) {
         trackColor = this.brightenColor(trackColor, 1.0F + 0.3F * hoverFactor);
      }

      int trackColorAlpha = this.applyAlpha(trackColor, alpha);
      if (enabled) {
         int overlayColor = this.applyAlpha(new Color(76, 175, 80, 70).getRGB(), alpha);
         RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)toggleX - scale, (float)toggleY - scale, (float)toggleWidth + 2.0F * scale, (float)toggleHeight + 2.0F * scale, (float)toggleHeight / 2.0F, overlayColor);
      }

      RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)toggleX, (float)toggleY, (float)toggleWidth, (float)toggleHeight, (float)toggleHeight / 2.0F, trackColorAlpha);
      int knobSize = unit - (int)(4.0F * scale);
      int knobInset = (toggleHeight - knobSize) / 2;
      int knobMinX = toggleX + knobInset;
      int knobMaxX = toggleX + toggleWidth - knobSize - knobInset;
      int knobX = knobMinX + (int)((float)(knobMaxX - knobMinX) * enabledFactor);
      int knobY = toggleY + knobInset;
      if (hoverFactor > 0.0F) {
         int highlightAlpha = (int)(50.0F * hoverFactor);
         int highlightColor = highlightAlpha << 24 | 0xFFFFFF;
         float highlightSize = (float)knobSize + 2.0F * scale;
         RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)knobX - 1.0F, (float)knobY - 1.0F, highlightSize, highlightSize, highlightSize / 2.0F, this.applyAlpha(highlightColor, alpha));
      }

      RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)knobX, (float)knobY, (float)knobSize, (float)knobSize, (float)knobSize / 2.0F, this.applyAlpha(-1, alpha));
   }

   private int renderWrappedText(String text, int x, int y, int maxWidth, FontRenderer fontRenderer, int textColor, float alpha, float scale) {
      String[] words = text.split(" ");
      StringBuilder line = new StringBuilder();
      int currentY = y;
      int lineHeight = (int)(16.0F * scale);
      for (String word : words) {
         String candidate = line.length() == 0 ? word : line + " " + word;
         float candidateWidth = GlHelper.getStringWidth(candidate, fontRenderer);
         if (candidateWidth > (float)maxWidth && line.length() > 0) {
            GlHelper.drawText(line.toString(), (float)x, (float)currentY, fontRenderer, this.applyAlpha(textColor, alpha));
            line = new StringBuilder(word);
            currentY += lineHeight;
         } else {
            line = new StringBuilder(candidate);
         }
      }

      if (line.length() > 0) {
         GlHelper.drawText(line.toString(), (float)x, (float)currentY, fontRenderer, this.applyAlpha(textColor, alpha));
      }

      return currentY - y + lineHeight;
   }

   private String getModuleDescription(Module module) {
      try {
         String description = module.getDescription();
         return description == null || description.isEmpty() ? module.getName() : description;
      } catch (Exception exception) {
         return "No description available.";
      }
   }

   private void calculateTotalHeight(Module module, float scale) {
      if (module == null) {
         this.totalContentHeight = 0.0F;
         return;
      }

      List<Value> settings = settingsOf(module);
      if (!settings.isEmpty()) {
         int total = 0;
         for (Value setting : settings) {
            if (!setting.isVisible()) {
               continue;
            }

            total += SettingRendererRegistry.getInstance().getHeightForScroll(setting, scale);
         }

         this.totalContentHeight = (float)(total + (int)(10.0F * scale));
      } else {
         String description = this.getModuleDescription(module);
         if (description != null && !description.isEmpty()) {
            FontRenderer fontRenderer = FontPresets.axiformaRegular(12.0F * scale);
            this.totalContentHeight = (float)this.calcWrappedTextHeight(description, (int)(385.0F * scale), fontRenderer, scale);
         } else {
            this.totalContentHeight = 0.0F;
         }
      }
   }

   private int calcWrappedTextHeight(String text, int maxWidth, FontRenderer fontRenderer, float scale) {
      if (text != null && !text.isEmpty()) {
         String[] words = text.split(" ");
         StringBuilder line = new StringBuilder();
         int lines = 1;
         int lineHeight = (int)(16.0F * scale);
         for (String word : words) {
            String candidate = line.length() == 0 ? word : line + " " + word;
            if (GlHelper.getStringWidth(candidate, fontRenderer) > (float)maxWidth && line.length() > 0) {
               ++lines;
               line = new StringBuilder(word);
            } else {
               line = new StringBuilder(candidate);
            }
         }

         return lines * lineHeight;
      } else {
         return 0;
      }
   }

   private int applyAlpha(int color, float alpha) {
      int origAlpha = color >> 24 & 0xFF;
      int newAlpha = (int)((float)origAlpha * alpha);
      return newAlpha << 24 | color & 0xFFFFFF;
   }

   private int brightenColor(int color, float factor) {
      int a = color >> 24 & 0xFF;
      int r = color >> 16 & 0xFF;
      int g = color >> 8 & 0xFF;
      int b = color & 0xFF;
      r = Math.min(255, (int)((float)r * factor));
      g = Math.min(255, (int)((float)g * factor));
      b = Math.min(255, (int)((float)b * factor));
      return a << 24 | r << 16 | g << 8 | b;
   }

   public boolean onMouseClick(int originX, int originY, int mouseX, int mouseY, int button, float scale) {
      if (this.animationState != AnimationState.NONE) {
         return true;
      }

      if (this.currentModule == null) {
         return false;
      }

      int panelWidth = (int)(405.0F * scale);
      int marginX = (int)(20.0F * scale);
      int marginY = (int)(20.0F * scale);
      int baseSize = (int)(400.0F * scale);
      int headerHeight = (int)(30.0F * scale);
      int bottomPadding = (int)(10.0F * scale);
      int panelX = originX + (int)(600.0F * scale) - panelWidth - marginX + (int)(8.0F * scale);
      int panelY = originY + marginY + (int)(23.0F * scale);
      int panelHeight = baseSize - 2 * marginX - (int)(20.0F * scale);
      float visibleHeight = (float)(panelHeight - headerHeight - bottomPadding);
      if (this.totalContentHeight > visibleHeight) {
         float maxScroll = this.totalContentHeight - visibleHeight;
         float thumbHeight = Math.max(20.0F * scale, visibleHeight / this.totalContentHeight * visibleHeight);
         float thumbY = (float)(panelY + headerHeight) + this.scrollOffset / maxScroll * (visibleHeight - thumbHeight);
         float thumbWidth = 4.0F * scale;
         int thumbX = panelX + panelWidth - (int)thumbWidth - 2;
         if ((float)mouseX >= (float)thumbX && (float)mouseX <= (float)thumbX + thumbWidth && (float)mouseY >= thumbY && (float)mouseY <= thumbY + thumbHeight) {
            this.isDraggingScrollbar = true;
            this.scrollbarDragStartY = (float)mouseY;
            this.scrollOffsetAtDragStart = this.scrollOffset;
            this.lastScrollTime = System.currentTimeMillis();
            return true;
         }
      }

      int toggleHeight = (int)(12.0F * scale);
      int toggleRightPadding = (int)(15.0F * scale);
      int toggleX = panelX + panelWidth - toggleHeight * 2 - toggleRightPadding;
      int toggleY = panelY + (headerHeight - toggleHeight) / 2;
      if (button == 0 && mouseX >= toggleX && mouseX <= toggleX + toggleHeight * 2 && mouseY >= toggleY && mouseY <= toggleY + toggleHeight) {
         this.currentModule.toggle();
         String stateLabel = this.currentModule.isEnabled() ? "On" : "Off";
         PanelClickGui.panelClickGui.addToast(this.currentModule.getName() + " Module " + stateLabel);
         return true;
      }

      List<Value> settings = settingsOf(this.currentModule);
      if (!settings.isEmpty()) {
         int settingY = panelY + headerHeight;
         int adjustedMouseY = mouseY + (int)this.scrollOffset;
         for (Value setting : settings) {
            if (!setting.isVisible()) {
               continue;
            }

            int settingHeight = SettingRendererRegistry.getInstance().getHeightForScroll(setting, scale);
            if (adjustedMouseY >= settingY && adjustedMouseY <= settingY + settingHeight
               && SettingRendererRegistry.getInstance().onClick(setting, panelX + (int)(10.0F * scale), settingY - (int)this.scrollOffset, panelWidth - (int)(20.0F * scale), mouseX, mouseY, button, scale)) {
               return true;
            }

            settingY += settingHeight;
         }
      }

      return false;
   }

   public boolean isMouseOverPanel(int originX, int originY, int mouseX, int mouseY, float scale) {
      if (this.currentModule == null) {
         return false;
      }

      int panelWidth = (int)(405.0F * scale);
      int marginX = (int)(20.0F * scale);
      int marginY = (int)(20.0F * scale);
      int baseSize = (int)(400.0F * scale);
      int panelX = originX + (int)(600.0F * scale) - panelWidth - marginX + (int)(8.0F * scale);
      int panelY = originY + marginY + (int)(23.0F * scale);
      int panelHeight = baseSize - 2 * marginX - (int)(20.0F * scale);
      return mouseX >= panelX && mouseX <= panelX + panelWidth && mouseY >= panelY && mouseY <= panelY + panelHeight;
   }

   public void onScroll(double scrollDelta, float scale) {
      int contentHeight = (int)(400.0F * scale) - (int)(40.0F * scale) - (int)(20.0F * scale);
      float visibleHeight = (float)contentHeight - 30.0F * scale - 10.0F * scale;
      if (this.totalContentHeight > visibleHeight) {
         float maxScroll = this.totalContentHeight - visibleHeight;
         this.scrollTarget -= (float)scrollDelta * 18.0F * scale;
         this.scrollTarget = Math.max(0.0F, Math.min(this.scrollTarget, maxScroll));
         this.lastScrollTime = System.currentTimeMillis();
      }
   }

   public void onMouseDrag(double mouseX, double mouseY, float scale) {
      if (this.isDraggingScrollbar) {
         int contentHeight = (int)(400.0F * scale) - (int)(40.0F * scale) - (int)(20.0F * scale);
         float visibleHeight = (float)contentHeight - 30.0F * scale - 10.0F * scale;
         float maxScroll = this.totalContentHeight - visibleHeight;
         float thumbHeight = Math.max(20.0F * scale, visibleHeight / this.totalContentHeight * visibleHeight);
         float trackHeight = visibleHeight - thumbHeight;
         if (trackHeight > 0.0F) {
            float dragDeltaY = (float)mouseY - this.scrollbarDragStartY;
            float scrollDelta = dragDeltaY / trackHeight * maxScroll;
            this.scrollOffset = this.scrollOffsetAtDragStart + scrollDelta;
            this.scrollTarget = this.scrollOffset = Math.max(0.0F, Math.min(this.scrollOffset, maxScroll));
         }

         this.lastScrollTime = System.currentTimeMillis();
      }

      if (this.currentModule != null) {
         for (Value setting : settingsOf(this.currentModule)) {
            if (!setting.isVisible()) {
               continue;
            }

            SettingRenderer settingRenderer = SettingRendererRegistry.getInstance().findRenderer(setting);
            if (settingRenderer != null) {
               settingRenderer.onMouseMove(mouseX, mouseY);
            }
         }
      }
   }

   public void onMouseRelease(double mouseX, double mouseY, int button) {
      this.isDraggingScrollbar = false;
      this.lastScrollTime = System.currentTimeMillis();
      if (this.currentModule != null) {
         for (Value setting : settingsOf(this.currentModule)) {
            if (!setting.isVisible()) {
               continue;
            }

            SettingRenderer settingRenderer = SettingRendererRegistry.getInstance().findRenderer(setting);
            if (settingRenderer != null) {
               settingRenderer.onMouseRelease(mouseX, mouseY, button);
            }
         }
      }
   }

   public Module getCurrentModule() {
      return this.currentModule;
   }

   public void setCurrentModule(Module module) {
      this.currentModule = module;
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

   private void rescaleScroll(float scale) {
      if (this.lastScale <= 0.0F) {
         return;
      }

      float scaleRatio = scale / this.lastScale;
      this.scrollOffset *= scaleRatio;
      this.scrollTarget *= scaleRatio;
      if (this.currentModule != null) {
         this.calculateTotalHeight(this.currentModule, scale);
      }

      int contentHeight = (int)(400.0F * scale) - (int)(40.0F * scale) - (int)(20.0F * scale);
      float headerHeight = 30.0F * scale;
      float visibleHeight = (float)contentHeight - headerHeight;
      if (this.totalContentHeight > visibleHeight) {
         float maxScroll = this.totalContentHeight - visibleHeight;
         this.scrollOffset = Math.max(0.0F, Math.min(this.scrollOffset, maxScroll));
         this.scrollTarget = Math.max(0.0F, Math.min(this.scrollTarget, maxScroll));
      } else {
         this.scrollOffset = 0.0F;
         this.scrollTarget = 0.0F;
      }
   }
}
