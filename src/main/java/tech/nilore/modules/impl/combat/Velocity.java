package tech.nilore.modules.impl.combat;

import java.awt.Color;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.api.types.Priority;
import tech.nilore.events.impl.EventGlobalPacket;
import tech.nilore.events.impl.EventMoveInput;
import tech.nilore.events.impl.EventPositionItem;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.events.impl.EventRespawn;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.AttackTracker;
import tech.nilore.utils.ChatUtils;
import tech.nilore.utils.CpsManager;
import tech.nilore.utils.MoveUtils;
import tech.nilore.utils.PacketUtils;
import tech.nilore.utils.network.ServerPacketManager;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;
import tech.nilore.utils.rotation.RotationUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;

@ModuleInfo(
   name = "Velocity",
   description = "Reduce KnockBack",
   category = Category.COMBAT
)
public class Velocity extends Module {
   public static Velocity INSTANCE;

   public final BooleanValue debug = ValueBuilder.create(this, "Debug").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue debugFails = ValueBuilder.create(this, "Debug Fails").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue showDelayHud = ValueBuilder.create(this, "Delay HUD").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue fireballCooldown = ValueBuilder.create(this, "Fireball Cooldown").setDefaultBooleanValue(true).build().getBooleanValue();
   public final BooleanValue waitForGround = ValueBuilder.create(this, "Delay Till Ground").setDefaultBooleanValue(false).build().getBooleanValue();
   public final FloatValue targetHorizontalSpeed = ValueBuilder.create(this, "Target Motion")
      .setDefaultFloatValue(0.15F)
      .setFloatStep(0.05F)
      .setMinFloatValue(0.05F)
      .setMaxFloatValue(0.5F)
      .build()
      .getFloatValue();
   public final BooleanValue multiTarget = ValueBuilder.create(this, "Multi Target").setDefaultBooleanValue(true).build().getBooleanValue();
   public final FloatValue releaseDistance = ValueBuilder.create(this, "Release Distance")
      .setDefaultFloatValue(1.6F)
      .setFloatStep(0.1F)
      .setMinFloatValue(0.1F)
      .setMaxFloatValue(3.0F)
      .build()
      .getFloatValue();

   public static boolean activeValue;
   public static int count;

   private int fireballCooldownTicks;
   private Entity reductionTarget;
   private ClientboundSetEntityMotionPacket heldVelocityPacket;

   public Velocity() {
      INSTANCE = this;
   }

   @Override
   public void onEnable() {
      this.performActionAlt();
   }

   @Override
   public void onDisable() {
      this.performActionAlt();
   }

   private void performActionAlt() {
      if (activeValue) {
         this.reductionTarget = null;
         ServerPacketManager.setActive();

         activeValue = false;
         count = 0;
         this.heldVelocityPacket = null;
      }
   }

   @EventTarget
   public void onRespawn(EventRespawn event) {
      this.reductionTarget = null;
      this.fireballCooldownTicks = 0;
      activeValue = false;
      count = 0;
      this.heldVelocityPacket = null;
   }

   private boolean isValidEx() {
      return mc.player != null
         && !mc.player.isUsingItem()
         && mc.player.isSprinting()
         && (mc.player.onGround() || !this.waitForGround.getCurrentValue());
   }

   @EventTarget(Priority.HIGH)
   public void onMinecraftClient(EventRunTicks event) {
      if (event.getType() != EventType.PRE) {
         return;
      }

      if (this.fireballCooldownTicks <= 0 && mc.player != null && mc.level != null) {
         if (activeValue && ServerPacketManager.active && this.isValidEx()) {
            Entity entity = this.getEntity();
            if (entity != null
               && RotationUtils.getClosestPoint(mc.player.getEyePosition(), entity.getBoundingBox())
                     .distanceTo(mc.player.getEyePosition())
                  <= (double)this.releaseDistance.getCurrentValue()) {
               this.setActiveEx(true);
            }
         }

         if (count > 0) {
            count--;
            this.performActionSafe();
         }
      }
   }

