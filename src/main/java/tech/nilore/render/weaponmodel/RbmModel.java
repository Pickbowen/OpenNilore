package tech.nilore.render.weaponmodel;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Pure-Java loader and CPU linear-blend skinner for Block Delta's {@code RBM1}
 * 3D skeletal weapon meshes ({@code first_person.bin} and {@code world.bin}).
 */
public final class RbmModel {
    public static final class Bone {
        public final String name;
        public final int parent;
        public final float[] bindTrs; // 10 floats: tx,ty,tz, qx,qy,qz,qw, sx,sy,sz
        public final Matrix4f inverseBind;

        Bone(String name, int parent, float[] bindTrs, Matrix4f inverseBind) {
            this.name = name;
            this.parent = parent;
            this.bindTrs = bindTrs;
            this.inverseBind = inverseBind;
        }
    }

    public static final class Primitive {
        public final String material;
        public final int vertexCount;
        public final int indexCount;
        public final float[] basePos;   // vertexCount * 3
        public final float[] baseNorm;  // vertexCount * 3
        public final float[] uvs;       // vertexCount * 2
        public final short[] joints;    // vertexCount * 4
        public final float[] weights;   // vertexCount * 4
        public final int[] indices;     // indexCount

        // Reusable skinned vertex buffers (render thread)
        public final float[] skinnedPos;
        public final float[] skinnedNorm;

        Primitive(String material, int vertexCount, int indexCount,
                float[] basePos, float[] baseNorm, float[] uvs,
                short[] joints, float[] weights, int[] indices) {
            this.material = material;
            this.vertexCount = vertexCount;
            this.indexCount = indexCount;
            this.basePos = basePos;
            this.baseNorm = baseNorm;
            this.uvs = uvs;
            this.joints = joints;
            this.weights = weights;
            this.indices = indices;
            this.skinnedPos = new float[vertexCount * 3];
            this.skinnedNorm = new float[vertexCount * 3];
            System.arraycopy(basePos, 0, this.skinnedPos, 0, basePos.length);
            System.arraycopy(baseNorm, 0, this.skinnedNorm, 0, baseNorm.length);
        }
    }

    public final Bone[] bones;
    public final Primitive[] primitives;

    // Reusable skinning matrix scratchpad
    private final Matrix4f[] localMats;
    private final Matrix4f[] worldMats;
    private final Matrix4f[] skinMats;
    private final Quaternionf tmpQuat = new Quaternionf();
    private final Vector3f tmpPos = new Vector3f();
    private final Vector3f tmpScale = new Vector3f();

    private RbmModel(Bone[] bones, Primitive[] primitives) {
        this.bones = bones;
        this.primitives = primitives;
        this.localMats = new Matrix4f[bones.length];
        this.worldMats = new Matrix4f[bones.length];
        this.skinMats = new Matrix4f[bones.length];
        for (int i = 0; i < bones.length; i++) {
            this.localMats[i] = new Matrix4f();
            this.worldMats[i] = new Matrix4f();
            this.skinMats[i] = new Matrix4f();
        }
    }

