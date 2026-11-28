package tech.nilore.modules.impl.misc;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Random;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.util.Mth;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventPacket;
import tech.nilore.events.impl.EventUpdate;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.ChatUtils;
import tech.nilore.utils.TimeHelper;
import tech.nilore.utils.rotation.RotationSmoother;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;

@ModuleInfo(
   name = "Disabler",
   description = "Bypasses anti-cheat checks",
   category = Category.MISC
)
public class Disabler extends Module {
   public static Disabler INSTANCE;
   private final BooleanValue badPacketsA = ValueBuilder.create(this, "Grim Bad PacketsA").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue grimBadPacketsD = ValueBuilder.create(this, "Grim BadPacketsD").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue grimBadPacketY = ValueBuilder.create(this, "Grim Bad PacketY").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue grimDuplicateRotPlace = ValueBuilder.create(this, "Grim Duplicate RotPlace").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue silentInventory = ValueBuilder.create(this, "Silent Inventory").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue acaFastSwitch = ValueBuilder.create(this, "ACA Fast Switch").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue acaInventoryFrequency = ValueBuilder.create(this, "ACA Inventory Frequency").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue acaAimStep = ValueBuilder.create(this, "ACA Aim Step").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue acaPerfectRotation = ValueBuilder.create(this, "ACA Perfect Rotation").setDefaultBooleanValue(true).build().getBooleanValue();
   private final BooleanValue themisBlink = ValueBuilder.create(this, "Themis Blink").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue onlyRemoteServer = ValueBuilder.create(this, "Only Remote Server").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue logging = ValueBuilder.create(this, "Logging").setDefaultBooleanValue(false).build().getBooleanValue();
   private int lastSentSlot = -1;
   private long inventoryOpenTime = 0L;
   private boolean inventoryOpen = false;
   private final TimeHelper inventoryTimer = new TimeHelper();
   private ServerboundContainerClosePacket storedClosePacket = null;
   private long inventoryCloseDelay = 0L;
   private long themisBlinkLastSend = System.currentTimeMillis();
   private int themisBlinkCount = 0;
   private int lastPingId = Integer.MIN_VALUE;
   private long lastPingAt = 0L;
   private float lastYaw = 0.0F;
   private float lastPitch = 0.0F;
   private boolean hasRotationHistory = false;
   private float yawDelta = 0.0F;
   private float pitchDelta = 0.0F;
   private final Random random = new Random();
   private static final double[] perfectRotSteps = new double[]{
      0.0, 5.625, 11.25, 16.875, 22.5, 28.125, 33.75, 39.375, 45.0, 50.625, 56.25, 61.875, 67.5, 73.125, 78.75, 84.375, 90.0
   };
   private float currentYaw = 0.0F;
   private float currentPitch = 0.0F;
   private float yawDiff = 0.0F;
   private float pitchDiff = 0.0F;
   private float lastPlacedYawDiff = 0.0F;
   private float lastPlacedPitchDiff = 0.0F;
   private boolean rotated = false;
   private boolean sawRotationPacket = false;
   private final Deque<Integer> pendingSlots = new ArrayDeque<>();
   private static final int MAX_PENDING_SLOTS = 9;
   private static final int SLOT_PACKETS_PER_TICK = 2;
   private static final Field Y_ROT_FIELD = field("yRot");
   private static final Field X_ROT_FIELD = field("xRot");

   public Disabler() {
      INSTANCE = this;
   }

   private static Field field(String name) {
      try {
         Field field = ServerboundMovePlayerPacket.class.getDeclaredField(name);
         field.setAccessible(true);
         return field;
      } catch (Throwable throwable) {
         return null;
      }
   }

   private static float rot(ServerboundMovePlayerPacket packet, Field field) {
      try {
         return field == null ? 0.0F : field.getFloat(packet);
      } catch (Throwable throwable) {
         return 0.0F;
      }
   }

   private static void setRot(ServerboundMovePlayerPacket packet, Field field, float value) {
      try {
         if (field != null) {
            field.setFloat(packet, value);
         }
      } catch (Throwable throwable) {
      }
   }

