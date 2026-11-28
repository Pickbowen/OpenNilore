package tech.nilore.modules.impl.combat;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventHandlePacket;
import tech.nilore.events.impl.EventPositionItem;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.events.impl.EventRespawn;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.events.impl.EventSprint;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.move.NoSlow;
import tech.nilore.utils.ChatUtils;
import tech.nilore.utils.CpsManager;
import tech.nilore.utils.PacketUtils;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.SmoothAnimationTimer;
import tech.nilore.utils.Vector2f;
import tech.nilore.utils.network.ServerPacketManager;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;
import tech.nilore.utils.rotation.RotationUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;
import com.mojang.blaze3d.platform.InputConstants;
import java.awt.Color;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

@ModuleInfo(
   name = "Velocity",
   description = "Reduce KnockBack",
   category = Category.COMBAT
)
public class Velocity extends Module {
   public static Velocity INSTANCE;

   public static boolean gotKB;
   public static int attack;

   public final BooleanValue debugHud = ValueBuilder.create(this, "Delay HUD").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue debug = ValueBuilder.create(this, "Debug").setDefaultBooleanValue(false).build().getBooleanValue();
   public final ModeValue mode = ValueBuilder.create(this, "Mode")
      .setModes("NoXZ", "JumpReset")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();
   public final BooleanValue fireballCooldown = ValueBuilder.create(this, "Fireball Cooldown").setDefaultBooleanValue(true).build().getBooleanValue();
   public final FloatValue maxDelay = ValueBuilder.create(this, "Max Delay")
      .setDefaultFloatValue(20.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(5.0F)
      .setMaxFloatValue(40.0F)
      .build()
      .getFloatValue();
   public final FloatValue targetMotion = ValueBuilder.create(this, "Target Motion")
      .setDefaultFloatValue(0.15F)
      .setFloatStep(0.05F)
      .setMinFloatValue(0.05F)
      .setMaxFloatValue(0.5F)
      .build()
      .getFloatValue();
   public final BooleanValue multiTargetFix = ValueBuilder.create(this, "Multi Target").setDefaultBooleanValue(true).build().getBooleanValue();
   public final FloatValue releaseDistance = ValueBuilder.create(this, "Release Distance")
      .setDefaultFloatValue(1.6F)
      .setFloatStep(0.1F)
      .setMinFloatValue(0.1F)
      .setMaxFloatValue(3.0F)
      .build()
      .getFloatValue();

   private int coolDownTicks;
   private Entity target;
   private Vec3 motion = Vec3.ZERO;
   private ClientboundSetEntityMotionPacket kbPacket;
   private int aimSkipTicks;
   private boolean ownsDesync;
   private int jumpTicks;
   private boolean jumpKeyForced;

   private static final int MAIN_COLOR = new Color(150, 45, 45, 255).getRGB();
   private final SmoothAnimationTimer progress = new SmoothAnimationTimer(0.0F, 0.2F);
   private boolean progressActive;
   private boolean inDelayWindow;

   public Velocity() {
      INSTANCE = this;
   }

   public static void setAttack(int value) {
      attack = value;
   }

   @Override
   public void onEnable() {
      this.reset();
   }

   @Override
   public void onDisable() {
      this.reset();
      if (ServerPacketManager.deSyncing && !NoSlow.isDesyncing()) {
         ServerPacketManager.reset(false);
      }

      this.inDelayWindow = false;
   }

   @EventTarget
   public void onRespawn(EventRespawn event) {
      this.target = null;
      this.coolDownTicks = 0;
      gotKB = false;
      attack = 0;
      this.kbPacket = null;
      this.aimSkipTicks = 0;
      this.inDelayWindow = false;
      this.cancelProgressBar();
      ServerPacketManager.stop();
   }

   public void reset() {
      if (this.ownsDesync && ServerPacketManager.deSyncing) {
         ServerPacketManager.reset(false);
      }

      this.ownsDesync = false;
      this.target = null;
      this.coolDownTicks = 0;
      gotKB = false;
      attack = 0;
      this.kbPacket = null;
      this.aimSkipTicks = 0;
      this.inDelayWindow = false;
      this.cancelProgressBar();
      this.releaseJumpKey();
   }

   @EventTarget(4)
   public void onPacket(EventHandlePacket event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      boolean cancelled = event.isCancelled();
      Packet<ClientGamePacketListener> packet = event.getPacket();

      if (packet instanceof ClientboundSetEntityMotionPacket wrapper
         && wrapper.getId() == mc.player.getId()
         && this.coolDownTicks <= 0
         && this.shouldReduce(wrapper)
         && !NoSlow.isDesyncing()) {
         if (this.mode.isCurrentMode("JumpReset")) {
            this.jumpTicks = 1;
            if (this.debug.getCurrentValue()) {
               ChatUtils.addChatMessage("§bVelocity: jump reset");
            }
         } else {
            gotKB = true;
            this.kbPacket = wrapper;
            this.motion = wrapper.getMovement();
            this.inDelayWindow = true;
            if (!ServerPacketManager.deSyncing) {
               ServerPacketManager.setup();
               this.ownsDesync = true;
            }
         }
      }

      if (packet instanceof ClientboundPlayerPositionPacket && gotKB) {
         if (this.debug.getCurrentValue()) {
            ChatUtils.addChatMessage("§cVelocity: flag detected, cooling down");
         }

         this.coolDownTicks = 2;
      }

      if (!cancelled && ServerPacketManager.onPacket(packet, mc.getConnection())) {
         event.setCancelled(true);
      }
   }

   private boolean shouldReduce(ClientboundSetEntityMotionPacket packet) {
      Vec3 movement = packet.getMovement();
      return this.aura().isEnabled()
         && !mc.player.isUsingItem()
         && Math.hypot(movement.x, movement.z) >= (double)this.targetMotion.getCurrentValue();
   }

   @EventTarget(3)
   public void onRotation(EventRunTicks event) {
      if (event.getType() != EventType.PRE) {
         return;
      }

      if (mc.player == null) {
         this.reset();
         return;
      }

      if (this.mode.isCurrentMode("JumpReset")) {
         if (this.ownsDesync) {
            this.reset();
         }

         this.tickJumpReset();
         return;
      }

      if (this.coolDownTicks > 0) {
         this.coolDownTicks--;
         this.reset();
         return;
      }

      if (!gotKB) {
         if (this.ownsDesync && ServerPacketManager.deSyncing) {
            ServerPacketManager.reset(false);
            this.ownsDesync = false;
         }
         return;
      }

      if (!ServerPacketManager.deSyncing) {
         this.reset();
         return;
      }

      if (this.debugHud.getCurrentValue()) {
         this.progressActive = true;
         this.progress.target = Mth.clamp((float)ServerPacketManager.deSyncTick / 40.0F * 100.0F, 0.0F, 100.0F);
      }

      if (ServerPacketManager.deSyncTick >= this.maxDelay.getCurrentValue()) {
         if (this.debug.getCurrentValue()) {
            ChatUtils.addChatMessage(
               "§cVelocity: timed out after " + ServerPacketManager.deSyncTick
                  + " ticks, " + ServerPacketManager.delayedCount() + " packets released"
            );
         }

         this.reset();
         return;
      }

      if (Aura.target == null) {
         this.reset();
         if (this.debug.getCurrentValue()) {
            ChatUtils.addChatMessage("§cVelocity: reset, aura has no target");
         }
         return;
      }

      if ((this.ready() || this.multiTargetFix.getCurrentValue() && Aura.targets.size() > 1)
         && this.checkAsyncTargets()) {
         this.release();
      }

      if (gotKB && attack > 0) {
         mc.options.keySprint.setDown(true);
      }
   }

   @EventTarget(4)
   public void onInput(EventRunTicks event) {
      if (event.getType() != EventType.PRE || mc.player == null) {
         return;
      }

      if (this.coolDownTicks > 0) {
         return;
      }

      if (gotKB
         && ServerPacketManager.deSyncing
         && this.ready()
         && Aura.target != null
         && this.inRaycast(Aura.target)
         && RotationUtils.getClosestPoint(mc.player.getEyePosition(), Aura.target.getBoundingBox())
               .distanceTo(mc.player.getEyePosition())
            <= (double)this.releaseDistance.getCurrentValue()) {
         this.release();
      }

      if (attack <= 0) {
         return;
      }

      Entity aimTarget = this.target != null ? this.target : this.findTarget();
      this.target = aimTarget;

      if (aimTarget == null || !this.serverAimValid(aimTarget)) {
         if (++this.aimSkipTicks > 5) {
            this.aimSkipTicks = 0;
            attack--;
         }

         return;
      }

      this.aimSkipTicks = 0;
      attack--;
      this.reduce();
   }

   private void release() {
      int ticks = ServerPacketManager.deSyncTick;
      int delayed = ServerPacketManager.delayedCount();
      ServerPacketManager.reset(false);
      gotKB = false;
      this.ownsDesync = false;
      this.kbPacket = null;
      this.inDelayWindow = false;
      this.cancelProgressBar();
      double strength = new Vec3(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z).length();
      attack = this.calculateAttacks(strength) + 1;
      if (this.debug.getCurrentValue()) {
         ChatUtils.addChatMessage(
            "§aVelocity: sync after " + ticks + " ticks, " + delayed + " packets delayed, attacks " + attack
         );
      }
   }

   private Entity findTarget() {
      return Aura.target != null && this.inRaycast(Aura.target) ? Aura.target : null;
   }

   private boolean serverAimValid(Entity entity) {
      if (entity == null) {
         return false;
      }

      Rotation rotation = this.currentRotation();
      if (rotation == null) {
         return true;
      }

      double range = Math.max(3.0, (double)this.releaseDistance.getCurrentValue() + 1.0);
      return RotationUtils.didHitEntity(rotation.getYaw(), rotation.getPitch(), range, entity);
   }

   private boolean inRaycast(Entity entity) {
      if (entity == null) {
         return false;
      }

      Rotation rotation = this.currentRotation();
      if (rotation == null) {
         return false;
      }

      return RotationUtils.didHitEntity(rotation.getYaw(), rotation.getPitch(), (double)this.aura().getAimRange(), entity)
         && mc.screen == null;
   }

   private Rotation currentRotation() {
      if (Aura.rotation != null) {
         return new Rotation(Aura.rotation.x, Aura.rotation.y);
      }

      if (mc.player != null) {
         return new Rotation(mc.player.getYRot(), mc.player.getXRot());
      }

      return null;
   }

   @EventTarget(4)
   public void onItemUse(EventPositionItem event) {
      if (this.fireballCooldown.getCurrentValue()
         && !event.isCancelled()
         && event.getPacket() instanceof ServerboundUseItemPacket
         && mc.player != null
         && (mc.player.getOffhandItem().is(Items.FIRE_CHARGE) || mc.player.getMainHandItem().is(Items.FIRE_CHARGE))) {
         this.coolDownTicks = 10;
      }
   }

   private boolean checkAsyncTargets() {
      Aura aura = this.aura();
      if (aura.target != null) {
         for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Player) {
               AABB box = entity.getBoundingBox();
               if (aura.isValidTarget(entity)
                  && RotationUtils.getClosestPoint(mc.player.getEyePosition(), box).distanceTo(mc.player.getEyePosition())
                     <= (double)this.releaseDistance.getCurrentValue()) {
                  Rotation rotTo = new Rotation(
                     mc.player.getEyePosition(), RotationUtils.getClosestPoint(mc.player.getEyePosition(), box)
                  );
                  if (RotationUtils.rayHitsBox(rotTo.getYaw(), rotTo.getPitch(), 3.0, box)) {
                     Aura.targets.add(entity);
                     Aura.target = entity;
                     Aura.rotation = new Vector2f(rotTo.getYaw(), rotTo.getPitch());
                     RotationManager.setRotations(Aura.rotation);
                     return true;
                  }
               }
            }
         }
      }