    public static RbmModel load(Path path) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path), 65536))) {
            int magic = in.readInt();
            if (magic != 0x52424D31) { // "RBM1"
                throw new IOException("Invalid RBM1 magic: 0x" + Integer.toHexString(magic));
            }
            int boneCount = AssetInput.count(in, 512, "RBM1 bones");
            Bone[] bones = new Bone[boneCount];
            for (int i = 0; i < boneCount; i++) {
                String name = in.readUTF();
                int parent = in.readInt();
                float[] bindTrs = new float[10];
                for (int k = 0; k < 10; k++) {
                    bindTrs[k] = in.readFloat();
                }
                float[] m = new float[16];
                for (int k = 0; k < 16; k++) {
                    m[k] = in.readFloat();
                }
                // RBM1 stores matrices in column-major order (m[0..3] = col0, etc.)
                Matrix4f invBind = new Matrix4f().set(m);
                bones[i] = new Bone(name, parent, bindTrs, invBind);
            }
            int primCount = AssetInput.count(in, 512, "RBM1 primitives");
            Primitive[] prims = new Primitive[primCount];
            for (int p = 0; p < primCount; p++) {
                String mat = in.readUTF();
                int vc = AssetInput.count(in, 350_000, "RBM1 vertices");
                int ic = AssetInput.count(in, 1_500_000, "RBM1 indices");
                float[] pos = new float[vc * 3];
                float[] norm = new float[vc * 3];
                float[] uvs = new float[vc * 2];
                short[] joints = new short[vc * 4];
                float[] weights = new float[vc * 4];
                for (int v = 0; v < vc; v++) {
                    int p3 = v * 3;
                    int p2 = v * 2;
                    int p4 = v * 4;
                    pos[p3] = in.readFloat();
                    pos[p3 + 1] = in.readFloat();
                    pos[p3 + 2] = in.readFloat();
                    norm[p3] = in.readFloat();
                    norm[p3 + 1] = in.readFloat();
                    norm[p3 + 2] = in.readFloat();
                    uvs[p2] = in.readFloat();
                    uvs[p2 + 1] = in.readFloat();
                    joints[p4] = in.readShort();
                    joints[p4 + 1] = in.readShort();
                    joints[p4 + 2] = in.readShort();
                    joints[p4 + 3] = in.readShort();
                    weights[p4] = in.readFloat();
                    weights[p4 + 1] = in.readFloat();
                    weights[p4 + 2] = in.readFloat();
                    weights[p4 + 3] = in.readFloat();
                }
                int[] indices = new int[ic];
                for (int idx = 0; idx < ic; idx++) {
                    indices[idx] = in.readInt();
                    if (indices[idx] < 0 || indices[idx] >= vc) throw new IOException("Invalid RBM1 index");
                }
                prims[p] = new Primitive(mat, vc, ic, pos, norm, uvs, joints, weights, indices);
            }
            return new RbmModel(bones, prims);
        }
    }

    /**
     * Evaluates bone matrices from optional animated TRS (length >= bones.length * 10)
     * and skins all primitives in-place. Pass {@code null} for bind pose.
     */
    public void skin(float[] animTrs) {
        int bc = this.bones.length;
        if (animTrs == null || animTrs.length < bc * 10) {
            for (Primitive prim : this.primitives) {
                System.arraycopy(prim.basePos, 0, prim.skinnedPos, 0, prim.basePos.length);
                System.arraycopy(prim.baseNorm, 0, prim.skinnedNorm, 0, prim.baseNorm.length);
            }
            return;
        }

        for (int i = 0; i < bc; i++) {
            int o = i * 10;
            this.tmpPos.set(animTrs[o], animTrs[o + 1], animTrs[o + 2]);
            this.tmpQuat.set(animTrs[o + 3], animTrs[o + 4], animTrs[o + 5], animTrs[o + 6]).normalize();
            this.tmpScale.set(animTrs[o + 7], animTrs[o + 8], animTrs[o + 9]);
            this.localMats[i].translationRotateScale(this.tmpPos, this.tmpQuat, this.tmpScale);
            int par = this.bones[i].parent;
            if (par >= 0 && par < i) {
                this.worldMats[par].mul(this.localMats[i], this.worldMats[i]);
            } else {
                this.worldMats[i].set(this.localMats[i]);
            }
            this.worldMats[i].mul(this.bones[i].inverseBind, this.skinMats[i]);
        }

        for (Primitive prim : this.primitives) {
            skinPrimitive(prim, this.skinMats, bc);
        }
    }

    private static void skinPrimitive(Primitive prim, Matrix4f[] skinMats, int boneCount) {
        int vc = prim.vertexCount;
        float[] bp = prim.basePos;
        float[] bn = prim.baseNorm;
        float[] sp = prim.skinnedPos;
        float[] sn = prim.skinnedNorm;
        short[] joints = prim.joints;
        float[] weights = prim.weights;

        for (int v = 0; v < vc; v++) {
            int p3 = v * 3;
            int p4 = v * 4;
            float px = bp[p3], py = bp[p3 + 1], pz = bp[p3 + 2];
            float nx = bn[p3], ny = bn[p3 + 1], nz = bn[p3 + 2];

            float ox = 0.0F, oy = 0.0F, oz = 0.0F;
            float onx = 0.0F, ony = 0.0F, onz = 0.0F;
            float totalW = 0.0F;

            for (int k = 0; k < 4; k++) {
                float w = weights[p4 + k];
                if (w <= 1.0E-5F) {
                    continue;
                }
                int j = joints[p4 + k] & 0xFFFF;
                if (j >= boneCount) {
                    continue;
                }
                Matrix4f m = skinMats[j];
                ox += w * (m.m00() * px + m.m10() * py + m.m20() * pz + m.m30());
                oy += w * (m.m01() * px + m.m11() * py + m.m21() * pz + m.m31());
                oz += w * (m.m02() * px + m.m12() * py + m.m22() * pz + m.m32());
                onx += w * (m.m00() * nx + m.m10() * ny + m.m20() * nz);
                ony += w * (m.m01() * nx + m.m11() * ny + m.m21() * nz);
                onz += w * (m.m02() * nx + m.m12() * ny + m.m22() * nz);
                totalW += w;
            }

            if (totalW <= 1.0E-5F) {
                sp[p3] = px;
                sp[p3 + 1] = py;
                sp[p3 + 2] = pz;
                sn[p3] = nx;
                sn[p3 + 1] = ny;
                sn[p3 + 2] = nz;
            } else {
                sp[p3] = ox;
                sp[p3 + 1] = oy;
                sp[p3 + 2] = oz;
                float nLen = (float) Math.sqrt(onx * onx + ony * ony + onz * onz);
                if (nLen > 1.0E-6F) {
                    float inv = 1.0F / nLen;
                    sn[p3] = onx * inv;
                    sn[p3 + 1] = ony * inv;
                    sn[p3 + 2] = onz * inv;
                } else {
                    sn[p3] = nx;
                    sn[p3 + 1] = ny;
                    sn[p3 + 2] = nz;
                }
            }
        }
    }

}
