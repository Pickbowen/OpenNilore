package tech.nilore.utils.scaffold;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class Line {
   public final Vec3 position;
   public final Vec3 direction;

   public Line(Vec3 position, Vec3 direction) {
      this.position = position;
      this.direction = direction;
   }

   public static Line fromPoints(Vec3 p1, Vec3 p2, boolean normalized) {
      Vec3 direction = p2.subtract(p1);
      Vec3 finalDirection = normalized ? direction.normalize() : direction;
      return new Line(p1, finalDirection);
   }

   public Vec3 getNearestPointTo(Vec3 point) {
      NormalizedPlane plane = new NormalizedPlane(point, this.direction);
      Vec3 intersection = plane.intersection(this);
      return intersection != null ? intersection : point;
   }

   public double squaredDistanceTo(Vec3 point) {
      return this.getNearestPointTo(point).distanceToSqr(point);
   }

   public Vec3 getPositionChcked(double phi) {
      return this.getPosition(phi);
   }

   public Vec3 getPosition(double phi) {
      return this.position.add(this.direction.scale(phi));
   }

   public double getPhiForPoint(Vec3 point) {
      Vec3 fromPosition = point.subtract(this.position);
      double[][] possibleCoordinates = new double[][]{
         {fromPosition.x, this.direction.x},
         {fromPosition.y, this.direction.y},
         {fromPosition.z, this.direction.z}
      };
      List<double[]> filtered = Arrays.stream(possibleCoordinates)
         .filter(arr -> !nearly(arr[1], 0.0))
         .collect(Collectors.toList());
      double directionAvg = filtered.stream().mapToDouble(arr -> arr[1]).average().orElse(0.0);
      double[] minAvgDistPair = filtered.stream()
         .min(Comparator.comparingDouble(arr -> Math.abs(arr[1] - directionAvg)))
         .orElse(filtered.get(0));
      return minAvgDistPair[0] / minAvgDistPair[1];
   }

   public Line.NearestPointsResult getNearestPointsTo(Line other) {
      double[] phis = this.getNearestPhisTo(other);
      return phis == null ? null : new Line.NearestPointsResult(this.getPosition(phis[0]), other.getPosition(phis[1]));
   }

   private double[] getNearestPhisTo(Line other) {
      Double phi1 = this.calculateNearestPhiTo(other);
      Double phi2 = other.calculateNearestPhiTo(this);
      return phi1 != null && phi2 != null ? new double[]{phi1, phi2} : null;
   }

   public Vec3 getPointOnBoxInDirection(AABB box) {
      return Arrays.stream(Direction.values())
         .map(dir -> {
            double positionCoordinate = getComponentAlongAxis(this.position, dir.getAxis());
            double directionCoordinate = getComponentAlongAxis(this.direction, dir.getAxis());
            Double factor = this.computeIntersection(getCoordinate(box, dir), positionCoordinate, directionCoordinate);
            if (factor == null) {
               return null;
            } else {
               Vec3 pointOnFace = Vec3.atLowerCornerOf(dir.getUnitVec3i()).scale(factor);
               Vec3 directionalPointsOnFace = this.position.add(this.direction.normalize().scale(factor));
               return preferOver(pointOnFace, directionalPointsOnFace);
            }
         })
         .filter(vec -> vec != null)
         .min(Comparator.comparingDouble(vec -> this.position.distanceToSqr(vec)))
         .orElse(null);
   }

   private Double computeIntersection(double plane, double pos, double dir) {
      if (nearly(dir, 0.0)) {
         return null;
      } else {
         double t = (plane - pos) / dir;
         return t > 0.0 ? t : null;
      }
   }

   protected Double calculateNearestPhiTo(Line other) {
      double pos1X = other.position.x;
      double pos1Y = other.position.y;
      double pos1Z = other.position.z;
      double dir1X = other.direction.x;
      double dir1Y = other.direction.y;
      double dir1Z = other.direction.z;
      double pos2X = this.position.x;
      double pos2Y = this.position.y;
      double pos2Z = this.position.z;
      double dir2X = this.direction.x;
      double dir2Y = this.direction.y;
      double dir2Z = this.direction.z;
      double divisor = (dir1Y * dir1Y + dir1X * dir1X) * dir2Z * dir2Z
         + (-2.0 * dir1Y * dir1Z * dir2Y - 2.0 * dir1X * dir1Z * dir2X) * dir2Z
         + (dir1Z * dir1Z + dir1X * dir1X) * dir2Y * dir2Y
         - 2.0 * dir1X * dir1Y * dir2X * dir2Y
         + (dir1Z * dir1Z + dir1Y * dir1Y) * dir2X * dir2X;
      if (nearly(divisor, 0.0)) {
         return null;
      } else {
         return -(
               ((dir1Y * dir1Y + dir1X * dir1X) * dir2Z - dir1Y * dir1Z * dir2Y - dir1X * dir1Z * dir2X) * pos2Z
                  + (-dir1Y * dir1Z * dir2Z + (dir1Z * dir1Z + dir1X * dir1X) * dir2Y - dir1X * dir1Y * dir2X) * pos2Y
                  + (-dir1X * dir1Z * dir2Z - dir1X * dir1Y * dir2Y + (dir1Z * dir1Z + dir1Y * dir1Y) * dir2X) * pos2X
                  + ((-dir1Y * dir1Y - dir1X * dir1X) * dir2Z + dir1Y * dir1Z * dir2Y + dir1X * dir1Z * dir2X) * pos1Z
                  + (dir1Y * dir1Z * dir2Z + (-dir1Z * dir1Z - dir1X * dir1X) * dir2Y + dir1X * dir1Y * dir2X) * pos1Y
                  + (dir1X * dir1Z * dir2Z + dir1X * dir1Y * dir2Y + (-dir1Z * dir1Z - dir1Y * dir1Y) * dir2X) * pos1X
            )
            / divisor;
      }
   }

   @Override
   public String toString() {
      return "Line(position=" + this.position + ", direction=" + this.direction + ")";
   }

   private static boolean nearly(double a, double b) {
      return Math.abs(a - b) < 1.0E-5;
   }

   private static double getComponentAlongAxis(Vec3 vec, Axis axis) {
      return axis.choose(vec.x, vec.y, vec.z);
   }

   private static double getCoordinate(AABB box, Direction dir) {
      return switch (dir) {
         case DOWN -> box.minY;
         case UP -> box.maxY;
         case NORTH -> box.minZ;
         case SOUTH -> box.maxZ;
         case WEST -> box.minX;
         case EAST -> box.maxX;
      };
   }

   private static Vec3 preferOver(Vec3 a, Vec3 b) {
      double x = a.x == 0.0 ? b.x : a.x;
      double y = a.y == 0.0 ? b.y : a.y;
      double z = a.z == 0.0 ? b.z : a.z;
      return new Vec3(x, y, z);
   }

   public static class NearestPointsResult {
      public final Vec3 point1;
      public final Vec3 point2;

      public NearestPointsResult(Vec3 point1, Vec3 point2) {
         this.point1 = point1;
         this.point2 = point2;
      }
   }
}
