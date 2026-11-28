package tech.nilore.ui.notification;

import com.mojang.blaze3d.platform.Window;
import java.awt.Color;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.sounds.SoundEvents;
import tech.nilore.Nilore;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.events.impl.EventShader;
import tech.nilore.modules.Module;
import tech.nilore.modules.impl.render.HUD;
import tech.nilore.modules.impl.render.arraylist.ArrayListRowRenderer;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.SmoothAnimationTimer;
import tech.nilore.utils.renderer.Fonts;

public class NotificationManager {
   private static final String NAVEN = "Naven";
   private static final float NAVEN_SCALE = 0.35F;
   private static final float NAVEN_HEIGHT = 20.0F;
   private static final float AKARIN_HEIGHT = 29.0F;
   private static final float TITLE_SCALE = 0.32F;
   private static final float MESSAGE_SCALE = 0.27F;
   private static final float TEXT_X = 6.0F;
   private static final float TEXT_GAP = 1.5F;
   private static final float AKARIN_STRIPE_WIDTH = 1.5F;
   private static final float AKARIN_STRIPE_GAP = 3.0F;
   private static final String TITLE = "Notification";
   private final List<Notification> notifications = new CopyOnWriteArrayList<>();
   private long lastTick;

   public void addNotification(Notification notification) {
      if (notification == null || this.notifications.contains(notification)) {
         return;
      }
      HUD hud = hud();
      notification.resetAnimationState();
      notification.setStyle(hud == null ? "Akarin" : hud.notificationStyle.getCurrentMode());
      this.notifications.add(notification);
      int maxCount = hud == null ? 6 : (int)hud.notificationMaxCount.getCurrentValue();
      while (this.notifications.size() > Math.max(1, maxCount)) {
         this.notifications.remove(0);
      }
      Minecraft minecraft = Minecraft.getInstance();
      if (hud != null && hud.notification.getCurrentValue() && hud.notificationSound.getCurrentValue() && minecraft.player != null) {
         boolean positive = notification.getLevel() == NotificationLevel.SUCCESS || notification.getLevel() == NotificationLevel.INFO;
         minecraft.player.playSound(SoundEvents.LEVER_CLICK, 1.0F, positive ? 0.6F : 0.5F);
      }
   }

   public void onRender(EventRender2D event) {
      GuiGraphics graphics = event.getGuiGraphics();
      if (graphics == null || this.notifications.isEmpty()) {
         return;
      }
      HUD hud = hud();
      tick(hud);
      for (Notification notification : this.notifications) {
         float width = cardWidth(notification);
         float height = cardHeight(notification);
         float x = notification.getPositionX();
         float y = notification.getPositionY();
         float alpha = notification.getAlpha();
         if (NAVEN.equals(notification.getStyle())) {
            RenderUtils.drawRoundedRect(graphics, x, y, width, height, 5.0F, withAlpha(notification.getLevel().getColor(), alpha));
            float textHeight = (float)Fonts.harmony.getHeight(true, NAVEN_SCALE);
            drawText(graphics, notification.getMessage(), x + 6.0F, y + (height - textHeight) * 0.5F, NAVEN_SCALE, 0xFFFFFFFF, alpha);
         } else {
            renderAkarin(graphics, notification, hud, x, y, width, height, alpha);
         }
      }
   }

   public void onRenderShadow(EventShader event) {
      // Use the exact geometry already calculated for the visible cards this frame.
      for (Notification notification : this.notifications) {
         if (notification.getAlpha() <= 0.0F) {
            continue;
         }
         boolean naven = NAVEN.equals(notification.getStyle());
         int maskColor = naven ? notification.getLevel().getColor() : 0xFF101722;
         RenderUtils.drawRoundedRect(event.getStack(), notification.getPositionX(), notification.getPositionY(),
            cardWidth(notification), cardHeight(notification), naven ? 5.0F : 6.0F, withAlpha(maskColor, notification.getAlpha()));
      }
   }

   private void tick(HUD hud) {
      Minecraft minecraft = Minecraft.getInstance();
      Window window = minecraft.getWindow();
      long now = System.currentTimeMillis();
      float delta = this.lastTick == 0L ? 1.0F / 60.0F : Math.min(0.1F, Math.max(0.0F, (now - this.lastTick) / 1000.0F));
      this.lastTick = now;
      long duration = hud == null ? 1200L : (long)hud.notificationDuration.getCurrentValue();
      float margin = hud == null ? 18.0F : hud.notificationMargin.getCurrentValue();
      float cursor = window.getGuiScaledHeight() - margin;
      float screenWidth = window.getGuiScaledWidth();
      for (Notification notification : this.notifications) {
         float width = cardWidth(notification);
         float height = cardHeight(notification);
         float top = cursor - height;
         cursor = top - 5.0F;
         boolean expired = now - notification.getCreateTime() >= duration;
         float targetX = screenWidth - margin - width;
         float offscreenX = screenWidth + 10.0F;
         if (!notification.isEntranceStarted()) {
            notification.setEntranceStarted(true);
            notification.setEntranceTime(now);
            notification.setPositionX(offscreenX);
            notification.setPositionY(top);
         }
         if (expired && !notification.isExiting()) {
            notification.setExiting(true);
            notification.setExitStartTime(now);
         }
         if (NAVEN.equals(notification.getStyle())) {
            SmoothAnimationTimer widthTimer = notification.getWidthTimer();
            SmoothAnimationTimer heightTimer = notification.getHeightTimer();
            widthTimer.speed = 0.4F;
            heightTimer.speed = 0.4F;
            widthTimer.target = expired ? 0.0F : width + margin + 10.0F;
            heightTimer.target = window.getGuiScaledHeight() - top;
            if (heightTimer.value == 0.0F) {
               heightTimer.value = heightTimer.target;
            }
            widthTimer.update(true);
            heightTimer.update(true);
            notification.setPositionX(offscreenX - widthTimer.value);
            notification.setPositionY(window.getGuiScaledHeight() - heightTimer.value);
            notification.setAlpha(1.0F);
            if (expired && widthTimer.isAnimationDone(true)) {
               this.notifications.remove(notification);
            }
            continue;
         }
         float progress = expired
            ? clamp((now - notification.getExitStartTime()) / 140.0F)
            : clamp((now - notification.getEntranceTime()) / 180.0F);
         float eased = 1.0F - (float)Math.pow(1.0F - progress, 3.0);
         notification.setPositionX(expired ? targetX + (offscreenX - targetX) * eased : offscreenX + (targetX - offscreenX) * eased);
         notification.setPositionY(notification.getPositionY() + (top - notification.getPositionY()) * (1.0F - (float)Math.exp(-18.0F * delta)));
         notification.setAlpha(expired ? 1.0F - progress : progress);
         if (expired && progress >= 1.0F) {
            this.notifications.remove(notification);
         }
      }
   }