   private static float getYRot(ServerboundMovePlayerPacket packet) {
      return rot(packet, Y_ROT_FIELD);
   }

   private static float getXRot(ServerboundMovePlayerPacket packet) {
      return rot(packet, X_ROT_FIELD);
   }

   private static void setYRot(ServerboundMovePlayerPacket packet, float value) {
      setRot(packet, Y_ROT_FIELD, value);
   }

   private static void setXRot(ServerboundMovePlayerPacket packet, float value) {
      setRot(packet, X_ROT_FIELD, value);
   }

   private static float clampPitch(float pitch) {
      return Math.max(-90.0F, Math.min(90.0F, pitch));
   }

   public void log(String message) {
      if (INSTANCE != null && INSTANCE.isEnabled() && this.logging.getCurrentValue()) {
         ChatUtils.addChatMessage("[Disabler] " + message);
      }
   }

   public void resetState() {
      this.lastSentSlot = -1;
      this.inventoryOpenTime = 0L;
      this.inventoryOpen = false;
      this.storedClosePacket = null;
      this.inventoryCloseDelay = 0L;
      this.lastYaw = 0.0F;
      this.lastPitch = 0.0F;
      this.hasRotationHistory = false;
      this.yawDelta = 0.0F;
      this.pitchDelta = 0.0F;
      this.currentYaw = 0.0F;
      this.currentPitch = 0.0F;
      this.yawDiff = 0.0F;
      this.pitchDiff = 0.0F;
      this.lastPlacedYawDiff = 0.0F;
      this.lastPlacedPitchDiff = 0.0F;
      this.rotated = false;
      this.sawRotationPacket = false;
      this.lastPingId = Integer.MIN_VALUE;
      this.lastPingAt = 0L;
      this.themisBlinkCount = 0;
      this.pendingSlots.clear();
   }

   @Override
   public void onEnable() {
      this.resetState();
   }

   @Override
   public void onDisable() {
      this.resetState();
   }

   @EventTarget
   public void onTick(EventUpdate event) {
      this.flushPendingSlots();
   }

   private void flushPendingSlots() {
      if (mc.player == null) {
         return;
      }

      for (int i = 0; i < SLOT_PACKETS_PER_TICK && !this.pendingSlots.isEmpty(); i++) {
         int next = this.pendingSlots.poll();
         this.send(new ServerboundSetCarriedItemPacket(next));
         this.lastSentSlot = next;
         this.log("Paced slot switch: " + next + " remaining=" + this.pendingSlots.size());
      }
   }

   private void send(Packet<?> packet) {
      if (mc.getConnection() != null) {
         mc.getConnection().send(packet);
      }
   }

