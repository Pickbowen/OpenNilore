package tech.nilore.utils.misc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public record PosRecord(BlockPos pos, Direction facing) {
   public BlockPos getPos() {
      return this.pos;
   }

   public Direction getFacing() {
      return this.facing;
   }
}
