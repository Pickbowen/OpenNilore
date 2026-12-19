package tech.nilore.ui.panel;

import java.awt.Color;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import tech.nilore.ui.panel.render.FontPresets;
import tech.nilore.ui.panel.render.FontRenderer;
import tech.nilore.ui.panel.render.GlHelper;
import tech.nilore.ui.panel.render.LerpUtil;
import tech.nilore.ui.panel.render.RenderUtil;
import tech.nilore.ui.panel.render.Renderer;
import tech.nilore.ui.panel.render.TextGlow;

public class ProfileWidget {
   private static final Minecraft mc = Minecraft.getInstance();
   private float hoverAlpha = 0.0F;
   private boolean isHovered = false;
   private final SettingsPopup settingsPopup;

   public ProfileWidget(Consumer<Float> scaleChangeCallback) {
      this.settingsPopup = new SettingsPopup(scaleChangeCallback);
   }

   public void render(GuiGraphics guiGraphics, int originX, int originY, int mouseX, int mouseY, float scale, float alpha) {
      if (mc.player == null) {
         return;
      }

      try {
         int avatarSize = (int)(20.0F * scale);
         int marginX = (int)(20.0F * scale);
         int textGap = (int)(10.0F * scale);
         int marginY = (int)(20.0F * scale);
         float cornerRadius = 6.0F * scale;
         int baseX = originX + marginX;
         int baseY = originY + marginY;
         String userId = this.getUserId();
         String userRole = this.getUserRole();
         int textX = baseX + avatarSize + textGap - (int)(11.0F * scale);
         int textY = baseY + avatarSize / 2 - (int)(10.0F * scale);
         int avatarX = textX - avatarSize - (int)(5.0F * scale);
         int avatarY = textY - (int)(8.0F * scale);
         this.checkHover(avatarX, avatarY, mouseX, mouseY, avatarSize);
         this.updateHoverAlpha();
         Renderer.renderConsumer(drawContext -> {
            if (this.hoverAlpha > 0.01F) {
               int hoverColor = new Color(255, 255, 255, (int)(30.0F * this.hoverAlpha * alpha)).getRGB();
               RenderUtil.drawRoundedRect(guiGraphics.pose(), (float)(avatarX - 2), (float)(avatarY - 2), (float)(avatarSize + 4), (float)(avatarSize + 4), cornerRadius + 1.0F, hoverColor);
            }

            if (mc.player instanceof AbstractClientPlayer) {
               GlHelper.drawPlayerHeadRounded(mc.player, (float)avatarX, (float)avatarY, (float)avatarSize, (float)avatarSize, alpha, cornerRadius);
            }

            FontRenderer nameFont = FontPresets.axiformaRegular(14.0F * scale);
            int glowColor = new Color(255, 255, 255, (int)(100.0F * alpha)).getRGB();
            TextGlow.drawGlowText(userId, (float)textX, (float)textY, nameFont, this.applyAlpha(-1, alpha), glowColor, 8.0F * scale);
            float nameWidth = GlHelper.getStringWidth(userId, nameFont);
            FontRenderer roleFont = FontPresets.axiformaBold(11.0F * scale);
            float roleStrWidth = GlHelper.getStringWidth(userRole, roleFont);
            float roleBoxW = roleStrWidth + 8.0F * scale;
            float roleBoxH = 12.0F * scale;
            float roleBoxX = (float)textX + nameWidth + 8.0F * scale;
            float roleBoxY = (float)textY + (nameFont.getMetrics().capHeight() - roleBoxH) / 2.0F;
            Color roleColor = this.getRoleColor(userRole);
            int roleShadowColor = new Color(roleColor.getRed(), roleColor.getGreen(), roleColor.getBlue(), (int)(180.0F * alpha)).getRGB();
            RenderUtil.drawRoundedRect(guiGraphics.pose(), roleBoxX - 1.0F * scale, roleBoxY - 1.0F * scale, roleBoxW + 2.0F * scale, roleBoxH + 2.0F * scale, 5.0F * scale, this.applyAlpha(roleShadowColor, alpha * 0.35F));
            RenderUtil.drawRoundedRect(guiGraphics.pose(), roleBoxX, roleBoxY, roleBoxW, roleBoxH, 4.0F * scale, this.applyAlpha(roleColor.getRGB(), alpha));
            int roleTextGlow = new Color(255, 255, 255, (int)(120.0F * alpha)).getRGB();
            float roleTextX = roleBoxX + (roleBoxW - roleStrWidth) / 2.0F;
            float roleTextY = roleBoxY + (roleBoxH - roleFont.getMetrics().capHeight()) / 2.0F;
            TextGlow.drawGlowText(userRole, roleTextX, roleTextY, roleFont, this.applyAlpha(-1, alpha), roleTextGlow, 5.0F * scale);
         });
         this.settingsPopup.render(guiGraphics, mouseX, mouseY, scale, alpha);
      } catch (Exception exception) {
         // Defensive like the original.
      }
   }

