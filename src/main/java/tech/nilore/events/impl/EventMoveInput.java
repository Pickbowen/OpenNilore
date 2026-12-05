package tech.nilore.events.impl;

import tech.nilore.events.api.events.Event;

public class EventMoveInput implements Event {
   public static Object r;
   public static Object s;
   private float forward;
   private float strafe;
   private boolean jump;
   private boolean sneak;
   private double sneakSlowDownMultiplier;
   private boolean sprint;
   private boolean modified;

   public float getForward() {
      return this.forward;
   }

   public float getStrafe() {
      return this.strafe;
   }

   public boolean isJump() {
      return this.jump;
   }

   public boolean isSneak() {
      return this.sneak;
   }

   public double getSneakSlowDownMultiplier() {
      return this.sneakSlowDownMultiplier;
   }

   public void setForward(float forward) {
      this.forward = forward;
   }

   public void setStrafe(float strafe) {
      this.strafe = strafe;
   }

   public void setJump(boolean jump) {
      this.jump = jump;
   }

   public void setSneak(boolean sneak) {
      this.sneak = sneak;
   }

   /**
    * Sprint flag of the rebuilt {@code Input}.
    *
    * <p>Reference parity: {@code ForwardEvent.setSprint} drives {@code Input.sprint()}, not
    * {@code KeyMapping}. Forcing the key down instead re-arms the player's own sprint restart each
    * tick and desyncs {@code START/STOP_SPRINTING} from the actual sprint state.</p>
    */
   public boolean isSprint() {
      return this.sprint;
   }

   public void setSprint(boolean sprint) {
      this.sprint = sprint;
   }

   /**
    * Set when a listener replaced the whole input vector.
    *
    * <p>Reference parity: {@code ForwardEvent.setModified(true)} is what stops the silent move-fix
    * from recomputing the keys afterwards. Without it a rewritten vector whose values happen to
    * match the raw keys is still treated as untouched and gets rotated by the module pass.</p>
    */
   public boolean isModified() {
      return this.modified;
   }

   public void setModified(boolean modified) {
      this.modified = modified;
   }

   public void setSneakSlowDownMultiplier(double sneakSlowDownMultiplier) {
      this.sneakSlowDownMultiplier = sneakSlowDownMultiplier;
   }

   @Override
   public boolean equals(Object o) {
      if (o == this) {
         return true;
      } else if (!(o instanceof EventMoveInput other)) {
         return false;
      } else if (!other.canEqual(this)) {
         return false;
      } else if (Float.compare(this.getForward(), other.getForward()) != 0) {
         return false;
      } else if (Float.compare(this.getStrafe(), other.getStrafe()) != 0) {
         return false;
      } else if (this.isJump() != other.isJump()) {
         return false;
      } else {
         return this.isSneak() != other.isSneak() ? false : Double.compare(this.getSneakSlowDownMultiplier(), other.getSneakSlowDownMultiplier()) == 0;
      }
   }

   protected boolean canEqual(Object other) {
      return other instanceof EventMoveInput;
   }

   @Override
   public int hashCode() {
      int PRIME = 59;
      int result = 1;
      result = result * 59 + Float.floatToIntBits(this.getForward());
      result = result * 59 + Float.floatToIntBits(this.getStrafe());
      result = result * 59 + (this.isJump() ? 79 : 97);
      result = result * 59 + (this.isSneak() ? 79 : 97);
      long $sneakSlowDownMultiplier = Double.doubleToLongBits(this.getSneakSlowDownMultiplier());
      return result * 59 + (int)($sneakSlowDownMultiplier >>> 32 ^ $sneakSlowDownMultiplier);
   }

   @Override
   public String toString() {
      return "EventMoveInput(forward="
         + this.getForward()
         + ", strafe="
         + this.getStrafe()
         + ", jump="
         + this.isJump()
         + ", sneak="
         + this.isSneak()
         + ", sneakSlowDownMultiplier="
         + this.getSneakSlowDownMultiplier()
         + ")";
   }

   public EventMoveInput(float forward, float strafe, boolean jump, boolean sneak, double sneakSlowDownMultiplier) {
      this.forward = forward;
      this.strafe = strafe;
      this.jump = jump;
      this.sneak = sneak;
      this.sneakSlowDownMultiplier = sneakSlowDownMultiplier;
   }
}
