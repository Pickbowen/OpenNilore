package tech.nilore.render.weaponmodel;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Vector3f;

/** Third-person world-model renderer, attached to the visible avatar's hand anchor. */
public final class ThirdPersonWeaponRenderer {
    private ThirdPersonWeaponRenderer() {
    }

    public static void draw(PoseStack poseStack, BlockDeltaAssetManager.LoadedWeapon weapon, String clip,
                            double time, float scale, float light,
                            int packedLight, boolean sneaking) {
        if (weapon.worldModel == null) {
            return;
        }
        poseStack.pushPose();
        try {
            // Avatar render space: +X is the avatar's left, +Y down, -Z forward.
            poseStack.translate(-0.34F, sneaking ? 1.02F : 0.82F, -0.08F);
            poseStack.mulPose(new org.joml.Quaternionf().rotationYXZ(
                    (float)Math.toRadians(18.0), (float)Math.toRadians(-8.0), (float)Math.toRadians(-72.0)));
            poseStack.scale(scale, scale, scale);
            WeaponAnimationSet.BoneTrackSet tracks = weapon.thirdPersonAnims;
            WeaponAnimationSet.BoneClip active = tracks == null ? null : tracks.getClip(clip);
            if (active == null && tracks != null) {
                active = tracks.getClip("idle");
            }
            if (active != null && tracks.boneCount == weapon.worldModel.bones.length) {
                tracks.sample(active, time, active.name.endsWith("idle"), weapon.tpBoneTrsScratch);
                weapon.worldModel.skin(weapon.tpBoneTrsScratch);
            } else {
                weapon.worldModel.skin(null);
            }
            WeaponMeshRenderer.draw(poseStack, weapon.worldModel, weapon, clip,
                    light, packedLight);
        } finally {
            poseStack.popPose();
        }
    }
}
