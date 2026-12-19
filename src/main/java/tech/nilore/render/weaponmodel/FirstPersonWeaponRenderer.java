package tech.nilore.render.weaponmodel;

import com.mojang.blaze3d.vertex.PoseStack;

/** First-person weapon, accessor-prop and authored hand-track rendering on the 1.21 PoseStack. */
public final class FirstPersonWeaponRenderer {
    private FirstPersonWeaponRenderer() {
    }

    public static void render(PoseStack poseStack, BlockDeltaAssetManager.LoadedWeapon weapon,
                              WeaponAnimationSet.HandPose hand, String clip, double time,
                              float weaponScale, float light, int packedLight) {
        poseStack.pushPose();
        try {
            poseStack.scale(-1.0F, 1.0F, -1.0F);
            poseStack.pushPose();
            try {
                poseStack.mulPose(hand.knife);
                poseStack.scale(weaponScale, weaponScale, weaponScale);
                WeaponMeshRenderer.draw(poseStack, weapon.firstPersonModel, weapon, clip,
                        light, packedLight);
            } finally {
                poseStack.popPose();
            }
            for (BlockDeltaAssetManager.LoadedProp prop : weapon.props) {
                WeaponAnimationSet.PropClipWindow window = prop.clipWindows.get(clip);
                if (window == null || time < window.start || time > window.end) {
                    continue;
                }
                WeaponAnimationSet.BoneClip propClip = prop.anims != null
                        && prop.anims.boneCount == prop.model.bones.length ? prop.anims.getClip(clip) : null;
                if (propClip != null) {
                    prop.anims.sample(propClip, time, false, prop.boneTrsScratch);
                }
                prop.model.skin(propClip == null ? null : prop.boneTrsScratch);
                poseStack.pushPose();
                try {
                    poseStack.scale(weaponScale, weaponScale, weaponScale);
                    WeaponMeshRenderer.draw(poseStack, prop.model, weapon, clip,
                            light, packedLight);
                } finally {
                    poseStack.popPose();
                }
            }
        } finally {
            poseStack.popPose();
        }
    }
}
