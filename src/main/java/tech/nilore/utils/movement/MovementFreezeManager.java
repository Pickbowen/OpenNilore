package tech.nilore.utils.movement;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.events.impl.EventUpdate;
import tech.nilore.events.api.types.EventType;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;

public class MovementFreezeManager {
   private static final Minecraft mc = Minecraft.getInstance();

   public static boolean active;
   public static boolean activeValue;
   public static Vec3 vector;
   public static double factor;
   public static int countValue;

   public static boolean isValid() {
      return mc.player != null && mc.level != null && mc.player.getDeltaMovement() != null;
   }

   public static void performAction() {
      if (isValid() && !active) {
         vector = mc.player.getDeltaMovement();
         factor = mc.player.fallDistance;
         active = true;
      }
   }

   public static void performActionEx() {
      if (isValid() && vector != null) {
         active = false;
         mc.player.setDeltaMovement(vector);
         vector = null;
         mc.player.fallDistance = (float)factor;
      }
   }

   @EventTarget
   public void onUpdate(EventUpdate event) {
      if (!isValid()) {
         return;
      }

      if (countValue > 0) {
         countValue--;
         if (mc.player.getDeltaMovement() != null && !activeValue && !active) {
            active = true;
            vector = mc.player.getDeltaMovement();
            factor = mc.player.fallDistance;
         }
      }

      if (active) {
         apply();
      }
   }

   @EventTarget(0)
   public void onTick(EventRunTicks event) {
      if (!isValid()) {
         return;
      }

      if (event.getType() == EventType.PRE) {
         activeValue = false;
         performActionEx();
      } else if (active) {
         apply();
      }
   }

   private static void apply() {
      mc.player.setDeltaMovement(vector);
      mc.player.fallDistance = (float)factor;
   }

   public static void handlePacket(Packet<?> packet) {
      if (!isValid()) {
         return;
      }

      if (packet instanceof ClientboundSetEntityMotionPacket motion && active && motion.getId() == mc.player.getId()) {
         vector = motion.getMovement();
      }

      if (packet instanceof ClientboundExplodePacket explode && active) {
         explode.playerKnockback().ifPresent(MovementFreezeManager::addMotion);
      }
   }

   public static void onKeyTyped(int ticks) {
      if (isValid()) {
         countValue = ticks;
      }
   }

   private static void addMotion(Vec3 vec) {
      if (vector != null) {
         vector = vector.add(vec.x, vec.y, vec.z);
      }
   }
}