   private Entity getEntity() {
      if (Aura.target == null) {
         return null;
      }

      Aura aura = this.aura();
      if (!aura.isValidTarget(Aura.target)) {
         Vec3 eye = mc.player.getEyePosition();
         AABB box = Aura.target.getBoundingBox();
         Rotation rotation = RotationUtils.getRotations(eye, RotationUtils.getClosestPoint(eye, box));
         if (!RotationUtils.rayHitsBox(rotation.getYaw(), rotation.getPitch(), 3.0, box)) {
            return null;
         }

         RotationManager.requestRotation(rotation.toVec2f(), 2);
      }

      return Aura.target;
   }

   private void setActiveEx(boolean flag) {
      if (flag) {
         ServerPacketManager.releaseUntil(() -> this.heldVelocityPacket);
      } else {
         ServerPacketManager.setActive();
      }

      activeValue = false;
      this.heldVelocityPacket = null;
      if (mc.player == null) {
         count = 0;
      } else {
         double len = new Vec3(mc.player.getDeltaMovement().x, 0.0, mc.player.getDeltaMovement().z).length();
         count = this.computeInt(len);
         this.applyText("Sync, ticks used: 0 calculated attacks: " + count + ".");
      }
   }

   private int computeInt(double d) {
      double threshold = (double)this.targetHorizontalSpeed.getCurrentValue();
      if (d < threshold) {
         return 0;
      }

      for (int i = 1; i <= 8; i++) {
         d *= 0.6;
         if (d < threshold) {
            return i;
         }
      }

      return 9;
   }

   private void performActionImpl() {
      if (count == 0 && !activeValue) {
         this.applyText("Hit complete.");
         ServerPacketManager.setActive();
      }
   }

