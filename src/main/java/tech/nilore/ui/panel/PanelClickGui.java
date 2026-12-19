package tech.nilore.ui.panel;

import java.awt.Color;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import tech.nilore.Nilore;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.ui.panel.render.FontPresets;
import tech.nilore.ui.panel.render.FontRenderer;
import tech.nilore.ui.panel.render.GlHelper;
import tech.nilore.ui.panel.render.LerpUtil;
import tech.nilore.ui.panel.render.RenderUtil;
import tech.nilore.ui.panel.render.Renderer;
import tech.nilore.ui.panel.render.TextGlow;
import tech.nilore.ui.panel.setting.NumberSettingRenderer;

/**
 * Zen-style "Panel" click GUI. Layout, animation and interaction logic mirror OpenZen's
 * {@code PanelClickGui}; rendering is backed by Nilore's own 1.21.11 render stack.
 */
public class PanelClickGui extends Screen {
   public enum OpenState {
      CLOSED, OPENING, OPEN, CLOSING
   }

   public enum ScaleSwitchState {
      IDLE, FADING_OUT, WAITING, FADING_IN
   }

   public static final class ToastEntry {
      final String message;
      final long createdAt;
      float currentY;
      float targetY;
      float alpha;

      public ToastEntry(String message) {
         this.message = message;
         this.createdAt = System.currentTimeMillis();
         this.currentY = 20.0F;
         this.targetY = 0.0F;
         this.alpha = 0.0F;
      }
   }

   public static PanelClickGui panelClickGui = new PanelClickGui();

   private boolean searchActive = false;
   private boolean searchFocused = false;
   private String searchQuery = "";
   private long searchCursorTime = 0L;
   private final List<ToastEntry> toasts = new CopyOnWriteArrayList<>();
   private OpenState currentScaleSwitchState = OpenState.CLOSED;
   private float openProgress = 0.0F;
   private float currentScale = 1.0F;
   private final ProfileWidget profileWidget;
   private final CategoryBar categoryBar;
   private final ModuleListPanel moduleListPanel;
   private final SettingsPanel settingsPanel;
   public final KeybindOverlay keybindOverlay = new KeybindOverlay();
   private final ScaleSwitchOverlay scaleSwitchOverlay = new ScaleSwitchOverlay();
   private ScaleSwitchState currentOpenState = ScaleSwitchState.IDLE;
   private long scaleWaitStart = 0L;
   private float targetScale = 1.0F;
   private float panelAlpha = 1.0F;

   protected PanelClickGui() {
      super(Component.nullToEmpty("New Click GUI"));
      this.profileWidget = new ProfileWidget(this::setScale);
      this.categoryBar = new CategoryBar();
      this.moduleListPanel = new ModuleListPanel();
      this.settingsPanel = new SettingsPanel();
   }

   public void setScale(float newScale) {
      if (this.currentOpenState == ScaleSwitchState.IDLE && newScale != this.currentScale) {
         this.targetScale = newScale;
         this.currentOpenState = ScaleSwitchState.FADING_OUT;
         this.scaleSwitchOverlay.show(this.currentScale, newScale);
      }
   }

   @Override
   protected void init() {
      super.init();
      LerpUtil.reset();
      if (this.currentScaleSwitchState == OpenState.CLOSED) {
         this.openProgress = 0.0F;
      }

      this.currentScaleSwitchState = OpenState.OPENING;
   }

   private void updateOpenState() {
      if (this.currentScaleSwitchState == OpenState.OPENING) {
         this.openProgress = LerpUtil.lerp(this.openProgress, 1.0F, 0.08F);
         if (this.openProgress >= 1.0F) {
            this.currentScaleSwitchState = OpenState.OPEN;
         }
      } else if (this.currentScaleSwitchState == OpenState.CLOSING) {
         this.openProgress = LerpUtil.lerp(this.openProgress, 0.0F, 0.1F);
         if (this.openProgress <= 0.0F) {
            this.currentScaleSwitchState = OpenState.CLOSED;
            Nilore.getInstance().getFileManager().save();
            this.minecraft.setScreen(null);
         }
      }
   }

