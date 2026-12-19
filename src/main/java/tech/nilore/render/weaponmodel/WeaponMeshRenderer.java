package tech.nilore.render.weaponmodel;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;

/** Renders skinned RBM1 geometry through the 1.21 render-type pipeline. */
public final class WeaponMeshRenderer {
    private WeaponMeshRenderer() {
    }

    public static void draw(PoseStack pose, RbmModel model, BlockDeltaAssetManager.LoadedWeapon weapon, String clip,
                            float light, int packedLight) {
        if (model == null || weapon.materialTextures.isEmpty()) {
            return;
        }
        Identifier fallback = weapon.materialTextures.values().iterator().next();
        Matrix4f matrix = pose.last().pose();
        for (RbmModel.Primitive primitive : model.primitives) {
            String material = primitive.material;
            boolean motionBlur = "motion_blur".equalsIgnoreCase(material);
            if (motionBlur && (clip == null || !clip.contains("attack"))) {
                continue;
            }
            WeaponAnimationSet.MaterialFlags flags = weapon.metadata.getMaterialFlags(material);
            boolean translucent = flags.translucent || motionBlur
                    || "screen".equalsIgnoreCase(material) || "logo".equalsIgnoreCase(material)
                    || "glass".equalsIgnoreCase(material);
            Identifier texture = weapon.materialTextures.getOrDefault(material, fallback);
            RenderType type = translucent ? RenderTypes.entityTranslucent(texture) : RenderTypes.entityCutoutNoCull(texture);
            BufferBuilder buffer = Tesselator.getInstance().begin(type.mode(), type.format());
            int color = weapon.metadata.materialColors.getOrDefault(material, 0xFFFFFFFF);
            float alpha = translucent ? 1.0F : ((color >>> 24) & 0xFF) / 255.0F;
            if (translucent && alpha < 0.02F) {
                alpha = 0.02F;
            }
            int vertexCount = primitive.indexCount - primitive.indexCount % 3;
            for (int i = 0; i < vertexCount; i += 3) {
                // Entity render types are QUADS pipelines. Repeat the last corner to carry each
                // RGB vertex triangle through a degenerate fourth corner without changing its shape.
                addVertex(buffer, matrix, primitive, primitive.indices[i], color, alpha, packedLight);
                addVertex(buffer, matrix, primitive, primitive.indices[i + 1], color, alpha, packedLight);
                addVertex(buffer, matrix, primitive, primitive.indices[i + 2], color, alpha, packedLight);
                addVertex(buffer, matrix, primitive, primitive.indices[i + 2], color, alpha, packedLight);
            }
            MeshData mesh = buffer.build();
            if (mesh != null) {
                type.draw(mesh);
            }
        }
    }

    private static void addVertex(BufferBuilder buffer, Matrix4f matrix, RbmModel.Primitive primitive,
                                  int vertex, int color, float alpha, int packedLight) {
        int p = vertex * 3;
        int uv = vertex * 2;
        buffer.addVertex(matrix, primitive.skinnedPos[p], primitive.skinnedPos[p + 1], primitive.skinnedPos[p + 2]);
        buffer.setNormal(primitive.skinnedNorm[p], primitive.skinnedNorm[p + 1], primitive.skinnedNorm[p + 2]);
        buffer.setColor((color >>> 16) & 0xFF, (color >>> 8) & 0xFF, color & 0xFF, Math.round(alpha * 255.0F));
        buffer.setUv(primitive.uvs[uv], primitive.uvs[uv + 1]);
        buffer.setOverlay(OverlayTexture.NO_OVERLAY);
        buffer.setLight(packedLight);
    }
}
