package tech.nilore.ui.panel.render;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix3x2fStack;
import org.joml.Vector2f;

/**
 * Drawing context for the Zen-style panel, backed by the 1.21.11 {@link GuiGraphics} matrix and
 * scissor stacks. Save/restore and clips nest properly, and every clip is released when its
 * frame is restored.
 */
public final class DrawContext {
   private static final class Frame {
      int clips;
   }

   private final GuiGraphics guiGraphics;
   private final Matrix3x2fStack poseStack;
   private final Deque<Frame> frames = new ArrayDeque<>();

   public DrawContext(GuiGraphics guiGraphics) {
      this.guiGraphics = guiGraphics;
      this.poseStack = guiGraphics.pose();
   }

   public GuiGraphics getGuiGraphics() {
      return this.guiGraphics;
   }

   public Matrix3x2fStack getPoseStack() {
      return this.poseStack;
   }

   public void save() {
      this.poseStack.pushMatrix();
      this.frames.push(new Frame());
   }

   public void restore() {
      if (!this.frames.isEmpty()) {
         Frame frame = this.frames.pop();
         for (int i = 0; i < frame.clips; i++) {
            this.guiGraphics.disableScissor();
         }
      }

      this.poseStack.popMatrix();
   }

   public void translate(float x, float y) {
      this.poseStack.translate(x, y);
   }

   public void clip(Rectangle rectangle) {
      if (rectangle == null) {
         return;
      }

      if (this.frames.isEmpty()) {
         this.save();
      }

      Vector2f topLeft = this.poseStack.transformPosition(rectangle.getX(), rectangle.getY(), new Vector2f());
      Vector2f bottomRight = this.poseStack.transformPosition(rectangle.getRight(), rectangle.getBottom(), new Vector2f());
      int minX = (int)Math.floor(Math.min(topLeft.x, bottomRight.x));
      int minY = (int)Math.floor(Math.min(topLeft.y, bottomRight.y));
      int maxX = (int)Math.ceil(Math.max(topLeft.x, bottomRight.x));
      int maxY = (int)Math.ceil(Math.max(topLeft.y, bottomRight.y));
      this.guiGraphics.enableScissor(minX, minY, maxX, maxY);
      this.frames.peek().clips++;
   }

   public float drawString(String text, float x, float y, FontRenderer fontRenderer, int color) {
      return fontRenderer.draw(this.guiGraphics, text, x, y, color);
   }

   void clearClipStack() {
      while (!this.frames.isEmpty()) {
         Frame frame = this.frames.pop();
         for (int i = 0; i < frame.clips; i++) {
            this.guiGraphics.disableScissor();
         }
      }
   }
}