      return false;
   }

   private void reduce() {
      if (this.target == null) {
         this.target = this.findTarget();
      }

      if (this.target != null) {
         if (mc.player.isSprinting()) {
            PacketUtils.sendPacket(ServerboundInteractPacket.createAttackPacket(this.target, mc.player.isShiftKeyDown()));
            CpsManager.click();
            Vec3 movement = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(movement.x * 0.6, movement.y, movement.z * 0.6);
            mc.player.swing(InteractionHand.MAIN_HAND);
            Aura.resetAttackTimer();
            Aura.lastAttackSprint = mc.player.isSprinting();
         }

         this.target = null;
      }
   }

   private void tickJumpReset() {
      if (this.jumpTicks > 0) {
         if (!mc.player.onGround()) {
            this.releaseJumpKey();
            return;
         }

         this.jumpTicks--;
         if (!mc.options.keyJump.isDown()) {
            this.jumpKeyForced = true;
            mc.options.keyJump.setDown(true);
         }
         return;
      }

      this.releaseJumpKey();
   }

   private void releaseJumpKey() {
      this.jumpTicks = 0;
      if (!this.jumpKeyForced) {
         return;
      }

      this.jumpKeyForced = false;
      if (mc.options != null && mc.getWindow() != null) {
         mc.options.keyJump.setDown(
            InputConstants.isKeyDown(mc.getWindow(), mc.options.keyJump.getKey().getValue())
         );
      }
   }

   @EventTarget
   public void onSprint(EventSprint event) {
      if (mc.player == null || mc.screen != null) {
         return;
      }

      if (gotKB && attack > 0) {
         Aura.clearSprintKeyHoldOff();
         mc.options.keySprint.setDown(true);
      }
   }

   @EventTarget
   public void onRender2D(EventRender2D event) {
      if (!this.progressActive) {
         return;
      }

      if (!this.debugHud.getCurrentValue()) {
         this.progressActive = false;
         return;
      }

      int x = mc.getWindow().getGuiScaledWidth() / 2 - 50;
      int y = mc.getWindow().getGuiScaledHeight() / 2 + 15;
      this.progress.update(true);
      RenderUtils.drawRoundedRect(event.getGuiGraphics(), (float)x, (float)y, 100.0F, 5.0F, 2.0F, Integer.MIN_VALUE);
      RenderUtils.drawRoundedRect(event.getGuiGraphics(), (float)x, (float)y, this.progress.value, 5.0F, 2.0F, MAIN_COLOR);
   }

   private void cancelProgressBar() {
      this.progressActive = false;
      this.progress.target = 0.0F;
      this.progress.value = 0.0F;
   }

   private int calculateAttacks(double strength) {
      double threshold = (double)this.targetMotion.getCurrentValue();
      if (strength < threshold) {
         return -1;
      }

      for (int i = 0; i < 8; i++) {
         strength *= 0.6;
         if (strength < threshold) {
            return i;
         }
      }

      return 8;
   }

   private boolean ready() {
      if (mc.player == null) {
         return false;
      }

      return !mc.player.isUsingItem() && mc.player.isSprinting();
   }

   public boolean isInDelayWindow() {
      return this.inDelayWindow;
   }

   private Aura aura() {
      return (Aura)Nilore.getInstance().getModuleManager().getModule(Aura.class);
   }
}
