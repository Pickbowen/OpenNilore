package tech.nilore.utils.scaffold;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public class ScaffoldMovementPlanner {
   private static final Minecraft mc = Minecraft.getInstance();
   private static final int MAX_LAST_PLACE_BLOCKS = 4;
   private final Deque<BlockPos> lastPlacedBlocks = new ArrayDeque<>(4);
   private BlockPos lastPosition = null;

   public Line getOptimalMovementLine(ScaffoldDirectionalInput directionalInput) {
      Vec3 direction = this.chooseDirection(getMovementDirectionOfInput(mc.player.getYRot(), directionalInput));
      BlockPos blockUnderPlayer = this.findBlockPlayerStandsOn();
      if (blockUnderPlayer == null) {
         return null;
      } else {
         Line lastBlocksLine = this.fitLinesThroughLastPlacedBlocks();
         Vec3 lineBaseBlock;
         if (lastBlocksLine != null && !this.divergesTooMuchFromDirection(lastBlocksLine, direction)) {
            lineBaseBlock = lastBlocksLine.position;
         } else {
            lineBaseBlock = Vec3.atBottomCenterOf(blockUnderPlayer);
         }

         return new Line(new Vec3(lineBaseBlock.x + 0.5, mc.player.getY(), lineBaseBlock.z + 0.5), direction);
      }
   }

   public static float getMovementDirectionOfInput(float facingYaw, ScaffoldDirectionalInput input) {
      boolean forwards = input.isForward() && !input.isBack();
      boolean backwards = input.isBack() && !input.isForward();
      boolean left = input.isLeft() && !input.isRight();
      boolean right = input.isRight() && !input.isLeft();
      float actualYaw = facingYaw;
      float forward = 1.0F;
      if (backwards) {
         actualYaw = facingYaw + 180.0F;
         forward = -0.5F;
      } else if (forwards) {
         forward = 0.5F;
      }

      if (left) {
         actualYaw -= 90.0F * forward;
      }

      if (right) {
         actualYaw += 90.0F * forward;
      }

      return actualYaw;
   }

   private boolean divergesTooMuchFromDirection(Line lastBlocksLine, Vec3 direction) {
      double dot = lastBlocksLine.direction.dot(direction);
      double angleRad = Math.acos(Mth.clamp(dot, -1.0, 1.0));
      double angleDeg = Math.toDegrees(angleRad);
      return Math.abs(angleDeg) > 50.0;
   }

   private Line fitLinesThroughLastPlacedBlocks() {
      List<BlockPos> lastPlacedBlocksToConsider = new ArrayList<>(this.lastPlacedBlocks);
      int size = lastPlacedBlocksToConsider.size();
      if (size < 2) {
         return null;
      } else {
         BlockPos block0 = lastPlacedBlocksToConsider.get(size - 2);
         BlockPos block1 = lastPlacedBlocksToConsider.get(size - 1);
         Vec3 avgPos = new Vec3(
            (block0.getX() + block1.getX()) / 2.0,
            (block0.getY() + block1.getY()) / 2.0,
            (block0.getZ() + block1.getZ()) / 2.0
         );
         Vec3 dir = new Vec3(block1.getX() - block0.getX(), block1.getY() - block0.getY(), block1.getZ() - block0.getZ()).normalize();
         return new Line(avgPos, dir);
      }
   }

   private BlockPos findBlockPlayerStandsOn() {
      double[] offsetsToTry = new double[]{0.301, 0.0, -0.301};
      List<BlockPos> candidates = new ArrayList<>();

      for (double xOffset : offsetsToTry) {
         for (double zOffset : offsetsToTry) {
            BlockPos playerPos = new BlockPos(
               (int)Math.floor(mc.player.getX() + xOffset),
               (int)Math.floor(mc.player.getY() - 1.0),
               (int)Math.floor(mc.player.getZ() + zOffset)
            );
            if (!mc.level.getBlockState(playerPos).getCollisionShape(mc.level, playerPos).isEmpty()) {
               candidates.add(playerPos);
            }
         }
      }

      BlockPos lastPlacedBlock = this.lastPlacedBlocks.peekLast();
      if (lastPlacedBlock != null && candidates.contains(lastPlacedBlock)) {
         return lastPlacedBlock;
      } else if (this.lastPosition != null && candidates.contains(this.lastPosition)) {
         return this.lastPosition;
      } else if (!candidates.isEmpty()) {
         this.lastPosition = candidates.get(0);
         return this.lastPosition;
      } else {
         return null;
      }
   }

   private Vec3 chooseDirection(float currentAngle) {
      double currentDirection = currentAngle / 180.0 * 4.0 + 4.0;
      double newDirectionNumber = Math.round(currentDirection);
      double newDirectionAngle = Math.toRadians(Mth.wrapDegrees((newDirectionNumber - 4.0) / 4.0 * 180.0 + 90.0));
      return new Vec3(Math.cos(newDirectionAngle), 0.0, Math.sin(newDirectionAngle));
   }

   public void trackPlacedBlock(BlockPos target) {
      this.lastPlacedBlocks.add(target);
      while (this.lastPlacedBlocks.size() > MAX_LAST_PLACE_BLOCKS) {
         this.lastPlacedBlocks.pollFirst();
      }
   }

   public void reset() {
      this.lastPosition = null;
      this.lastPlacedBlocks.clear();
   }
}
