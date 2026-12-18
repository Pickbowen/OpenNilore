package tech.nilore.utils.scaffold;

import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import tech.nilore.utils.rotation.Rotation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public final class BlockLookUtils {
   private static final double DEFAULT_DOUBLE = 1.0E-7;
   public static Vec3 vector = null;
   private static Minecraft mc = Minecraft.getInstance();

   public static boolean isValid(Rotation rotation, BlockPos pos, Direction direction, boolean flag) {
      return isValid(mc.player, rotation.getYaw(), rotation.getPitch(), pos, direction, flag, BlockLookUtils::isValidBlock);
   }

   public static boolean isValid(Player player, float f, float f2, BlockPos pos, Direction direction, boolean flag) {
      return isValid(player, f, f2, pos, direction, flag, BlockLookUtils::isValidBlock);
   }

   public static boolean isValid(Rotation rotation, BlockPos pos, Direction direction, boolean flag, Predicate<BlockState> predicate) {
      return isValid(mc.player, rotation.getYaw(), rotation.getPitch(), pos, direction, flag, predicate);
   }

   public static boolean isValid(Player player, float f, float f2, BlockPos pos, Direction direction, boolean flag, Predicate<BlockState> predicate) {
      if (player != null && direction != null) {
         BlockHitResult hitResult = raycast(f, f2, predicate);
         return hitResult != null
            && pos.getX() == hitResult.getBlockPos().getX()
            && pos.getY() == hitResult.getBlockPos().getY()
            && pos.getZ() == hitResult.getBlockPos().getZ()
            && (direction == hitResult.getDirection() || !flag);
      } else {
         return false;
      }
   }

   public static void performAction() {
      if (mc.player != null) {
         vector = mc.player.getEyePosition();
      }
   }

   private static Vec3 rayOrigin() {
      if (vector != null) {
         return vector;
      } else {
         return mc.player != null ? mc.player.getEyePosition() : Vec3.ZERO;
      }
   }

   @Nullable
   private static Direction getDirection(Vec3 vec, AABB box) {
      if (Math.abs(vec.x - box.minX) < 1.0E-7) {
         return Direction.WEST;
      } else if (Math.abs(vec.x - box.maxX) < 1.0E-7) {
         return Direction.EAST;
      } else if (Math.abs(vec.y - box.minY) < 1.0E-7) {
         return Direction.DOWN;
      } else if (Math.abs(vec.y - box.maxY) < 1.0E-7) {
         return Direction.UP;
      } else if (Math.abs(vec.z - box.minZ) < 1.0E-7) {
         return Direction.NORTH;
      } else {
         return Math.abs(vec.z - box.maxZ) < 1.0E-7 ? Direction.SOUTH : null;
      }
   }

   public static BlockHitResult raycastHit(float x, float y) {
      return raycast(x, y, BlockLookUtils::isValidBlock);
   }

   public static BlockHitResult raycast(float f, float f2, Predicate<BlockState> predicate) {
      Minecraft instance = Minecraft.getInstance();
      double blockInteractionRange = instance.player.blockInteractionRange();
      if (f == 0.0F && f2 == 0.0F) {
         return null;
      }

      Vec3 vec = rayOrigin();
      Vec3 vec2 = Vec3.directionFromRotation(f2, f);
      Vec3 vec3 = vec.add(vec2.scale(blockInteractionRange));
      if (vec2.x == 0.0) {
         vec2 = new Vec3(1.0E-7, vec2.y, vec2.z);
      }

      if (vec2.y == 0.0) {
         vec2 = new Vec3(vec2.x, 1.0E-7, vec2.z);
      }

      if (vec2.z == 0.0) {
         vec2 = new Vec3(vec2.x, vec2.y, 1.0E-7);
      }

      BlockPos pos = BlockPos.containing(vec);
      int n = (int)Math.signum(vec2.x);
      int n2 = (int)Math.signum(vec2.y);
      int n3 = (int)Math.signum(vec2.z);
      double d = n > 0 ? pos.getX() + 1 : pos.getX();
      double d2 = n2 > 0 ? pos.getY() + 1 : pos.getY();
      double d3 = n3 > 0 ? pos.getZ() + 1 : pos.getZ();
      double d4 = (d - vec.x) / vec2.x;
      double d5 = (d2 - vec.y) / vec2.y;
      double d6 = (d3 - vec.z) / vec2.z;
      double d7 = n / vec2.x;
      double d8 = n2 / vec2.y;
      double d9 = n3 / vec2.z;
      Level world = mc.player.level();

      while (vec.distanceTo(pos.getCenter()) <= blockInteractionRange) {
         if (!world.isEmptyBlock(pos)) {
            BlockState blockState = world.getBlockState(pos);
            if (!predicate.test(blockState)) {
               FluidState fluidState = world.getFluidState(pos);
               VoxelShape shape;
               if (fluidState != null && fluidState.isSource() && fluidState.getType() == Fluids.WATER) {
                  shape = Shapes.block();
               } else {
                  shape = blockState.getCollisionShape(world, pos, CollisionContext.of(instance.player));
               }

               if (!shape.isEmpty()) {
                  for (AABB box : shape.toAabbs()) {
                     AABB box2 = box.move(pos);
                     Optional hitResult = box2.clip(vec, vec3);
                     if (hitResult.isPresent()) {
                        Vec3 vec4 = (Vec3)hitResult.get();
                        Direction direction2 = getDirection2(vec4, box2);
                        boolean flag = box2.contains(vec);
                        return new BlockHitResult(vec4, direction2, pos, flag);
                     }
                  }
               }
            }
         }

         if (d4 < d5) {
            if (d4 < d6) {
               pos = pos.offset(n, 0, 0);
               d4 += d7;
            } else {
               pos = pos.offset(0, 0, n3);
               d6 += d9;
            }
         } else if (d5 < d6) {
            pos = pos.offset(0, n2, 0);
            d5 += d8;
         } else {
            pos = pos.offset(0, 0, n3);
            d6 += d9;
         }
      }

      return null;
   }

   public static boolean isValidBlock(BlockState state) {
      Block block = state.getBlock();
      return block instanceof BushBlock
         || block instanceof SnowLayerBlock
         || block instanceof AirBlock
         || block instanceof TallGrassBlock
         || block instanceof LiquidBlock;
   }

   private static Direction getDirection2(Vec3 vec, AABB box) {
      double d = 1.0E-7;
      if (Math.abs(vec.x - box.minX) <= 1.0E-7) {
         return Direction.WEST;
      }

      if (Math.abs(vec.x - box.maxX) <= 1.0E-7) {
         return Direction.EAST;
      }

      if (Math.abs(vec.y - box.minY) <= 1.0E-7) {
         return Direction.DOWN;
      }

      if (Math.abs(vec.y - box.maxY) <= 1.0E-7) {
         return Direction.UP;
      }

      if (Math.abs(vec.z - box.minZ) <= 1.0E-7) {
         return Direction.NORTH;
      }

      if (Math.abs(vec.z - box.maxZ) <= 1.0E-7) {
         return Direction.SOUTH;
      }

      double d2 = Math.abs(vec.x - box.minX);
      double d3 = Math.abs(vec.x - box.maxX);
      double d4 = Math.abs(vec.y - box.minY);
      double d5 = Math.abs(vec.y - box.maxY);
      double d6 = Math.abs(vec.z - box.minZ);
      double d7 = Math.abs(vec.z - box.maxZ);
      double d8 = d2;
      Direction west = Direction.WEST;
      if (d3 < d8) {
         d8 = d3;
         west = Direction.EAST;
      }

      if (d4 < d8) {
         d8 = d4;
         west = Direction.DOWN;
      }

      if (d5 < d8) {
         d8 = d5;
         west = Direction.UP;
      }

      if (d6 < d8) {
         d8 = d6;
         west = Direction.NORTH;
      }

      if (d7 < d8) {
         west = Direction.SOUTH;
      }

      return west;
   }

   public static BlockHitResult raycast(float x, float y) {
      Minecraft instance = Minecraft.getInstance();
      double blockInteractionRange = instance.player.blockInteractionRange();
      Vec3 vec = rayOrigin();
      Vec3 vec2 = Vec3.directionFromRotation(y, x);
      Vec3 vec3 = vec.add(vec2.scale(blockInteractionRange));
      if (vec2.x == 0.0) {
         vec2 = new Vec3(1.0E-7, vec2.y, vec2.z);
      }

      if (vec2.y == 0.0) {
         vec2 = new Vec3(vec2.x, 1.0E-7, vec2.z);
      }

      if (vec2.z == 0.0) {
         vec2 = new Vec3(vec2.x, vec2.y, 1.0E-7);
      }

      BlockPos pos = BlockPos.containing(vec);
      int n = (int)Math.signum(vec2.x);
      int n2 = (int)Math.signum(vec2.y);
      int n3 = (int)Math.signum(vec2.z);
      double d = n > 0 ? pos.getX() + 1 : pos.getX();
      double d2 = n2 > 0 ? pos.getY() + 1 : pos.getY();
      double d3 = n3 > 0 ? pos.getZ() + 1 : pos.getZ();
      double d4 = (d - vec.x) / vec2.x;
      double d5 = (d2 - vec.y) / vec2.y;
      double d6 = (d3 - vec.z) / vec2.z;
      double d7 = n / vec2.x;
      double d8 = n2 / vec2.y;
      double d9 = n3 / vec2.z;

      while (vec.distanceTo(pos.getCenter()) <= blockInteractionRange) {
         if (!mc.player.level().isEmptyBlock(pos) && isValidBlockEx(mc.player.level().getBlockState(pos))) {
            AABB box = new AABB(pos);
            Optional hitResult = box.clip(vec, vec3);
            if (hitResult.isPresent()) {
               Vec3 vec4 = (Vec3)hitResult.get();
               Direction direction = getDirection(vec4, box);
               boolean flag = box.contains(vec);
               return new BlockHitResult(vec4, direction, pos, flag);
            }
         }

         if (d4 < d5) {
            if (d4 < d6) {
               pos = pos.offset(n, 0, 0);
               d4 += d7;
            } else {
               pos = pos.offset(0, 0, n3);
               d6 += d9;
            }
         } else if (d5 < d6) {
            pos = pos.offset(0, n2, 0);
            d5 += d8;
         } else {
            pos = pos.offset(0, 0, n3);
            d6 += d9;
         }
      }

      return null;
   }

   private static boolean isValidBlockEx(BlockState state) {
      return state.getBlock() instanceof ChestBlock || state.getBlock() instanceof EnderChestBlock || state.getBlock() instanceof ShulkerBoxBlock;
   }

   public static double computeDouble(float f, float f2, Entity entity) {
      Vec3 dir = Vec3.directionFromRotation(f2, f).normalize();
      AABB boundingBox = entity.getBoundingBox();
      return computeDouble(rayOrigin(), dir, boundingBox);
   }

   public static boolean isHovered(float f, float f2, double d, Entity entity) {
      return isHovered(f, f2, d, entity.getBoundingBox());
   }

   public static boolean isHovered(float f, float f2, double d, AABB box) {
      if (box == null) {
         return false;
      }

      Vec3 vec = rayOrigin();
      ClientLevel world = Minecraft.getInstance().level;
      Vec3 dir = Vec3.directionFromRotation(f2, f).normalize();
      if (dir.lengthSqr() < 1.0E-12) {
         return false;
      }

      double d2 = computeDouble(vec, dir, box);
      return !Double.isFinite(d2) || d2 < 0.0 || d2 > d ? false : !isValid(world, vec, dir, d2, d, mc.player);
   }

   private static boolean isValid(Level world, Vec3 vec, Vec3 vec2, double d, double d2, Entity entity) {
      int n = Mth.floor(vec.x);
      int n2 = Mth.floor(vec.y);
      int n3 = Mth.floor(vec.z);
      int n4 = vec2.x > 0.0 ? 1 : (vec2.x < 0.0 ? -1 : 0);
      int n5 = vec2.y > 0.0 ? 1 : (vec2.y < 0.0 ? -1 : 0);
      int n6 = vec2.z > 0.0 ? 1 : (vec2.z < 0.0 ? -1 : 0);
      double d3 = computeDouble(vec.x, vec2.x, n, n4);
      double d4 = computeDouble(vec.y, vec2.y, n2, n5);
      double d5 = computeDouble(vec.z, vec2.z, n3, n6);
      double d6 = n4 != 0 ? 1.0 / Math.abs(vec2.x) : Double.POSITIVE_INFINITY;
      double d7 = n5 != 0 ? 1.0 / Math.abs(vec2.y) : Double.POSITIVE_INFINITY;
      double d8 = n6 != 0 ? 1.0 / Math.abs(vec2.z) : Double.POSITIVE_INFINITY;
      double d9 = Math.min(d, d2);
      if (isValid(world, vec, vec2, new BlockPos(n, n2, n3), d, entity)) {
         return true;
      }

      while (true) {
         if (d3 < d4) {
            if (d3 < d5) {
               if (d3 > d9) {
                  break;
               }

               n += n4;
               if (isValid(world, vec, vec2, new BlockPos(n, n2, n3), d, entity)) {
                  return true;
               }

               d3 += d6;
            } else {
               if (d5 > d9) {
                  break;
               }

               n3 += n6;
               if (isValid(world, vec, vec2, new BlockPos(n, n2, n3), d, entity)) {
                  return true;
               }

               d5 += d8;
            }
         } else if (d4 < d5) {
            if (d4 > d9) {
               break;
            }

            n2 += n5;
            if (isValid(world, vec, vec2, new BlockPos(n, n2, n3), d, entity)) {
               return true;
            }

            d4 += d7;
         } else {
            if (d5 > d9) {
               break;
            }

            n3 += n6;
            if (isValid(world, vec, vec2, new BlockPos(n, n2, n3), d, entity)) {
               return true;
            }

            d5 += d8;
         }
      }

      return false;
   }

   private static double computeDouble(double d, double d2, int n, int n2) {
      if (n2 == 0) {
         return Double.POSITIVE_INFINITY;
      }

      double d3 = n2 > 0 ? n + 1 : n;
      return (d3 - d) / d2;
   }

   private static boolean isValid(Level world, Vec3 vec, Vec3 vec2, BlockPos pos, double d, Entity entity) {
      BlockState blockState = world.getBlockState(pos);
      if (blockState.isAir()) {
         return false;
      }

      VoxelShape outlineShape = blockState.getShape(world, pos, entity != null ? CollisionContext.of(entity) : CollisionContext.empty());
      if (outlineShape.isEmpty()) {
         return false;
      }

      for (AABB box : outlineShape.toAabbs()) {
         AABB box2 = box.move(pos);
         double d2 = computeDouble(vec, vec2, box2);
         if (Double.isFinite(d2) && d2 >= 0.0 && d2 < d) {
            return true;
         }
      }

      return false;
   }

   public static double computeDouble(Vec3 vec, Vec3 vec2, AABB box) {
      double d = 0.0;
      double positive_infinity = Double.POSITIVE_INFINITY;
      if (!isHovered(vec.x, vec2.x, box.minX, box.maxX, BlockLookUtils.Inner.DEFAULT_DOUBLES)) {
         return Double.POSITIVE_INFINITY;
      }

      d = Math.max(d, BlockLookUtils.Inner.DEFAULT_DOUBLES[0]);
      positive_infinity = Math.min(positive_infinity, BlockLookUtils.Inner.DEFAULT_DOUBLES[1]);
      if (positive_infinity < d) {
         return Double.POSITIVE_INFINITY;
      }

      if (!isHovered(vec.y, vec2.y, box.minY, box.maxY, BlockLookUtils.Inner.DEFAULT_DOUBLES)) {
         return Double.POSITIVE_INFINITY;
      }

      d = Math.max(d, BlockLookUtils.Inner.DEFAULT_DOUBLES[0]);
      positive_infinity = Math.min(positive_infinity, BlockLookUtils.Inner.DEFAULT_DOUBLES[1]);
      if (positive_infinity < d) {
         return Double.POSITIVE_INFINITY;
      }

      if (!isHovered(vec.z, vec2.z, box.minZ, box.maxZ, BlockLookUtils.Inner.DEFAULT_DOUBLES)) {
         return Double.POSITIVE_INFINITY;
      }

      d = Math.max(d, BlockLookUtils.Inner.DEFAULT_DOUBLES[0]);
      positive_infinity = Math.min(positive_infinity, BlockLookUtils.Inner.DEFAULT_DOUBLES[1]);
      return positive_infinity < d ? Double.POSITIVE_INFINITY : d;
   }

   private static boolean isHovered(double d, double d2, double d3, double d4, double[] coords) {
      if (Math.abs(d2) < 1.0E-12) {
         if (!(d < d3) && !(d > d4)) {
            coords[0] = Double.NEGATIVE_INFINITY;
            coords[1] = Double.POSITIVE_INFINITY;
            return true;
         } else {
            return false;
         }
      } else {
         double d5 = 1.0 / d2;
         double d6 = (d3 - d) * d5;
         double d7 = (d4 - d) * d5;
         if (d6 > d7) {
            double d8 = d6;
            d6 = d7;
            d7 = d8;
         }

         coords[0] = d6;
         coords[1] = d7;
         return true;
      }
   }

   static {
   }


   private static final class Inner {
      public static final double[] DEFAULT_DOUBLES = new double[2];
   }
}
