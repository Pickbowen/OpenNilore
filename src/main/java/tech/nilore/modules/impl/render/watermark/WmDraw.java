package tech.nilore.modules.impl.render.watermark;

import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import tech.nilore.utils.renderer.text.CustomTextRenderer;

public final class WmDraw {
   public static final float RASTER_SIZE = 32.0F;

   private WmDraw() {
   }

   public static double sc(float size) {
      return (double)(size / 32.0F);
   }

   public static float cap(float size) {
      return size * 0.7F;
   }

   public static float line(float size) {
      return size * 1.2F;
   }

   public static float width(CustomTextRenderer font, String text, float size) {
      if (text == null || text.isEmpty()) {
         return 0.0F;
      }

      return (float)font.getWidth(text, sc(size));
   }

   public static float height(CustomTextRenderer font, float size) {
      return (float)font.getHeight(true, sc(size));
   }

   public static void text(GuiGraphics guiGraphics, CustomTextRenderer font, String text, double x, double y, float size, int color, boolean shadow) {
      if (text == null || text.isEmpty()) {
         return;
      }

      font.render(guiGraphics, text, x, y, new Color(color, true), shadow, sc(size));
   }

   public static void textAlpha(GuiGraphics guiGraphics, CustomTextRenderer font, String text, double x, double y, float size, int color, boolean shadow, float alpha) {
      font.setAlpha(alpha);
      text(guiGraphics, font, text, x, y, size, color, shadow);
      font.setAlpha(1.0F);
   }

   public static int alpha(int color, float factor) {
      int value = Math.round((float)(color >>> 24 & 0xFF) * factor);
      value = Math.max(0, Math.min(255, value));
      return value << 24 | color & 16777215;
   }

   public static int mix(int from, int to, float amount) {
      int result = 0;

      for (int shift = 0; shift <= 24; shift += 8) {
         int source = from >>> shift & 0xFF;
         int target = to >>> shift & 0xFF;
         result |= Math.round((float)source + (float)(target - source) * amount) << shift;
      }

      return result;
   }

   public static String fit(CustomTextRenderer font, String text, float budget, float size) {
      if (budget <= 0.0F) {
         return "";
      }

      if (width(font, text, size) <= budget) {
         return text;
      }

      String ellipsis = "...";
      if (width(font, ellipsis, size) > budget) {
         return "";
      }

      int end = text.length();

      while (end > 0 && width(font, text.substring(0, end) + ellipsis, size) > budget) {
         end = text.offsetByCodePoints(end, -1);
      }

      return text.substring(0, end) + ellipsis;
   }

   public static int ping() {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.player == null || minecraft.getConnection() == null) {
         return -1;
      }

      PlayerInfo info = minecraft.getConnection().getPlayerInfo(minecraft.player.getUUID());
      return info == null ? -1 : info.getLatency();
   }

   public static String server() {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.isSingleplayer()) {
         return "singleplayer";
      }

      ServerData data = minecraft.getCurrentServer();
      return data == null ? "server" : data.ip;
   }

   public static String user() {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.player == null) {
         return "Player";
      }

      String name = minecraft.player.getName().getString();
      return name == null || name.isEmpty() ? "Player" : name;
   }
}