   @EventTarget
   public void onPacket(EventPacket packetEvent) {
      if (mc.player == null || mc.isSingleplayer() && this.onlyRemoteServer.getCurrentValue()) {
         return;
      }

      Packet<?> packet = packetEvent.getPacket();
      if (packet instanceof ClientboundLoginPacket) {
         this.resetState();
         return;
      }

      if (packet instanceof ClientboundPingPacket ping) {
         this.lastPingId = ping.getId();
         this.lastPingAt = System.currentTimeMillis();
         return;
      }

      if (mc.player.isSpectator() || !mc.player.isAlive() || mc.player.isDeadOrDying() || mc.screen instanceof ProgressScreen) {
         this.resetState();
         return;
      }

      if (this.storedClosePacket != null && this.inventoryTimer.delay((double)this.inventoryCloseDelay)) {
         this.send(this.storedClosePacket);
         this.log("InventoryFrequency: Released stored close packet");
         this.storedClosePacket = null;
      }

      if (packet instanceof ClientboundOpenScreenPacket) {
         this.inventoryOpenTime = System.currentTimeMillis();
         this.inventoryOpen = true;
         this.log("Inventory opened at: " + this.inventoryOpenTime);
      }

      if (packet instanceof ClientboundSetHeldSlotPacket carriedPacket) {
         if (this.pendingSlots.isEmpty()) {
            this.lastSentSlot = carriedPacket.slot();
         }

         return;
      }

      if (packet instanceof ServerboundSetCarriedItemPacket carriedItemPacket) {
         int slot = carriedItemPacket.getSlot();
         if (this.badPacketsA.getCurrentValue() && slot == this.lastSentSlot && slot != -1) {
            packetEvent.setCancelled(true);
            this.log("BadPacketsA: Cancelled duplicate slot packet: " + slot);
            return;
         }

         if (this.acaFastSwitch.getCurrentValue()
            && this.lastSentSlot != -1
            && slot != this.lastSentSlot
            && Math.abs(slot - this.lastSentSlot) > 2
            && !this.isWrapAroundSlot(this.lastSentSlot, slot)) {
            this.pendingSlots.clear();
            this.enqueueIntermediateSlots(this.lastSentSlot, slot);
            packetEvent.setCancelled(true);
            this.log("FastSwitch: pacing slot " + this.lastSentSlot + " -> " + slot);
            this.flushPendingSlots();
            return;
         }

         this.lastSentSlot = slot;
         this.log("Processed slot switch: " + this.lastSentSlot + " -> " + slot);
      }

      if (this.grimBadPacketY.getCurrentValue() && packet instanceof ServerboundSetCarriedItemPacket slotPacket) {
         int slotValue = slotPacket.getSlot();
         if (slotValue < 0 || slotValue > 8) {
            int clampedSlot = Math.max(0, Math.min(8, slotValue));
            packetEvent.setPacket(new ServerboundSetCarriedItemPacket(clampedSlot));
            this.log("Grim BadPacketY: Clamped invalid slot from " + slotValue + " to " + clampedSlot);
         }
      }

      if (this.grimBadPacketsD.getCurrentValue() && packet instanceof ServerboundMovePlayerPacket movePacket) {
         if (movePacket.hasRotation()) {
            float pitch = getXRot(movePacket);
            if (!(pitch >= -90.0F && pitch <= 90.0F)) {
               float clamped = clampPitch(pitch);
               setXRot(movePacket, clamped);
               this.log("BadPacketsD: Clamped invalid pitch " + pitch + " -> " + clamped);
            }
         }
      }

      if (this.acaInventoryFrequency.getCurrentValue() && packet instanceof ServerboundContainerClosePacket closePacket) {
         if (this.inventoryOpen) {
            long now = System.currentTimeMillis();
            long openDuration = now - this.inventoryOpenTime;
            if (openDuration <= 150L) {
               packetEvent.setCancelled(true);
               this.storedClosePacket = closePacket;
               this.inventoryCloseDelay = 151L - openDuration;
               this.inventoryTimer.reset();
               this.log("InventoryFrequency: Storing close packet, will send after " + this.inventoryCloseDelay + "ms");
               this.inventoryOpen = false;
               return;
            }

            this.inventoryOpen = false;
            this.log("InventoryFrequency: Allowed close packet after " + openDuration + "ms");
         }
      }

      if (this.themisBlink.getCurrentValue()) {
         this.handleThemisBlink(packet);
      }

      if (this.grimDuplicateRotPlace.getCurrentValue()) {
         if (packet instanceof ServerboundMovePlayerPacket movePacket) {
            if (movePacket.hasRotation()) {
               this.trackPlaceRotation(movePacket);
            }
         } else if (packet instanceof ServerboundUseItemOnPacket && this.rotated) {
            this.lastPlacedYawDiff = this.yawDiff;
            this.lastPlacedPitchDiff = this.pitchDiff;
            this.rotated = false;
         }
      }

      if ((this.acaAimStep.getCurrentValue() || this.acaPerfectRotation.getCurrentValue()) && packet instanceof ServerboundMovePlayerPacket movePacket2) {
         this.applyAimChecks(movePacket2);
      }
   }

