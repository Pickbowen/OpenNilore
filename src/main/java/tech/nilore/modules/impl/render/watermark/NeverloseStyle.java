package tech.nilore.modules.impl.render.watermark;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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

public final class NeverloseStyle {
   private static final float MARGIN = 6.0F;
   private static final float HEIGHT = 16.0F;
   private static final float PAD = 5.0F;
   private static final float GAP = 5.0F;
   private static final float ICON_GAP = 2.0F;
   private static final float AVATAR = 12.0F;
   private static final float AVATAR_RADIUS = 3.5F;
   private static final float END_PAD = (HEIGHT - AVATAR) / 2.0F;
   private static final long FLIP_NANOS = 160000000L;
   private static final int BACKGROUND_TOP = 0xE4242D3E;
   private static final int BACKGROUND_BOTTOM = 0xC9101118;
   private static final int EDGE_TOP = 0x588BA9D7;
   private static final int EDGE_BOTTOM = 0x282A3347;
   private static final int AVATAR_EDGE_TOP = 0xA884A4CC;
   private static final int AVATAR_EDGE_BOTTOM = 0x80515D73;
   private static final int TEXT = 0xFFE3E5EC;
   private static final int ACCENT = 0xFF739DE0;
   private static final int BRAND_GLOW = 0x356B9EEA;
   private static final int BRAND_COLOR = 0xFFF2F6FF;
   private static final int AVATAR_FALLBACK = 0xFF303542;
   private static final float BRAND_SIZE = 15.0F;
   private static final float LABEL_SIZE = 13.0F;
   private static final float ICON_SIZE = 14.0F;
   private static final int SHADOW_LAYERS = 0;
   private static final float SHADOW_SPREAD = 0.0F;
   private final WmFont userIcon = new WmFont("/assets/nilore/fonts/material_icons.ttf", 48, 0xE7FD, 128, "watermark_nl_user");
   private final WmFont fpsIcon = new WmFont("/assets/nilore/fonts/material_icons.ttf", 48, 0xE1B8, 128, "watermark_nl_fps");
   private final WmFont speedIcon = new WmFont("/assets/nilore/fonts/material_icons.ttf", 48, 0xE9E4, 128, "watermark_nl_speed");
   private final WmFont pingIcon = new WmFont("/assets/nilore/fonts/material_icons.ttf", 48, 0xE63E, 128, "watermark_nl_ping");
   private final WmFont avatarIcon = new WmFont("/assets/nilore/fonts/material_icons.ttf", 48, 0xE7FD, 128, "watermark_nl_avatar");
   private String fpsCurrent;
   private String fpsPrevious;
   private String fpsPending;
   private long fpsStarted;
   private float fpsAnimatedWidth;

