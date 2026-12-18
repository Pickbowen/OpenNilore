package tech.nilore.utils;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.state.BlockState;
import tech.nilore.utils.rotation.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;

public final class BlockRaycastHelper {
   private BlockRaycastHelper() {
   }

   public static BlockHitResult raycastHit(LocalPlayer player, ClientLevel world, BlockPos pos, Rotation rotation, boolean flag) {
      if (rotation == null) {
         return null;
      }

      Vec3 eyePos = player.getEyePosition();
      Vec3 vec = eyePos.add(Vec3.directionFromRotation(rotation.getPitch(), rotation.getYaw()).scale(player.blockInteractionRange()));
      return raycast(player, world, pos, eyePos, vec, flag);
   }

   public static BlockHitResult raycastHit(LocalPlayer player, ClientLevel world, BlockPos pos, boolean flag) {
      Vec3 eyePos = player.getEyePosition();
      Vec3 vec = eyePos.add(Vec3.atCenterOf(pos).subtract(eyePos).normalize().scale(player.blockInteractionRange()));
      return raycast(player, world, pos, eyePos, vec, flag);
   }

   private static BlockHitResult raycast(LocalPlayer player, ClientLevel world, BlockPos pos, Vec3 vec, Vec3 vec2, boolean flag) {
      if (world.getWorldBorder().isWithinBounds(pos) && player.isWithinBlockInteractionRange(pos, 0.0)) {
         BlockHitResult hitResult;
         if (flag) {
            hitResult = world.clip(new ClipContext(vec, vec2, Block.OUTLINE, Fluid.NONE, player));
         } else {
            BlockState blockState = world.getBlockState(pos);
            hitResult = world.clipWithInteractionOverride(vec, vec2, pos, blockState.getShape(world, pos), blockState);
         }

         return hitResult != null && hitResult.getType() == Type.BLOCK && hitResult.getBlockPos().equals(pos) ? hitResult : null;
      } else {
         return null;
      }
   }
}
