package tech.nilore.utils.scaffold;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import tech.nilore.utils.MathRandomUtils;
import tech.nilore.utils.rotation.Rotation;

/** Block-face aim solver, ported verbatim from the reference client. */
public final class FaceSolver {
   private FaceSolver() {
   }

   public static Rotation computeRotation(BlockPos pos, Direction direction, float f, float f2) {
      LocalPlayer player = Minecraft.getInstance().player;
      if (player == null) {
         return new Rotation(f, 80.5F);
      }

      Rotation rotation = new Rotation(f, f2);
      if (BlockLookUtils.isValid(Minecraft.getInstance().player, rotation.getYaw(), rotation.getPitch(), pos, direction, true)) {
         return rotation;
      }

      BlockState blockState = player.level().getBlockState(pos);
      VoxelShape outlineShape = blockState.getShape(player.level(), pos);
      if (outlineShape.isEmpty()) {
         outlineShape = Shapes.block();
      }

      List boundingBoxes = outlineShape.toAabbs();
      Rotation rotation2 = null;
      Rotation rotation3 = null;
      double max_value = Double.MAX_VALUE;
      Vec3 vector = BlockLookUtils.vector;

      for (Object obj : boundingBoxes) {
         AABB box = (AABB)obj;
         AABB box2 = box.move(pos);
         Vec3 vec = null;
         ArrayList list = new ArrayList();
         List list2 = collectItems(box2, direction, vector, f);
         double max_value2 = Double.MAX_VALUE;

         for (Object obj2 : list2) {
            Vec3 vec2 = (Vec3)obj2;
            Rotation rotationFromDelta = getRotationFromDelta(vec2.subtract(vector));
            if (Math.abs(rotationFromDelta.getPitch()) > 89.9F) {
               rotationFromDelta.setYaw(f);
            }

            if (BlockLookUtils.isValid(Minecraft.getInstance().player, rotationFromDelta.getYaw(), rotationFromDelta.getPitch(), pos, direction, true)) {
               double d = rotationFromDelta.getYaw() - f;
               double d2 = Math.abs(((d + 180.0) % 360.0 + 360.0) % 360.0 - 180.0);
               if (d2 < max_value2) {
                  max_value2 = d2;
                  rotation2 = rotationFromDelta;
                  vec = vec2;
               }
            }
         }

         if (vec != null) {
            list.add(vec);
         }

         Vec3 vec3 = computePosition(box2, direction, vector, f, (float)(0.05 + Math.random() * 0.05));
         rotation3 = getRotationFromDelta(vec3.subtract(vector));
         Rotation rotationFromDelta2 = getRotationFromDelta(vec3.subtract(vector));
         if (BlockLookUtils.isValid(Minecraft.getInstance().player, rotationFromDelta2.getYaw(), rotationFromDelta2.getPitch(), pos, direction, true)) {
            list.add(vec3);
         }

         for (Object obj3 : list) {
            Vec3 vec4 = (Vec3)obj3;
            Rotation rotationFromDelta3 = getRotationFromDelta(vec4.subtract(vector));
            if (Math.abs(rotationFromDelta3.getPitch()) > 89.9F) {
               rotationFromDelta3.setYaw(f);
            }

            double d3 = rotationFromDelta3.getYaw() - f;
            double d4 = Math.abs(((d3 + 180.0) % 360.0 + 360.0) % 360.0 - 180.0);
            if (d4 < max_value) {
               max_value = d4;
               rotation2 = rotationFromDelta3;
            }
         }
      }

      return rotation2 != null ? rotation2 : rotation3;
   }

   public static List<Vec3> collectItems(AABB box, Direction direction, Vec3 vec, float f) {
      ArrayList list = new ArrayList();
      double d = (float)(0.1 + Math.random() * 0.05);
      if (direction.getAxis() == Axis.Y) {
         double d2 = direction == Direction.UP ? box.maxY : box.minY;
         double clamped = Mth.clamp(vec.x, box.minX + d, box.maxX - d);
         double clamped2 = Mth.clamp(vec.z, box.minZ + d, box.maxZ - d);
         list.add(new Vec3(clamped, d2, clamped2));
         double d3 = (box.minX + box.maxX) * 0.5;
         double d4 = (box.minZ + box.maxZ) * 0.5;
         list.add(new Vec3(d3, d2, d4));
      } else {
         double d5;
         if (direction.getAxis() == Axis.X) {
            if (direction == Direction.EAST) {
               d5 = box.maxX;
            } else {
               d5 = box.minX;
            }
         } else {
            d5 = (box.minX + box.maxX) * 0.5;
         }

         double d6 = (box.minY + box.maxY) * 0.5;
         double d7;
         if (direction.getAxis() == Axis.Z) {
            if (direction == Direction.SOUTH) {
               d7 = box.maxZ;
            } else {
               d7 = box.minZ;
            }
         } else {
            d7 = (box.minZ + box.maxZ) * 0.5;
         }

         list.add(new Vec3(d5, d6, d7));
         double d8 = Math.toRadians(f);
         double d9 = -Math.sin(d8);
         double d10 = Math.cos(d8);
         double d11 = d5;
         double d12 = d7;
         if (direction.getAxis() == Axis.Z) {
            double d13 = direction == Direction.SOUTH ? box.maxZ : box.minZ;
            if (Math.abs(d10) > 1.0E-4) {
               double d14 = (d13 - vec.z) / d10;
               if (d14 > 0.0) {
                  double d15 = vec.x + d14 * d9;
                  d11 = Mth.clamp(d15, box.minX + d, box.maxX - d);
                  d12 = d13;
               }
            }
         } else if (direction.getAxis() == Axis.X) {
            double d16 = direction == Direction.EAST ? box.maxX : box.minX;
            if (Math.abs(d9) > 1.0E-4) {
               double d17 = (d16 - vec.x) / d9;
               if (d17 > 0.0) {
                  double d18 = vec.z + d17 * d10;
                  d12 = Mth.clamp(d18, box.minZ + d, box.maxZ - d);
                  d11 = d16;
               }
            }
         }

         for (double i = box.minY + 0.1; i < box.maxY; i += 0.4) {
            list.add(new Vec3(d11, i, d12));
         }

         list.add(new Vec3(d11, box.maxY - 0.1, d12));
         list.add(new Vec3(d11, box.minY + 0.1, d12));
      }

      return list;
   }