   private void handleThemisBlink(Packet<?> packet) {
      boolean isStatusPacket = packet instanceof ServerboundMovePlayerPacket.StatusOnly || packet instanceof ServerboundPongPacket;
      if (isStatusPacket) {
         this.themisBlinkCount++;
      }

      if (this.lastPingId == Integer.MIN_VALUE) {
         return;
      }

      long now = System.currentTimeMillis();
      if (now - this.themisBlinkLastSend <= 200L) {
         return;
      }

      if (now - this.lastPingAt > 2000L) {
         return;
      }

      if (!(packet instanceof ServerboundMovePlayerPacket.StatusOnly)) {
         return;
      }

      this.themisBlinkLastSend = now;
      this.themisBlinkCount = 0;
      this.send(new ServerboundPongPacket(this.lastPingId));
   }

   private void trackPlaceRotation(ServerboundMovePlayerPacket movePacket) {
      float prevYaw = this.currentYaw;
      float prevPitch = this.currentPitch;
      this.currentYaw = getYRot(movePacket);
      this.currentPitch = getXRot(movePacket);
      this.yawDiff = Math.abs(Mth.wrapDegrees(this.currentYaw - prevYaw));
      this.pitchDiff = Math.abs(this.currentPitch - prevPitch);
      this.rotated = true;
      double step = rotationStep();
      if (this.yawDiff > 2.0F && Math.abs(this.yawDiff - this.lastPlacedYawDiff) < 1.0E-4) {
         float newYaw = this.shiftDeltaWholeSteps(this.currentYaw, prevYaw, step);
         setYRot(movePacket, newYaw);
         this.log("DuplicateRotPlace: yaw delta " + this.yawDiff + " -> " + this.currentYaw + "/" + newYaw);
      }

      if (this.pitchDiff > 2.0F && Math.abs(this.pitchDiff - this.lastPlacedPitchDiff) < 1.0E-4) {
         float newPitch = clampPitch(this.shiftDeltaWholeSteps(this.currentPitch, prevPitch, step));
         setXRot(movePacket, newPitch);
         this.log("DuplicateRotPlace: pitch delta " + this.pitchDiff + " -> " + this.currentPitch + "/" + newPitch);
      }

      if (this.sawRotationPacket && this.yawDiff > 1.0E-5F && Math.abs(this.yawDiff - this.lastPlacedYawDiff) < 1.0E-4) {
         float newYaw = this.shiftDeltaWholeSteps(this.currentYaw, prevYaw, step);
         setYRot(movePacket, newYaw);
         this.currentYaw = newYaw;
         this.log("DuplicateRotPlace: nudged repeated yaw delta to " + newYaw);
      }

      this.sawRotationPacket = true;
   }

   private float shiftDeltaWholeSteps(float current, float previous, double step) {
      if (step <= 0.0) {
         return current;
      }

      double delta = Mth.wrapDegrees(current - previous);
      long cells = Math.round(delta / step);
      long shifted = cells + (delta >= 0.0 ? 1L : -1L);
      return (float)(previous + shifted * step);
   }

   private void applyAimChecks(ServerboundMovePlayerPacket movePacket) {
      float yawAim = getYRot(movePacket);
      float pitchAim = getXRot(movePacket);
      boolean modified = false;
      if (this.acaAimStep.getCurrentValue() && this.isAimStepRotation(yawAim, pitchAim)) {
         float[] fixed = this.applyAimStep(yawAim, pitchAim);
         yawAim = fixed[0];
         pitchAim = fixed[1];
         modified = true;
      }

      if (this.acaPerfectRotation.getCurrentValue()) {
         float[] fixed = this.applyPerfectRotation(yawAim, pitchAim);
         if (fixed[0] != yawAim || fixed[1] != pitchAim) {
            yawAim = fixed[0];
            pitchAim = fixed[1];
            modified = true;
            this.log("PerfectRotation: Modified rotation");
         }
      }

      if (modified) {
         setYRot(movePacket, yawAim);
         setXRot(movePacket, clampPitch(pitchAim));
      }

      this.lastYaw = getYRot(movePacket);
      this.lastPitch = getXRot(movePacket);
      this.hasRotationHistory = true;
   }

