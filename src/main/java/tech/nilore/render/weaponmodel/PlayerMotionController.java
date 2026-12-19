package tech.nilore.render.weaponmodel;

import java.util.WeakHashMap;
import java.util.Map;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Evaluates smooth 8-direction locomotion + optional third-person weapon action poses
 * from {@link BdpMotionLibrary} and retargets the 27-bone skeleton cleanly onto
 * Minecraft's {@code PlayerEntityModel} proportions (zero detached limbs, bent elbows & knees).
 */
public final class PlayerMotionController {
    private static final float BLEND_DURATION = 0.14F;
    private static final float SEGMENT_LENGTH = 0.375F; // 6 px = half of a 12 px limb
    private static final float TORSO_LENGTH = 0.75F;    // 12 px

    private static final class TrackState {
        String currentClip = "common/idle";
        double clipStartTime;
        String prevClip;
        double prevClipTime;
        double blendStartTime;
        boolean wasOnGround = true;
        double airStartTime;
        double lastLandTime = -10.0;
        double lastUpdateTime = -1.0;
        Vec3 lastPos;
        double smoothForward;
        double smoothStrafe;
        float lastBodyYaw;
        float smoothTurnRate;
    }

    private static final Map<AbstractClientPlayer, TrackState> STATES = new WeakHashMap<>();

    // Reusable scratch buffers (render-thread only)
    private static final float[] TRS_CURR = new float[27 * 10];
    private static final float[] TRS_PREV = new float[27 * 10];
    private static final float[] TRS_BLENDED = new float[27 * 10];
    private static final float[] TRS_WEAPON = new float[27 * 10];
    private static final Vector3f[] FK_POS = new Vector3f[27];
    private static final Quaternionf[] FK_ROT = new Quaternionf[27];

    static {
        for (int i = 0; i < 27; i++) {
            FK_POS[i] = new Vector3f();
            FK_ROT[i] = new Quaternionf();
        }
    }

    private PlayerMotionController() {
    }

    public static void clear() {
        STATES.clear();
    }

