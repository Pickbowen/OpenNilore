package tech.nilore.modules.impl.combat;

import java.awt.Color;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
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
import tech.nilore.asm.patch.access.Access;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.api.types.Priority;
import tech.nilore.events.impl.EventClientTick;
import tech.nilore.events.impl.EventClientWorld;
import tech.nilore.events.impl.EventDisableRotation;
import tech.nilore.events.impl.EventGlobalPacket;
import tech.nilore.events.impl.EventMoveInput;
import tech.nilore.events.impl.EventRightClick;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.events.impl.EventRespawn;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.AttackTracker;
import tech.nilore.utils.PacketUtils;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;
import tech.nilore.utils.rotation.RotationUtils;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.utils.network.ServerPacketManager;

@ModuleInfo(
   name = "Velocity",
   description = "Reduce KnockBack",
   category = Category.COMBAT
)
public class Velocity extends Module {
   public final BooleanValue debug = ValueBuilder.create(this, "Debug").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue debugFails = ValueBuilder.create(this, "Debug Fails").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue showDelayHud = ValueBuilder.create(this, "Delay HUD").setDefaultBooleanValue(false).build().getBooleanValue();
   public final BooleanValue fireballCooldown = ValueBuilder.create(this, "Fireball Cooldown").setDefaultBooleanValue(true).build().getBooleanValue();
   public final BooleanValue delay = ValueBuilder.create(this, "Delay").setDefaultBooleanValue(true).build().getBooleanValue();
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
         ServerPacketManager.setActive(false);

