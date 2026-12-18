package tech.nilore.modules.impl.misc;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundContainerSlotStateChangedPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.ClickType;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.api.types.Priority;
import tech.nilore.events.impl.EventGlobalPacket;
import tech.nilore.events.impl.EventRespawn;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.ChatUtils;
import tech.nilore.utils.NetworkUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;

@ModuleInfo(
   name = "Disabler",
   description = "Bypasses anti-cheat checks",
   category = Category.MISC
)
public class Disabler extends Module {
   private final BooleanValue badPacketsA = ValueBuilder.create(this, "Grim BadPacketsA").setDefaultBooleanValue(true).build().getBooleanValue();
   private final BooleanValue badPacketsB = ValueBuilder.create(this, "Grim BadPacketsB").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue badPacketsD = ValueBuilder.create(this, "Grim BadPacketsD").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue badPacketsF = ValueBuilder.create(this, "Grim BadPacketsF").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue badPacketsP = ValueBuilder.create(this, "Grim BadPacketsP").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue badPacketsW = ValueBuilder.create(this, "Grim BadPacketsW").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue badPacketsY = ValueBuilder.create(this, "Grim BadPacketsY").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue inventory = ValueBuilder.create(this, "Grim Inventory Sprint").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue duplicateLook = ValueBuilder.create(this, "Grim Duplicate Look").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue fastSwitch = ValueBuilder.create(this, "ACA Fast Switch").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue aimStep = ValueBuilder.create(this, "ACA Aim Step").setDefaultBooleanValue(true).build().getBooleanValue();
   private final BooleanValue equalRotation = ValueBuilder.create(this, "ACA Equal Rotation").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue perfectRotation = ValueBuilder.create(this, "ACA Perfect Rotation").setDefaultBooleanValue(true).build().getBooleanValue();
   private final BooleanValue loggingLag = ValueBuilder.create(this, "Log Corrections").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue grimPost = ValueBuilder.create(this, "Grim Post").setDefaultBooleanValue(false).build().getBooleanValue();
   private final BooleanValue showLogging = ValueBuilder.create(this, "Show Logging").setDefaultBooleanValue(true).build().getBooleanValue();

   private static final List<Packet<?>> delayed = new CopyOnWriteArrayList<>();

   /**
    * Reference {@code activeData}: true while a movement packet must not be rewritten.
    *
    * <p>Southside opens it for the duration of one {@code useItem}/{@code useItemOn} call. In this
    * client the tick's movement packet is written after that call (handleKeybinds runs before
    * {@code LocalPlayer.sendPosition}), so the window has to stay open until the packet has left —
    * otherwise `ACA Perfect Rotation` and `ACA Aim Step` still rewrite it and the interaction packet
    * ends up announcing a different angle than the tick packet (Grim {@code BadPacketsJ}).</p>
    */
   private static boolean activeData;
   private static boolean pendingCloseInteract;

   private boolean sprintState;
   private boolean perfectInitialized;
   private boolean rotationInitialized;
   private boolean teleportRotationPending;
   private int previousSelectedSlot;
   private int lastSelectedSlot = -1;
   private float lastYaw;
   private float lastPitch;
   private float factor;

   @Override
   public void onEnable() {
      this.perfectInitialized = false;
      this.rotationInitialized = false;
      this.teleportRotationPending = false;
      this.lastSelectedSlot = -1;
   }

   @Override
   public void onDisable() {
      this.perfectInitialized = false;
      this.rotationInitialized = false;
      this.teleportRotationPending = false;
      this.lastSelectedSlot = -1;
   }

   @EventTarget
   public void onRespawn(EventRespawn event) {
      this.perfectInitialized = false;
      this.rotationInitialized = false;
      this.teleportRotationPending = false;
      this.lastSelectedSlot = -1;
      this.previousSelectedSlot = 0;
      this.sprintState = false;
      this.lastYaw = 0.0F;
      this.lastPitch = 0.0F;
      this.factor = 0.0F;
   }

   /** Keeps a yaw packet continuous with the last angle the server acknowledged. */
   public static void resetSprintState() {
      try {
         Module module = Nilore.getInstance().getModuleManager().getModule(Disabler.class);
         if (module instanceof Disabler disabler) {
            disabler.sprintState = false;
         }
      } catch (RuntimeException ignored) {
      }
   }

   public static float normalizeYawDiff(float yaw, float previousYaw) {
      float diff = yaw - previousYaw;
      while (diff > 180.0F) {
         yaw -= 360.0F;
         diff = yaw - previousYaw;
      }

      while (diff < -180.0F) {
         yaw += 360.0F;
         diff = yaw - previousYaw;
      }

      return yaw;
   }

