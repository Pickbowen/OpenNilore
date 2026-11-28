package tech.nilore.modules.impl.misc;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventPacket;
import tech.nilore.events.impl.EventUpdate;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.move.Scaffold;
import tech.nilore.utils.NetworkUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.FloatValue;

@ModuleInfo(
   name = "NoFall",
   description = "Prevents fall damage",
   category = Category.MISC
)
public class NoFall extends Module {
   public static NoFall INSTANCE;
   private static final int GROUND_CANCEL_TICKS = 3;
   private static final int BOOST_TIMEOUT_TICKS = 20;
   private static final double LANDING_LIFT = 0.001;
   public boolean jumpLandingBoost = false;
   public boolean boostActive = false;
   private final FloatValue fallDistanceSetting = ValueBuilder.create(this, "Fall Distance")
      .setDefaultFloatValue(3.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(10.0F)
      .setFloatStep(0.5F)
      .build()
      .getFloatValue();
   private boolean fallDistanceReached = false;
   private boolean sentFlyPacket = false;
   private int jumpTicks = 0;
   private boolean jumpRestorePending = false;
   private int suppressGroundTicks = 0;
   private int boostTicks = 0;

   public NoFall() {
      INSTANCE = this;
   }

   @Override
   public void onEnable() {
      this.reset();
   }

   @Override
   public void onDisable() {
      this.reset();
   }

   private void reset() {
      this.fallDistanceReached = false;
      this.sentFlyPacket = false;
      this.jumpLandingBoost = false;
      this.boostActive = false;
      this.jumpTicks = 0;
      this.jumpRestorePending = false;
      this.suppressGroundTicks = 0;
      this.boostTicks = 0;
   }

   @EventTarget(0)
   public void onMotion(EventMotion event) {
      if (mc.player == null || mc.isSingleplayer()) {
         return;
      }

      if (mc.player.onClimbable()) {
         this.fallDistanceReached = false;
         return;
      }

      if (!mc.player.onGround()) {
         if (mc.player.fallDistance >= this.fallDistanceSetting.getCurrentValue()) {
            this.fallDistanceReached = true;
         } else if (!this.boostActive) {
            this.sentFlyPacket = false;
         }

         return;
      }

      if (this.fallDistanceReached) {
         this.fallDistanceReached = false;
         if (!this.sentFlyPacket) {
            this.sentFlyPacket = true;
            this.boostActive = true;
            NetworkUtils.sendPacketNoEvent(
               new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING)
            );
            mc.player.setPos(mc.player.getX(), mc.player.getY() + LANDING_LIFT, mc.player.getZ());
            this.suppressGroundTicks = GROUND_CANCEL_TICKS;
            this.boostTicks = BOOST_TIMEOUT_TICKS;
            this.jumpTicks = 1;
            this.jumpRestorePending = true;
         }
      }
   }

   @EventTarget
   public void onPacketSend(EventPacket packetEvent) {
      if (mc.player == null || packetEvent.getType() != EventType.SEND || this.suppressGroundTicks <= 0) {
         return;
      }

      if (packetEvent.getPacket() instanceof ServerboundMovePlayerPacket movePacket && movePacket.isOnGround()) {
         packetEvent.setCancelled(true);
      }
   }

   @EventTarget
   public void onGameTick(EventUpdate event) {
      if (mc.player == null || mc.options == null || mc.getWindow() == null) {
         return;
      }

      if (this.suppressGroundTicks > 0) {
         this.suppressGroundTicks--;
      }

      if (this.boostTicks > 0 && --this.boostTicks == 0) {
         this.boostActive = false;
         this.sentFlyPacket = false;
      }

      if (this.jumpTicks > 0) {
         this.jumpTicks--;
         if (this.scaffoldActive()) {
            this.jumpTicks = 0;
            return;
         }

         mc.options.keyJump.setDown(true);
         return;
      }

      if (this.jumpRestorePending) {
         this.jumpRestorePending = false;
         mc.options.keyJump.setDown(InputConstants.isKeyDown(mc.getWindow(), mc.options.keyJump.getKey().getValue()));
      }
   }

   private boolean scaffoldActive() {
      for (Module module : Nilore.getInstance().getModuleManager().getModules()) {
         if (module instanceof Scaffold && module.isEnabled()) {
            return true;
         }
      }

      return false;
   }

   @EventTarget
   public void onPacket(EventPacket packetEvent) {
      if (mc.player == null) {
         return;
      }

      if (this.sentFlyPacket && packetEvent.getPacket() instanceof ClientboundPlayerPositionPacket) {
         mc.player.setPos(mc.player.getX(), mc.player.getY() + 1.0E-9, mc.player.getZ());
         this.sentFlyPacket = false;
         this.boostActive = false;
         this.boostTicks = 0;
      }
   }
}
