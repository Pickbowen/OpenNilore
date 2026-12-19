package tech.nilore.render.weaponmodel;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Pure-Java reader and pose evaluator for Block Delta's {@code BDP1} 27-bone player motion library
 * ({@code player/motion.bin}).
 */
public final class BdpMotionLibrary {
    public static final int BONE_ROOT = 0;
    public static final int BONE_HIPS = 1;
    public static final int BONE_SPINE = 2;
    public static final int BONE_SPINE1 = 3;
    public static final int BONE_SPINE2 = 4;
    public static final int BONE_RIGHT_SHOULDER = 5;
    public static final int BONE_RIGHT_ARM = 6;
    public static final int BONE_RIGHT_FOREARM = 7;
    public static final int BONE_RIGHT_HAND = 8;
    public static final int BONE_WEAPON_RIGHT = 9;
    public static final int BONE_NECK = 11;
    public static final int BONE_HEAD = 12;
    public static final int BONE_LEFT_SHOULDER = 13;
    public static final int BONE_LEFT_ARM = 14;
    public static final int BONE_LEFT_FOREARM = 15;
    public static final int BONE_LEFT_HAND = 16;
    public static final int BONE_WEAPON_LEFT = 17;
    public static final int BONE_LEFT_UP_LEG = 19;
    public static final int BONE_LEFT_LEG = 20;
    public static final int BONE_LEFT_FOOT = 21;
    public static final int BONE_RIGHT_UP_LEG = 23;
    public static final int BONE_RIGHT_LEG = 24;
    public static final int BONE_RIGHT_FOOT = 25;

    /** Upper-body mask for overlaying weapon arm/torso actions on top of lower-body locomotion. */
    public static final boolean[] UPPER_BODY_MASK = new boolean[27];

    static {
        // Spine1, Spine2, RightShoulder..RightHandMiddle1, Neck, Head, LeftShoulder..LeftHandMiddle1
        UPPER_BODY_MASK[BONE_SPINE1] = true;
        UPPER_BODY_MASK[BONE_SPINE2] = true;
        for (int i = 5; i <= 18; i++) {
            UPPER_BODY_MASK[i] = true;
        }
    }

    public static final class Clip {
        public final String name;
        public final float fps;
        public final int frameCount;
        public final float duration;
        /** Layout: [frame * boneCount * 10 + bone * 10 + (0..9)] = tx,ty,tz, qx,qy,qz,qw, sx,sy,sz */
        public final float[] data;

        Clip(String name, float fps, int frameCount, float[] data) {
            this.name = name;
            this.fps = fps > 0.0F ? fps : 30.0F;
            this.frameCount = Math.max(1, frameCount);
            this.duration = this.frameCount > 1 ? (this.frameCount - 1) / this.fps : 0.0F;
            this.data = data;
        }
    }

    public final int boneCount;
    public final String[] boneNames;
    public final int[] parentIndices;
    private final Map<String, Clip> clips;

    private BdpMotionLibrary(int boneCount, String[] boneNames, int[] parentIndices, Map<String, Clip> clips) {
        this.boneCount = boneCount;
        this.boneNames = boneNames;
        this.parentIndices = parentIndices;
        this.clips = Collections.unmodifiableMap(clips);
    }