   public static boolean shouldDelay(Packet<?> packet) {
      if (mc.player == null || mc.screen instanceof LevelLoadingScreen || mc.screen instanceof DeathScreen) {
         return false;
      }

      Module module = Nilore.getInstance().getModuleManager().getModule(Disabler.class);
      if (!(module instanceof Disabler disabler) || !disabler.isEnabled() || !disabler.grimPost.getCurrentValue()) {
         return false;
      }

      mc.execute(() -> delayed.add(packet));
      return true;
   }

   public static void flush() {
      if (delayed.isEmpty()) {
         return;
      }

      ClientPacketListener listener = mc.getConnection();
      if (listener == null) {
         delayed.clear();
         return;
      }

      for (Packet<?> packet : delayed) {
         try {
            ((Packet)packet).handle(listener);
         } catch (Throwable throwable) {
            throwable.printStackTrace();
         }
      }

      delayed.clear();
   }

   // Last in the send dispatch: every other handler that rewrites an outgoing packet has run by now,
   // so the correction below is what actually leaves the client.
   @EventTarget(Priority.LOWEST)
   public void onPacket(EventGlobalPacket event) {
      if (mc.player == null || mc.getConnection() == null || event.isCancelled()) {
         return;
      }

      Packet<?> packet = event.getPacket();
      if (event.getType() == EventType.RECEIVE) {
         if (this.loggingLag.getCurrentValue() && packet instanceof net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket position) {
            PositionMoveRotation change = position.change();
            Vec3 pos = change.position();
            Vec3 motion = change.deltaMovement();
            ChatUtils.addChatMessage(String.format(
               "§fPos §7%.1f %.1f %.1f §7| §fVel §7%.2f %.2f %.2f §7| §fYaw §7%.1f §fPitch §7%.1f",
               pos.x, pos.y, pos.z, motion.x, motion.y, motion.z, change.yRot(), change.xRot()));
         }

         if (packet instanceof ClientboundSetHeldSlotPacket held
            && (this.badPacketsA.getCurrentValue() || this.fastSwitch.getCurrentValue())) {
            this.lastSelectedSlot = held.slot();
         }

         return;
      }

      if (packet instanceof ServerboundAcceptTeleportationPacket) {
         this.teleportRotationPending = true;
         return;
      }

      if (packet instanceof ServerboundMovePlayerPacket move) {
         // Reference parity: the movement packet is skipped entirely (no pitch rule, no nudges, no
         // grid snapping) while an interaction window is open.
         if (this.grimPost.getCurrentValue() || activeData) {
            return;
         }

         if (!move.hasRotation()) {
            return;
         }

         if (!this.rotationInitialized) {
            this.trackRotation(move);
            return;
         }

         boolean teleporting = this.teleportRotationPending;
         this.adjustPerfectRotation(move);
         if (teleporting) {
            this.trackRotation(move);
            return;
         }
         this.adjustRotation(move, event);
         return;
      }

      if (packet instanceof ServerboundSetCarriedItemPacket carried) {
         this.handleSelectedSlot(carried, event);
         return;
      }

      if (packet instanceof ServerboundInteractPacket interact) {
         this.handleInteract(interact, event);
         return;
      }

      if (packet instanceof ServerboundPlayerCommandPacket command) {
         this.handleSprintCommand(command, event);
         return;
      }

      if (packet instanceof ServerboundContainerClickPacket click
         && this.badPacketsP.getCurrentValue()
         && !validClickButton(click.clickType(), click.buttonNum())) {
         this.cancel(event, "BadPacketsP");
         return;
      }

      if (packet instanceof ServerboundContainerSlotStateChangedPacket slot
         && this.badPacketsY.getCurrentValue()
         && (slot.slotId() < 0 || slot.slotId() > 8)) {
         this.cancel(event, "BadPacketsY");
         return;
      }

      if (this.inventory.getCurrentValue()) {
         this.handleInventory(packet, event);
      }
   }

