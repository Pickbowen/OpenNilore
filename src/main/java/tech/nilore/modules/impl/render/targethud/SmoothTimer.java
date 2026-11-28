package tech.nilore.modules.impl.render.targethud;

public class SmoothTimer {
   private double startValue;
   private double destinationValue;
   private double duration;
   private long startTime = 0L;
   private double currentValue;
   private Easings.Easing easing = Easings.LINEAR;

   public SmoothTimer() {
   }

   public SmoothTimer(double value) {
      this.currentValue = value;
      this.startValue = value;
      this.destinationValue = value;
   }

   public void animate(double destination, double durationSeconds) {
      this.animate(destination, durationSeconds, Easings.LINEAR);
   }

   public void animate(double destination, double durationSeconds, Easings.Easing easing) {
      if (durationSeconds <= 0.0) {
         this.currentValue = destination;
         this.startValue = destination;
         this.destinationValue = destination;
         this.duration = 0.0;
         this.startTime = 0L;
         this.easing = easing == null ? Easings.LINEAR : easing;
         return;
      }

      if (Math.abs(this.currentValue - destination) < 1.0E-6 && !this.isAnimating()) {
         this.currentValue = destination;
         this.startValue = destination;
         this.destinationValue = destination;
         return;
      }

      if (Math.abs(this.destinationValue - destination) < 1.0E-6 && this.isAnimating()) {
         this.destinationValue = destination;
         this.easing = easing == null ? Easings.LINEAR : easing;
         return;
      }

      this.startValue = this.currentValue;
      this.destinationValue = destination;
      this.duration = durationSeconds;
      this.startTime = System.currentTimeMillis();
      this.easing = easing == null ? Easings.LINEAR : easing;
   }

   public void tick() {
      if (this.startTime == 0L) {
         return;
      }

      double elapsed = (double)(System.currentTimeMillis() - this.startTime) / 1000.0;
      if (elapsed >= this.duration) {
         this.currentValue = this.destinationValue;
         this.startTime = 0L;
         return;
      }

      double progress = elapsed / this.duration;
      double eased = this.easing == null ? progress : this.easing.ease(progress);
      this.currentValue = this.startValue + (this.destinationValue - this.startValue) * eased;
   }

   public boolean isAnimating() {
      return this.startTime != 0L;
   }

   public double getProgress() {
      if (this.startTime == 0L || this.duration <= 0.0) {
         return 1.0;
      }

      double elapsed = (double)(System.currentTimeMillis() - this.startTime) / 1000.0;
      return Math.max(0.0, Math.min(1.0, elapsed / this.duration));
   }

   public double getValue() {
      return this.currentValue;
   }

   public float getValueF() {
      return (float)this.currentValue;
   }

   public void setCurrentValue(double value) {
      this.currentValue = value;
      this.startValue = value;
      this.destinationValue = value;
      this.startTime = 0L;
   }

   public double getStartValue() {
      return this.startValue;
   }

   public void setStartValue(double startValue) {
      this.startValue = startValue;
   }

   public double getDestinationValue() {
      return this.destinationValue;
   }

   public void setDestinationValue(double destinationValue) {
      this.destinationValue = destinationValue;
   }

   public long getStartTime() {
      return this.startTime;
   }

   public void setStartTime(long startTime) {
      this.startTime = startTime;
   }

   public double getDuration() {
      return this.duration;
   }

   public void setDuration(double duration) {
      this.duration = duration;
   }
}