    public static PlayerMotionPose evaluate(
            AbstractClientPlayer player,
            float tickProgress,
            boolean enableLocomotion,
            boolean enableWeaponPose,
            String activeWeaponId,
            String activeWeaponAction,
            double activeWeaponActionTime,
            float animSpeed) {
        if (player == null || (!enableLocomotion && !enableWeaponPose)) {
            return null;
        }
        // Keep vanilla poses for vehicles, sleeping, gliding, or riptide.
        if (player.isPassenger() || player.isSleeping() || player.isSpectator()) {
            return null;
        }

        BdpMotionLibrary lib = BlockDeltaAssetManager.getInstance().getMotionLibrary();
        if (lib == null) {
            return null;
        }

        double now = System.nanoTime() / 1_000_000_000.0;
        TrackState st = STATES.computeIfAbsent(player, entity -> new TrackState());

        double dt = st.lastUpdateTime > 0.0 ? Math.max(0.001, Math.min(0.1, now - st.lastUpdateTime)) : 0.016;
        st.lastUpdateTime = now;

        // Compute horizontal velocity in player's body-yaw local frame.
        Vec3 curPos = new Vec3(
                player.xOld + (player.getX() - player.xOld) * tickProgress,
                player.yOld + (player.getY() - player.yOld) * tickProgress,
                player.zOld + (player.getZ() - player.zOld) * tickProgress);
        double vx;
        double vz;
        if (st.lastPos != null) {
            vx = (curPos.x - st.lastPos.x) / dt;
            vz = (curPos.z - st.lastPos.z) / dt;
        } else {
            vx = player.getDeltaMovement().x * 20.0;
            vz = player.getDeltaMovement().z * 20.0;
        }
        st.lastPos = curPos;

        float bodyYaw = player.yBodyRotO + Mth.wrapDegrees(player.yBodyRot - player.yBodyRotO) * tickProgress;
        double rad = Math.toRadians(bodyYaw);
        double fwdX = -Math.sin(rad);
        double fwdZ = Math.cos(rad);
        double rightX = -fwdZ;
        double rightZ = fwdX;

        double rawFwd = vx * fwdX + vz * fwdZ;
        double rawStrafe = vx * rightX + vz * rightZ;
        double alpha = 1.0 - Math.exp(-dt * 16.0);
        st.smoothForward += (rawFwd - st.smoothForward) * alpha;
        st.smoothStrafe += (rawStrafe - st.smoothStrafe) * alpha;

        float yawDelta = Mth.wrapDegrees(bodyYaw - st.lastBodyYaw);
        st.lastBodyYaw = bodyYaw;
        st.smoothTurnRate += (float) (((yawDelta / dt) - st.smoothTurnRate) * alpha);

        boolean onGround = player.onGround();
        if (!onGround && st.wasOnGround) {
            st.airStartTime = now;
        } else if (onGround && !st.wasOnGround && (now - st.airStartTime) > 0.22) {
            st.lastLandTime = now;
        }
        st.wasOnGround = onGround;

        boolean sneaking = player.isShiftKeyDown();

        String desiredClip = enableLocomotion
                ? selectLocomotionClip(lib, player, st, now, onGround, sneaking)
                : "common/idle";

        boolean loopDesired = !desiredClip.endsWith("_enter") && !desiredClip.endsWith("_land");

        if (!desiredClip.equals(st.currentClip)) {
            st.prevClip = st.currentClip;
            st.prevClipTime = (now - st.clipStartTime) * animSpeed;
            st.currentClip = desiredClip;
            st.clipStartTime = now;
            st.blendStartTime = now;
        }

        BdpMotionLibrary.Clip curClip = lib.getClip(st.currentClip);
        if (curClip == null) {
            curClip = lib.getClip("common/idle");
        }
        double curTime = (now - st.clipStartTime) * animSpeed;
        lib.sampleClip(curClip, curTime, loopDesired, TRS_CURR);

        float blendAlpha = st.prevClip != null ? (float) Math.min(1.0, (now - st.blendStartTime) / BLEND_DURATION) : 1.0F;
        if (blendAlpha < 0.999F && st.prevClip != null) {
            BdpMotionLibrary.Clip prevClip = lib.getClip(st.prevClip);
            lib.sampleClip(prevClip, st.prevClipTime + (now - st.blendStartTime) * animSpeed, true, TRS_PREV);
            BdpMotionLibrary.blendTrs(TRS_PREV, TRS_CURR, blendAlpha, TRS_BLENDED, lib.boneCount);
        } else {
            System.arraycopy(TRS_CURR, 0, TRS_BLENDED, 0, lib.boneCount * 10);
            st.prevClip = null;
        }

        // Overlay third-person weapon upper-body pose/attack when holding replaced slot!
        boolean overrideArms = enableLocomotion;
        if (enableWeaponPose && activeWeaponId != null) {
            String wpClipName = resolveThirdPersonWeaponClip(lib, activeWeaponId, activeWeaponAction);
            BdpMotionLibrary.Clip wpClip = wpClipName != null ? lib.getClip(wpClipName) : null;
            if (wpClip != null) {
                boolean loopWp = wpClipName.endsWith("idle_pose");
                lib.sampleClip(wpClip, activeWeaponActionTime * animSpeed, loopWp, TRS_WEAPON);
                BdpMotionLibrary.blendMasked(TRS_BLENDED, TRS_WEAPON, BdpMotionLibrary.UPPER_BODY_MASK, 1.0F, TRS_BLENDED, lib.boneCount);
                overrideArms = true;
            }
        }

        // Evaluate 27-bone FK in BDP1 space (+X left, +Y up, +Z forward)
        lib.evaluateFk(TRS_BLENDED, FK_POS, FK_ROT);

        return buildMcPose(
                overrideArms,
                enableWeaponPose && activeWeaponId != null,
                activeWeaponId,
                activeWeaponAction,
                activeWeaponActionTime,
                player.getMainHandItem() != null && player.getMainHandItem().hasFoil());
    }

