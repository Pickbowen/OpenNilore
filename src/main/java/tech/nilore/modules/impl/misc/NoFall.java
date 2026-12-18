package tech.nilore.modules.impl.misc;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventClientWorld;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventPacket;
import tech.nilore.events.impl.EventServerPacket;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.PacketUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.FloatValue;

@ModuleInfo(
   name = "NoFall",
   description = "Prevents fall damage",
   category = Category.MISC
)
public class NoFall extends Module {
   private static final double POSITION_EPSILON = 1.0E-8;
   private static final int MAX_STATE_TICKS = 40;
   private static final int POSITION_REMINDER = 20;
   public final FloatValue fallDistance = ValueBuilder.create(this, "Fall Distance")
      .setDefaultFloatValue(3.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(15.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   private LocalPlayer trackedPlayer;
   private volatile NoFall.Mode state = NoFall.Mode.IDLE;
   private int stateTicks;
   private int correctionId;
   private boolean forcePositionUpdate;

   @Override
   public void onEnable() {
      this.performActionImpl();
   }

   @Override
   public void onDisable() {
      if (mc.player != null && mc.player == this.trackedPlayer && (this.isValidEx() || this.forcePositionUpdate)) {
         setPositionReminder(mc.player, POSITION_REMINDER);
      }

      this.performActionImpl();
   }

   private static void setPositionReminder(LocalPlayer player, int ticks) {
      try {
         Access.set(player, "positionReminder", ticks);
      } catch (Exception ignored) {
      }
   }

   public boolean isValidEx() {
      NoFall.Mode state2 = this.state;
      return state2 == NoFall.Mode.WAIT_CORRECTION || state2 == NoFall.Mode.WAIT_CONFIRM || state2 == NoFall.Mode.REPLACE_POSITION;
   }

   @EventTarget
   public void onClientWorld(EventClientWorld event) {
      this.performActionImpl();
   }

   @EventTarget
   public void onMotion(EventMotion event) {
      if (event.getType() != EventType.PRE) {
         return;
      }

      LocalPlayer player = mc.player;
      if (player != null && mc.level != null && player.isAlive()) {
         if (player != this.trackedPlayer) {
            this.performActionImpl();
            this.trackedPlayer = player;
         }

         if (this.forcePositionUpdate) {
            setPositionReminder(player, POSITION_REMINDER);
            this.forcePositionUpdate = false;
         }

         if (this.isValidEx()) {
            if (++this.stateTicks > MAX_STATE_TICKS) {
               setPositionReminder(player, POSITION_REMINDER);
               this.performActionAlt();
            }
         } else if (isValid(player) && this.isValidFall(player)) {
            if (this.state == NoFall.Mode.IDLE) {
               this.state = NoFall.Mode.WAIT_CONTACT;
            }
         } else {
            if (this.state == NoFall.Mode.WAIT_CONTACT) {
               this.performActionAlt();
            }
         }
      } else {
         this.performActionImpl();
      }
   }

   @EventTarget
   public void onServerPacket(EventServerPacket event) {
      if (event.getPacket() instanceof ClientboundPlayerPositionPacket positionPacket) {
         LocalPlayer player = mc.player;
         mc.execute(() -> {
            if (this.isEnabled()
               && player != null
               && player == mc.player
               && player == this.trackedPlayer
               && mc.getConnection() != null
               && this.isValidEx()) {
               this.correctionId = positionPacket.id();
               this.stateTicks = 0;
               this.state = NoFall.Mode.WAIT_CONFIRM;
            }
         });
      }
   }

   @EventTarget
   public void onPacket(EventPacket event) {
      if (event.getType() != EventType.SEND) {
         return;
      }

      LocalPlayer player = mc.player;
      if (player == null || player != this.trackedPlayer || mc.level == null || mc.getConnection() == null) {
         this.performActionImpl();
         return;
      }

      if (!mc.getConnection().getConnection().isConnected()) {
         return;
      }

      if (event.getPacket() instanceof ServerboundMovePlayerPacket movePacket) {
         if (this.state == NoFall.Mode.WAIT_CONTACT && movePacket.isOnGround()) {
            this.performAction(event, player);
         } else if (this.state == NoFall.Mode.REPLACE_POSITION && movePacket instanceof ServerboundMovePlayerPacket.PosRot) {
            this.performAction(event, movePacket, player);
         } else if (this.isValidEx()) {
            event.setCancelled(true);
         }
      } else if (this.state == NoFall.Mode.WAIT_CONFIRM
         && event.getPacket() instanceof ServerboundAcceptTeleportationPacket teleportPacket
         && teleportPacket.getId() == this.correctionId) {
         try {
            PacketUtils.sendPacket(teleportPacket);
            event.setCancelled(true);
            this.stateTicks = 0;
            this.state = NoFall.Mode.REPLACE_POSITION;
         } catch (RuntimeException e) {
            this.performActionAlt();
            throw e;
         }
      }
   }

   private void performAction(EventPacket event, LocalPlayer player) {
      if (LivingEntity.canGlideUsing(player.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST)) {
         this.performActionAlt();
      } else {
         this.state = NoFall.Mode.WAIT_CORRECTION;
         this.stateTicks = 0;

         try {
            PacketUtils.sendPacket(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
            event.setCancelled(true);
         } catch (RuntimeException e) {
            this.performActionAlt();
            throw e;
         }
      }
   }

   private void performAction(EventPacket event, ServerboundMovePlayerPacket movePacket, LocalPlayer player) {
      double x = movePacket.getX(player.getX());
      double y = movePacket.getY(player.getY()) + POSITION_EPSILON;
      double z = movePacket.getZ(player.getZ());
      ServerboundMovePlayerPacket.PosRot full = new ServerboundMovePlayerPacket.PosRot(
         x, y, z, movePacket.getYRot(player.getYRot()), movePacket.getXRot(player.getXRot()), false, false
      );

      try {
         PacketUtils.sendPacket(full);
         event.setCancelled(true);
         player.setPos(x, y, z);
         player.setOnGround(false);
         player.horizontalCollision = false;
         player.minorHorizontalCollision = false;
         player.verticalCollision = false;
         player.verticalCollisionBelow = false;
         player.resetFallDistance();
         this.forcePositionUpdate = true;
      } finally {
         this.performActionAlt();
      }
   }

   private static boolean isValid(LocalPlayer player) {
      return !player.onGround()
         && !player.isPassenger()
         && !player.getAbilities().mayfly
         && !player.getAbilities().flying
         && !player.isFallFlying()
         && !player.isInWater()
         && !player.isInLava()
         && !player.onClimbable()
         && player.getDeltaMovement().y < 0.0;
   }

   private boolean isValidFall(LocalPlayer player) {
      if (player.getType().is(EntityTypeTags.FALL_DAMAGE_IMMUNE)) {
         return false;
      }

      float distance = (float)(player.fallDistance + Math.max(0.0, -player.getDeltaMovement().y));
      if (distance < this.fallDistance.getCurrentValue()) {
         return false;
      }

      float remaining = distance - (float)player.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
      return Math.ceil(remaining * player.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER)) > 0.0;
   }

   private void performActionAlt() {
      this.state = NoFall.Mode.IDLE;
      this.stateTicks = 0;
      this.correctionId = 0;
   }

   private void performActionImpl() {
      this.trackedPlayer = null;
      this.forcePositionUpdate = false;
      this.performActionAlt();
   }

   private enum Mode {
      IDLE,
      WAIT_CONTACT,
      WAIT_CORRECTION,
      WAIT_CONFIRM,
      REPLACE_POSITION
   }
}
