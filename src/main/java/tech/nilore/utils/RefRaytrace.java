package tech.nilore.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import tech.nilore.utils.rotation.Rotation;

/** Block raycast used by the ported movement simulator (distinct from the client's own helper). */
public final class RefRaytrace {
   private static final Minecraft mc = Minecraft.getInstance();

   private RefRaytrace() {
   }

   public static BlockHitResult raycast(double distance, Rotation rotation, boolean includeFluids, float partialTick) {
      if (mc.player == null || mc.level == null) {
         return null;
      }

      Vec3 eye = mc.player.getEyePosition(partialTick);
      Vec3 direction = Vec3.directionFromRotation(rotation.getPitch(), rotation.getYaw());
      Vec3 end = eye.add(direction.scale(distance));
      HitResult hit = mc.level.clip(new ClipContext(eye, end,
              ClipContext.Block.COLLIDER,
              includeFluids ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE,
              mc.player));
      return hit instanceof BlockHitResult block ? block : null;
   }
}
