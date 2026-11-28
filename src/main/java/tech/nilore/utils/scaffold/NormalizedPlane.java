package tech.nilore.utils.scaffold;

import net.minecraft.world.phys.Vec3;

public record NormalizedPlane(Vec3 pos, Vec3 normalVec) {
   private static boolean nearly(double a, double b) {
      return Math.abs(a - b) < 1.0E-5;
   }

   public Double intersectionPhi(Line line) {
      double d = this.pos.dot(this.normalVec);
      double e = line.direction.dot(this.normalVec);
      return nearly(e, 0.0) ? null : (d - line.position.dot(this.normalVec)) / e;
   }

   public Vec3 intersection(Line line) {
      Double phi = this.intersectionPhi(line);
      return phi != null ? line.getPositionChcked(phi) : null;
   }

   public Line intersection(NormalizedPlane other) {
      double x1 = other.normalVec.x;
      double y1 = other.normalVec.y;
      double z1 = other.normalVec.z;
      double v1 = other.normalVec.dot(other.pos);
      double x2 = this.normalVec.x;
      double y2 = this.normalVec.y;
      double z2 = this.normalVec.z;
      double v2 = this.normalVec.dot(this.pos);
      double dY = x2 * z1 - x1 * z2;
      double dXZ = x2 * y1 - x1 * y2;
      if (!nearly(dY, 0.0)) {
         return new Line(
            new Vec3((-v1 * z2 + v2 * z1) / dY, 0.0, (v1 * x2 - v2 * x1) / dY),
            new Vec3((-z1 * y2 + z2 * y1) / dY, 1.0, (x1 * y2 - x2 * y1) / dY)
         );
      } else {
         return !nearly(dXZ, 0.0)
            ? new Line(
               new Vec3((-v1 * y2 + v2 * y1) / dXZ, (v1 * x2 - v2 * x1) / dXZ, 0.0),
               new Vec3((-y1 * z2 + y2 * z1) / dXZ, (x1 * z2 - x2 * z1) / dXZ, 1.0)
            )
            : null;
      }
   }

   public static NormalizedPlane fromPoints(Vec3 a, Vec3 b, Vec3 c) {
      Vec3 ab = b.subtract(a);
      Vec3 ac = c.subtract(a);
      return fromParams(a, ab, ac);
   }

   public static NormalizedPlane fromParams(Vec3 base, Vec3 directionA, Vec3 directionB) {
      Vec3 normalVec = directionA.cross(directionB).normalize();
      if (nearly(normalVec.lengthSqr(), 0.0)) {
         throw new IllegalArgumentException("Points must not be on the same line");
      } else {
         return new NormalizedPlane(base, normalVec);
      }
   }
}