   public void render(GuiGraphics guiGraphics, Watermark module, List<BlurRect> blurRects) {
      Minecraft minecraft = Minecraft.getInstance();
      CustomTextRenderer font = Fonts.opensans;
      float screenWidth = (float)minecraft.getWindow().getGuiScaledWidth();
      float screenHeight = (float)minecraft.getWindow().getGuiScaledHeight();
      float x = Math.min(MARGIN, screenWidth / 4.0F);
      float y = Math.min(MARGIN, screenHeight / 4.0F);
      float available = Math.max(1.0F, screenWidth - x * 2.0F);
      String user = WmDraw.user();
      String speed = "-- b/s";
      if (minecraft.player != null) {
         double dx = minecraft.player.getX() - minecraft.player.xOld;
         double dz = minecraft.player.getZ() - minecraft.player.zOld;
         speed = String.format(Locale.ROOT, "%.1f b/s", Math.hypot(dx, dz) * 20.0);
      }

      int latency = WmDraw.ping();
      String pingText = latency < 0 ? "-- ms" : latency + " ms";
      long now = System.nanoTime();
      this.updateFps(String.valueOf(minecraft.getFps()), now);
      List<NeverloseStyle.Part> parts = new ArrayList<>(5);
      parts.add(this.part("NL", null, WmDraw.width(font, "NL", BRAND_SIZE)));
      parts.add(this.part(user, this.userIcon, WmDraw.width(font, user, LABEL_SIZE)));
      parts.add(this.part("", this.fpsIcon, this.fpsWidth(font)));
      parts.add(this.part(speed, this.speedIcon, WmDraw.width(font, speed, LABEL_SIZE)));
      parts.add(this.part(pingText, this.pingIcon, WmDraw.width(font, pingText, LABEL_SIZE)));
      if (this.total(parts) > available && parts.size() > 1) {
         float budget = Math.max(0.0F, available - this.total(parts) + WmDraw.width(font, user, LABEL_SIZE));
         String fitted = WmDraw.fit(font, user, budget, LABEL_SIZE);
         if (fitted.isEmpty()) {
            parts.remove(1);
         } else {
            parts.set(1, this.part(fitted, this.userIcon, WmDraw.width(font, fitted, LABEL_SIZE)));
         }
      }

      float cursor = PAD;

      for (int i = 0; i < parts.size(); i++) {
         NeverloseStyle.Part part = parts.get(i);
         parts.set(i, new NeverloseStyle.Part(part.text(), part.icon(), part.width(), cursor));
         cursor += part.width() + GAP;
      }

      float width = cursor + AVATAR + END_PAD;
      float scale = Math.min(1.0F, Math.min(available / width, Math.max(1.0F, screenHeight - y * 2.0F) / HEIGHT));
      blurRects.add(new BlurRect(x, y, width * scale, HEIGHT * scale, HEIGHT / 2.0F * scale));
      Matrix3x2fStack pose = guiGraphics.pose();
      pose.pushMatrix();
      pose.translate(Math.round(x), Math.round(y));
      pose.scale(scale, scale);

      try {
         for (int layer = SHADOW_LAYERS; layer >= 1; layer--) {
            float spread = (float)layer * SHADOW_SPREAD;
            RenderUtils.drawRoundedRect(
               guiGraphics,
               -spread,
               1.0F - spread,
               width + spread * 2.0F,
               HEIGHT + spread * 2.0F,
               HEIGHT / 2.0F + spread,
               Math.max(2, 16 / layer) << 24
            );
         }
          RenderUtils.drawRoundedRect(guiGraphics, 0.0F, 0.0F, width, HEIGHT, HEIGHT / 2.0F, BACKGROUND_BOTTOM);

          for (NeverloseStyle.Part part : parts) {
            float partX = part.x();
            if (part.icon() != null) {
               part.icon().renderCentered(guiGraphics, (double)partX, (double)(HEIGHT / 2.0F), ICON_SIZE, ACCENT);
               partX += part.icon().widthAt(ICON_SIZE) + ICON_GAP;
            }

            if (part.icon() == null) {
                this.centered(guiGraphics, font, part.text(), partX, HEIGHT / 2.0F, BRAND_SIZE, BRAND_COLOR);
            } else if (part.icon() == this.fpsIcon) {
               this.drawFps(guiGraphics, font, partX, now);
            } else {
               this.centered(guiGraphics, font, part.text(), partX, HEIGHT / 2.0F, LABEL_SIZE, TEXT);
            }
         }

         float headX = width - END_PAD - AVATAR;
         float headY = (HEIGHT - AVATAR) / 2.0F;
         this.drawAvatar(guiGraphics, minecraft, headX, headY, scale);
      } finally {
         pose.popMatrix();
      }
   }

   private void drawAvatar(GuiGraphics guiGraphics, Minecraft minecraft, float x, float y, float scale) {
      Identifier skin = minecraft.player == null ? null : minecraft.player.getSkin().body().texturePath();
      if (skin != null) {
         AbstractTexture texture = minecraft.getTextureManager().getTexture(skin);
         float pixelScale = minecraft.getWindow().getGuiScale() * scale;
         float feather = Mth.clamp(1.1F / pixelScale, 0.25F, 1.1F);
         guiGraphics.submitGuiElementRenderState(new RoundedSkinRenderState(guiGraphics, texture, x, y, AVATAR, AVATAR_RADIUS, feather));
      } else {
         RenderUtils.drawRoundedRect(guiGraphics, x, y, AVATAR, AVATAR, AVATAR_RADIUS, AVATAR_FALLBACK);
         this.avatarIcon.renderCentered(guiGraphics, (double)(x + (AVATAR - this.avatarIcon.widthAt(ICON_SIZE)) / 2.0F), (double)(y + AVATAR / 2.0F), ICON_SIZE, ACCENT);
      }
   }