    private static String selectLocomotionClip(
            BdpMotionLibrary lib,
            AbstractClientPlayer player,
            TrackState st,
            double now,
            boolean onGround,
            boolean sneaking) {
        double speed = Math.hypot(st.smoothForward, st.smoothStrafe);
        String dir8 = directionSuffix8(st.smoothForward, st.smoothStrafe);

        if (player.isInWater()) {
            if (speed > 0.6) {
                String c = player.isSprinting() ? "common/swim_sprint_" + dir3(dir8) : "common/swim_" + dir8;
                return lib.hasClip(c) ? c : "common/swim_f";
            }
            return player.isUnderWater() && lib.hasClip("common/underwater_idle")
                    ? "common/underwater_idle"
                    : "common/swim_idle";
        }

        if (!onGround) {
            double airElapsed = now - st.airStartTime;
            if (airElapsed > 0.08) {
                boolean movingFast = speed > 2.2;
                if (airElapsed < 0.35) {
                    String c = movingFast ? "common/run_jump_enter" : "common/jump_enter";
                    if (lib.hasClip(c)) {
                        return c;
                    }
                }
                String c = movingFast ? "common/run_jump_loop" : "common/jump_loop";
                if (lib.hasClip(c)) {
                    return c;
                }
            }
        }

        if (sneaking) {
            if (speed > 0.35) {
                String c = "common/crouch_walk_" + dir8;
                return lib.hasClip(c) ? c : "common/crouch_walk_f";
            }
            return "common/crouch";
        }

        // Brief landing recovery only if standing still
        if (speed < 0.5 && (now - st.lastLandTime) < 0.28 && lib.hasClip("common/jump_land")) {
            return "common/jump_land";
        }

        if (speed < 0.32) {
            if (st.smoothTurnRate > 75.0F && lib.hasClip("common/turn_right")) {
                return "common/turn_right";
            }
            if (st.smoothTurnRate < -75.0F && lib.hasClip("common/turn_left")) {
                return "common/turn_left";
            }
            return "common/idle";
        }

        if (player.isSprinting() && st.smoothForward > 1.2) {
            String c = "common/sprint_" + dir3(dir8);
            if (lib.hasClip(c)) {
                return c;
            }
            return "common/sprint_f";
        }

        if (speed >= 2.3) {
            String c = "common/run_" + dir8;
            return lib.hasClip(c) ? c : "common/run_f";
        }

        String c = "common/walk_" + dir8;
        return lib.hasClip(c) ? c : "common/walk_f";
    }

    private static String resolveThirdPersonWeaponClip(BdpMotionLibrary lib, String weaponId, String action) {
        if (action != null && !action.equals("idle") && !action.equals("inspect")) {
            String c = weaponId + "/normal/" + action;
            if (lib.hasClip(c)) {
                return c;
            }
        }
        String idle = weaponId + "/normal/idle_pose";
        return lib.hasClip(idle) ? idle : null;
    }

    private static String directionSuffix8(double forward, double strafe) {
        // strafe > 0 = right, forward > 0 = forward
        double angle = Math.toDegrees(Math.atan2(strafe, forward)); // -180..180, 0 = forward, +90 = right
        if (angle >= -22.5 && angle < 22.5) return "f";
        if (angle >= 22.5 && angle < 67.5) return "fr";
        if (angle >= 67.5 && angle < 112.5) return "r";
        if (angle >= 112.5 && angle < 157.5) return "br";
        if (angle >= 157.5 || angle < -157.5) return "b";
        if (angle >= -157.5 && angle < -112.5) return "bl";
        if (angle >= -112.5 && angle < -67.5) return "l";
        return "fl";
    }

    private static String dir3(String dir8) {
        if ("fr".equals(dir8) || "r".equals(dir8)) return "fr";
        if ("fl".equals(dir8) || "l".equals(dir8)) return "fl";
        return "f";
    }