   private void renderAkarin(GuiGraphics graphics, Notification notification, HUD hud, float x, float y, float width, float height, float alpha) {
      float cardX = Math.round(x);
      float cardY = Math.round(y) - 2.0F;
      float cardW = Math.round(width);
      float cardH = Math.round(height);
      // Match reference translucency: one 80/255 panel layer, letting the scene show through.
      RenderUtils.drawRoundedRect(graphics, cardX, cardY, cardW, cardH, 6.0F,
         withAlpha(0x50080C16, alpha));
      float titleHeight = (float)Fonts.harmony.getHeight(true, (double)TITLE_SCALE);
      float stripeY = cardY + 5.0F + 2.0F - 1.0F;
      float titleY = cardY + 7.0F - 4.0F + 1.0F;
      float stripeHeight = titleHeight - 4.0F;
      int topColor = accentColor(hud, 0);
      int bottomColor = accentColor(hud, 5);
      RenderUtils.drawGradientRoundedRect(graphics, cardX, stripeY, AKARIN_STRIPE_WIDTH, stripeHeight,
         AKARIN_STRIPE_WIDTH * 0.5F, withAlpha(topColor, 1.0F), withAlpha(bottomColor, 1.0F), true);
      drawText(graphics, TITLE, cardX + TEXT_X, titleY, TITLE_SCALE, 0xFFF4F6FA, alpha);
      drawText(graphics, notification.getMessage(), cardX + TEXT_X, cardY + 19.0F - 4.0F + 1.0F,
         MESSAGE_SCALE, 0xFFF4F6FA, alpha * (160.0F / 255.0F));
   }

   private static int accentColor(HUD hud, int row) {
      if (hud == null) {
         return row == 0 ? 0xFF38CFFF : 0xFF7961FF;
      }
      return ArrayListRowRenderer.rowColor(row, hud.gradientTheme.getCurrentMode(), (int)hud.rainbowSpeed.getCurrentValue(),
         (int)hud.rainbowOffset.getCurrentValue(), hud.gradientSaturation.getCurrentValue(), hud.gradientBrightness.getCurrentValue(),
         ArrayListRowRenderer.packColor(hud.customColor1R.getCurrentValue(), hud.customColor1G.getCurrentValue(), hud.customColor1B.getCurrentValue()),
         ArrayListRowRenderer.packColor(hud.customColor2R.getCurrentValue(), hud.customColor2G.getCurrentValue(), hud.customColor2B.getCurrentValue()));
   }

   private static void drawText(GuiGraphics graphics, String text, float x, float y, float scale, int color, float alpha) {
      Fonts.harmony.setAlpha(clamp(alpha));
      Fonts.harmony.render(graphics, text, Math.round(x), Math.round(y), new Color(color, true), false, scale);
      Fonts.harmony.setAlpha(1.0F);
   }

   private static float cardWidth(Notification notification) {
      String text = notification.getMessage() == null ? "" : notification.getMessage();
      if (NAVEN.equals(notification.getStyle())) {
         return Fonts.harmony.getWidth(text, NAVEN_SCALE) + 12.0F;
      }
      float titleWidth = Fonts.harmony.getWidth(TITLE, TITLE_SCALE);
      float messageWidth = Fonts.harmony.getWidth(text, MESSAGE_SCALE);
      return Math.max(110.0F, TEXT_X + Math.max(titleWidth, messageWidth) + 6.0F);
   }

   private static float cardHeight(Notification notification) {
      return NAVEN.equals(notification.getStyle()) ? NAVEN_HEIGHT : AKARIN_HEIGHT;
   }

   private static HUD hud() {
      Nilore nilore = Nilore.getInstance();
      if (nilore == null || nilore.getModuleManager() == null) {
         return null;
      }
      for (Module module : nilore.getModuleManager().getModules()) {
         if (module instanceof HUD hud) {
            return hud;
         }
      }
      return null;
   }

   private static int withAlpha(int color, float alpha) {
      return Math.round((color >>> 24) * clamp(alpha)) << 24 | color & 0xFFFFFF;
   }

   private static float clamp(float value) {
      return Math.max(0.0F, Math.min(1.0F, value));
   }
}
