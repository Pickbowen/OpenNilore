package tech.nilore.ui.panel.render;

public final class Rectangle {
   private final float x;
   private final float y;
   private final float width;
   private final float height;

   private Rectangle(float x, float y, float width, float height) {
      this.x = x;
      this.y = y;
      this.width = width;
      this.height = height;
   }

   public static Rectangle ofXYWH(float x, float y, float width, float height) {
      return new Rectangle(x, y, width, height);
   }

   public float getX() {
      return this.x;
   }

   public float getY() {
      return this.y;
   }

   public float getWidth() {
      return this.width;
   }

   public float getHeight() {
      return this.height;
   }

   public float getRight() {
      return this.x + this.width;
   }

   public float getBottom() {
      return this.y + this.height;
   }
}