    public static BdpMotionLibrary load(Path motionBinPath) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(motionBinPath), 65536))) {
            int magic = in.readInt();
            if (magic != 0x42445031) { // "BDP1"
                throw new IOException("Invalid BDP1 magic: 0x" + Integer.toHexString(magic));
            }
            int boneCount = AssetInput.count(in, 27, "BDP1 bones");
            if (boneCount != 27) throw new IOException("Expected a 27-bone BDP1 skeleton");
            String[] names = new String[boneCount];
            int[] parents = new int[boneCount];
            for (int i = 0; i < boneCount; i++) {
                names[i] = in.readUTF();
                parents[i] = in.readInt();
            }
            int clipCount = AssetInput.count(in, 2048, "clips");
            Map<String, Clip> map = new HashMap<>(Math.max(16, clipCount * 2));
            for (int c = 0; c < clipCount; c++) {
                String clipName = in.readUTF();
                float fps = in.readFloat();
                int frames = AssetInput.count(in, 24_000, "frames");
                int floats = AssetInput.samples(frames, boneCount * 10);
                float[] data = new float[floats];
                for (int i = 0; i < floats; i++) {
                    data[i] = in.readFloat();
                }
                map.put(clipName, new Clip(clipName, fps, frames, data));
            }
            return new BdpMotionLibrary(boneCount, names, parents, map);
        }
    }

    public Clip getClip(String name) {
        return this.clips.get(name);
    }

    public boolean hasClip(String name) {
        return this.clips.containsKey(name);
    }

    public void sampleClip(Clip clip, double timeSec, boolean loop, float[] outTrs) {
        int bc = this.boneCount;
        if (clip == null || clip.frameCount <= 0) {
            fillIdentity(outTrs, bc);
            return;
        }
        int last = clip.frameCount - 1;
        if (last == 0) {
            System.arraycopy(clip.data, 0, outTrs, 0, bc * 10);
            return;
        }
        double framePos = timeSec * clip.fps;
        if (loop) {
            framePos = framePos % clip.frameCount;
            if (framePos < 0.0) {
                framePos += clip.frameCount;
            }
        } else {
            if (framePos < 0.0) {
                framePos = 0.0;
            } else if (framePos > last) {
                framePos = last;
            }
        }
        int f0 = (int) Math.floor(framePos);
        int f1 = loop ? (f0 + 1) % clip.frameCount : Math.min(f0 + 1, last);
        float alpha = (float) (framePos - f0);
        int off0 = f0 * bc * 10;
        int off1 = f1 * bc * 10;
        interpolateTrs(clip.data, off0, clip.data, off1, alpha, outTrs, bc);
    }

    public static void blendTrs(float[] a, float[] b, float alpha, float[] out, int boneCount) {
        if (alpha <= 0.0001F) {
            System.arraycopy(a, 0, out, 0, boneCount * 10);
            return;
        }
        if (alpha >= 0.9999F) {
            System.arraycopy(b, 0, out, 0, boneCount * 10);
            return;
        }
        interpolateTrs(a, 0, b, 0, alpha, out, boneCount);
    }

    public static void blendMasked(float[] base, float[] overlay, boolean[] mask, float weight, float[] out, int boneCount) {
        System.arraycopy(base, 0, out, 0, boneCount * 10);
        if (weight <= 0.0001F) {
            return;
        }
        for (int b = 0; b < boneCount; b++) {
            if (b >= mask.length || !mask[b]) {
                continue;
            }
            int o = b * 10;
            if (weight >= 0.9999F) {
                System.arraycopy(overlay, o, out, o, 10);
            } else {
                blendSingleBone(base, o, overlay, o, weight, out, o);
            }
        }
    }

    private static void interpolateTrs(float[] srcA, int offA, float[] srcB, int offB, float t, float[] out, int boneCount) {
        for (int b = 0; b < boneCount; b++) {
            int o = b * 10;
            blendSingleBone(srcA, offA + o, srcB, offB + o, t, out, o);
        }
    }

    private static void blendSingleBone(float[] a, int oa, float[] b, int ob, float t, float[] out, int oo) {
        float inv = 1.0F - t;
        out[oo] = a[oa] * inv + b[ob] * t;
        out[oo + 1] = a[oa + 1] * inv + b[ob + 1] * t;
        out[oo + 2] = a[oa + 2] * inv + b[ob + 2] * t;

        float ax = a[oa + 3], ay = a[oa + 4], az = a[oa + 5], aw = a[oa + 6];
        float bx = b[ob + 3], by = b[ob + 4], bz = b[ob + 5], bw = b[ob + 6];
        float dot = ax * bx + ay * by + az * bz + aw * bw;
        if (dot < 0.0F) {
            bx = -bx;
            by = -by;
            bz = -bz;
            bw = -bw;
        }
        float qx = ax * inv + bx * t;
        float qy = ay * inv + by * t;
        float qz = az * inv + bz * t;
        float qw = aw * inv + bw * t;
        float len = (float) Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
        if (len > 1.0E-6F) {
            float rl = 1.0F / len;
            qx *= rl;
            qy *= rl;
            qz *= rl;
            qw *= rl;
        } else {
            qx = 0.0F;
            qy = 0.0F;
            qz = 0.0F;
            qw = 1.0F;
        }
        out[oo + 3] = qx;
        out[oo + 4] = qy;
        out[oo + 5] = qz;
        out[oo + 6] = qw;

        out[oo + 7] = a[oa + 7] * inv + b[ob + 7] * t;
        out[oo + 8] = a[oa + 8] * inv + b[ob + 8] * t;
        out[oo + 9] = a[oa + 9] * inv + b[ob + 9] * t;
    }

    private static void fillIdentity(float[] out, int boneCount) {
        for (int b = 0; b < boneCount; b++) {
            int o = b * 10;
            out[o] = 0.0F;
            out[o + 1] = 0.0F;
            out[o + 2] = 0.0F;
            out[o + 3] = 0.0F;
            out[o + 4] = 0.0F;
            out[o + 5] = 0.0F;
            out[o + 6] = 1.0F;
            out[o + 7] = 1.0F;
            out[o + 8] = 1.0F;
            out[o + 9] = 1.0F;
        }
    }

    /**
     * Evaluates forward kinematics for all bones in BDP1 world space (+X left, +Y up, +Z forward).
     */
    public void evaluateFk(float[] trs, Vector3f[] worldPos, Quaternionf[] worldRot) {
        Vector3f tmp = new Vector3f();
        Quaternionf localQ = new Quaternionf();
        for (int i = 0; i < this.boneCount; i++) {
            int o = i * 10;
            float tx = trs[o], ty = trs[o + 1], tz = trs[o + 2];
            localQ.set(trs[o + 3], trs[o + 4], trs[o + 5], trs[o + 6]).normalize();
            int par = this.parentIndices[i];
            if (par < 0 || par >= i) {
                worldPos[i].set(tx, ty, tz);
                worldRot[i].set(localQ);
            } else {
                tmp.set(tx, ty, tz).rotate(worldRot[par]);
                worldPos[i].set(worldPos[par]).add(tmp);
                worldRot[i].set(worldRot[par]).mul(localQ).normalize();
            }
        }
    }
}
