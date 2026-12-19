package tech.nilore.ui.panel;

import java.awt.Color;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.Nilore;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.ui.panel.render.DrawContext;
import tech.nilore.ui.panel.render.FontPresets;
import tech.nilore.ui.panel.render.FontRenderer;
import tech.nilore.ui.panel.render.GlHelper;
import tech.nilore.ui.panel.render.LerpUtil;
import tech.nilore.ui.panel.render.PanelKeys;
import tech.nilore.ui.panel.render.Rectangle;
import tech.nilore.ui.panel.render.RenderUtil;
import tech.nilore.ui.panel.render.Renderer;
import tech.nilore.ui.panel.render.TextGlow;

public class ModuleListPanel {
   public enum AnimationState {
      NONE, FADE_IN, FADE_OUT, SWITCHING
   }

   private static final int HOVER_BG_COLOR = new Color(255, 255, 255, 20).getRGB();
   private final Map<Module, Float> hoverAnimations = new HashMap<>();
   private Module hoveredModule;
   private AnimationState animationState = AnimationState.NONE;
   private float animProgress = 0.0F;
   private Category currentCategory;
   private Category prevCategory;
   private List<Module> currentModules;
   private List<Module> prevModules;
   private float lastScale = 1.0F;
   private float scrollOffset = 0.0F;
   private float scrollTarget = 0.0F;
   private float totalContentHeight = 0.0F;
   private boolean isDraggingScrollbar = false;
   private float scrollbarDragStartY = 0.0F;
   private float scrollOffsetAtDragStart = 0.0F;
   private float scrollbarAlpha = 0.0F;
   private long lastScrollTime = 0L;
   private String searchQuery = "";
   private List<Module> searchResults;

   private List<Module> allModules() {
      return Nilore.getInstance().getModuleManager().getModules();
   }

   public void setSearchQuery(String query) {
      if (query == null) {
         this.searchQuery = "";
         this.searchResults = null;
         return;
      }

      this.searchQuery = query;
      this.searchResults = !query.isEmpty()
         ? this.allModules().stream().filter(module -> module.getName().toLowerCase().contains(query.toLowerCase())).sorted(Comparator.comparing(Module::getName)).collect(Collectors.toList())
         : this.allModules().stream().sorted(Comparator.comparing(Module::getName)).collect(Collectors.toList());
      this.currentCategory = null;
      this.scrollOffset = 0.0F;
      this.scrollTarget = 0.0F;
      this.animationState = AnimationState.NONE;
   }