   private void adjustRotation(ServerboundMovePlayerPacket move, EventGlobalPacket event) {
      float yaw = (Float)Access.get(move, "yRot");
      float pitch = (Float)Access.get(move, "xRot");

      if (this.badPacketsD.getCurrentValue() && (pitch > 90.0F || pitch < -90.0F)) {
         this.cancel(event, "BadPacketsD");
         return;
      }

      if (this.aimStep.getCurrentValue()) {
         // The check is "one axis moved, the other stayed still": that isolated step is what the
         // server flags, so the still axis gets a sub-visual nudge instead of the step being removed.
         double yawDelta = Math.abs(wrap(this.factor - yaw));
         double pitchDelta = Math.abs(this.lastPitch - pitch);
         if (yawDelta < 1.0E-5 && pitchDelta > 1.0) {
            Access.set(move, "yRot", yaw + 1.0E-4F);
            this.log("AimStep");
         } else if (pitchDelta < 1.0E-5 && yawDelta > 1.0) {
            // Yaw moved on its own. The still axis gets a sub-visual nudge so the packet never carries
            // an exact zero delta; re-sending the packet instead adds a duplicate position packet and
            // reads as a timer.
            float nudge = 1.0E-4F;
            Access.set(move, "xRot", pitch + (pitch + nudge > 90.0F ? -nudge : nudge));
            this.log("AimStep");
         }
      }

      if (this.equalRotation.getCurrentValue() && this.lastYaw - yaw == 0.0F && this.lastPitch - pitch == 0.0F) {
         Access.set(move, "yRot", yaw + 0.001F);
         Access.set(move, "xRot", pitch + (pitch == 90.0F ? -1.0E-4F : 1.0E-4F));
         this.log("Equal Rotation");
      }

      if (this.duplicateLook.getCurrentValue() && yaw == this.lastYaw && pitch == this.lastPitch && yaw != 0.0F) {
         Access.set(move, "yRot", yaw + ThreadLocalRandom.current().nextFloat(1.0E-4F, 0.001F));
      }

      this.trackRotation(move);
   }

   /** Records the angle that actually left the client, unchanged. */
   private void trackRotation(ServerboundMovePlayerPacket move) {
      this.rotationInitialized = true;
      if (move.hasRotation()) {
         this.lastPitch = (Float)Access.get(move, "xRot");
         this.factor = (Float)Access.get(move, "yRot");
      }

      this.lastYaw = (Float)Access.get(move, "yRot");
   }

   /** Reference {@code postDelayPackets(boolean)}: opens/closes the interaction window. */
   public static void postDelayPackets(boolean flag) {
      activeData = flag;
      if (!flag) {
         pendingCloseInteract = false;
      }
   }

   /**
    * Closes the window at the end of the tick instead of at the end of the interaction call: the
    * tick's movement packet is written later than the interaction, and it is that packet the server
    * compares against.
    */
   public static void requestCloseInteractWindow() {
      pendingCloseInteract = true;
   }

   /** Called right after the movement packet of the tick has been sent. */
   public static void closeInteractWindow() {
      if (!pendingCloseInteract) {
         return;
      }
      pendingCloseInteract = false;
      activeData = false;
      tech.nilore.utils.ItemUseDispatcher.clearInteractRotation();
   }

   /** Tick-head safety net: a tick without a movement packet must not leak the window. */
   public static void forceCloseInteractWindow() {
      pendingCloseInteract = false;
      activeData = false;
      tech.nilore.utils.ItemUseDispatcher.clearInteractRotation();
   }

   public static boolean isInteractWindowOpen() {
      return activeData;
   }

   private void adjustPerfectRotation(ServerboundMovePlayerPacket move) {
      boolean teleporting = this.teleportRotationPending;
      this.teleportRotationPending = false;
      if (!this.perfectInitialized) {
         this.perfectInitialized = true;
         return;
      }

      if (!this.perfectRotation.getCurrentValue() || teleporting) {
         return;
      }

      float yaw = (Float)Access.get(move, "yRot");
      float pitch = (Float)Access.get(move, "xRot");
      if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) {
         return;
      }

