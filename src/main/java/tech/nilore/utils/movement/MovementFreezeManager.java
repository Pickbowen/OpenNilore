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
   public static int count;

   public static boolean isValid() {
      return mc.player != null && mc.level != null && mc.player.getDeltaMovement() != null;
   }

   /**
    * Freezes the current motion for the tick.
    *
    * <p>{@code !activeValue} mirrors the reference: while a knockback freeze is engaged the motion
    * vector already belongs to that pass, and re-capturing it here would overwrite the value the
    * freeze is meant to restore.</p>
    */
   public static void performAction() {
      if (isValid() && !active && !activeValue) {
         vector = mc.player.getDeltaMovement();
         factor = mc.player.fallDistance;
         active = true;
      }
   }

   public static void performActionEx() {
      if (isValid() && vector != null) {
         active = false;
         count = 0;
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

   @EventTarget(4)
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
         explode.playerKnockback().ifPresent(MovementFreezeManager::performAction);
      }
   }

   public static void onKeyTyped(int ticks) {
      if (isValid()) {
         countValue = ticks;
      }
   }

   /**
    * Folds an explosion knockback into the frozen motion vector.
    *
    * <p>Deliberately different from the reference project, which calls
    * {@code vector.add(...)} and discards the result. {@link Vec3} is immutable there, so the
    * reference line never changes {@code vector} and explosion knockback is silently dropped from
    * the freeze. Assigning the sum back is the intended behaviour; do not "align" this to the
    * reference.</p>
    */
   public static void performAction(Vec3 vec) {
      if (vector != null) {
         vector = vector.add(vec.x, vec.y, vec.z);
      }
   }
}
