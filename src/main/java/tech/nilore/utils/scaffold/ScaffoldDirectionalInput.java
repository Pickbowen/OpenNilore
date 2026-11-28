package tech.nilore.utils.scaffold;

public class ScaffoldDirectionalInput {
   private boolean forward;
   private boolean back;
   private boolean left;
   private boolean right;
   private boolean sneak;
   private boolean jump;

   public ScaffoldDirectionalInput(boolean forward, boolean back, boolean left, boolean right, boolean sneak, boolean jump) {
      this.forward = forward;
      this.back = back;
      this.left = left;
      this.right = right;
      this.sneak = sneak;
      this.jump = jump;
   }

   public boolean isForward() {
      return this.forward;
   }

   public boolean isBack() {
      return this.back;
   }

   public boolean isLeft() {
      return this.left;
   }

   public boolean isRight() {
      return this.right;
   }

   public boolean isSneak() {
      return this.sneak;
   }

   public boolean isJump() {
      return this.jump;
   }

   public void setForward(boolean forward) {
      this.forward = forward;
   }

   public void setBack(boolean back) {
      this.back = back;
   }

   public void setLeft(boolean left) {
      this.left = left;
   }

   public void setRight(boolean right) {
      this.right = right;
   }

   public void setSneak(boolean sneak) {
      this.sneak = sneak;
   }

   public void setJump(boolean jump) {
      this.jump = jump;
   }
}