    /**
     * Retargets BDP1 world-space joint positions into MC {@code PlayerEntityModel} space:
     * (+X left, +Y down with feet at +1.50 blocks, -Z forward).
     */
    private static PlayerMotionPose buildMcPose(
            boolean overrideArms,
            boolean hasCustomWeapon,
            String weaponId,
            String weaponClip,
            double weaponClipTime,
            boolean weaponHasGlint) {
        // Convert key BDP1 joints to MC model space (blocks)
        // BDP1 feet sit around Y = 0.08..0.10, head base at Y = 1.47 -> scale Y so total height matches MC 1.50
        float heightScale = 1.50F / 1.46F;
        Vector3f hips = toMc(FK_POS[BdpMotionLibrary.BONE_HIPS], heightScale);
        Vector3f spine2 = toMc(FK_POS[BdpMotionLibrary.BONE_SPINE2], heightScale);
        Vector3f neck = toMc(FK_POS[BdpMotionLibrary.BONE_NECK], heightScale);

        // Anchor pelvis smoothly so lowest foot touches MC ground (y = 1.50)
        Vector3f lFootRaw = toMc(FK_POS[BdpMotionLibrary.BONE_LEFT_FOOT], heightScale);
        Vector3f rFootRaw = toMc(FK_POS[BdpMotionLibrary.BONE_RIGHT_FOOT], heightScale);
        float lowestFootY = Math.max(lFootRaw.y, rFootRaw.y);
        float groundAdjust = Mth.clamp(1.44F - lowestFootY, -0.18F, 0.22F);

        hips.y += groundAdjust;
        spine2.y += groundAdjust;
        neck.y += groundAdjust;

        // Torso direction: from neck/shoulder top DOWN to hips (+Y in MC model space)
        Vector3f torsoDir = new Vector3f(hips).sub(neck);
        if (torsoDir.lengthSquared() < 1.0E-5F) {
            torsoDir.set(0.0F, 1.0F, 0.0F);
        } else {
            torsoDir.normalize();
        }

        // Extract torso yaw/roll hint from left-to-right shoulder vector
        Vector3f rShoulderRaw = toMc(FK_POS[BdpMotionLibrary.BONE_RIGHT_ARM], heightScale);
        Vector3f lShoulderRaw = toMc(FK_POS[BdpMotionLibrary.BONE_LEFT_ARM], heightScale);
        rShoulderRaw.y += groundAdjust;
        lShoulderRaw.y += groundAdjust;
        Vector3f shoulderLeftAxis = new Vector3f(lShoulderRaw).sub(rShoulderRaw);
        if (shoulderLeftAxis.lengthSquared() < 1.0E-5F) {
            shoulderLeftAxis.set(1.0F, 0.0F, 0.0F);
        } else {
            shoulderLeftAxis.normalize();
        }

        Quaternionf torsoRot = basisFromDownAndLeft(torsoDir, shoulderLeftAxis);

        // Place MC torso top pivot (0, 0, 0) at hip - torsoDir * TORSO_LENGTH so torso connects seamlessly to hips!
        Vector3f bodyTop = new Vector3f(hips).sub(new Vector3f(torsoDir).mul(TORSO_LENGTH));

        // Head sits right on top of bodyTop
        Quaternionf headBaseRot = new Quaternionf(torsoRot);
        PlayerMotionPose.PartTransform headTx = new PlayerMotionPose.PartTransform(
                new Vector3f(bodyTop.x * 16.0F, bodyTop.y * 16.0F, bodyTop.z * 16.0F),
                headBaseRot,
                new Vector3f(1.0F, 1.0F, 1.0F));
        PlayerMotionPose.PartTransform bodyTx = new PlayerMotionPose.PartTransform(
                new Vector3f(bodyTop.x * 16.0F, bodyTop.y * 16.0F, bodyTop.z * 16.0F),
                new Quaternionf(torsoRot),
                new Vector3f(1.0F, 1.0F, 1.0F));

        // Compute seamless MC shoulder & hip anchor points on the animated torso
        Vector3f mcRightShoulder = new Vector3f(-5.0F / 16.0F, 1.5F / 16.0F, 0.0F).rotate(torsoRot).add(bodyTop);
        Vector3f mcLeftShoulder = new Vector3f(5.0F / 16.0F, 1.5F / 16.0F, 0.0F).rotate(torsoRot).add(bodyTop);
        Vector3f mcRightHip = new Vector3f(-1.9F / 16.0F, TORSO_LENGTH, 0.0F).rotate(torsoRot).add(bodyTop);
        Vector3f mcLeftHip = new Vector3f(1.9F / 16.0F, TORSO_LENGTH, 0.0F).rotate(torsoRot).add(bodyTop);

        // Right arm: Shoulder -> Elbow -> Hand
        Vector3f rElbowRaw = toMc(FK_POS[BdpMotionLibrary.BONE_RIGHT_FOREARM], heightScale);
        Vector3f rHandRaw = toMc(FK_POS[BdpMotionLibrary.BONE_RIGHT_HAND], heightScale);
        Vector3f rUpperDir = safeDir(rElbowRaw, rShoulderRaw, new Vector3f(0.0F, 1.0F, 0.0F));
        Vector3f rLowerDir = safeDir(rHandRaw, rElbowRaw, rUpperDir);
        Vector3f rElbow = new Vector3f(mcRightShoulder).add(new Vector3f(rUpperDir).mul(SEGMENT_LENGTH));
        Quaternionf rUpperRot = basisFromDownAndLeft(rUpperDir, shoulderLeftAxis);
        Quaternionf rLowerRot = basisFromDownAndLeft(rLowerDir, shoulderLeftAxis);
        Matrix4f rightUpperArmMat = matrixAt(mcRightShoulder, rUpperRot);
        Matrix4f rightForearmMat = matrixAt(rElbow, rLowerRot);

        // Left arm: Shoulder -> Elbow -> Hand
        Vector3f lElbowRaw = toMc(FK_POS[BdpMotionLibrary.BONE_LEFT_FOREARM], heightScale);
        Vector3f lHandRaw = toMc(FK_POS[BdpMotionLibrary.BONE_LEFT_HAND], heightScale);
        Vector3f lUpperDir = safeDir(lElbowRaw, lShoulderRaw, new Vector3f(0.0F, 1.0F, 0.0F));
        Vector3f lLowerDir = safeDir(lHandRaw, lElbowRaw, lUpperDir);
        Vector3f lElbow = new Vector3f(mcLeftShoulder).add(new Vector3f(lUpperDir).mul(SEGMENT_LENGTH));
        Quaternionf lUpperRot = basisFromDownAndLeft(lUpperDir, shoulderLeftAxis);
        Quaternionf lLowerRot = basisFromDownAndLeft(lLowerDir, shoulderLeftAxis);
        Matrix4f leftUpperArmMat = matrixAt(mcLeftShoulder, lUpperRot);
        Matrix4f leftForearmMat = matrixAt(lElbow, lLowerRot);

        // Right leg: Hip -> Knee -> Foot
        Vector3f rHipRaw = toMc(FK_POS[BdpMotionLibrary.BONE_RIGHT_UP_LEG], heightScale);
        Vector3f rKneeRaw = toMc(FK_POS[BdpMotionLibrary.BONE_RIGHT_LEG], heightScale);
        Vector3f rFootRaw2 = toMc(FK_POS[BdpMotionLibrary.BONE_RIGHT_FOOT], heightScale);
        Vector3f rThighDir = safeDir(rKneeRaw, rHipRaw, new Vector3f(0.0F, 1.0F, 0.0F));
        Vector3f rShinDir = safeDir(rFootRaw2, rKneeRaw, rThighDir);
        Vector3f rKnee = new Vector3f(mcRightHip).add(new Vector3f(rThighDir).mul(SEGMENT_LENGTH));
        Quaternionf rThighRot = basisFromDownAndLeft(rThighDir, shoulderLeftAxis);
        Quaternionf rShinRot = basisFromDownAndLeft(rShinDir, shoulderLeftAxis);
        Matrix4f rightThighMat = matrixAt(mcRightHip, rThighRot);
        Matrix4f rightShinMat = matrixAt(rKnee, rShinRot);

        // Left leg: Hip -> Knee -> Foot
        Vector3f lHipRaw = toMc(FK_POS[BdpMotionLibrary.BONE_LEFT_UP_LEG], heightScale);
        Vector3f lKneeRaw = toMc(FK_POS[BdpMotionLibrary.BONE_LEFT_LEG], heightScale);
        Vector3f lFootRaw2 = toMc(FK_POS[BdpMotionLibrary.BONE_LEFT_FOOT], heightScale);
        Vector3f lThighDir = safeDir(lKneeRaw, lHipRaw, new Vector3f(0.0F, 1.0F, 0.0F));
        Vector3f lShinDir = safeDir(lFootRaw2, lKneeRaw, lThighDir);
        Vector3f lKnee = new Vector3f(mcLeftHip).add(new Vector3f(lThighDir).mul(SEGMENT_LENGTH));
        Quaternionf lThighRot = basisFromDownAndLeft(lThighDir, shoulderLeftAxis);
        Quaternionf lShinRot = basisFromDownAndLeft(lShinDir, shoulderLeftAxis);
        Matrix4f leftThighMat = matrixAt(mcLeftHip, lThighRot);
        Matrix4f leftShinMat = matrixAt(lKnee, lShinRot);

        // Weapon attachment matrix at the end of right forearm (wrist) oriented along hand/weapon joint
        Vector3f rWristPos = new Vector3f(rElbow).add(new Vector3f(rLowerDir).mul(SEGMENT_LENGTH));
        Quaternionf weaponRot = new Quaternionf(rLowerRot)
                .rotateX((float) Math.toRadians(-90.0))
                .rotateY((float) Math.toRadians(180.0));
        Matrix4f weaponAttach = matrixAt(rWristPos, weaponRot);

        PlayerMotionPose.PartTransform rArmFb = new PlayerMotionPose.PartTransform(
                new Vector3f(mcRightShoulder.x * 16.0F, mcRightShoulder.y * 16.0F, mcRightShoulder.z * 16.0F),
                rUpperRot, new Vector3f(1.0F, 1.0F, 1.0F));
        PlayerMotionPose.PartTransform lArmFb = new PlayerMotionPose.PartTransform(
                new Vector3f(mcLeftShoulder.x * 16.0F, mcLeftShoulder.y * 16.0F, mcLeftShoulder.z * 16.0F),
                lUpperRot, new Vector3f(1.0F, 1.0F, 1.0F));
        PlayerMotionPose.PartTransform rLegFb = new PlayerMotionPose.PartTransform(
                new Vector3f(mcRightHip.x * 16.0F, mcRightHip.y * 16.0F, mcRightHip.z * 16.0F),
                rThighRot, new Vector3f(1.0F, 1.0F, 1.0F));
        PlayerMotionPose.PartTransform lLegFb = new PlayerMotionPose.PartTransform(
                new Vector3f(mcLeftHip.x * 16.0F, mcLeftHip.y * 16.0F, mcLeftHip.z * 16.0F),
                lThighRot, new Vector3f(1.0F, 1.0F, 1.0F));

        return new PlayerMotionPose(
                headTx, bodyTx,
                rArmFb, lArmFb, rLegFb, lLegFb,
                rightUpperArmMat, rightForearmMat,
                leftUpperArmMat, leftForearmMat,
                rightThighMat, rightShinMat,
                leftThighMat, leftShinMat,
                weaponAttach,
                overrideArms,
                hasCustomWeapon,
                weaponId,
                weaponClip,
                weaponClipTime,
                weaponHasGlint);
    }