   private float easeOutCubic(float t) {
      return (float)(1.0 - Math.pow(1.0F - t, 3.0));
   }

   @Override
   public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTicks) {
      Renderer.render(guiGraphics, context -> this.renderPanel(guiGraphics, mouseX, mouseY, partialTicks));
   }

   private void renderPanel(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTicks) {
      LerpUtil.update();
      this.updateOpenState();
      if (this.currentScaleSwitchState == OpenState.CLOSED && this.openProgress <= 0.0F) {
         return;
      }

      float eased = this.easeOutCubic(this.openProgress);
      float scaleFactor = 0.98F + 0.02F * eased;
      guiGraphics.fill(0, 0, this.width, this.height, new Color(0, 0, 0, (int)(80.0F * eased)).getRGB());
      this.updateScaleSwitchState();
      int centerX = this.width / 2;
      int centerY = this.height / 2;
      guiGraphics.pose().pushMatrix();
      guiGraphics.pose().translate((float)centerX, (float)centerY);
      guiGraphics.pose().scale(scaleFactor, scaleFactor);
      guiGraphics.pose().translate((float)(-centerX), (float)(-centerY));
      float overlayScale = this.currentOpenState == ScaleSwitchState.FADING_OUT || this.currentOpenState == ScaleSwitchState.WAITING
         ? this.targetScale
         : this.currentScale;
      int panelWidth = (int)(600.0F * this.currentScale);
      int panelHeight = (int)(400.0F * this.currentScale);
      int panelX = centerX - panelWidth / 2;
      int panelY = centerY - panelHeight / 2;
      float effectiveAlpha = this.panelAlpha * eased;
      if (effectiveAlpha > 0.005F) {
         this.drawPanelGlow(guiGraphics, panelX, panelY, partialTicks, effectiveAlpha);
         this.categoryBar.render(guiGraphics, panelX, panelY, mouseX, mouseY, this.currentScale, effectiveAlpha);
         this.moduleListPanel.render(guiGraphics, panelX, panelY, mouseX, mouseY, this.getSelectedCategory(), this.currentScale, effectiveAlpha);
         this.settingsPanel.render(guiGraphics, panelX, panelY, mouseX, mouseY, this.moduleListPanel.getHoveredModule(), this.currentScale, effectiveAlpha);
         this.profileWidget.render(guiGraphics, panelX, panelY, mouseX, mouseY, this.currentScale, effectiveAlpha);
         this.drawSearchBar(guiGraphics, panelX, panelY, mouseX, mouseY, effectiveAlpha);
         this.drawToasts(guiGraphics, panelX, panelY, effectiveAlpha);
      }

      super.render(guiGraphics, mouseX, mouseY, partialTicks);
      guiGraphics.pose().popMatrix();
      this.keybindOverlay.render(guiGraphics, this.width, this.height, overlayScale);
      this.scaleSwitchOverlay.render(guiGraphics, this.width, this.height, overlayScale);
   }

   private void updateScaleSwitchState() {
      switch (this.currentOpenState) {
         case FADING_OUT:
            this.panelAlpha = LerpUtil.lerp(this.panelAlpha, 0.0F, 0.08F);
            if (this.panelAlpha <= 0.0F) {
               this.currentOpenState = ScaleSwitchState.WAITING;
               this.scaleWaitStart = System.currentTimeMillis();
            }
            break;
         case WAITING:
            if (System.currentTimeMillis() - this.scaleWaitStart > 3000L) {
               this.currentScale = this.targetScale;
               this.currentOpenState = ScaleSwitchState.FADING_IN;
               this.scaleSwitchOverlay.hide();
            }
            break;
         case FADING_IN:
            this.panelAlpha = LerpUtil.lerp(this.panelAlpha, 1.0F, 0.08F);
            if (this.panelAlpha >= 1.0F && this.scaleSwitchOverlay.isFullyHidden()) {
               this.currentOpenState = ScaleSwitchState.IDLE;
            }
         case IDLE:
         default:
            break;
      }
   }

   private void drawPanelGlow(GuiGraphics guiGraphics, int panelX, int panelY, float partialTicks, float alpha) {
      int panelWidth = (int)(600.0F * this.currentScale);
      int panelHeight = (int)(400.0F * this.currentScale);
      TextGlow.drawBackground(guiGraphics.pose(), panelX, panelY, panelWidth, panelHeight, 12.0F * this.currentScale, alpha);
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      double mouseX = event.x();
      double mouseY = event.y();
      int button = event.button();
      if (this.openProgress < 1.0F) {
         return true;
      }

      if (this.keybindOverlay.isVisible()) {
         if (button == 0) {
            this.keybindOverlay.cancel();
         }

         return true;
      }

      int centerX = this.width / 2;
      int centerY = this.height / 2;
      int panelWidth = (int)(600.0F * this.currentScale);
      int panelHeight = (int)(400.0F * this.currentScale);
      int panelX = centerX - panelWidth / 2;
      int panelY = centerY - panelHeight / 2;
      if (this.profileWidget.isPopupOpen() && this.profileWidget.onMouseClick(panelX, panelY, (int)mouseX, (int)mouseY, this.currentScale)) {
         return true;
      }

      int searchWidth = (int)(200.0F * this.currentScale);
      int searchHeight = (int)(20.0F * this.currentScale);
      int searchX = panelX + (panelWidth - searchWidth) / 2;
      int searchY = panelY + panelHeight + (int)(15.0F * this.currentScale);
      boolean overSearch = mouseX >= (double)searchX
         && mouseX <= (double)(searchX + searchWidth)
         && mouseY >= (double)searchY
         && mouseY <= (double)(searchY + searchHeight);
      if (overSearch) {
         if (!this.searchActive) {
            this.searchActive = true;
            this.searchQuery = "";
            this.moduleListPanel.setSearchQuery("");
         }

         this.searchFocused = true;
         this.searchCursorTime = System.currentTimeMillis();
         return true;
      }

      this.searchFocused = false;
      boolean handled = false;
      if (button == 0 || button == 1 || button == 2) {
         if (button == 0 && this.categoryBar.onMouseClick(panelX, panelY, (int)mouseX, (int)mouseY, this.currentScale)) {
            if (this.searchActive) {
               this.searchActive = false;
               this.searchFocused = false;
               this.searchQuery = "";
               this.moduleListPanel.setSearchQuery(null);
            }

            handled = true;
         }

         if (!handled
            && this.moduleListPanel.onMouseClick(panelX, panelY, (int)mouseX, (int)mouseY, this.getSelectedCategory(), button, this.currentScale)) {
            handled = true;
         }

         if (!handled && this.profileWidget.onMouseClick(panelX, panelY, (int)mouseX, (int)mouseY, this.currentScale)) {
            handled = true;
         }

         if (!handled
            && (button == 0 || button == 1)
            && this.settingsPanel.onMouseClick(panelX, panelY, (int)mouseX, (int)mouseY, button, this.currentScale)) {
            handled = true;
         }
      }

      if (!handled) {
         NumberSettingRenderer.clearEditing();
      }

      return handled || super.mouseClicked(event, doubleClick);
   }

   @Override
   public boolean mouseReleased(MouseButtonEvent event) {
      if (this.openProgress < 1.0F) {
         return true;
      }

      this.moduleListPanel.onMouseRelease();
      this.settingsPanel.onMouseRelease(event.x(), event.y(), event.button());
      this.profileWidget.onMouseRelease();
      return super.mouseReleased(event);
   }

   @Override
   public boolean mouseScrolled(double mouseX, double mouseY, double horizontalScroll, double verticalScroll) {
      if (this.openProgress < 1.0F) {
         return true;
      }

      int centerX = this.width / 2;
      int centerY = this.height / 2;
      int panelX = centerX - (int)(600.0F * this.currentScale) / 2;
      int panelY = centerY - (int)(400.0F * this.currentScale) / 2;
      if (this.moduleListPanel.isMouseOverPanel(panelX, panelY, (int)mouseX, (int)mouseY, this.currentScale)) {
         this.moduleListPanel.onScroll(verticalScroll, this.currentScale);
         return true;
      }

      if (this.settingsPanel.isMouseOverPanel(panelX, panelY, (int)mouseX, (int)mouseY, this.currentScale)) {
         this.settingsPanel.onScroll(verticalScroll, this.currentScale);
         return true;
      }

      return super.mouseScrolled(mouseX, mouseY, horizontalScroll, verticalScroll);
   }

   @Override
   public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
      double mouseX = event.x();
      double mouseY = event.y();
      if (this.openProgress < 1.0F) {
         return true;
      }

      this.moduleListPanel.onMouseDrag(mouseX, mouseY, this.currentScale);
      this.settingsPanel.onMouseDrag(mouseX, mouseY, this.currentScale);
      this.profileWidget.onMouseDrag((int)mouseX, (int)mouseY);
      return super.mouseDragged(event, dragX, dragY);
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      int keyCode = event.key();
      int scanCode = event.scancode();
      int modifiers = event.modifiers();
      if (this.keybindOverlay.onKeyPress(keyCode, scanCode, modifiers)) {
         return true;
      }

      if (this.searchActive) {
         if (keyCode == 256) {
            this.searchActive = false;
            this.searchFocused = false;
            this.searchQuery = "";
            this.moduleListPanel.setSearchQuery(null);
            return true;
         }

         if (this.searchFocused) {
            this.searchCursorTime = System.currentTimeMillis();
            if (keyCode == 259) {
               if (!this.searchQuery.isEmpty()) {
                  this.searchQuery = this.searchQuery.substring(0, this.searchQuery.length() - 1);
                  this.moduleListPanel.setSearchQuery(this.searchQuery);
               }

               return true;
            }
         }
      }

      if (NumberSettingRenderer.onKeyPress(keyCode, scanCode, modifiers)) {
         return true;
      }

      if (keyCode == 256 && !this.keybindOverlay.isVisible() && !this.searchActive) {
         this.onClose();
         return true;
      }

      return super.keyPressed(event);
   }

   @Override
   public boolean charTyped(CharacterEvent event) {
      char c = (char)event.codepoint();
      if (this.searchActive && this.searchFocused) {
         this.searchCursorTime = System.currentTimeMillis();
         this.searchQuery = this.searchQuery + c;
         this.moduleListPanel.setSearchQuery(this.searchQuery);
         return true;
      }

      if (NumberSettingRenderer.onCharTyped(c)) {
         return true;
      }

      return super.charTyped(event);
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   @Override
   public void onClose() {
      if (this.currentScaleSwitchState != OpenState.CLOSING) {
         this.currentScaleSwitchState = OpenState.CLOSING;
      }
   }

   public Category getSelectedCategory() {
      return this.categoryBar.getSelectedCategory();
   }

   private void drawSearchBar(GuiGraphics guiGraphics, int panelX, int panelY, int mouseX, int mouseY, float alpha) {
      try {
         int panelWidth = (int)(600.0F * this.currentScale);
         int panelHeight = (int)(400.0F * this.currentScale);
         int searchWidth = (int)(200.0F * this.currentScale);
         int searchHeight = (int)(20.0F * this.currentScale);
         int searchX = panelX + (panelWidth - searchWidth) / 2;
         int searchY = panelY + panelHeight + (int)(15.0F * this.currentScale);
         TextGlow.drawBackground(guiGraphics.pose(), searchX, searchY, searchWidth, searchHeight, 8.0F * this.currentScale, alpha);
         Renderer.renderConsumer(drawContext -> {
            FontRenderer iconFont = FontPresets.materialIcons(20.0F * this.currentScale);
            String iconText = "\uE8B6";
            float iconX = searchX + 12.0F * this.currentScale;
            float iconY = searchY + searchHeight / 2.0F - iconFont.getMetrics().capHeight() / 2.0F;
            int iconColor = new Color(255, 255, 255, (int)(180.0F * alpha)).getRGB();
            TextGlow.drawGlowText(iconText, iconX, iconY, iconFont, 0xffdddddd, iconColor, 12.0F * this.currentScale);
            FontRenderer queryFont = FontPresets.axiformaRegular(16.0F * this.currentScale);
            if (!this.searchActive && this.searchQuery.isEmpty()) {
               FontRenderer placeholderFont = FontPresets.axiformaBold(14.0F * this.currentScale);
               String placeholder = "search";
               float placeholderWidth = GlHelper.getStringWidth(placeholder, placeholderFont);
               float placeholderX = searchX + (searchWidth - placeholderWidth) / 2.0F;
               float placeholderY = searchY + searchHeight / 2.0F - placeholderFont.getMetrics().capHeight() / 2.0F;
               TextGlow.drawGlowText(placeholder, placeholderX, placeholderY, placeholderFont, 0xffcccccc,
                  new Color(255, 255, 255, (int)(130.0F * alpha)).getRGB(), 10.0F * this.currentScale);
            } else {
               float queryX = searchX + 35.0F * this.currentScale;
               float queryY = searchY + searchHeight / 2.0F - queryFont.getMetrics().capHeight() / 2.0F;
               int queryColor = new Color(255, 255, 255, (int)(120.0F * alpha)).getRGB();
               TextGlow.drawGlowText(this.searchQuery, queryX, queryY, queryFont, -1, queryColor, 8.0F * this.currentScale);
               if (this.searchFocused) {
                  long sinceCursor = System.currentTimeMillis() - this.searchCursorTime;
                  float blinkAmount = (float)(Math.sin(sinceCursor / 200.0) * 0.5 + 0.5);
                  int cursorColor = (int)(blinkAmount * alpha * 255.0F) << 24 | 0xFFFFFF;
                  float cursorX = queryX + GlHelper.getStringWidth(this.searchQuery, queryFont) + 2.0F * this.currentScale;
                  float cursorHeight = queryFont.getMetrics().capHeight();
                  RenderUtil.drawFilledRect(guiGraphics.pose(), cursorX, queryY - cursorHeight + 3.0F * this.currentScale,
                     this.currentScale, cursorHeight + 2.0F * this.currentScale, cursorColor);
               }
            }
         });
      } catch (Exception exception) {
         // Layout is defensive: a failing decorative pass must not break the whole screen.
      }
   }

   public void addToast(String message) {
      for (ToastEntry toast : this.toasts) {
         toast.targetY -= 20.0F * this.currentScale;
      }

      this.toasts.add(new ToastEntry(message));
   }

   public void selectModule(Module module) {
      this.keybindOverlay.startBinding(module);
   }

   private void drawToasts(GuiGraphics guiGraphics, int panelX, int panelY, float alpha) {
      if (this.toasts.isEmpty()) {
         return;
      }

      try {
         Renderer.renderConsumer(drawContext -> {
            FontRenderer toastFont = FontPresets.axiformaBold(18.0F * this.currentScale);
            for (ToastEntry toast : this.toasts) {
               long elapsed = System.currentTimeMillis() - toast.createdAt;
               toast.currentY = LerpUtil.smoothLerp(toast.currentY, toast.targetY, 0.2F);
               float targetAlpha = 0.0F;
               if (elapsed < 2000L) {
                  targetAlpha = 1.0F;
               } else if (elapsed < 2500L) {
                  long fadeMs = elapsed - 2000L;
                  targetAlpha = 1.0F - (float)fadeMs / 500.0F;
               }

               toast.alpha = LerpUtil.smoothLerp(toast.alpha, targetAlpha, 0.25F);
               if (toast.alpha < 0.01F && elapsed > 2000L) {
                  this.toasts.remove(toast);
                  continue;
               }

               float toastWidth = GlHelper.getStringWidth(toast.message, toastFont);
               int panelWidth = (int)(600.0F * this.currentScale);
               float toastX = (float)panelX + ((float)panelWidth - toastWidth) / 2.0F;
               float toastY = (float)(panelY - 25) + toast.currentY;
               int textAlpha = (int)(255.0F * toast.alpha * alpha);
               int textColor = textAlpha << 24 | 0xFFFFFF;
               int glowAlpha = (int)(120.0F * toast.alpha * alpha);
               int glowColor = glowAlpha << 24 | 0xFFFFFF;
               TextGlow.drawGlowText(toast.message, toastX, toastY + 6.0F * this.currentScale, toastFont, textColor, glowColor, 8.0F * this.currentScale);
            }
         });
      } catch (Exception exception) {
         // See drawSearchBar.
      }
   }
}
