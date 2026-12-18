package tech.nilore.modules.impl.combat;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.api.types.Priority;
import tech.nilore.events.impl.EventClick;
import tech.nilore.events.impl.EventDisableRotation;
import tech.nilore.events.impl.EventPacket;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.ItemUseDispatcher;
import tech.nilore.utils.PacketUtils;
import tech.nilore.utils.Vector2f;
import tech.nilore.utils.rotation.AimPointUtils;
import tech.nilore.utils.rotation.MoveFixMode;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;
import tech.nilore.utils.rotation.RotationUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import java.util.Optional;
import java.util.stream.StreamSupport;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.PosRot;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

@ModuleInfo(
   name = "CrystalAura",
   category = Category.COMBAT,
   description = "Automatically attacks end crystals"
)
public class AttackCrystal extends Module {
   private static final int ROTATION_PRIORITY = 502;
   public static Vector2f rotations;
   private Entity entity;
   BooleanValue packet = ValueBuilder.create(this, "Attack on Packet (Danger)").setDefaultBooleanValue(false).build().getBooleanValue();
   public FloatValue range = ValueBuilder.create(this, "Range")
      .setDefaultFloatValue(3.0F)
      .setFloatStep(0.01F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(8.0F)
      .build()
      .getFloatValue();

   @EventTarget
   public void onPacket(EventPacket e) {
      if (e.getType() == EventType.RECEIVE && e.getPacket() instanceof ClientboundAddEntityPacket && this.packet.getCurrentValue()) {
         ClientboundAddEntityPacket packet = (ClientboundAddEntityPacket)e.getPacket();
         if (packet.getType() == EntityType.END_CRYSTAL) {
            EndCrystal pTarget = new EndCrystal(mc.level, packet.getX(), packet.getY(), packet.getZ());
            pTarget.setId(packet.getId());
            if (mc.player.distanceTo(pTarget) <= 4.0F) {
               Vector2f rotations = RotationUtils.getRotations(pTarget);
               mc.getConnection()
                  .send(new PosRot(mc.player.getX(), mc.player.getY(), mc.player.getZ(), rotations.getX(), rotations.getY(), mc.player.onGround(), mc.player.horizontalCollision));
               ItemUseDispatcher.applyInteractRotation(mc.player);
               try {
                  PacketUtils.sendSequencedPacket(id -> new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, id, mc.player.getYRot(), mc.player.getXRot()));
               } finally {
                  ItemUseDispatcher.restoreInteractRotation(mc.player);
               }
               float currentYaw = mc.player.getYRot();
               float currentPitch = mc.player.getXRot();
               mc.player.setYRot(rotations.getX());
               mc.player.setXRot(rotations.getY());
               mc.getConnection().send(ServerboundInteractPacket.createAttackPacket(pTarget, false));
               mc.player.swing(InteractionHand.MAIN_HAND);
               mc.player.setYRot(currentYaw);
               mc.player.setXRot(currentPitch);
            }
         }
      }
   }

   @EventTarget
   public void onEarlyTick(EventRunTicks e) {
      if (e.getType() == EventType.PRE && mc.player != null && mc.level != null) {
         Optional<Entity> any = StreamSupport.<Entity>stream(mc.level.entitiesForRendering().spliterator(), true)
            .filter(entityx -> entityx instanceof EndCrystal)
            .findAny();
         rotations = null;
         if (any.isPresent()) {
            Entity entity = any.get();
            Vector2f rots = RotationUtils.getRotations(entity);
            double minDistance = RotationUtils.getMinDistance(entity, rots);
            if (minDistance <= 3.0) {
               rotations = rots;
               this.entity = entity;
            }
         }
      }
   }

   @EventTarget(Priority.HIGHEST)
   public void onDisableRotation(EventDisableRotation event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      Vec3 eye = mc.player.getEyePosition();
      for (Entity crystal : mc.level.entitiesForRendering()) {
         if (!(crystal instanceof EndCrystal)) {
            continue;
         }

         Vec3 closestPoint = closestPoint(eye, crystal.getBoundingBox());
         if (eye.distanceTo(closestPoint) > this.range.getCurrentValue()) {
            break;
         }

         Rotation aimRotation = AimPointUtils.computeRotation(AimPointUtils.getInner(mc.player, crystal, 1.0F));
         if (!RotationUtils.isHovered(aimRotation.getYaw(), aimRotation.getPitch(), 3.0, crystal.getBoundingBox())) {
            break;
         }

         Rotation request = RotationManager.computeRotation(eye, closestPoint, false);
         RotationManager.requestRotation(request, ROTATION_PRIORITY);
         RotationManager.moveFixMode = MoveFixMode.Silent;
         rotations = new Vector2f(request.getYaw(), request.getPitch());
         PacketUtils.sendPacket(ServerboundInteractPacket.createAttackPacket(crystal, mc.player.isShiftKeyDown()));
         PacketUtils.sendPacket(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
         break;
      }
   }

   private static Vec3 closestPoint(Vec3 eye, AABB box) {
      return new Vec3(
         Mth.clamp(eye.x, box.minX, box.maxX),
         Mth.clamp(eye.y, box.minY, box.maxY),
         Mth.clamp(eye.z, box.minZ, box.maxZ)
      );
   }

   @EventTarget
   public void onClick(EventClick e) {
      if (this.entity != null && rotations != null) {
         float currentYaw = mc.player.getYRot();
         float currentPitch = mc.player.getXRot();
         mc.player.setYRot(rotations.x);
         mc.player.setXRot(rotations.y);
         mc.getConnection().send(ServerboundInteractPacket.createAttackPacket(this.entity, false));
         mc.player.swing(InteractionHand.MAIN_HAND);
         mc.player.setYRot(currentYaw);
         mc.player.setXRot(currentPitch);
         this.entity = null;
      }
   }
}
