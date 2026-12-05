package tech.nilore.visuals;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.opengl.GL33C.*;

/** Client-thread tick history and render-thread mesh. Both callbacks run on Minecraft's client thread. */
public final class EntityRibbons {
    private static final int SAMPLES = 40;
    private static final int MAX_TRAILS = 256;
    private static final double RANGE_SQ = 64.0 * 64.0;
    private static final double TELEPORT_SQ = 12.0 * 12.0;
    private static final double MOTION_SQ = 1.0e-6;
    private static final int FLOATS_PER_VERTEX = 7; // xyz, signed edge, freshness, arc length in blocks, hue offset

    private static final Map<UUID, Trail> byId = new HashMap<>(MAX_TRAILS * 2);
    // Active prefix, followed by free slots. Swap-removal never moves sample data.
    private static final Trail[] pool = new Trail[MAX_TRAILS];
    private static int active, tickNumber;
    private static ClientLevel world;

    private static final Vector3f[] points = new Vector3f[SAMPLES];
    private static final float[] freshness = new float[SAMPLES];
    private static final Vector3f incoming = new Vector3f(), outgoing = new Vector3f();
    private static final Vector3f tangent = new Vector3f(), side = new Vector3f(), lastSide = new Vector3f();
    private static final Vector3f boundsMin = new Vector3f(), boundsMax = new Vector3f();
    private static final FrustumIntersection frustum = new FrustumIntersection();
    private static FloatBuffer vertices, matrix;
    private static IntBuffer indices;
    private static int vao, vbo, ebo, vpLocation, phaseLocation;
    private static FxProgram program;

    static {
        for (int i = 0; i < pool.length; i++) pool[i] = new Trail();
        for (int i = 0; i < points.length; i++) points[i] = new Vector3f();
    }

    private EntityRibbons() {}

    private static final class Trail {
        final double[] x = new double[SAMPLES], y = new double[SAMPLES], z = new double[SAMPLES];
        UUID id;
        Entity entity;
        int next, count, seen, idleTicks;
        float halfWidth, hueOffset;

        void append(double px, double py, double pz) {
            x[next] = px;
            y[next] = py;
            z[next] = pz;
            next = (next + 1) % SAMPLES;
            count = Math.min(count + 1, SAMPLES);
        }
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (world != mc.level || !VisualConfig.trailsEnabled || mc.player == null) reset();
        if (!VisualConfig.trailsEnabled || mc.level == null || mc.player == null) return;
        world = mc.level;
        tickNumber++;
        Vec3 camera = mc.gameRenderer.getMainCamera().position();
        for (Entity e : world.entitiesForRendering()) {
            if (!(e instanceof LivingEntity || e instanceof Projectile) || !e.isAlive() || e.isSpectator()
                    || e.isInvisible() || e.distanceToSqr(camera) > RANGE_SQ
                    || (e == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson())) continue;
            sample(e);
        }
        for (int i = active - 1; i >= 0; i--) {
            Trail t = pool[i];
            if (t.seen == tickNumber && t.idleTicks < SAMPLES) continue;
            byId.remove(t.id);
            t.entity = null;
            t.id = null;
            pool[i] = pool[--active];
            pool[active] = t;
        }
    }

    private static void sample(Entity e) {
        double x = e.getX(), y = e.getY(), z = e.getZ();
        double step = distanceSq(x - e.xo, y - e.yo, z - e.zo);
        if (!Double.isFinite(step) || step > TELEPORT_SQ) return; // Unseen slots are released this tick.
        UUID id = e.getUUID();
        Trail t = byId.get(id);
        double lift = e.getBbHeight() * 0.45;
        if (t == null) {
            if (step < MOTION_SQ || active == MAX_TRAILS) return;
            t = pool[active++];
            t.id = id;
            t.entity = e;
            t.hueOffset = ((e.getType().getDescriptionId().hashCode() & 255) / 255.0f - 0.5f) * 0.36f;
            t.next = t.count = t.idleTicks = 0;
            t.append(e.xo, e.yo + lift, e.zo);
            byId.put(id, t);
        } else {
            int last = (t.next + SAMPLES - 1) % SAMPLES;
            // A correction can change both Minecraft tick endpoints, so compare our own history too.
            if (t.entity != e || distanceSq(x - t.x[last], y + lift - t.y[last], z - t.z[last]) > TELEPORT_SQ) return;
        }
        t.seen = tickNumber;
        t.halfWidth = Math.clamp(e.getBbWidth() * 0.22f, 0.06f, 0.32f);
        t.idleTicks = step < MOTION_SQ ? t.idleTicks + 1 : 0;
        t.append(x, y + lift, z);
    }