   public void render(GuiGraphics guiGraphics, int originX, int originY, int mouseX, int mouseY, Category category, float scale, float alpha) {
      if (Math.abs(scale - this.lastScale) > 0.001F) {
         this.rescaleScroll(scale);
         this.lastScale = scale;
      }

      this.scrollOffset = Math.abs(this.scrollOffset - this.scrollTarget) > 0.01F ? LerpUtil.smoothLerp(this.scrollOffset, this.scrollTarget, 0.35F) : this.scrollTarget;
      if (this.searchResults != null) {
         this.renderSearchResults(guiGraphics, originX, originY, mouseX, mouseY, scale, alpha);
         return;
      }

      if (this.currentCategory != category) {
         this.scrollOffset = 0.0F;
         this.scrollTarget = 0.0F;
         if (this.currentCategory != null) {
            this.prevCategory = this.currentCategory;
            this.prevModules = this.currentModules;
            this.animationState = AnimationState.FADE_OUT;
            this.animProgress = 0.0F;
         } else if (category != null) {
            this.animationState = AnimationState.FADE_IN;
            this.animProgress = 0.0F;
         }

         this.currentCategory = category;
         this.currentModules = category == null ? null : this.allModules().stream().filter(module -> module.getCategory() == category).sorted(Comparator.comparing(Module::getName)).collect(Collectors.toList());
      }

      if (this.animationState != AnimationState.NONE) {
         this.animProgress = LerpUtil.smoothLerp(this.animProgress, 1.0F, 0.18F);
         if (this.animProgress > 0.99F) {
            this.animProgress = 1.0F;
            if (this.animationState == AnimationState.FADE_OUT) {
               this.prevCategory = null;
               this.prevModules = null;
               if (this.currentCategory != null) {
                  this.animationState = AnimationState.FADE_IN;
                  this.animProgress = 0.0F;
               } else {
                  this.animationState = AnimationState.NONE;
               }
            } else {
               this.animationState = AnimationState.NONE;
            }
         }
      }

      try {
         int panelWidth = (int)(160.0F * scale);
         int marginX = (int)(20.0F * scale);
         int marginY = (int)(20.0F * scale);
         int baseSize = (int)(400.0F * scale);
         int panelX = originX + marginX - (int)(8.0F * scale);
         int panelY = originY + marginY + (int)(23.0F * scale);
         int panelHeight = baseSize - 2 * marginX - (int)(20.0F * scale);
         RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)panelX, (float)panelY, (float)panelWidth, (float)panelHeight, 4.0F * scale, this.applyAlpha(HOVER_BG_COLOR, alpha));
         Renderer.render(guiGraphics, drawContext -> {
            Category renderCategory = this.currentCategory;
            List<Module> renderList = this.currentModules;
            float slideOffset = 0.0F;
            float renderAlpha = alpha;
            if (this.animationState == AnimationState.FADE_OUT) {
               renderCategory = this.prevCategory;
               renderList = this.prevModules;
               slideOffset = this.animProgress * 20.0F * scale;
               renderAlpha = (1.0F - this.animProgress) * alpha;
            } else if (this.animationState == AnimationState.FADE_IN) {
               renderCategory = this.currentCategory;
               renderList = this.currentModules;
               slideOffset = (1.0F - this.animProgress) * 20.0F * scale;
               renderAlpha = this.animProgress * alpha;
            }

            drawContext.save();
            drawContext.clip(Rectangle.ofXYWH((float)panelX, (float)panelY, (float)panelWidth, (float)panelHeight));
            if (renderCategory != null) {
               drawContext.save();
               drawContext.translate(0.0F, slideOffset);
               this.renderModuleList(renderCategory, renderList, panelX, panelY, panelHeight, mouseX, mouseY, renderAlpha, this.animationState != AnimationState.NONE, scale);
               drawContext.restore();
            }

            drawContext.restore();
         });
         if (this.animationState == AnimationState.NONE) {
            this.renderScrollbar(guiGraphics, panelX, panelY, panelHeight, scale, alpha);
         }
      } catch (Exception exception) {
         // Defensive like the original.
      }
   }

   private void renderSearchResults(GuiGraphics guiGraphics, int originX, int originY, int mouseX, int mouseY, float scale, float alpha) {
      try {
         int panelWidth = (int)(160.0F * scale);
         int marginX = (int)(20.0F * scale);
         int marginY = (int)(20.0F * scale);
         int baseSize = (int)(400.0F * scale);
         int panelX = originX + marginX - (int)(8.0F * scale);
         int panelY = originY + marginY + (int)(23.0F * scale);
         int panelHeight = baseSize - 2 * marginX - (int)(20.0F * scale);
         RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)panelX, (float)panelY, (float)panelWidth, (float)panelHeight, 4.0F * scale, this.applyAlpha(HOVER_BG_COLOR, alpha));
         Renderer.render(guiGraphics, drawContext -> this.renderModuleList(null, this.searchResults, panelX, panelY, panelHeight, mouseX, mouseY, alpha, false, scale));
         this.renderScrollbar(guiGraphics, panelX, panelY, panelHeight, scale, alpha);
      } catch (Exception exception) {
         // Defensive like the original.
      }
   }

   private void renderScrollbar(GuiGraphics guiGraphics, int panelX, int panelY, int panelHeight, float scale, float alpha) {
      float headerHeight = 30.0F * scale;
      float visibleHeight = (float)panelHeight - headerHeight;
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
      float thumbY = (float)panelY + headerHeight + this.scrollOffset / maxScroll * (visibleHeight - thumbHeight);
      int thumbX = panelX + (int)(160.0F * scale) - (int)(4.0F * scale) - 2;
      float thumbWidth = 4.0F * scale;
      int thumbColor = new Color(1.0F, 1.0F, 1.0F, this.scrollbarAlpha * alpha).getRGB();
      RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)thumbX, thumbY, thumbWidth, thumbHeight, thumbWidth / 2.0F, thumbColor);
   }

   private void updateModuleHover(Module module, int rowX, int rowY, int mouseX, int mouseY, float scale) {
      if (module.isEnabled()) {
         this.hoverAnimations.put(module, 0.0F);
         return;
      }

      float current = this.hoverAnimations.getOrDefault(module, 0.0F);
      boolean hovered = this.isMouseOverModule(module, rowX, rowY, mouseX, mouseY, scale);
      this.hoverAnimations.put(module, LerpUtil.lerp(current, hovered ? 1.0F : 0.0F, 0.12F));
   }

   private int applyAlpha(int color, float alpha) {
      int origAlpha = color >> 24 & 0xFF;
      int newAlpha = (int)((float)origAlpha * alpha);
      return newAlpha << 24 | color & 0xFFFFFF;
   }

   private void renderModuleList(Category category, List<Module> modules, int panelX, int panelY, int panelHeight, int mouseX, int mouseY, float alpha, boolean animating, float scale) {
      float headerHeight = 30.0F * scale;
      int panelWidth = (int)(160.0F * scale);
      FontRenderer titleFont = FontPresets.axiformaBold(20.0F * scale);
      String titleText = category == null ? "Search" : category.getDisplayName();
      GlHelper.drawText(titleText, (float)panelX + 10.0F * scale, (float)panelY + 12.0F * scale, titleFont, this.applyAlpha(-1, alpha));
      FontRenderer subtitleFont = FontPresets.axiformaRegular(12.0F * scale);
      String subtitle = category == null ? modules.size() + " Results" : "Sorting: A-Z";
      float subtitleWidth = GlHelper.getStringWidth(subtitle, subtitleFont);
      float subtitleX = (float)(panelX + panelWidth) - subtitleWidth - 10.0F * scale;
      GlHelper.drawText(subtitle, subtitleX, (float)panelY + 14.0F * scale, subtitleFont, this.applyAlpha(-5592406, alpha));
      DrawContext drawContext = GlHelper.getCanvas();
      drawContext.save();
      drawContext.clip(Rectangle.ofXYWH((float)panelX, (float)panelY + headerHeight, (float)panelWidth, (float)panelHeight - headerHeight));
      int rowY = panelY + (int)headerHeight + (int)(5.0F * scale);
      if (modules != null) {
         this.totalContentHeight = (float)(modules.size() * Math.round(18.0F * scale)) + 4.0F * scale;
         for (Module module : modules) {
            float drawY = (float)rowY - this.scrollOffset;
            if (!animating) {
               this.updateModuleHover(module, panelX, (int)(drawY - 5.0F * scale), mouseX, mouseY, scale);
            }

            FontRenderer moduleFont = module.isEnabled() ? FontPresets.axiformaBold(16.0F * scale) : FontPresets.axiformaRegular(16.0F * scale);
            String moduleName = module.getName();
            if (this.searchResults != null) {
               moduleName = moduleName + " (" + module.getCategory().getDisplayName() + ")";
            }

            String bindName = PanelKeys.nameOf(module.getKey());
            if (module.isEnabled()) {
               int textColor = this.applyAlpha(-1, alpha);
               int glowColor = this.applyAlpha(new Color(255, 255, 255, 150).getRGB(), alpha);
               TextGlow.drawGlowText(moduleName, (float)panelX + 10.0F * scale, drawY, moduleFont, textColor, glowColor, 8.0F * scale);
               if (!bindName.equalsIgnoreCase("None")) {
                  FontRenderer iconFont = FontPresets.materialIcons(16.0F * scale);
                  String iconText = "\uE312";
                  FontRenderer bindFont = FontPresets.axiformaRegular(16.0F * scale);
                  float bindWidth = GlHelper.getStringWidth(bindName, bindFont);
                  float iconWidth = GlHelper.getStringWidth(iconText, iconFont);
                  float spacing = 2.0F * scale;
                  float totalWidth = bindWidth + iconWidth + spacing;
                  float bindX = (float)(panelX + panelWidth) - totalWidth - 10.0F * scale;
                  TextGlow.drawGlowText(iconText, bindX, drawY, iconFont, textColor, glowColor, 8.0F * scale);
                  TextGlow.drawGlowText(bindName, bindX + iconWidth + spacing, drawY, bindFont, textColor, glowColor, 8.0F * scale);
               }
            } else {
               float hoverAmount = this.hoverAnimations.getOrDefault(module, 0.0F);
               int r = (int)(170.0F + 34.0F * hoverAmount);
               int g = (int)(170.0F + 34.0F * hoverAmount);
               int b = (int)(170.0F + 34.0F * hoverAmount);
               int textColor = this.applyAlpha(0xFF000000 | r << 16 | g << 8 | b, alpha);
               GlHelper.drawText(moduleName, (float)panelX + 10.0F * scale, drawY, moduleFont, textColor);
               if (!bindName.equalsIgnoreCase("None")) {
                  int glowByte = (int)(alpha * 0.39215687F * hoverAmount);
                  int glowColor = this.applyAlpha(-3355444, (float)glowByte / 255.0F);
                  FontRenderer iconFont = FontPresets.materialIcons(16.0F * scale);
                  String iconText = "\uE312";
                  FontRenderer bindFont = FontPresets.axiformaRegular(16.0F * scale);
                  float bindWidth = GlHelper.getStringWidth(bindName, bindFont);
                  float iconWidth = GlHelper.getStringWidth(iconText, iconFont);
                  float spacing = 2.0F * scale;
                  float totalWidth = bindWidth + iconWidth + spacing;
                  float bindX = (float)(panelX + panelWidth) - totalWidth - 10.0F * scale;
                  TextGlow.drawGlowText(iconText, bindX, drawY, iconFont, textColor, glowColor, 5.0F * scale);
                  TextGlow.drawGlowText(bindName, bindX + iconWidth + spacing, drawY, bindFont, textColor, glowColor, 5.0F * scale);
               }
            }

            rowY += Math.round(18.0F * scale);
         }
      } else {
         this.totalContentHeight = 0.0F;
      }

      drawContext.restore();
   }

   public boolean onMouseClick(int originX, int originY, int mouseX, int mouseY, Category category, int button, float scale) {
      List<Module> modules = !this.searchQuery.isEmpty() ? this.searchResults : this.currentModules;
      if (modules == null || this.searchQuery.isEmpty() && this.animationState != AnimationState.NONE) {
         return false;
      }

      int panelWidth = (int)(160.0F * scale);
      int marginX = (int)(20.0F * scale);
      int marginY = (int)(20.0F * scale);
      int baseSize = (int)(400.0F * scale);
      int headerHeight = (int)(30.0F * scale);
      int panelX = originX + marginX - (int)(8.0F * scale);
      int panelY = originY + marginY + (int)(23.0F * scale);
      int panelHeight = baseSize - 2 * marginX - (int)(20.0F * scale);
      float visibleHeight = (float)(panelHeight - headerHeight);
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

      if (!this.isMouseOverPanel(originX, originY, mouseX, mouseY, scale)) {
         return false;
      }

      int rowY = panelY + headerHeight + (int)(5.0F * scale);
      for (Module module : modules) {
         int adjustedRowY = (int)((float)rowY - this.scrollOffset);
         if (this.isMouseOverModule(module, panelX, adjustedRowY - (int)(5.0F * scale), mouseX, mouseY, scale)) {
            if (button == 0) {
               module.toggle();
               String stateLabel = module.isEnabled() ? "On" : "Off";
               PanelClickGui.panelClickGui.addToast(module.getName() + " Module " + stateLabel);
            } else if (button == 1) {
               this.hoveredModule = module;
            } else if (button == 2) {
               PanelClickGui.panelClickGui.selectModule(module);
            }

            return true;
         }

         rowY += Math.round(18.0F * scale);
      }

      return false;
   }

   private boolean isMouseOverModule(Module module, int rowX, int rowY, int mouseX, int mouseY, float scale) {
      int rowHeight = Math.round(18.0F * scale);
      int panelWidth = (int)(160.0F * scale);
      boolean withinX = mouseX >= rowX && mouseX <= rowX + panelWidth;
      boolean withinY = mouseY >= rowY && mouseY <= rowY + rowHeight;
      return withinX && withinY;
   }

   public void onScroll(double scrollDelta, float scale) {
      int contentHeight = (int)(400.0F * scale) - (int)(40.0F * scale) - (int)(20.0F * scale);
      float headerHeight = 30.0F * scale;
      float visibleHeight = (float)contentHeight - headerHeight;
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
         float visibleHeight = (float)contentHeight - 30.0F * scale;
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
   }

   public void onMouseRelease() {
      this.isDraggingScrollbar = false;
      this.lastScrollTime = System.currentTimeMillis();
   }

   public boolean isMouseOverPanel(int originX, int originY, int mouseX, int mouseY, float scale) {
      int panelWidth = (int)(160.0F * scale);
      int marginX = (int)(20.0F * scale);
      int marginY = (int)(20.0F * scale);
      int baseSize = (int)(400.0F * scale);
      int headerHeight = (int)(30.0F * scale);
      int panelX = originX + marginX - (int)(8.0F * scale);
      int panelY = originY + marginY + (int)(23.0F * scale);
      int panelHeight = baseSize - 2 * marginX - (int)(20.0F * scale);
      return mouseX >= panelX && mouseX <= panelX + panelWidth && mouseY >= panelY + headerHeight && mouseY <= panelY + panelHeight;
   }

   public Module getHoveredModule() {
      return this.hoveredModule;
   }

   public void setHoveredModule(Module module) {
      this.hoveredModule = module;
   }

   private void rescaleScroll(float scale) {
      if (this.lastScale <= 0.0F) {
         return;
      }

      float scaleRatio = scale / this.lastScale;
      this.scrollOffset *= scaleRatio;
      this.scrollTarget *= scaleRatio;
      int contentHeight = (int)(400.0F * scale) - (int)(40.0F * scale) - (int)(20.0F * scale);
      float headerHeight = 30.0F * scale;
      float visibleHeight = (float)contentHeight - headerHeight;
      List<Module> modules = !this.searchQuery.isEmpty() ? this.searchResults : this.currentModules;
      if (modules != null) {
         this.totalContentHeight = (float)(modules.size() * Math.round(18.0F * scale)) + 4.0F * scale;
      }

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