   private NeverloseStyle.Part part(String text, WmFont icon, float textWidth) {
      float iconWidth = icon == null ? 0.0F : icon.widthAt(ICON_SIZE) + ICON_GAP;
      return new NeverloseStyle.Part(text, icon, iconWidth + textWidth, 0.0F);
   }

   private float total(List<NeverloseStyle.Part> parts) {
      float width = PAD + END_PAD + AVATAR + (float)parts.size() * GAP;

      for (NeverloseStyle.Part part : parts) {
         width += part.width();
      }

      return width;
   }

   private void centered(GuiGraphics guiGraphics, CustomTextRenderer font, String text, float x, float centerY, float size, int color) {
      float height = WmDraw.height(font, size);
      WmDraw.text(guiGraphics, font, text, Math.rint(x), Math.rint(centerY - height / 2.0F), size, color, false);
   }

   private void updateFps(String value, long now) {
      this.fpsPending = value;
      if (this.fpsCurrent == null) {
         this.fpsCurrent = value;
         this.fpsAnimatedWidth = WmDraw.width(Fonts.opensans, value, LABEL_SIZE);
         return;
      }

      if (this.fpsPrevious != null && now - this.fpsStarted >= FLIP_NANOS) {
         this.fpsPrevious = null;
      }

      if (this.fpsPrevious == null && !this.fpsCurrent.equals(this.fpsPending)) {
         this.fpsPrevious = this.fpsCurrent;
         this.fpsCurrent = this.fpsPending;
         this.fpsStarted = now;
      }

      float target = WmDraw.width(Fonts.opensans, this.fpsCurrent, LABEL_SIZE);
      if (this.fpsPrevious == null) {
         this.fpsAnimatedWidth = target;
      } else {
         float progress = Math.max(0.0F, Math.min(1.0F, (float)(now - this.fpsStarted) / (float)FLIP_NANOS));
         float eased = progress * progress * (3.0F - 2.0F * progress);
         float from = WmDraw.width(Fonts.opensans, this.fpsPrevious, LABEL_SIZE);
         this.fpsAnimatedWidth = from + (target - from) * eased;
      }
   }

   private float fpsWidth(CustomTextRenderer font) {
      return this.fpsAnimatedWidth + WmDraw.width(font, " FPS", LABEL_SIZE);
   }

   private void drawFps(GuiGraphics guiGraphics, CustomTextRenderer font, float x, long now) {
      float digits = this.fpsAnimatedWidth;
      this.centered(guiGraphics, font, " FPS", x + digits, HEIGHT / 2.0F, LABEL_SIZE, TEXT);
      if (this.fpsPrevious == null) {
         this.centered(guiGraphics, font, this.fpsCurrent, x, HEIGHT / 2.0F, LABEL_SIZE, TEXT);
      } else {
         float progress = Mth.clamp((float)(now - this.fpsStarted) / (float)FLIP_NANOS, 0.0F, 1.0F);
         float outgoing = Math.max(0.0F, 1.0F - progress / 0.55F);
         outgoing *= outgoing;
         float incoming = Mth.clamp((progress - 0.15F) / 0.85F, 0.0F, 1.0F);
         float settled = 1.0F - (float)Math.pow((double)(1.0F - incoming), 3.0);
         this.centeredAlpha(guiGraphics, font, this.fpsPrevious, x, HEIGHT / 2.0F, outgoing);
         this.centeredAlpha(guiGraphics, font, this.fpsCurrent, x, HEIGHT / 2.0F + 4.5F * (1.0F - settled), incoming);
      }
   }

   private void centeredAlpha(GuiGraphics guiGraphics, CustomTextRenderer font, String text, float x, float centerY, float alpha) {
      float height = WmDraw.height(font, LABEL_SIZE);
      WmDraw.textAlpha(guiGraphics, font, text, Math.rint(x), Math.rint(centerY - height / 2.0F), LABEL_SIZE, TEXT, false, alpha);
   }

   private record Part(String text, WmFont icon, float width, float x) {
   }
}
