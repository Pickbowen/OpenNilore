package tech.nilore.modules.impl.render.watermark;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2fStack;
import tech.nilore.modules.impl.render.Watermark;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.utils.renderer.text.CustomTextRenderer;

/** Compact NL-inspired acrylic watermark. */
public final class NeverloseStyle {
   private static final float MARGIN = 6.0F;
   private static final float HEIGHT = 18.0F;
   private static final float PAD = 7.0F;
   private static final float GAP = 9.0F;
   private static final float ICON_GAP = 4.0F;
   private static final float AVATAR = 13.0F;
   private static final float END_PAD = 2.0F;
   private static final float AVATAR_RIGHT_INSET = 2.0F;
   private static final float BRAND_SIZE = 15.0F;
   private static final float LABEL_SIZE = 11.5F;
   private static final float ICON_SIZE = 12.0F;
   private static final float RADIUS = 8.0F;
   private static final float BASELINE = HEIGHT * 0.5F;
   private static final int TEXT = 0xFFE7EAF0;
   private static final int BLUE = 0xFF91B7F2;
   private static final int BRAND_SHADOW = 0xA65E9BEF;
   private static final int GLASS = 0xAA000000;
   private static final int AVATAR_FALLBACK = 0xFF303744;
   private static final long FLIP_NANOS = 160000000L;
   private final WmFont userIcon = icon(0xE7FD, "watermark_nl_user");
   private final WmFont fpsIcon = icon(0xE30A, "watermark_nl_fps");
   private final WmFont pingIcon = icon(0xE63E, "watermark_nl_ping");

   private String fpsCurrent;
   private String fpsPrevious;
   private String fpsPending;
   private long fpsStarted;
   private float fpsAnimatedWidth;

   private static WmFont icon(int codePoint, String name) {
      return new WmFont("/assets/nilore/fonts/material_icons.ttf", 48, codePoint, 128, name);
   }