   public static Vec3 computePosition(AABB box, Direction direction, Vec3 vec, float f, double d) {
      double d2;
      if (direction.getAxis() == Axis.X) {
         if (direction == Direction.EAST) {
            d2 = box.maxX;
         } else {
            d2 = box.minX;
         }
      } else {
         d2 = (box.minX + box.maxX) * 0.5;
      }

      double d3;
      if (direction.getAxis() == Axis.Y) {
         if (direction == Direction.UP) {
            d3 = box.maxY;
         } else {
            d3 = box.minY;
         }
      } else {
         d3 = (box.minY + box.maxY) * 0.5;
      }

      double d4;
      if (direction.getAxis() == Axis.Z) {
         if (direction == Direction.SOUTH) {
            d4 = box.maxZ;
         } else {
            d4 = box.minZ;
         }
      } else {
         d4 = (box.minZ + box.maxZ) * 0.5;
      }

      Vec3 vec2 = new Vec3(d2, d3, d4);
      Vec3 vec3;
      Vec3 vec4;
      switch (direction.getAxis()) {
         case X:
            vec3 = new Vec3(0.0, 1.0, 0.0);
            vec4 = new Vec3(0.0, 0.0, 1.0);
            break;
         case Y:
            vec3 = new Vec3(1.0, 0.0, 0.0);
            vec4 = new Vec3(0.0, 0.0, 1.0);
            break;
         default:
            vec3 = new Vec3(1.0, 0.0, 0.0);
            vec4 = new Vec3(0.0, 1.0, 0.0);
      }

      double d5;
      if (vec3.x != 0.0) {
         d5 = box.maxX - box.minX;
      } else if (vec3.y != 0.0) {
         d5 = box.maxY - box.minY;
      } else {
         d5 = box.maxZ - box.minZ;
      }

      double d6 = d5 * 0.5;
      double d7;
      if (vec4.x != 0.0) {
         d7 = box.maxX - box.minX;
      } else if (vec4.y != 0.0) {
         d7 = box.maxY - box.minY;
      } else {
         d7 = box.maxZ - box.minZ;
      }

      double d8 = d7 * 0.5;
      double d9 = Math.toRadians(f + 90.0F);
      Vec3 vec5 = new Vec3(Math.cos(d9), 0.0, Math.sin(d9));
      Vec3 vec6 = new Vec3(direction.getStepX(), direction.getStepY(), direction.getStepZ());
      double d10 = vec6.dot(vec5);
      if (Math.abs(d10) > 1.0E-6) {
         double d11 = vec6.dot(vec2.subtract(vec)) / d10;
         if (d11 > 0.0) {
            Vec3 vec7 = vec.add(vec5.scale(d11));
            double d12 = vec7.subtract(vec2).dot(vec3);
            double d13 = vec7.subtract(vec2).dot(vec4);
            if (Math.abs(d12) <= d6 && Math.abs(d13) <= d8) {
               Vec3 vec8 = vec3;
               Vec3 vec9 = vec4;
               double d14 = d12;
               double d15 = d13;
               if (Math.abs(d12) >= d6 - 1.0E-4) {
                  d14 = Math.copySign(d6 - d, d12);
               }

               if (Math.abs(d13) >= d8 - 1.0E-4) {
                  d15 = Math.copySign(d8 - d, d13);
               }

               return vec2.add(vec8.scale(d14)).add(vec9.scale(d15));
            }
         }
      }

      Vec3 vec10 = vec3;
      Vec3 vec11 = vec4;
      Vec3 vec12 = vec.add(vec5.scale(100.0));
      double d16 = vec12.subtract(vec2).dot(vec10);
      double d17 = vec12.subtract(vec2).dot(vec11);
      d16 = Math.max(-d6, Math.min(d6, d16));
      d17 = Math.max(-d8, Math.min(d8, d17));
      double d18 = d16;
      double d19 = d17;
      if (Math.abs(d16) >= d6 - 1.0E-4) {
         d18 = Math.copySign(d6 - d, d16);
      }

      if (Math.abs(d17) >= d8 - 1.0E-4) {
         d19 = Math.copySign(d8 - d, d17);
      }

      return vec2.add(vec10.scale(d18)).add(vec11.scale(d19));
   }

   private static Rotation getRotationFromDelta(Vec3 vec) {
      double horizDist = Mth.length(vec.x, vec.z);
      float f = (float)(Mth.atan2(vec.z, vec.x) * (180.0 / Math.PI)) - 90.0F;
      float f2 = (float)(-(Mth.atan2(vec.y, horizDist) * (180.0 / Math.PI)));
      return new Rotation(f, f2);
   }
}