      float fixedYaw = roundToStep(yaw, this.factor, true);
      float fixedPitch = roundToStep(pitch, this.lastPitch, false);
      if (fixedYaw != yaw || fixedPitch != pitch) {
         Access.set(move, "yRot", fixedYaw);
         Access.set(move, "xRot", fixedPitch);
         this.log("Perfect Rotation");
      }
   }

   private static float roundToStep(float value, float previous, boolean yaw) {
      if (!yaw && (value < -90.0F || value > 90.0F)) {
         return value;
      }

      float current = yaw ? Mth.wrapDegrees(value) : value;
      float before = yaw ? Mth.wrapDegrees(previous) : previous;
      double delta = (double)current - (double)before;
      double distance = Math.abs(yaw ? Mth.wrapDegrees((float)delta) : delta);
      if (distance <= 1.0E-10 || !isExactMultiple(distance, 0.1) && !isExactMultiple(distance, 0.25)) {
         return value;
      }

      float adjust = Math.max(1.0E-4F, Math.ulp(value));
      if (adjust >= 0.25F) {
         return value;
      }

      float fixed = value + adjust;
      if (!yaw && fixed > 90.0F) {
         fixed = value - adjust;
      }

      return fixed;
   }

   private static boolean isExactMultiple(double value, double step) {
      double ratio = value / step;
      return Math.abs(ratio - Math.rint(ratio)) <= 1.0E-10;
   }

   private static float wrap(float value) {
      while (value > 180.0F) {
         value -= 360.0F;
      }

      while (value < -180.0F) {
         value += 360.0F;
      }

      return value;
   }

   private void handleSelectedSlot(ServerboundSetCarriedItemPacket carried, EventGlobalPacket event) {
      int slot = carried.getSlot();
      if (this.badPacketsA.getCurrentValue() || this.fastSwitch.getCurrentValue()) {
         if (this.lastSelectedSlot == slot && !this.fastSwitch.getCurrentValue()) {
            this.log("BadPacketsA");
            event.setCancelled(true);
            return;
         }

         this.lastSelectedSlot = slot;
      }

      if (this.fastSwitch.getCurrentValue()) {
         this.lastSelectedSlot = this.previousSelectedSlot;
         this.previousSelectedSlot = slot;
         if (this.lastSelectedSlot != slot
            && (this.lastSelectedSlot != 0 || slot != 8)
            && (this.lastSelectedSlot != 8 || slot != 0)) {
            event.setCancelled(true);
            int direction = Integer.compare(slot, this.lastSelectedSlot);

            for (int i = this.lastSelectedSlot + direction; i != slot; i += direction) {
               NetworkUtils.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(i));
            }

            this.log("Fast Switch");
            NetworkUtils.sendPacketNoEvent(carried);
         }
      }
   }

   private void handleInteract(ServerboundInteractPacket interact, EventGlobalPacket event) {
      int entityId = (Integer)Access.get(interact, "entityId");
      if (this.badPacketsB.getCurrentValue() && entityId == mc.player.getId()) {
         this.cancel(event, "BadPacketsB");
         return;
      }

      if (this.badPacketsW.getCurrentValue() && mc.level != null && mc.level.getEntity(entityId) == null) {
         this.cancel(event, "BadPacketsW");
      }
   }

   private void handleSprintCommand(ServerboundPlayerCommandPacket command, EventGlobalPacket event) {
      ServerboundPlayerCommandPacket.Action action = command.getAction();
      if (action != ServerboundPlayerCommandPacket.Action.START_SPRINTING
         && action != ServerboundPlayerCommandPacket.Action.STOP_SPRINTING) {
         return;
      }

      boolean sprinting = action == ServerboundPlayerCommandPacket.Action.START_SPRINTING;
      if (this.badPacketsF.getCurrentValue()) {
         if (this.sprintState == sprinting) {
            this.cancel(event, sprinting ? "BadPacketsF (start)" : "BadPacketsF (stop)");
            return;
         }
      }

      this.sprintState = sprinting;
   }

   private void handleInventory(Packet<?> packet, EventGlobalPacket event) {
      int containerId = mc.player.inventoryMenu.containerId;
      boolean click = packet instanceof ServerboundContainerClickPacket clickPacket && clickPacket.containerId() == containerId;
      boolean close = packet instanceof ServerboundContainerClosePacket closePacket && closePacket.getContainerId() == containerId;
      if (!click && !close) {
         return;
      }

      boolean wasSprinting = (Boolean)Access.get(mc.player, "wasSprinting");
      event.setCancelled(true);
      if (wasSprinting) {
         NetworkUtils.sendPacketNoEvent(
            new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
      }

      NetworkUtils.sendPacketNoEvent(packet);
      if (wasSprinting && mc.player.isSprinting()) {
         NetworkUtils.sendPacketNoEvent(
            new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
      }
   }

   private static boolean validClickButton(ClickType type, int button) {
      return switch (type) {
         case PICKUP, QUICK_MOVE, CLONE -> button >= 0 && button <= 2;
         case SWAP -> button >= 0 && button <= 8 || button == 40;
         case THROW -> button == 0 || button == 1;
         case QUICK_CRAFT -> button >= 0 && button <= 10 && button != 3 && button != 7;
         case PICKUP_ALL -> button == 0;
      };
   }

   private void cancel(EventGlobalPacket event, String text) {
      this.log(text);
      event.setCancelled(true);
   }

   private void log(String text) {
      if (this.showLogging.getCurrentValue()) {
         ChatUtils.addChatMessage("§7" + text + " detected!");
      }
   }
}
