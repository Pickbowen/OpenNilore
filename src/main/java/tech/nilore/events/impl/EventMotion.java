package tech.nilore.events.impl;

import tech.nilore.events.api.events.callables.EventCancellable;
import tech.nilore.events.api.types.EventType;

public class EventMotion extends EventCancellable {
   private final EventType type;
   private double x;
   private double y;
   private double z;
   private float yaw;
   private float pitch;
   private boolean onGround;
   private boolean forceFullPacket;
   private boolean forceGroundPacket;

   public EventMotion(EventType type, float yaw, float pitch) {
      this.type = type;
      this.yaw = yaw;
      this.pitch = pitch;
   }

   /**
    * Forces a position+rotation packet even when neither delta trips the vanilla thresholds. Used by
    * modules that need the server to acknowledge a state (NoFall, Disabler) on a specific tick.
    */
   public boolean isForceFullPacket() {
      return this.forceFullPacket;
   }

   public void setForceFullPacket(boolean forceFullPacket) {
      this.forceFullPacket = forceFullPacket;
   }

   /** Forces an on-ground status packet on a tick where nothing else would be sent. */
   public boolean isForceGroundPacket() {
      return this.forceGroundPacket;
   }

   public void setForceGroundPacket(boolean forceGroundPacket) {
      this.forceGroundPacket = forceGroundPacket;
   }

   public EventType getType() {
      return this.type;
   }

   public double getX() {
      return this.x;
   }

   public double getY() {
      return this.y;
   }

   public double getZ() {
      return this.z;
   }

   public float getYaw() {
      return this.yaw;
   }

   public float getPitch() {
      return this.pitch;
   }

   public boolean isOnGround() {
      return this.onGround;
   }

   public void setX(double x) {
      this.x = x;
   }

   public void setY(double y) {
      this.y = y;
   }

   public void setZ(double z) {
      this.z = z;
   }

   public void setYaw(float yaw) {
      this.yaw = yaw;
   }

   public void setPitch(float pitch) {
      this.pitch = pitch;
   }

   public void setOnGround(boolean onGround) {
      this.onGround = onGround;
   }

   public EventMotion(EventType type, double x, double y, double z, float yaw, float pitch, boolean onGround) {
      this.type = type;
      this.x = x;
      this.y = y;
      this.z = z;
      this.yaw = yaw;
      this.pitch = pitch;
      this.onGround = onGround;
   }
}