   private int applyAlpha(int color, float alpha) {
      int origAlpha = color >> 24 & 0xFF;
      int newAlpha = (int)((float)origAlpha * alpha);
      return newAlpha << 24 | color & 0xFFFFFF;
   }

   private String getUserId() {
      try {
         String name = mc.getUser().getName();
         return name != null && !name.isEmpty() ? name : "Unknown";
      } catch (Exception exception) {
         return "Unknown";
      }
   }

   private String getUserRole() {
      return "User";
   }

   public boolean isMouseOverAvatar(int originX, int originY, int mouseX, int mouseY, float scale) {
      int avatarSize = (int)(20.0F * scale);
      int marginX = (int)(20.0F * scale);
      int textGap = (int)(10.0F * scale);
      int marginY = (int)(20.0F * scale);
      int baseX = originX + marginX;
      int baseY = originY + marginY;
      int textX = baseX + avatarSize + textGap - (int)(11.0F * scale);
      int textY = baseY + avatarSize / 2 - (int)(10.0F * scale);
      int avatarX = textX - avatarSize - (int)(5.0F * scale);
      int avatarY = textY - (int)(8.0F * scale);
      return mouseX >= avatarX && mouseX <= avatarX + avatarSize && mouseY >= avatarY && mouseY <= avatarY + avatarSize;
   }

   public boolean onMouseClick(int originX, int originY, int mouseX, int mouseY, float scale) {
      if (this.settingsPopup.isOpen() && this.settingsPopup.onMouseClick(mouseX, mouseY, scale)) {
         return true;
      }

      if (this.isMouseOverAvatar(originX, originY, mouseX, mouseY, scale)) {
         this.settingsPopup.toggleOpen();
         return true;
      }

      return false;
   }

   private Color getRoleColor(String role) {
      switch (role.toLowerCase()) {
         case "owner":
            return new Color(220, 53, 69);
         case "admin":
            return new Color(255, 193, 7);
         case "beta":
            return new Color(108, 117, 225);
         case "vip":
            return new Color(40, 167, 69);
         case "premium":
            return new Color(102, 16, 242);
         default:
            return new Color(108, 117, 125);
      }
   }

   private void checkHover(int avatarX, int avatarY, int mouseX, int mouseY, int avatarSize) {
      this.isHovered = mouseX >= avatarX && mouseX <= avatarX + avatarSize && mouseY >= avatarY && mouseY <= avatarY + avatarSize;
   }

   private void updateHoverAlpha() {
      this.hoverAlpha = this.isHovered ? LerpUtil.lerp(this.hoverAlpha, 1.0F, 0.12F) : LerpUtil.lerp(this.hoverAlpha, 0.0F, 0.12F);
   }

   public void onMouseDrag(int mouseX, int mouseY) {
      this.settingsPopup.onMouseDrag(mouseX, mouseY);
   }

   public void onMouseRelease() {
      this.settingsPopup.stopDrag();
   }

   public boolean isPopupOpen() {
      return this.settingsPopup.isOpen();
   }
}
