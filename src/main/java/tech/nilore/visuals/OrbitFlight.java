package tech.nilore.visuals;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** The same three phase offsets are sampled in the hand, in flight and at the victim. */
final class OrbitFlight {
    static final int COUNT = 3;
    static final double DURATION = 10.0;
    private static final double TAU = 2.0 * Math.PI;
    private final Vec3[] last = new Vec3[COUNT];
    private final Vec3[] velocity = new Vec3[COUNT];
    private final Vec3[] from = new Vec3[COUNT];
    private final Vec3[] tangent = new Vec3[COUNT];
    private final float[] lastRadius = new float[COUNT], fromRadius = new float[COUNT];
    private double sampledAt = Double.NaN, startedAt;

    static Vector3f offset(int mote, double time, Vector3f out) {
        // All angular frequencies have an integer number of turns per 4096 ticks.
        double phase = TAU * (time % 4096.0) / 4096.0;
        double angle = phase * 95.0 + mote * TAU / COUNT;
        double node = phase * 11.0 + mote * 0.55;
        double x = Math.cos(angle), z = Math.sin(angle);
        return out.set((float)(x * Math.cos(node) - z * Math.sin(node)),
                (float)Math.sin(angle + node), (float)(x * Math.sin(node) + z * Math.cos(node)));
    }

    void record(Vec3[] positions, float[] radii, double now) {
        double dt = now - sampledAt;
        for (int i = 0; i < COUNT; i++) {
            if (dt > 0.0001 && dt <= 2.0 && last[i] != null) {
                Vec3 v = positions[i].subtract(last[i]).scale(1.0 / dt);
                velocity[i] = v.lengthSqr() > 0.25 ? v.normalize().scale(0.5) : v;
            } else if (!(dt >= 0 && dt <= 2.0)) {
                velocity[i] = Vec3.ZERO;
            }
            last[i] = positions[i];
            lastRadius[i] = radii[i];
        }
        sampledAt = now;
    }

    boolean hasSample() { return last[0] != null; }

    Vec3 position(int mote) { return last[mote]; }

    float radius(int mote) { return lastRadius[mote]; }

    void depart(double now) {
        System.arraycopy(last, 0, from, 0, COUNT);
        System.arraycopy(lastRadius, 0, fromRadius, 0, COUNT);
        System.arraycopy(velocity, 0, tangent, 0, COUNT);
        startedAt = now;
    }

    boolean blend(Vec3[] destinations, float[] radii, double now) {
        double u = Math.clamp((now - startedAt) / DURATION, 0.0, 1.0);
        if (u == 1.0) return true;
        double smooth = u * u * (3.0 - 2.0 * u);
        double drift = DURATION * u * (1.0 - u) * (1.0 - u);
        double lift = 3.0 * u * u * (1.0 - u) * (1.0 - u);
        for (int i = 0; i < COUNT; i++) {
            destinations[i] = from[i].lerp(destinations[i], smooth).add(tangent[i].scale(drift)).add(0, lift, 0);
            radii[i] = (float)(fromRadius[i] + smooth * (radii[i] - fromRadius[i]));
        }
        return false;
    }

    void clear() {
        java.util.Arrays.fill(last, null);
        sampledAt = Double.NaN;
    }
}
