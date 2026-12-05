package tech.nilore.visuals;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.platform.NativeImage;
import java.nio.FloatBuffer;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;
import tech.nilore.utils.renderer.GL;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Client-thread ambient particle pool. The caller runs tick once per unpaused game tick and
 * passes the actual world projection times camera-relative view matrix to render.
 * Call initTexture on the render thread at startup and after resource reload, and close on
 * that thread before renderer shutdown. The texture manager owns the registered sprite.
 * This class owns its program, sampler, VAO, instance buffer and native staging memory.
 * reset only clears simulation state and is safe on world unload without a GL context.
 * The caller sets LEQUAL, depth writes off, SRC_ALPHA/ONE blending and no culling, and
 * restores GL state including the program, VAO, array buffer and unit-zero sampler/texture.
 */
public final class AmbientMotes {
    private static final int RADIUS = 24, NEAR_RADIUS = 9;
    private static final int BASE_NEAR = 56, BASE_FAR = 88, MAX_MULTIPLIER = 4;
    private static final int FAR_START = BASE_NEAR * MAX_MULTIPLIER;
    private static final int CAPACITY = FAR_START + BASE_FAR * MAX_MULTIPLIER;
    private static final int SPRITE_SIZE = 64, INSTANCE_FLOATS = 8;
    private static final double TAU = 2.0 * Math.PI;
    private static final Identifier SPRITE = Identifier.fromNamespaceAndPath("nilore", "worldfx/ambient_mote");
    private static final RandomSource random = RandomSource.create();
    private static final SimplexNoise wind = new SimplexNoise(RandomSource.create(0x4d4f5445L));

    // Positions in both samples are offsets from the same double-precision world origin.
    private static final float[] x = new float[CAPACITY], y = new float[CAPACITY], z = new float[CAPACITY];
    private static final float[] prevX = new float[CAPACITY], prevY = new float[CAPACITY], prevZ = new float[CAPACITY];
    private static final float[] vx = new float[CAPACITY], vy = new float[CAPACITY], vz = new float[CAPACITY];
    private static final float[] age = new float[CAPACITY], lifetime = new float[CAPACITY];
    private static final float[] size = new float[CAPACITY], phase = new float[CAPACITY];
    private static ClientLevel level;
    private static LocalPlayer player;
    private static double originX, originY, originZ, lastX, lastY, lastZ;
    private static int nearSlots, farSlots, nearShell, farShell;

    private static TextureManager spriteOwner;
    private static DynamicTexture sprite;
    private static FxProgram program;
    private static int vao, vbo, sampler, matrixLocation, scaleLocation, spriteLocation;
    private static FloatBuffer instances;
    private static final float[] matrix = new float[16];

    private AmbientMotes() {}

    public static void reset() {
        Arrays.fill(lifetime, 0f);
        nearSlots = farSlots = nearShell = farShell = 0;
        level = null;
        player = null;
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        float multiplier = VisualConfig.particleMultiplier;
        if (!VisualConfig.particlesEnabled || !(multiplier > 0) || mc.level == null || mc.player == null) {
            if (level != null) reset();
            return;
        }
        double px = mc.player.getX(), py = mc.player.getEyeY(), pz = mc.player.getZ();
        if (level != mc.level || player != mc.player || squared(px - lastX, py - lastY, pz - lastZ) > RADIUS * RADIUS) {
            reset();
            level = mc.level;
            player = mc.player;
            originX = px;
            originY = py;
            originZ = pz;
        } else if (squared(px - originX, py - originY, pz - originZ) > 16 * 16) {
            // The next simulation step writes the previous sample from this rebased position.
            for (int i = 0; i < CAPACITY; i++) {
                if (lifetime[i] == 0) continue;
                x[i] += (float)(originX - px);
                y[i] += (float)(originY - py);
                z[i] += (float)(originZ - pz);
            }
            originX = px;
            originY = py;
            originZ = pz;
        }
        lastX = px;
        lastY = py;
        lastZ = pz;

        multiplier = Math.min(MAX_MULTIPLIER, multiplier);
        int near = Math.round(BASE_NEAR * multiplier), far = Math.round(BASE_FAR * multiplier);
        if (near < nearSlots) Arrays.fill(lifetime, near, nearSlots, 0f);
        if (far < farSlots) Arrays.fill(lifetime, FAR_START + far, FAR_START + farSlots, 0f);
        nearSlots = near;
        farSlots = far;
        double time = level.getGameTime() * 0.006;
        stepLayer(0, near, 3, time);
        stepLayer(FAR_START, far, 4, time);
    }

