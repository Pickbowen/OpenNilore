package tech.nilore.utils.rotation;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventAttackYaw;
import tech.nilore.events.impl.EventFallFlying;
import tech.nilore.events.impl.EventJump;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventMoveInput;
import tech.nilore.events.impl.EventPositionItem;
import tech.nilore.events.impl.EventRayTrace;
import tech.nilore.events.impl.EventRespawn;
import tech.nilore.events.impl.EventRotationAnimation;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.events.impl.EventStrafe;
import tech.nilore.events.impl.EventUseItemRayTrace;
import tech.nilore.modules.impl.combat.AttackCrystal;
import tech.nilore.modules.impl.combat.Aura;
import tech.nilore.modules.impl.combat.AutoThrow;
import tech.nilore.modules.impl.misc.Helper;
import tech.nilore.modules.impl.move.AutoMLG;
import tech.nilore.modules.impl.move.Scaffold;
import tech.nilore.utils.MoveUtils;
import tech.nilore.utils.Vector2f;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.PosRot;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;

public class RotationManager {
   private static final Minecraft mc = Minecraft.getInstance();
   public static Vector2f rotations;
   public static Vector2f lastRotations;
   public static Vector2f animationRotation;
   public static Vector2f lastAnimationRotation;
   public static boolean active = false;

   public static void setRotations(Vector2f rotations) {
      RotationManager.rotations = rotations;
   }

   @EventTarget
   public void onRespawn(EventRespawn e) {
      lastRotations = null;
      rotations = null;
   }

   @EventTarget(4)
   public void updateGlobalYaw(EventRunTicks e) {
      if (e.getType() == EventType.PRE && mc.player != null) {
         Aura aura = (Aura)Nilore.getInstance().getModuleManager().getModule(Aura.class);
         Scaffold scaffold = (Scaffold)Nilore.getInstance().getModuleManager().getModule(Scaffold.class);
         AttackCrystal attackCrystal = (AttackCrystal)Nilore.getInstance().getModuleManager().getModule(AttackCrystal.class);
         AutoMLG autoMLG = (AutoMLG)Nilore.getInstance().getModuleManager().getModule(AutoMLG.class);
         AutoThrow autoThrow = (AutoThrow)Nilore.getInstance().getModuleManager().getModule(AutoThrow.class);
         Helper helper = (Helper)Nilore.getInstance().getModuleManager().getModule(Helper.class);
         active = true;
         if (autoMLG.isEnabled() && autoMLG.rots != null) {
            setRotations(new Vector2f(autoMLG.rots.x, autoMLG.rots.y));
         } else if (attackCrystal.isEnabled() && AttackCrystal.rotations != null) {
            setRotations(new Vector2f(AttackCrystal.rotations.x, AttackCrystal.rotations.y));
         } else if (scaffold.isEnabled() && scaffold.rots != null) {
            setRotations(new Vector2f(scaffold.rots.x, scaffold.rots.y));
         } else if (helper.isEnabled() && helper.rotation != null) {
            setRotations(new Vector2f(helper.rotation.x, helper.rotation.y));
         } else if (autoThrow.isEnabled() && autoThrow.rotation != null) {
            setRotations(new Vector2f(autoThrow.rotation.getX(), autoThrow.rotation.getY()));
         } else if (aura.isEnabled() && Aura.target != null && Aura.rotation != null) {
            setRotations(new Vector2f(Aura.rotation.x, Aura.rotation.y));
         } else {
            active = false;
         }
      }
   }

   @EventTarget
   public void onAnimation(EventRotationAnimation e) {
      if (animationRotation != null && lastAnimationRotation != null) {
         e.setYaw(animationRotation.x);
         e.setLastYaw(lastAnimationRotation.x);
         e.setPitch(animationRotation.y);
         e.setLastPitch(lastAnimationRotation.y);
      }
   }

   @EventTarget(4)
   public void onPre(EventMotion e) {
      if (e.getType() == EventType.PRE) {
         if (rotations == null || lastRotations == null) {
            rotations = lastRotations = new Vector2f(mc.player.getYRot(), mc.player.getXRot());
         }

         lastAnimationRotation = animationRotation;
         float yaw = normalizeYawDiff(rotations.x, lastRotations.x);
         float pitch = rotations.y;
         if (!Float.isNaN(yaw) && !Float.isNaN(pitch) && active) {
            e.setYaw(yaw);
            e.setPitch(pitch);
         }

            animationRotation = new Vector2f(e.getYaw(), e.getPitch());

         lastRotations = new Vector2f(e.getYaw(), e.getPitch());
      }
   }

   private static float normalizeYawDiff(float yaw, float previousYaw) {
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

   @EventTarget
   public void onMove(EventMoveInput event) {
      if (active && rotations != null) {
         float yaw = rotations.x;
         MoveUtils.fixMovement(event, yaw);
      }
   }

   @EventTarget
   public void onMove(EventRayTrace event) {
      if (rotations != null && event.entity == mc.player && active) {
         event.setYaw(rotations.x);
         event.setPitch(rotations.y);
      }
   }

   @EventTarget
   public void onItemRayTrace(EventUseItemRayTrace event) {
      if (rotations != null && active) {
         event.setYaw(rotations.x);
         event.setPitch(rotations.y);
      }
   }

   @EventTarget
   public void onStrafe(EventStrafe event) {
      if (active && rotations != null) {
         event.setYaw(rotations.x);
      }
   }

   @EventTarget
   public void onJump(EventJump event) {
      if (active && rotations != null) {
         event.setYaw(rotations.x);
      }
   }

   @EventTarget(0)
   public void onPositionItem(EventPositionItem e) {
      if (!active || rotations == null) {
         return;
      }

      if (e.getPacket() instanceof PosRot packet) {
         e.setPacket(
            new PosRot(packet.getX(0.0), packet.getY(0.0), packet.getZ(0.0), rotations.getX(), rotations.getY(), packet.isOnGround(), packet.horizontalCollision())
         );
      } else if (e.getPacket() instanceof ServerboundUseItemPacket useItem) {
         e.setPacket(new ServerboundUseItemPacket(useItem.getHand(), useItem.getSequence(), rotations.getX(), rotations.getY()));
      }
   }

   @EventTarget
   public void onFallFlying(EventFallFlying e) {
      if (rotations != null) {
         e.setPitch(rotations.y);
      }
   }

   @EventTarget
   public void onAttack(EventAttackYaw e) {
      if (rotations != null) {
         e.setYaw(rotations.x);
      }
   }
}
