package tech.nilore.visuals;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.renderer.WeatherEffectRenderer.ColumnInstance;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Rain column geometry, ported from WorldFX {@code FallingRain}.
 *
 * <p>Vanilla draws every column billboarded along a circle around the camera; these quads instead
 * keep one fixed plane per world column, so nearby drops stay put while the camera turns, and shear
 * the UVs along the prevailing wind.</p>
 */
public final class FallingRain {
    private FallingRain() {}

    public static void draw(VertexConsumer buffer, List<ColumnInstance> columns, Vec3 camera, int radius, float intensity) {
        float invRadiusSquared = 1.0f / (radius * radius);
        for (ColumnInstance column : columns) {
            float x = (float) (column.x() + 0.5 - camera.x);
            float z = (float) (column.z() + 0.5 - camera.z);
            float distance = Math.min((x * x + z * z) * invRadiusSquared, 1.0f);
            int color = ARGB.white(intensity * (0.94f - 0.50f * distance));

            // A fixed plane per world column keeps nearby drops in place as the camera turns.
            long seed = Mth.getSeed(column.x(), 0, column.z());
            float angle = (seed & 0xffff) * (Mth.TWO_PI / 65536.0f);
            float dx = Mth.cos(angle);
            float dz = Mth.sin(angle);
            float phase = ((seed >>> 16) & 255) / 256.0f;

            // Project the prevailing wind onto the plane. Shearing UVs leaves both roof edges
            // inside the column that supplied the precipitation height and packed light.
            float slant = 0.105f * dx + 0.045f * dz;
            float uTop = phase + column.topY() * slant;
            float uBottom = phase + column.bottomY() * slant;
            float vTop = column.vOffset() - column.topY() * 0.25f;
            float vBottom = column.vOffset() - column.bottomY() * 0.25f;
            float top = (float) (column.topY() - camera.y);
            float bottom = (float) (column.bottomY() - camera.y);
            float halfX = dx * 0.5f;
            float halfZ = dz * 0.5f;
            int light = column.lightCoords();
            buffer.addVertex(x - halfX, top, z - halfZ).setUv(uTop, vTop).setColor(color).setLight(light);
            buffer.addVertex(x + halfX, top, z + halfZ).setUv(uTop + 1.0f, vTop).setColor(color).setLight(light);
            buffer.addVertex(x + halfX, bottom, z + halfZ).setUv(uBottom + 1.0f, vBottom).setColor(color).setLight(light);
            buffer.addVertex(x - halfX, bottom, z - halfZ).setUv(uBottom, vBottom).setColor(color).setLight(light);
        }
    }
}