    private static double distanceSq(double x, double y, double z) {
        return x * x + y * y + z * z;
    }

    /** viewProjection transforms camera-relative world coordinates. Caller owns pass state and restoration. */
    public static void render(Matrix4f viewProjection, Vec3 camera, float partialTick) {
        if (!VisualConfig.trailsEnabled || world != Minecraft.getInstance().level) {
            reset();
            return;
        }
        if (active == 0) return;
        if (program == null) initGpu();
        float partial = Math.clamp(partialTick, 0.0f, 1.0f);
        vertices.clear();
        indices.clear();
        frustum.set(viewProjection);
        for (int i = 0; i < active; i++) {
            Trail t = pool[i];
            if (t.entity.isRemoved() || t.entity.isInvisible() || t.entity.distanceToSqr(camera) > RANGE_SQ) continue;
            int n = interpolate(t, camera, partial);
            float w = t.halfWidth;
            if (n >= 2 && frustum.testAab(boundsMin.x - w, boundsMin.y - w, boundsMin.z - w,
                    boundsMax.x + w, boundsMax.y + w, boundsMax.z + w)) writeMesh(n, w, t.hueOffset);
        }
        if (indices.position() == 0) return;
        vertices.flip();
        indices.flip();
        program.bind();
        glUniformMatrix4fv(vpLocation, false, viewProjection.get(matrix));
        glUniform1f(phaseLocation, ((tickNumber & 63) + partial) / 64.0f);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferSubData(GL_ARRAY_BUFFER, 0L, vertices);
        glBufferSubData(GL_ELEMENT_ARRAY_BUFFER, 0L, indices);
        glDrawElements(GL_TRIANGLES, indices.remaining(), GL_UNSIGNED_INT, 0L);
    }

    private static int interpolate(Trail t, Vec3 camera, float f) {
        int prev = (t.next - t.count + SAMPLES) % SAMPLES;
        int n = 0;
        boundsMin.set(Float.POSITIVE_INFINITY);
        boundsMax.set(Float.NEGATIVE_INFINITY);
        // Keep the spawn point until the ring fills. A full ring instead slides its tail every frame.
        if (t.count < SAMPLES) {
            n = addPoint(n, t.x[prev] - camera.x, t.y[prev] - camera.y, t.z[prev] - camera.z,
                    1.0f - (t.count - 2 + f) / (SAMPLES - 1));
        }
        for (int i = 1; i < t.count; i++) {
            int next = (prev + 1) % SAMPLES;
            n = addPoint(n,
                    (t.x[prev] - camera.x) + f * (t.x[next] - t.x[prev]),
                    (t.y[prev] - camera.y) + f * (t.y[next] - t.y[prev]),
                    (t.z[prev] - camera.z) + f * (t.z[next] - t.z[prev]),
                    1.0f - (t.count - 1 - i) / (float)(SAMPLES - 1));
            prev = next;
        }
        return n;
    }

    private static int addPoint(int n, double x, double y, double z, float life) {
        Vector3f p = points[n].set((float)x, (float)y, (float)z);
        // Keep the oldest time at coincident points so a stopped head fades in place.
        if (n > 0 && p.distanceSquared(points[n - 1]) < 1.0e-8f) return n;
        freshness[n] = life;
        boundsMin.min(p);
        boundsMax.max(p);
        return n + 1;
    }

