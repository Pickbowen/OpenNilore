package tech.nilore.visuals;

import java.nio.FloatBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL33C.*;

/** Lights that ride on moving entities: held torches, burning mobs, fireballs, pearls. Fixed storage, no per-frame allocation. */
final class EntityLights {
    static final int MAX = 16;
    private static final double RANGE_SQ = 48.0 * 48.0;
    private static final float ORBIT_INTENSITY_BUDGET = 0.80f; // shared by all three motes, below a full-strength torch
    private static final Vector3f[] moteLights = {new Vector3f(), new Vector3f(), new Vector3f()};
    private static final float[] position = new float[MAX * 4]; // camera-relative xyz, radius
    private static final float[] tint = new float[MAX * 4];     // rgb premultiplied by intensity
    private static final float[] score = new float[MAX];
    private static final float[] source = new float[5];         // r, g, b, intensity, radius of the entity being inspected
    private static final FloatBuffer positionBuffer = BufferUtils.createFloatBuffer(MAX * 4);
    private static final FloatBuffer tintBuffer = BufferUtils.createFloatBuffer(MAX * 4);
    private static int count;

    private EntityLights() {}

    /** Collects the strongest lights around the camera. Positions use the same tickDelta interpolation as the entity models. */
    static int collect(Vec3 camera, float t) {
        count = 0;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !VisualConfig.entityLightsEnabled) return 0;
        if (VisualConfig.handOrbitEnabled) collectHandOrbits(camera, t);
        int firstEntitySlot = count;
        float clock = (level.getGameTime() & 0xFFFFL) + t;
        for (Entity e : level.entitiesForRendering()) {
            if (e.isRemoved() || e.isSpectator()) continue;
            double x = Mth.lerp(t, e.xo, e.getX()) - camera.x;
            double y = Mth.lerp(t, e.yo, e.getY()) + e.getBbHeight() * 0.62 - camera.y;
            double z = Mth.lerp(t, e.zo, e.getZ()) - camera.z;
            double d2 = x * x + y * y + z * z;
            if (d2 > RANGE_SQ || !describe(e)) continue;
            float flicker = 0.93f + 0.07f * (float) Math.sin(clock * 0.8f + e.getId() * 1.7f);
            float intensity = source[3] * flicker;
            float rank = intensity * source[4] * source[4] / (16.0f + (float) d2);
            int slot = count;
            if (count < MAX) {
                count++;
            } else {
                if (firstEntitySlot >= MAX) continue;
                slot = firstEntitySlot;
                for (int i = firstEntitySlot + 1; i < MAX; i++) if (score[i] < score[slot]) slot = i;
                if (score[slot] >= rank) continue;
            }
            score[slot] = rank;
            setLight(slot, (float) x, (float) y, (float) z, source[4], source[0], source[1], source[2], intensity);
        }
        return count;
    }

    private static void collectHandOrbits(Vec3 eye, float partialTick) {
        if (!HandOrbit.sampleLights(eye, partialTick, moteLights)) return;
        float intensity = ORBIT_INTENSITY_BUDGET / moteLights.length * VisualConfig.handOrbitBrightness;
        for (Vector3f p : moteLights) {
            if (count >= MAX) return;
            setLight(count++, p.x, p.y, p.z, HandOrbit.LIGHT_RADIUS,
                    HandOrbit.LIGHT_RED, HandOrbit.LIGHT_GREEN, HandOrbit.LIGHT_BLUE, intensity);
            score[count - 1] = Float.MAX_VALUE; // Collected first, so nothing displaces a mote.
        }
    }

    private static void setLight(int slot, float x, float y, float z, float radius,
                                 float red, float green, float blue, float intensity) {
        int i = slot * 4;
        position[i] = x;
        position[i + 1] = y;
        position[i + 2] = z;
        position[i + 3] = radius;
        tint[i] = red * intensity;
        tint[i + 1] = green * intensity;
        tint[i + 2] = blue * intensity;
    }

    private static boolean describe(Entity e) {
        source[3] = 0.0f;
        EntityType<?> type = e.getType();
        if (type == EntityType.FIREBALL || type == EntityType.SMALL_FIREBALL) offer(1.0f, 0.52f, 0.16f, 1.0f, 9.0f);
        else if (type == EntityType.DRAGON_FIREBALL) offer(0.85f, 0.30f, 1.0f, 1.1f, 9.0f);
        else if (type == EntityType.WITHER_SKULL) offer(0.25f, 0.45f, 0.95f, 0.8f, 7.0f);
        else if (type == EntityType.ENDER_PEARL) offer(0.62f, 0.30f, 1.0f, 0.7f, 6.0f);
        if (e.isOnFire()) offer(1.0f, 0.50f, 0.15f, 0.9f, 7.0f);
        if (e instanceof LivingEntity living) {
            emittedBy(living.getMainHandItem(), e);
            emittedBy(living.getOffhandItem(), e);
        } else if (e instanceof ItemEntity item) {
            emittedBy(item.getItem(), e);
        }
        return source[3] > 0.0f;
    }

    private static void offer(float r, float g, float b, float intensity, float radius) {
        if (intensity <= source[3]) return;
        source[0] = r;
        source[1] = g;
        source[2] = b;
        source[3] = intensity;
        source[4] = radius;
    }

    private static void emittedBy(ItemStack stack, Entity carrier) {
        if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem item)) return;
        Block block = item.getBlock();
        int emission = block.defaultBlockState().getLightEmission(carrier.level(), carrier.blockPosition());
        if (emission < 4) return;
        float strength = emission / 15.0f;
        float radius = 4.0f + 6.0f * strength;
        if (block == Blocks.SOUL_TORCH || block == Blocks.SOUL_LANTERN) offer(0.30f, 0.62f, 1.0f, strength, radius);
        else if (block == Blocks.REDSTONE_TORCH) offer(1.0f, 0.20f, 0.12f, strength, radius);
        else offer(1.0f, 0.64f, 0.30f, strength, radius);
    }

    /** Uploads the current list into one program. Both the light pass and the wet pass shade with it. */
    static void bind(FxProgram program) {
        glUniform1i(program.uniform("lightCount"), count);
        if (count == 0) return;
        positionBuffer.clear();
        positionBuffer.put(position, 0, count * 4).flip();
        tintBuffer.clear();
        tintBuffer.put(tint, 0, count * 4).flip();
        glUniform4fv(program.uniform("lightPos"), positionBuffer);
        glUniform4fv(program.uniform("lightColor"), tintBuffer);
    }
}