   private boolean isAimStepRotation(float yaw, float pitch) {
      if (!this.hasRotationHistory) {
         return false;
      }

      double yawDelta = Math.abs(Mth.wrapDegrees(yaw - this.lastYaw));
      double pitchDelta = Math.abs(pitch - this.lastPitch);
      boolean yawStuck = yawDelta < 1.0E-5 && pitchDelta > 1.0;
      boolean pitchStuck = pitchDelta < 1.0E-5 && yawDelta > 1.0;
      return yawStuck || pitchStuck;
   }

   private float[] applyAimStep(float yaw, float pitch) {
      double yawDelta = Math.abs(Mth.wrapDegrees(yaw - this.lastYaw));
      double pitchDelta = Math.abs(pitch - this.lastPitch);
      double step = rotationStep();
      float newYaw = yaw;
      float newPitch = pitch;
      if (yawDelta < 1.0E-5 && pitchDelta > 1.0) {
         newYaw = this.shiftDeltaWholeSteps(yaw, this.lastYaw, step);
      }

      if (pitchDelta < 1.0E-5 && yawDelta > 1.0) {
         newPitch = this.shiftDeltaWholeSteps(pitch, this.lastPitch, step);
      }

      return new float[]{newYaw, newPitch};
   }

   private float[] applyPerfectRotation(float yaw, float pitch) {
      if (!this.hasRotationHistory) {
         return new float[]{yaw, pitch};
      }

      double step = rotationStep();
      double yawDelta = Math.abs(Mth.wrapDegrees(yaw - this.lastYaw));
      double pitchDelta = Math.abs(pitch - this.lastPitch);
      float newYaw = yaw;
      float newPitch = pitch;
      if (!this.isNearZeroOrMultiple(yawDelta) && this.isKnownRotationStep(yawDelta)) {
         newYaw = this.snapOffKnownStep(yaw, this.lastYaw, step);
      }

      if (!this.isNearZeroOrMultiple(pitchDelta) && this.isKnownRotationStep(pitchDelta)) {
         newPitch = clampPitch(this.snapOffKnownStep(pitch, this.lastPitch, step));
      }

      return new float[]{newYaw, newPitch};
   }

   private static double rotationStep() {
      return RotationSmoother.sensitivityStep();
   }

   private float snapOffKnownStep(float current, float previous, double step) {
      if (step <= 0.0) {
         return current;
      }

      long cell = Math.round((current - previous) / step);

      for (long offset = 1L; offset <= 4L; offset++) {
         long down = cell - offset;
         if (!this.isKnownRotationStep(Math.abs(down * step))) {
            return (float)(previous + down * step);
         }

         long up = cell + offset;
         if (!this.isKnownRotationStep(Math.abs(up * step))) {
            return (float)(previous + up * step);
         }
      }

      return current;
   }

   private boolean isNearZeroOrMultiple(double value) {
      return Math.abs(value) <= 1.0E-10 || this.isMultipleOf(360.0, value);
   }

   private boolean isKnownRotationStep(double value) {
      if (Double.isInfinite(value) || Double.isNaN(value)) {
         return false;
      }

      for (double step : perfectRotSteps) {
         if (this.isMultipleOf(step, value)) {
            return true;
         }
      }

      return false;
   }

   private boolean isMultipleOf(double base, double value) {
      if (base == 0.0) {
         return Math.abs(value) <= 1.0E-10;
      }

      double ratio = value / base;
      return Math.abs(ratio - (double)Math.round(ratio)) <= 1.0E-10;
   }

   private void enqueueIntermediateSlots(int fromSlot, int toSlot) {
      int step = fromSlot > toSlot ? -1 : 1;

      for (int slot = fromSlot + step; slot != toSlot; slot += step) {
         if (slot >= 0 && slot <= 8) {
            if (this.pendingSlots.size() >= MAX_PENDING_SLOTS) {
               break;
            }

            this.pendingSlots.addLast(slot);
         }
      }

      if (this.pendingSlots.size() < MAX_PENDING_SLOTS) {
         this.pendingSlots.addLast(toSlot);
      }

      this.log("FastSwitch: queued " + this.pendingSlots.size() + " slot packets");
   }

   private boolean isWrapAroundSlot(int fromSlot, int toSlot) {
      return fromSlot == 0 && toSlot == 8 || fromSlot == 8 && toSlot == 0;
   }
}