    private static void writeMesh(int n, float halfWidth, float hueOffset) {
        int base = vertices.position() / FLOATS_PER_VERTEX;
        float arcLength = 0.0f;
        lastSide.zero();
        for (int i = 0; i < n; i++) {
            Vector3f p = points[i];
            if (i > 0) {
                p.sub(points[i - 1], incoming);
                float segmentLength = incoming.length(); // Coincident points were removed by addPoint.
                arcLength += segmentLength;
                incoming.div(segmentLength);
            }
            if (i + 1 < n) points[i + 1].sub(p, outgoing).normalize();
            float corner = 1.0f;
            if (i == 0) tangent.set(outgoing);
            else if (i == n - 1) tangent.set(incoming);
            else if (incoming.dot(outgoing) < -0.95f) {
                // Pinch the cusp. Averaging opposite unit vectors gives an undefined tangent.
                tangent.set(outgoing);
                corner = 0.0f;
            } else incoming.add(outgoing, tangent).normalize();

            tangent.cross(p, side);
            if (side.lengthSquared() < 1.0e-8f) {
                // Looking along the path: transport the last side into the new tangent plane.
                side.set(lastSide).fma(-lastSide.dot(tangent), tangent);
                if (side.lengthSquared() < 1.0e-8f) {
                    if (Math.abs(tangent.y) < 0.9f) side.set(0, 1, 0);
                    else side.set(1, 0, 0);
                    tangent.cross(side, side);
                }
            }
            side.normalize();
            if (side.dot(lastSide) < 0) side.negate();
            lastSide.set(side);
            float fade = Math.min(1.0f, arcLength / 0.75f);
            float taper = fade * fade * (3.0f - 2.0f * fade);
            float width = halfWidth * corner * (0.02f + 0.98f * taper) * (0.3f + 0.7f * freshness[i]);
            side.mul(width);
            vertex(p.x - side.x, p.y - side.y, p.z - side.z, -1, freshness[i], arcLength, hueOffset);
            vertex(p.x + side.x, p.y + side.y, p.z + side.z,  1, freshness[i], arcLength, hueOffset);
            if (i > 0) {
                int a = base + 2 * (i - 1);
                indices.put(a).put(a + 1).put(a + 2);
                indices.put(a + 2).put(a + 1).put(a + 3);
            }
        }
    }

    private static void vertex(float x, float y, float z, float edge, float life, float arcLength, float hueOffset) {
        vertices.put(x).put(y).put(z).put(edge).put(life).put(arcLength).put(hueOffset);
    }

    private static void initGpu() {
        try {
            program = new FxProgram("ribbon.vert", "ribbon.frag");
            vpLocation = program.uniform("uViewProjection");
            phaseLocation = program.uniform("uPhase");
            vertices = MemoryUtil.memAllocFloat(MAX_TRAILS * SAMPLES * 2 * FLOATS_PER_VERTEX);
            indices = MemoryUtil.memAllocInt(MAX_TRAILS * (SAMPLES - 1) * 6);
            matrix = MemoryUtil.memAllocFloat(16);
            vao = glGenVertexArrays();
            vbo = glGenBuffers();
            ebo = glGenBuffers();
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            glBufferData(GL_ARRAY_BUFFER, (long)vertices.capacity() * Float.BYTES, GL_STREAM_DRAW);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ebo);
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, (long)indices.capacity() * Integer.BYTES, GL_STREAM_DRAW);
            int stride = FLOATS_PER_VERTEX * Float.BYTES;
            glEnableVertexAttribArray(0);
            glVertexAttribPointer(0, 3, GL_FLOAT, false, stride, 0L);
            glEnableVertexAttribArray(1);
            glVertexAttribPointer(1, 4, GL_FLOAT, false, stride, 3L * Float.BYTES);
        } catch (RuntimeException | Error ex) {
            close();
            throw ex;
        }
    }

    /** Drop world references and histories. Safe without an OpenGL context. */
    public static void reset() {
        for (int i = 0; i < active; i++) {
            pool[i].entity = null;
            pool[i].id = null;
        }
        byId.clear();
        world = null;
        active = tickNumber = 0;
    }

    /** Called on the render thread before the context is released. The next render can reinitialize. */
    public static void close() {
        reset();
        if (vao != 0) glDeleteVertexArrays(vao);
        if (vbo != 0) glDeleteBuffers(vbo);
        if (ebo != 0) glDeleteBuffers(ebo);
        vao = vbo = ebo = 0;
        MemoryUtil.memFree(vertices);
        MemoryUtil.memFree(indices);
        MemoryUtil.memFree(matrix);
        vertices = matrix = null;
        indices = null;
        if (program != null) program.close();
        program = null;
    }
}