    private static Vector3f toMc(Vector3f bdp, float scaleY) {
        // Pure 180-deg X rotation + ground shift: (+X left, +Y up->down, +Z forward->-Z forward)
        return new Vector3f(bdp.x, 1.50F - bdp.y * scaleY, -bdp.z);
    }

    private static Vector3f safeDir(Vector3f to, Vector3f from, Vector3f fallback) {
        Vector3f d = new Vector3f(to).sub(from);
        if (d.lengthSquared() < 1.0E-6F) {
            return new Vector3f(fallback);
        }
        return d.normalize();
    }

    /**
     * Builds a right-handed rotation quaternion whose local +Y axis points along {@code downAxis}
     * and whose local +X axis aligns as closely as possible with {@code leftHint}.
     */
    private static Quaternionf basisFromDownAndLeft(Vector3f downAxis, Vector3f leftHint) {
        Vector3f y = new Vector3f(downAxis).normalize();
        Vector3f x = new Vector3f(leftHint);
        // Project x orthogonal to y
        float dot = x.dot(y);
        x.fma(-dot, y);
        if (x.lengthSquared() < 1.0E-5F) {
            x.set(1.0F, 0.0F, 0.0F);
            x.fma(-x.dot(y), y);
            if (x.lengthSquared() < 1.0E-5F) {
                x.set(0.0F, 0.0F, 1.0F);
                x.fma(-x.dot(y), y);
            }
        }
        x.normalize();
        Vector3f z = new Vector3f(x).cross(y).normalize();
        Matrix4f m = new Matrix4f(
                x.x, x.y, x.z, 0.0F,
                y.x, y.y, y.z, 0.0F,
                z.x, z.y, z.z, 0.0F,
                0.0F, 0.0F, 0.0F, 1.0F);
        return m.getNormalizedRotation(new Quaternionf());
    }

    private static Matrix4f matrixAt(Vector3f pos, Quaternionf rot) {
        return new Matrix4f().translationRotate(pos.x, pos.y, pos.z, rot);
    }
}