    private static void stepLayer(int start, int count, int spawnBudget, double time) {
        boolean near = start == 0;
        double limit = near ? NEAR_RADIUS + 2 : RADIUS;
        for (int i = start; i < start + count; i++) {
            if (lifetime[i] > 0) {
                double wx = originX + x[i], wy = originY + y[i], wz = originZ + z[i];
                double distanceSq = squared(wx - lastX, wy - lastY, wz - lastZ);
                if (++age[i] >= lifetime[i] || distanceSq >= limit * limit || (!near && distanceSq < 36)) {
                    lifetime[i] = 0;
                } else {
                    prevX[i] = x[i];
                    prevY[i] = y[i];
                    prevZ[i] = z[i];
                    // Neighboring motes share a breeze, varying continuously in space and time.
                    double u = wx * 0.085 + time, v = wy * 0.085, w = wz * 0.085;
                    vx[i] += 0.10f * (0.042f * (float)wind.getValue(u, v, w) - vx[i]);
                    vy[i] += 0.10f * (0.006f + 0.024f * (float)wind.getValue(u, v + 37, w) - vy[i]);
                    vz[i] += 0.10f * (0.042f * (float)wind.getValue(u, v, w + 71) - vz[i]);
                    x[i] += vx[i];
                    y[i] += vy[i];
                    z[i] += vz[i];
                }
            }
            if (lifetime[i] == 0 && spawnBudget > 0) {
                spawn(i, near);
                spawnBudget--;
            }
        }
    }

    private static void spawn(int i, boolean near) {
        // Cycle through one-block range bins, sampling uniformly by volume inside each shell.
        int shell;
        if (near) {
            shell = nearShell;
            nearShell = (nearShell + 1) % NEAR_RADIUS;
        } else {
            shell = NEAR_RADIUS + farShell;
            farShell = (farShell + 1) % (RADIUS - NEAR_RADIUS);
        }
        double inner = shell * shell * shell, outer = (shell + 1) * (shell + 1) * (shell + 1);
        double r = Math.cbrt(inner + (outer - inner) * random.nextDouble());
        double vertical = random.nextDouble() * 2.0 - 1.0, theta = random.nextDouble() * TAU;
        double horizontal = r * Math.sqrt(1.0 - vertical * vertical);
        x[i] = prevX[i] = (float)((lastX - originX) + Math.cos(theta) * horizontal);
        y[i] = prevY[i] = (float)((lastY - originY) + vertical * r);
        z[i] = prevZ[i] = (float)((lastZ - originZ) + Math.sin(theta) * horizontal);
        vx[i] = vz[i] = 0;
        vy[i] = 0.006f;
        age[i] = 0;
        lifetime[i] = 60 + random.nextInt(121);
        size[i] = (near ? 0.035f : 0.080f) * (0.75f + random.nextFloat() * 0.5f);
        phase[i] = (float)(random.nextDouble() * TAU);
    }