         activeValue = false;
         count = 0;
         this.heldVelocityPacket = null;
      }
   }

   @EventTarget
   public void onClientWorld(EventClientWorld event) {
      if (ServerPacketManager.active) {
         ServerPacketManager.clear();
      }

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

   @EventTarget
   public void onClientTick(EventClientTick event) {
      if (this.fireballCooldownTicks <= 0 && mc.player != null && mc.level != null) {
         if (activeValue && this.delay.getCurrentValue() && ServerPacketManager.active && this.isValidEx()) {
            Entity entity = this.getEntity();
            if (entity != null
               && RotationUtils.getClosestPoint(mc.player.getEyePosition(), Aura.target.getBoundingBox())
                     .distanceTo(mc.player.getEyePosition())
                  <= (double)this.releaseDistance.getCurrentValue()) {
               this.setActiveEx(true);
            }
         }

         if (count > 0) {
            count--;
            this.performActionSafe();
         } else if (!this.delay.getCurrentValue() && activeValue) {
            activeValue = false;
            this.heldVelocityPacket = null;
         }
      }
   }

   private Entity getEntity() {
      // Reference: an open screen (container, chat) means the crosshair the interact packet is sent
      // with is not the one the hit was validated against, and the reference refuses the bonus hit
      // outright there. Gating only the already-aimed branch left the rotation fallback able to
      // return a target behind a screen and swing at it.
      if (Aura.target == null || mc.player == null || mc.screen != null) {
         return null;
      }

      AABB box = Aura.target.getBoundingBox();

      // Reference KillAura.isValidTarget(): the aim ray has to actually hit the box inside the 3.0
      // reach. The local isValidTarget is a target *filter* with no distance term, so using it here
      // let the bonus hit fire at 3.2 blocks and always reported Reach 3.1-3.2. isHovered drops the
      // 0.05 contact tolerance that rayHitsBox keeps for the placement helpers, so a graze the block
      // edge already stopped no longer counts as a hit.
      Rotation active = RotationManager.getActiveRotation();
      boolean hovered = RotationUtils.isHovered(active.getYaw(), active.getPitch(), 3.0, box);
      if (!hovered) {
         Vec3 eye = mc.player.getEyePosition();
         Rotation rotation = RotationUtils.getRotations(eye, RotationUtils.getClosestPoint(eye, box));
         if (!RotationUtils.isHovered(rotation.getYaw(), rotation.getPitch(), 3.0, box)) {
            return null;
         }

         RotationManager.requestRotation(rotation.toVec2f(), 2);
         // Reference writes the angle directly: a queued request can lose the arbitration to Scaffold
         // or AutoMLG, and the attack packet would then be sent on an angle the raycast never used.
         RotationManager.currentRotation = rotation;
      }

      return Aura.target;
   }

   private void setActiveEx(boolean flag) {
      this.setActiveAlt(flag);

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
      if (d < (double)this.targetHorizontalSpeed.getCurrentValue()) {
         return 0;
      }

      for (int i = 1; i <= 8; i++) {
         d *= 0.6;
         if (d < (double)this.targetHorizontalSpeed.getCurrentValue()) {
            return i;
         }
      }

      return 9;
   }

   private void setActiveAlt(boolean flag) {
      if (mc.getConnection() == null) {
         ServerPacketManager.clear();
      } else {
         boolean flag2 = false;

         while (true) {
            Packet<?> packet;
            synchronized (ServerPacketManager.packets) {
               Object obj = ServerPacketManager.packets.poll();
               if (!(obj instanceof Packet<?> polled)) {
                  if (obj instanceof Runnable action) {
                     action.run();
                     continue;
                  }

                  ServerPacketManager.count = 0;
                  break;
               }

               packet = polled;
            }

            if (packet instanceof ServerboundKeepAlivePacket) {
               ServerPacketManager.count = Math.max(0, ServerPacketManager.count - 1);
               if (flag2) {
                  break;
               }
            } else {
               // Reference order: the freeze manager sees the packet once, then the packet is
               // replayed through the one-argument overload (which does not freeze again).
               tech.nilore.utils.movement.MovementFreezeManager.handlePacket(packet);
               try {
                  ServerPacketManager.handlePacket(packet);
               } catch (Exception e) {
                  e.printStackTrace();
               }

               if (flag && packet.equals(this.heldVelocityPacket)) {
                  flag2 = true;
               }
            }
         }
      }
   }

   private void performActionImpl() {
      if (count == 0 && !activeValue) {
         this.applyText("Hit complete.");
         ServerPacketManager.setActive(false);
      }
   }

   private void performActionSafe() {
      this.performActionImpl();
      if (this.reductionTarget == null) {
         this.reductionTarget = this.getEntity();
      }

      if (this.reductionTarget != null) {
         if (mc.player.isSprinting()) {
            Rotation server = RotationManager.getServerRotation();
            if (server == null || !serverHitsBox(server.getYaw(), server.getPitch(), 3.0, this.reductionTarget)) {
               this.reductionTarget = null;
               return;
            }
            PacketUtils.sendPacket(ServerboundInteractPacket.createAttackPacket(this.reductionTarget, mc.player.isShiftKeyDown()));
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().multiply(0.6, 1.0, 0.6));
            mc.player.swing(InteractionHand.MAIN_HAND);
            AttackTracker.INSTANCE.performAction();
            Aura.resetAttackTimer();
            Aura.lastAttackSprint = (Boolean)Access.get(mc.player, "wasSprinting");
         } else if (this.debugFails.getCurrentValue()) {
            this.applyTextCustom("not sprinting.");
         }

         this.reductionTarget = null;
      } else {
         this.performActionCustom();
      }
   }

   private static boolean serverHitsBox(float yaw, float pitch, double range, Entity entity) {
      AABB box = entity.getBoundingBox();
      AABB previous = box.move(entity.xo - entity.getX(), entity.yo - entity.getY(), entity.zo - entity.getZ());
      return rayHits(yaw, pitch, range, box) || rayHits(yaw, pitch, range, previous);
   }

   private static boolean rayHits(float yaw, float pitch, double range, AABB box) {
      Vec3 eye = tech.nilore.asm.patch.impl.LocalPlayerPatch.hasLastSent
         ? new Vec3(tech.nilore.asm.patch.impl.LocalPlayerPatch.lastSentX,
                    tech.nilore.asm.patch.impl.LocalPlayerPatch.lastSentY + (mc.player.getEyeY() - mc.player.getY()),
                    tech.nilore.asm.patch.impl.LocalPlayerPatch.lastSentZ)
         : mc.player.getEyePosition();
      Vec3 look = RotationUtils.getLook(yaw, pitch);
      if (look.lengthSqr() < 1.0E-12) {
         return false;
      }
      Vec3 end = eye.add(look.x * range, look.y * range, look.z * range);
      java.util.Optional<Vec3> clip = box.inflate(-0.05).clip(eye, end);
      if (clip.isEmpty()) {
         return false;
      }
      double distance = clip.get().distanceTo(eye);
      return distance >= 0.0 && distance <= range;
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

   // Reference marks this handler priority = -200, i.e. it settles the release *after* the aura pass
   // (KillAura sits at -100 and the bus runs higher values first). The local annotation stores a
   // byte, so -200 is not expressible; -128 is the smallest reachable slot and lands in the same
   // place relative to Aura's Priority.LOWEST(0) — after it. The earlier note here claimed the
   // opposite ("keeps Velocity ahead of Aura"); the dispatch order never matched that wording.
   @EventTarget(-128)
   public void onDisableRotation(EventDisableRotation event) {
      if (mc.player == null) {
         this.performActionAlt();
      } else if (this.fireballCooldownTicks > 0) {
         this.fireballCooldownTicks--;
         this.performActionAlt();
      } else {
         if (activeValue && this.delay.getCurrentValue()) {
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
         // Reference filter: a living, non-self, non-spectator player. Without the self/spectator
         // guard the extra target can be the local player or a spectator, and the follow-up swing
         // goes out on an entity the server will not accept.
         if (entity instanceof Player player && player != mc.player && !player.isSpectator() && player.isAlive()) {
            AABB box = entity.getDimensions(entity.getPose()).makeBoundingBox(entity.position());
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

   private static float aimRange() {
      Module aura = Nilore.getInstance().getModuleManager().getModule(Aura.class);
      return aura instanceof Aura module ? module.aimRange.getCurrentValue() : 3.0F;
   }

   @EventTarget
   public void onForward(EventMoveInput event) {
      if (mc.screen == null && (activeValue && ServerPacketManager.active || count > 0)) {
         event.setForward(1.0F);
         event.setStrafe(0.0F);
         event.setModified(true);
         // Reference parity: the sprint flag lives on the rebuilt Input, not on the key mapping.
         event.setSprint(true);
      }

      if (count > 0) {
         event.setJump(false);
      }

      // Reference asks KillAura.isValidTarget here, which is a *geometry* test (aim ray reaches the
      // box). The local Aura.isValidTarget is a target-class filter with no ray at all, so reusing it
      // degraded this gate to "the aura holds something legal" and suppressed the jump pass whether
      // or not the crosshair was actually on the target.
      if (activeValue
         && ServerPacketManager.active
         && Criticals.isPacketMode()
         && count <= 0
         && tech.nilore.utils.MovementUtils.countData <= 1
         && Aura.target != null
         && mc.screen == null) {
         Rotation active = RotationManager.getActiveRotation();
         if (RotationUtils.isHovered(active.getYaw(), active.getPitch(), aimRange(), Aura.target.getBoundingBox())) {
            event.setJump(false);
         }
      }
   }

   @EventTarget(-128)
   public void onRightClick(EventRightClick event) {
      if (this.fireballCooldown.getCurrentValue()
         && !event.isCancelled()
         && mc.player != null
         && (mc.player.getOffhandItem().is(Items.FIRE_CHARGE) || mc.player.getMainHandItem().is(Items.FIRE_CHARGE))) {
         this.fireballCooldownTicks = 10;
      }
   }

   @EventTarget
   public void onDirection(EventGlobalPacket event) {
      if (mc.player == null || mc.level == null || event.getType() != EventType.RECEIVE) {
         return;
      }

      Packet<?> packet = event.getPacket();
      if (packet instanceof ClientboundSetEntityMotionPacket motion
         && motion.getId() == mc.player.getId()
         && this.fireballCooldownTicks <= 0) {
         boolean flag = ((Aura)Nilore.getInstance().getModuleManager().getModule(Aura.class)).isEnabled()
            && !this.isEatingGoldenApple()
            && new Vec3(motion.getMovement().x, 0.0, motion.getMovement().z).length()
               >= (double)this.targetHorizontalSpeed.getCurrentValue();
         if (flag) {
            activeValue = true;
            this.heldVelocityPacket = motion;
            if (this.delay.getCurrentValue()) {
               if (!ServerPacketManager.active) {
                  ServerPacketManager.performAction();
               }
            } else {
               count = this.computeInt(new Vec3(motion.getMovement().x, 0.0, motion.getMovement().z).length());
            }
         }
      }

      if (packet instanceof ClientboundPlayerPositionPacket && activeValue) {
         this.applyTextEx("Flag Detected");
         this.fireballCooldownTicks = 2;
      }
   }

   private boolean isEatingGoldenApple() {
      return mc.player.isUsingItem()
         && (mc.player.getUseItem().is(Items.GOLDEN_APPLE) || mc.player.getUseItem().is(Items.ENCHANTED_GOLDEN_APPLE));
   }

   private void applyText(String text) {
      if (this.debug.getCurrentValue()) {
         this.applyTextDirect(text);
      }
   }

   private void applyTextDirect(String text) {
      tech.nilore.utils.ChatUtils.addChatMessage("§bVelocity: " + text);
   }

   private void applyTextCustom(String text) {
      tech.nilore.utils.ChatUtils.addChatMessage("§cVelocity: " + text);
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
}
