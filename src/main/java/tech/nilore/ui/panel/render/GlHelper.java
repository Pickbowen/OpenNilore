package tech.nilore.ui.panel.render;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import tech.nilore.modules.impl.render.targethud.HeadRenderer;

public final class GlHelper {
   private GlHelper() {
   }

   public static DrawContext getCanvas() {
      DrawContext context = Renderer.getCanvas();
      if (context == null) {
         throw new IllegalStateException("GlHelper.getCanvas() called outside a Renderer.render block");
      }

      return context;
   }

   public static float drawText(String text, float x, float y, FontRenderer fontRenderer, int color) {
      if (text == null || text.isEmpty()) {
         return x;
      }

      return fontRenderer.draw(getCanvas().getGuiGraphics(), text, x, y, color);
   }

   public static float getStringWidth(String text, FontRenderer fontRenderer) {
      if (text == null || text.isEmpty()) {
         return 0.0F;
      }

      return fontRenderer.getWidth(text);
   }

   public static void drawPlayerHeadRounded(AbstractClientPlayer player, float x, float y, float width, float height, float alpha, float radius) {
      GuiGraphics guiGraphics = getCanvas().getGuiGraphics();
      HeadRenderer.drawHead(guiGraphics, player, x, y, Math.min(width, height), alpha, radius, 0);
   }
}