    public static void render(Matrix4f viewProjection, Vec3 camera, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (!VisualConfig.particlesEnabled || !(VisualConfig.particleMultiplier > 0) || sprite == null || level == null
                || mc.level != level || mc.player != player || nearSlots + farSlots == 0) return;
        GlTexture texture = GL.asGlTexture(sprite.getTexture());
        if (texture == null) return;
        if (program == null) initBatch();
        float t = Math.clamp(partialTick, 0f, 1f);
        double day = (Math.floorMod(level.getDayTime(), 24000L) + t) * (TAU / 24000.0);
        float night = 1f - smooth(-0.30f, 0.30f, (float)Math.sin(day));
        instances.clear();
        stageLayer(0, nearSlots, camera, t, night);
        stageLayer(FAR_START, farSlots, camera, t, night);
        int count = instances.position() / INSTANCE_FLOATS;
        if (count == 0) return;
        instances.flip();

        program.bind();
        glUniformMatrix4fv(matrixLocation, false, viewProjection.get(matrix));
        // Row lengths retain the actual zoom/aspect, even when the view is rotated or rolled.
        glUniform2f(scaleLocation,
                (float)Math.sqrt(squared(viewProjection.m00(), viewProjection.m10(), viewProjection.m20())),
                (float)Math.sqrt(squared(viewProjection.m01(), viewProjection.m11(), viewProjection.m21())));
        glUniform1i(spriteLocation, 0);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture.glId());
        glBindSampler(0, sampler);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferSubData(GL_ARRAY_BUFFER, 0L, instances);
        glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, count);
    }

    private static void stageLayer(int start, int count, Vec3 camera, float t, float night) {
        boolean near = start == 0;
        double dx = originX - camera.x, dy = originY - camera.y, dz = originZ - camera.z;
        for (int i = start; i < start + count; i++) {
            if (lifetime[i] == 0) continue;
            float px = (float)(dx + prevX[i] + t * (x[i] - prevX[i]));
            float py = (float)(dy + prevY[i] + t * (y[i] - prevY[i]));
            float pz = (float)(dz + prevZ[i] + t * (z[i] - prevZ[i]));
            float distance = (float)Math.sqrt(squared(px, py, pz));
            float a = Math.max(0, age[i] - 1 + t);
            float fade = smooth(0, 12, a) * smooth(0, 22, lifetime[i] - a);
            fade *= near ? smooth(0.35f, 1.5f, distance) * (1 - smooth(9, 11, distance))
                         : smooth(6, 9, distance) * (1 - smooth(20, RADIUS, distance));
            if (fade <= 0) continue;
            float pulse = (float)Math.sin(phase[i] + a * (0.048f + phase[i] * 0.003f));
            float alpha = fade * (0.78f + 0.22f * pulse) * (near ? 0.57f : 0.29f) * (1f + 0.35f * night);
            float high = smooth(32f, 144f, (float)(camera.y + py));
            float red = lerp(1f - 0.08f * high, 0.47f + 0.13f * high, night);
            float green = lerp(0.79f + 0.12f * high, 0.72f + 0.12f * high, night);
            float blue = lerp(0.55f + 0.34f * high, 1f, night);
            instances.put(px).put(py).put(pz).put(size[i] * (1f + 0.10f * pulse));
            instances.put(red).put(green).put(blue).put(alpha);
        }
    }

    private static double squared(double a, double b, double c) { return a * a + b * b + c * c; }
    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    private static float smooth(float low, float high, float value) {
        float t = Math.clamp((value - low) / (high - low), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    public static void initTexture() {
        TextureManager manager = Minecraft.getInstance().getTextureManager();
        if (manager == null) return;
        DynamicTexture fresh = new DynamicTexture("nilore ambient mote", SPRITE_SIZE, SPRITE_SIZE, false);
        try {
            NativeImage pixels = fresh.getPixels();
            for (int y = 0; y < SPRITE_SIZE; y++) {
                for (int x = 0; x < SPRITE_SIZE; x++) {
                    double u = (2.0 * x + 1) / SPRITE_SIZE - 1.0, v = (2.0 * y + 1) / SPRITE_SIZE - 1.0;
                    double r2 = u * u + v * v;
                    double falloff = Math.max(0.0, 1.0 - r2);
                    int alpha = (int)Math.round(255.0 * Math.exp(-3.5 * r2) * falloff * falloff);
                    pixels.setPixel(x, y, (alpha << 24) | 0xffffff);
                }
            }
            fresh.upload();
            if (spriteOwner != null && spriteOwner != manager) releaseSprite();
            manager.register(SPRITE, fresh); // Replacing an existing entry closes its old texture and image.
        } catch (RuntimeException | Error failure) {
            fresh.close();
            throw failure;
        }
        spriteOwner = manager;
        sprite = fresh;
        closeBatch(); // Reload shader sources at the next draw under the caller's GL state guard.
    }

    private static void initBatch() {
        try {
            program = new FxProgram("ambient_motes.vert", "ambient_motes.frag");
            matrixLocation = program.uniform("uViewProjection");
            scaleLocation = program.uniform("uBillboardScale");
            spriteLocation = program.uniform("uSprite");
            instances = MemoryUtil.memAllocFloat(CAPACITY * INSTANCE_FLOATS);
            vao = glGenVertexArrays();
            vbo = glGenBuffers();
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            int stride = INSTANCE_FLOATS * Float.BYTES;
            glBufferData(GL_ARRAY_BUFFER, (long)CAPACITY * stride, GL_STREAM_DRAW);
            for (int loc = 0; loc < 2; loc++) {
                glVertexAttribPointer(loc, 4, GL_FLOAT, false, stride, (long)loc * 4 * Float.BYTES);
                glEnableVertexAttribArray(loc);
                glVertexAttribDivisor(loc, 1);
            }
            sampler = glGenSamplers();
            glSamplerParameteri(sampler, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glSamplerParameteri(sampler, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glSamplerParameteri(sampler, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glSamplerParameteri(sampler, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        } catch (RuntimeException | Error failure) {
            closeBatch();
            throw failure;
        }
    }

    private static void closeBatch() {
        if (program != null) program.close();
        if (sampler != 0) glDeleteSamplers(sampler);
        if (vao != 0) glDeleteVertexArrays(vao);
        if (vbo != 0) glDeleteBuffers(vbo);
        if (instances != null) MemoryUtil.memFree(instances);
        program = null;
        instances = null;
        sampler = vao = vbo = 0;
    }

    private static void releaseSprite() {
        if (spriteOwner != null) spriteOwner.release(SPRITE);
        spriteOwner = null;
        sprite = null;
    }

    public static void close() {
        releaseSprite();
        closeBatch();
        reset();
    }
}