   private void performActionSafe() {
      this.performActionImpl();
      if (this.reductionTarget == null) {
         this.reductionTarget = this.getEntity();
      }

      if (this.reductionTarget != null) {
         if (mc.player.isSprinting()) {
            PacketUtils.sendPacket(ServerboundInteractPacket.createAttackPacket(this.reductionTarget, mc.player.isShiftKeyDown()));
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().multiply(0.6, 1.0, 0.6));
            mc.player.swing(InteractionHand.MAIN_HAND);
            CpsManager.click();
            AttackTracker.INSTANCE.performAction();
            Aura.resetAttackTimer();
            Aura.lastAttackSprint = mc.player.isSprinting();
         } else if (this.debugFails.getCurrentValue()) {
            this.applyTextCustom("not sprinting.");
         }

         this.reductionTarget = null;
      } else {
         this.performActionCustom();
      }
   }

   private void performActionCustom() {
      if (this.debugFails.getCurrentValue()) {
         if (Aura.target == null) {
            this.applyTextCustom("raytrace failed. no target.");
         } else {
            double dist = RotationUtils.getClosestPoint(mc.player.getEyePosition(), Aura.target.getBoundingBox())
               .distanceTo(mc.player.getEyePosition());
            this.applyTextCustom("raytrace failed. dist: " + dist);
         }
      }
   }

   @EventTarget(Priority.HIGH)
   public void onDisableRotation(EventRunTicks event) {
      if (event.getType() != EventType.PRE) {
         return;
      }

      if (mc.player == null) {
         this.performActionAlt();
      } else if (this.fireballCooldownTicks > 0) {
         this.fireballCooldownTicks--;
         this.performActionAlt();
      } else {
         if (activeValue) {
            if (!ServerPacketManager.active) {
               this.performActionAlt();
               this.applyTextEx("Reset, reason: not desyncing.");
            } else {
               if (Aura.target == null) {
                  this.performActionAlt();
                  this.applyTextEx("Reset, reason: aura no target.");
                  return;
               }

               if ((this.isValidEx() || this.multiTarget.getCurrentValue() && Aura.targets.size() > 1) && this.isValidAlt()) {
                  this.setActiveEx(false);
               }
            }
         }

         if (activeValue && count > 0) {
            mc.options.keySprint.setDown(true);
         }
      }
   }

   private boolean isValidAlt() {
      if (Aura.target == null || mc.level == null) {
         return false;
      }

      Vec3 eye = mc.player.getEyePosition();
      for (Entity entity : mc.level.entitiesForRendering()) {
         if (entity instanceof Player player && player.isAlive()) {
            AABB box = entity.getBoundingBox();
            Vec3 point = RotationUtils.getClosestPoint(eye, box);
            if (point.distanceTo(eye) <= (double)this.releaseDistance.getCurrentValue()) {
               Rotation rotationToPos = RotationUtils.getRotations(eye, point);
               if (RotationUtils.rayHitsBox(rotationToPos.getYaw(), rotationToPos.getPitch(), 3.0, box)) {
                  Aura.targets.add(entity);
                  Aura.target = entity;
                  RotationManager.requestRotation(rotationToPos.toVec2f(), 2);
                  return true;
               }
            }
         }
      }

      return false;
   }

   @EventTarget
   public void onForward(EventMoveInput event) {
      if (mc.screen == null && (activeValue && ServerPacketManager.active || count > 0)) {
         event.setForward(1.0F);
         event.setStrafe(0.0F);
         event.setSneak(false);
         mc.options.keySprint.setDown(true);
      }

      if (count > 0) {
         event.setJump(false);
      }

      if (activeValue
         && ServerPacketManager.active
         && Criticals.isPacketMode()
         && count <= 0
         && MoveUtils.countData <= 1
         && Aura.target != null
         && this.aura().isValidTarget(Aura.target)) {
         event.setJump(false);
      }
   }

   private boolean isEatingGoldenApple() {
      return mc.player.isUsingItem()
         && (mc.player.getUseItem().is(Items.GOLDEN_APPLE) || mc.player.getUseItem().is(Items.ENCHANTED_GOLDEN_APPLE));
   }

   @EventTarget(Priority.LOWEST)
   public void onRightClick(EventPositionItem event) {
      if (this.fireballCooldown.getCurrentValue()
         && !event.isCancelled()
         && mc.player != null
         && (mc.player.getOffhandItem().is(Items.FIRE_CHARGE) || mc.player.getMainHandItem().is(Items.FIRE_CHARGE))) {
         this.fireballCooldownTicks = 10;
      }
   }

   @EventTarget
   public void onDirection(EventGlobalPacket event) {
      if (event.getType() != EventType.RECEIVE || mc.player == null || mc.level == null) {
         return;
      }

      Packet<?> packet = event.getPacket();
      if (packet instanceof ClientboundSetEntityMotionPacket motion
         && motion.getId() == mc.player.getId()
         && this.fireballCooldownTicks <= 0) {
         boolean flag = this.aura().isEnabled()
            && !this.isEatingGoldenApple()
            && new Vec3(motion.getMovement().x, 0.0, motion.getMovement().z).length()
               >= (double)this.targetHorizontalSpeed.getCurrentValue();
         if (flag) {
            activeValue = true;
            this.heldVelocityPacket = motion;
            if (!ServerPacketManager.active) {
               ServerPacketManager.performAction();
            }
         }
      }

      if (packet instanceof ClientboundPlayerPositionPacket && activeValue) {
         this.applyTextEx("Flag Detected");
         this.fireballCooldownTicks = 2;
      }
   }

   private void applyText(String text) {
      if (this.debug.getCurrentValue()) {
         ChatUtils.addChatMessage("§bVelocity: " + text);
      }
   }

   private void applyTextCustom(String text) {
      ChatUtils.addChatMessage("§cVelocity: " + text);
   }

   private void applyTextEx(String text) {
      if (this.debug.getCurrentValue()) {
         this.applyTextCustom(text);
      }
   }

   @EventTarget
   public void onDrawContext(EventRender2D event) {
      if (!this.showDelayHud.getCurrentValue() || !activeValue || !ServerPacketManager.active) {
         return;
      }

      String text = "Delaying SPacket Ticks: " + ServerPacketManager.count;
      double x = ((double)mc.getWindow().getGuiScaledWidth() - (double)Fonts.harmony.getWidth(text, 0.4)) / 2.0;
      double y = (double)(mc.getWindow().getGuiScaledHeight() / 2.0F + 50.0F);
      Fonts.harmony.render(event.getGuiGraphics(), text, x, y, Color.WHITE, true, 0.4);
   }

   private Aura aura() {
      return (Aura)Nilore.getInstance().getModuleManager().getModule(Aura.class);
   }
}
