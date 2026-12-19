package tech.nilore.ui.panel.render;

import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Entry point for the Zen-style panel render callbacks. The panel screen wraps its whole frame
 * in {@link #render(GuiGraphics, Consumer)} so nested callbacks reuse the same context.
 */
public final class Renderer {
   private static DrawContext currentCanvas;

   private Renderer() {
   }

   public static DrawContext getCanvas() {
      return currentCanvas;
   }

   public static void render(GuiGraphics guiGraphics, Consumer<DrawContext> consumer) {
      if (currentCanvas != null) {
         consumer.accept(currentCanvas);
         return;
      }

      if (guiGraphics == null) {
         return;
      }

      DrawContext context = new DrawContext(guiGraphics);
      currentCanvas = context;
      try {
         consumer.accept(context);
      } finally {
         context.clearClipStack();
         currentCanvas = null;
      }
   }

   public static void renderConsumer(Consumer<DrawContext> consumer) {
      if (currentCanvas != null) {
         consumer.accept(currentCanvas);
      }
   }
}