   public void render(GuiGraphics guiGraphics, Watermark module, List<BlurRect> blurRects) {
      Minecraft minecraft = Minecraft.getInstance();
      CustomTextRenderer font = Fonts.axiforma != null ? Fonts.axiforma : Fonts.opensans;
      CustomTextRenderer brandFont = Fonts.axiformaBold != null ? Fonts.axiformaBold : font;
      float screenWidth = minecraft.getWindow().getGuiScaledWidth();
      float screenHeight = minecraft.getWindow().getGuiScaledHeight();
      float x = Math.min(MARGIN, screenWidth / 4.0F);
      float y = Math.min(MARGIN, screenHeight / 4.0F);
      float available = Math.max(1.0F, screenWidth - x * 2.0F);
      long now = System.nanoTime();
      this.updateFps(String.valueOf(minecraft.getFps()), now, font);

      List<Part> parts = new ArrayList<>(6);
      if (module.watermarkNlLogo.getCurrentValue()) {
         parts.add(Part.brand("NL", WmDraw.width(brandFont, "NL", BRAND_SIZE)));
      }
      if (module.watermarkUsername.getCurrentValue()) {
         String name = WmDraw.user();
         parts.add(Part.metric(name, userIcon, WmDraw.width(font, name, LABEL_SIZE)));
      }
      if (module.watermarkFps.getCurrentValue()) {
         float labelWidth = WmDraw.width(font, " FPS", LABEL_SIZE);
         parts.add(Part.fps(this.fpsAnimatedWidth + labelWidth, fpsIcon));
      }
      if (module.watermarkPing.getCurrentValue()) {
         int latency = WmDraw.ping();
         String ping = latency < 0 ? "-- ms" : latency + " ms";
         parts.add(Part.metric(ping, pingIcon, WmDraw.width(font, ping, LABEL_SIZE)));
      }

      boolean showAvatar = module.watermarkAvatar.getCurrentValue();
      float avatarWidth = showAvatar ? AVATAR + AVATAR_RIGHT_INSET : 0.0F;
      float width = Math.max(42.0F, this.partsWidth(parts) + PAD * 2.0F + avatarWidth);
      if (width > available && module.watermarkUsername.getCurrentValue()) {
         for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);
            if (part.icon() == userIcon) {
               float overflow = width - available;
               float budget = Math.max(0.0F, part.textWidth() - overflow);
               String fitted = WmDraw.fit(font, WmDraw.user(), budget, LABEL_SIZE);
               if (fitted.isEmpty()) parts.remove(i);
               else parts.set(i, Part.metric(fitted, userIcon, WmDraw.width(font, fitted, LABEL_SIZE)));
               break;
            }
         }
         width = Math.max(42.0F, this.partsWidth(parts) + PAD * 2.0F + avatarWidth);
      }

      float scale = Math.min(1.0F, Math.min(available / width, Math.max(1.0F, screenHeight - y * 2.0F) / HEIGHT));
      blurRects.add(new BlurRect(x, y, width * scale, HEIGHT * scale, RADIUS * scale));
      if (module.watermarkNlLogo.getCurrentValue()) {
         float nlWidth = WmDraw.width(brandFont, "NL", BRAND_SIZE);
         blurRects.add(new BlurRect(x + PAD * scale, y + (HEIGHT - 11.0F) * 0.5F * scale,
            nlWidth * scale, 11.0F * scale, 1.5F * scale, true));
      }

      Matrix3x2fStack pose = guiGraphics.pose();
      pose.pushMatrix();
      pose.translate(Math.round(x), Math.round(y));
      pose.scale(scale, scale);
      try {
         RenderUtils.drawRoundedRect(guiGraphics, 0.0F, 0.0F, width, HEIGHT, RADIUS, GLASS);
         float cursor = PAD;
         for (Part part : parts) {
            if (part.brand()) {
               this.centered(guiGraphics, brandFont, part.text(), cursor, BASELINE + 1.0F, BRAND_SIZE, BRAND_SHADOW);
               this.centered(guiGraphics, brandFont, part.text(), cursor, BASELINE, BRAND_SIZE, 0xFFF4F6FA);
            } else {
               part.icon().renderCentered(guiGraphics, cursor, BASELINE, ICON_SIZE, BLUE);
               float textX = cursor + part.icon().widthAt(ICON_SIZE) + ICON_GAP;
               if (part.fps()) this.drawFps(guiGraphics, font, textX, now);
               else this.centered(guiGraphics, font, part.text(), textX, BASELINE, LABEL_SIZE, TEXT);
            }
            cursor += part.width() + GAP;
         }
         if (showAvatar) {
            float avatarX = width - AVATAR_RIGHT_INSET - AVATAR;
            float avatarY = (HEIGHT - AVATAR) * 0.5F;
            this.drawAvatar(guiGraphics, minecraft, avatarX, avatarY, scale);
         }
      } finally {
         pose.popMatrix();
      }
   }

   private void drawAvatar(GuiGraphics guiGraphics, Minecraft minecraft, float x, float y, float scale) {
      Identifier skin = minecraft.player == null ? null : minecraft.player.getSkin().body().texturePath();
      if (skin != null) {
         AbstractTexture texture = minecraft.getTextureManager().getTexture(skin);
         float pixelScale = minecraft.getWindow().getGuiScale() * scale;
         float feather = Mth.clamp(0.65F / pixelScale, 0.12F, 0.45F);
         guiGraphics.submitGuiElementRenderState(new RoundedSkinRenderState(guiGraphics, texture, x, y, AVATAR, AVATAR * 0.5F, feather));
      } else {
         RenderUtils.drawRoundedRect(guiGraphics, x, y, AVATAR, AVATAR, AVATAR * 0.5F, AVATAR_FALLBACK);
      }
   }

   private float partsWidth(List<Part> parts) {
      if (parts.isEmpty()) return 0.0F;
      float width = 0.0F;
      for (Part part : parts) width += part.width();
      return width + GAP * (parts.size() - 1);
   }

   private void updateFps(String value, long now, CustomTextRenderer font) {
      this.fpsPending = value;
      if (this.fpsCurrent == null) {
         this.fpsCurrent = value;
         this.fpsAnimatedWidth = WmDraw.width(font, value, LABEL_SIZE);
         return;
      }
      if (this.fpsPrevious != null && now - this.fpsStarted >= FLIP_NANOS) this.fpsPrevious = null;
      if (this.fpsPrevious == null && !this.fpsCurrent.equals(this.fpsPending)) {
         this.fpsPrevious = this.fpsCurrent;
         this.fpsCurrent = this.fpsPending;
         this.fpsStarted = now;
      }
      float target = WmDraw.width(font, this.fpsCurrent, LABEL_SIZE);
      if (this.fpsPrevious == null) this.fpsAnimatedWidth = target;
      else {
         float progress = Math.max(0.0F, Math.min(1.0F, (float)(now - this.fpsStarted) / (float)FLIP_NANOS));
         float eased = progress * progress * (3.0F - 2.0F * progress);
         float from = WmDraw.width(font, this.fpsPrevious, LABEL_SIZE);
         this.fpsAnimatedWidth = from + (target - from) * eased;
      }
   }

   private void drawFps(GuiGraphics graphics, CustomTextRenderer font, float x, long now) {
      this.centered(graphics, font, " FPS", x + this.fpsAnimatedWidth, BASELINE, LABEL_SIZE, TEXT);
      if (this.fpsPrevious == null) this.centered(graphics, font, this.fpsCurrent, x, BASELINE, LABEL_SIZE, TEXT);
      else {
         float progress = Mth.clamp((float)(now - this.fpsStarted) / (float)FLIP_NANOS, 0.0F, 1.0F);
         float outgoing = Math.max(0.0F, 1.0F - progress / 0.55F);
         outgoing *= outgoing;
         float incoming = Mth.clamp((progress - 0.15F) / 0.85F, 0.0F, 1.0F);
         float settled = 1.0F - (float)Math.pow(1.0F - incoming, 3.0);
         this.centeredAlpha(graphics, font, this.fpsPrevious, x, BASELINE, outgoing);
         this.centeredAlpha(graphics, font, this.fpsCurrent, x, BASELINE + 4.5F * (1.0F - settled), incoming);
      }
   }

   private void centered(GuiGraphics graphics, CustomTextRenderer font, String text, float x, float centerY, float size, int color) {
      float height = WmDraw.height(font, size);
      WmDraw.text(graphics, font, text, Math.rint(x), Math.rint(centerY - height * 0.5F), size, color, false);
   }

   private void centeredAlpha(GuiGraphics graphics, CustomTextRenderer font, String text, float x, float centerY, float alpha) {
      float height = WmDraw.height(font, LABEL_SIZE);
      WmDraw.textAlpha(graphics, font, text, Math.rint(x), Math.rint(centerY - height * 0.5F), LABEL_SIZE, TEXT, false, alpha);
   }

   private record Part(String text, WmFont icon, float width, float textWidth, boolean brand, boolean fps) {
      private static Part brand(String text, float width) { return new Part(text, null, width, width, true, false); }
      private static Part metric(String text, WmFont icon, float textWidth) {
         return new Part(text, icon, icon.widthAt(ICON_SIZE) + ICON_GAP + textWidth, textWidth, false, false);
      }
      private static Part fps(float textWidth, WmFont icon) {
         return new Part("", icon, icon.widthAt(ICON_SIZE) + ICON_GAP + textWidth, textWidth, false, true);
      }
   }
}
