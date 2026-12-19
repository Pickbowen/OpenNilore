package tech.nilore.render.weaponmodel;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Pure-Java loaders for Block Delta's weapon animation formats:
 * {@code RBA1} (weapon skeletal clips), {@code RBH2} (first-person hand & knife 5-matrix tracks),
 * {@code RBC1} (camera motion tracks), plus {@code manifest.json} & {@code playback.json} metadata.
 */
public final class WeaponAnimationSet {
    private static JsonObject readJson(Path path) throws IOException {
        try (java.io.Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return new JsonParser().parse(reader).getAsJsonObject();
        }
    }

    public static final class BoneClip {
        public final String name;
        public final float fps;
        public final int frameCount;
        public final float duration;
        public final float[] data; // frame * boneCount * 10

        BoneClip(String name, float fps, int frameCount, float[] data) {
            this.name = name;
            this.fps = fps > 0.0F ? fps : 60.0F;
            this.frameCount = Math.max(1, frameCount);
            this.duration = this.frameCount > 1 ? (this.frameCount - 1) / this.fps : 0.0F;
            this.data = data;
        }
    }

    public static final class BoneTrackSet {
        public final int boneCount;
        public final Map<String, BoneClip> clips;

        BoneTrackSet(int boneCount, Map<String, BoneClip> clips) {
            this.boneCount = boneCount;
            this.clips = Collections.unmodifiableMap(clips);
        }

        public static BoneTrackSet load(Path path) throws IOException {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path), 65536))) {
                int magic = in.readInt();
                if (magic != 0x52424131) { // "RBA1"
                    throw new IOException("Invalid RBA1 magic: 0x" + Integer.toHexString(magic));
                }
                int boneCount = AssetInput.count(in, 512, "bones");
                int clipCount = AssetInput.count(in, 2048, "clips");
                Map<String, BoneClip> map = new HashMap<>(Math.max(8, clipCount * 2));
                for (int c = 0; c < clipCount; c++) {
                    String name = in.readUTF();
                    float fps = in.readFloat();
                    int frames = AssetInput.count(in, 24_000, "frames");
                    int floats = AssetInput.samples(frames, boneCount * 10);
                    float[] data = new float[floats];
                    for (int i = 0; i < floats; i++) {
                        data[i] = in.readFloat();
                    }
                    map.put(name, new BoneClip(name, fps, frames, data));
                }
                return new BoneTrackSet(boneCount, map);
            }
        }

        public BoneClip getClip(String name) {
            return this.clips.get(name);
        }

        public void sample(BoneClip clip, double timeSec, boolean loop, float[] outTrs) {
            int bc = this.boneCount;
            if (clip == null || clip.frameCount <= 0) {
                return;
            }
            int last = clip.frameCount - 1;
            if (last == 0) {
                System.arraycopy(clip.data, 0, outTrs, 0, bc * 10);
                return;
            }
            double fp = timeSec * clip.fps;
            if (loop) {
                fp = fp % clip.frameCount;
                if (fp < 0.0) fp += clip.frameCount;
            } else {
                fp = Math.max(0.0, Math.min(last, fp));
            }
            int f0 = (int) Math.floor(fp);
            int f1 = loop ? (f0 + 1) % clip.frameCount : Math.min(f0 + 1, last);
            float t = (float) (fp - f0);
            int off0 = f0 * bc * 10;
            int off1 = f1 * bc * 10;
            for (int b = 0; b < bc; b++) {
                int o = b * 10;
                int oa = off0 + o;
                int ob = off1 + o;
                float inv = 1.0F - t;
                outTrs[o] = clip.data[oa] * inv + clip.data[ob] * t;
                outTrs[o + 1] = clip.data[oa + 1] * inv + clip.data[ob + 1] * t;
                outTrs[o + 2] = clip.data[oa + 2] * inv + clip.data[ob + 2] * t;
                float ax = clip.data[oa + 3], ay = clip.data[oa + 4], az = clip.data[oa + 5], aw = clip.data[oa + 6];
                float bx = clip.data[ob + 3], by = clip.data[ob + 4], bz = clip.data[ob + 5], bw = clip.data[ob + 6];
                if (ax * bx + ay * by + az * bz + aw * bw < 0.0F) {
                    bx = -bx; by = -by; bz = -bz; bw = -bw;
                }
                float qx = ax * inv + bx * t;
                float qy = ay * inv + by * t;
                float qz = az * inv + bz * t;
                float qw = aw * inv + bw * t;
                float len = (float) Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
                if (len > 1.0E-6F) {
                    float rl = 1.0F / len;
                    qx *= rl; qy *= rl; qz *= rl; qw *= rl;
                } else {
                    qx = 0.0F; qy = 0.0F; qz = 0.0F; qw = 1.0F;
                }
                outTrs[o + 3] = qx;
                outTrs[o + 4] = qy;
                outTrs[o + 5] = qz;
                outTrs[o + 6] = qw;
                outTrs[o + 7] = clip.data[oa + 7] * inv + clip.data[ob + 7] * t;
                outTrs[o + 8] = clip.data[oa + 8] * inv + clip.data[ob + 8] * t;
                outTrs[o + 9] = clip.data[oa + 9] * inv + clip.data[ob + 9] * t;
            }
        }
    }

    public static final class HandPose {
        public final Matrix4f knife = new Matrix4f();
        public final Matrix4f rightWrist = new Matrix4f();
        public final Matrix4f leftWrist = new Matrix4f();
        public final Matrix4f rightForearm = new Matrix4f();
        public final Matrix4f leftForearm = new Matrix4f();
    }

    public static final class HandClip {
        public final String name;
        public final float fps;
        public final int frameCount;
        public final float duration;
        /** Layout: frame * 80 floats = 5 column-major Matrix4f (knife, rWrist, lWrist, rForearm, lForearm). */
        public final float[] data;

        HandClip(String name, float fps, int frameCount, float[] data) {
            this.name = name;
            this.fps = fps > 0.0F ? fps : 60.0F;
            this.frameCount = Math.max(1, frameCount);
            this.duration = this.frameCount > 1 ? (this.frameCount - 1) / this.fps : 0.0F;
            this.data = data;
        }
    }

    public static final class HandTrackSet {
        public final Map<String, HandClip> clips;

        HandTrackSet(Map<String, HandClip> clips) {
            this.clips = Collections.unmodifiableMap(clips);
        }

        public static HandTrackSet load(Path path) throws IOException {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path), 65536))) {
                int magic = in.readInt();
                if (magic != 0x52424832) { // "RBH2"
                    throw new IOException("Invalid RBH2 magic: 0x" + Integer.toHexString(magic));
                }
                int clipCount = AssetInput.count(in, 2048, "clips");
                Map<String, HandClip> map = new HashMap<>(Math.max(16, clipCount * 2));
                for (int c = 0; c < clipCount; c++) {
                    String name = in.readUTF();
                    float fps = in.readFloat();
                    int frames = AssetInput.count(in, 24_000, "frames");
                    int floats = frames * 80;
                    float[] data = new float[floats];
                    for (int i = 0; i < floats; i++) {
                        data[i] = in.readFloat();
                    }
                    map.put(name, new HandClip(name, fps, frames, data));
                }
                return new HandTrackSet(map);
            }
        }

        public HandClip getClip(String name) {
            return this.clips.get(name);
        }

        public void sample(HandClip clip, double timeSec, boolean loop, HandPose out) {
            if (clip == null || clip.frameCount <= 0) {
                return;
            }
            int last = clip.frameCount - 1;
            double fp = timeSec * clip.fps;
            if (loop) {
                fp = fp % clip.frameCount;
                if (fp < 0.0) fp += clip.frameCount;
            } else {
                fp = Math.max(0.0, Math.min(last, fp));
            }
            int f0 = (int) Math.floor(fp);
            int f1 = loop ? (f0 + 1) % clip.frameCount : Math.min(f0 + 1, last);
            float t = (float) (fp - f0);
            int off0 = f0 * 80;
            int off1 = f1 * 80;
            lerpMat(clip.data, off0, off1, t, out.knife);
            lerpMat(clip.data, off0 + 16, off1 + 16, t, out.rightWrist);
            lerpMat(clip.data, off0 + 32, off1 + 32, t, out.leftWrist);
            lerpMat(clip.data, off0 + 48, off1 + 48, t, out.rightForearm);
            lerpMat(clip.data, off0 + 64, off1 + 64, t, out.leftForearm);
        }

        public static void blend(HandPose a, HandPose b, float alpha, HandPose out) {
            blendMat(a.knife, b.knife, alpha, out.knife);
            blendMat(a.rightWrist, b.rightWrist, alpha, out.rightWrist);
            blendMat(a.leftWrist, b.leftWrist, alpha, out.leftWrist);
            blendMat(a.rightForearm, b.rightForearm, alpha, out.rightForearm);
            blendMat(a.leftForearm, b.leftForearm, alpha, out.leftForearm);
        }

        private static void lerpMat(float[] data, int offA, int offB, float t, Matrix4f out) {
            Matrix4f ma = new Matrix4f().set(data, offA);
            if (t <= 0.0001F || offA == offB) {
                out.set(ma);
                return;
            }
            Matrix4f mb = new Matrix4f().set(data, offB);
            blendMat(ma, mb, t, out);
        }

        private static void blendMat(Matrix4f a, Matrix4f b, float t, Matrix4f out) {
            Vector3f ta = a.getTranslation(new Vector3f());
            Vector3f tb = b.getTranslation(new Vector3f());
            Vector3f sa = a.getScale(new Vector3f());
            Vector3f sb = b.getScale(new Vector3f());
            Quaternionf qa = a.getNormalizedRotation(new Quaternionf());
            Quaternionf qb = b.getNormalizedRotation(new Quaternionf());
            ta.lerp(tb, t);
            sa.lerp(sb, t);
            qa.slerp(qb, t);
            out.translationRotateScale(ta, qa, sa);
        }
    }

    public static final class CameraClip {
        public final String name;
        public final float fps;
        public final int frameCount;
        /** Layout: frame * 7 floats (tx, ty, tz, qx, qy, qz, qw). */
        public final float[] data;

        CameraClip(String name, float fps, int frameCount, float[] data) {
            this.name = name;
            this.fps = fps > 0.0F ? fps : 60.0F;
            this.frameCount = Math.max(1, frameCount);
            this.data = data;
        }
    }

    public static final class CameraTrackSet {
        public final Map<String, CameraClip> clips;

        CameraTrackSet(Map<String, CameraClip> clips) {
            this.clips = Collections.unmodifiableMap(clips);
        }

        public static CameraTrackSet load(Path path) throws IOException {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path), 32768))) {
                int magic = in.readInt();
                if (magic != 0x52424331) { // "RBC1"
                    throw new IOException("Invalid RBC1 magic: 0x" + Integer.toHexString(magic));
                }
                int clipCount = AssetInput.count(in, 2048, "clips");
                Map<String, CameraClip> map = new HashMap<>(Math.max(8, clipCount * 2));
                for (int c = 0; c < clipCount; c++) {
                    String name = in.readUTF();
                    float fps = in.readFloat();
                    int frames = AssetInput.count(in, 24_000, "frames");
                    int floats = AssetInput.samples(frames, 7);
                    float[] data = new float[floats];
                    for (int i = 0; i < floats; i++) {
                        data[i] = in.readFloat();
                    }
                    map.put(name, new CameraClip(name, fps, frames, data));
                }
                return new CameraTrackSet(map);
            }
        }

        public Quaternionf sampleRotation(String clipName, double timeSec, boolean loop) {
            CameraClip clip = this.clips.get(clipName);
            if (clip == null || clip.frameCount <= 0) {
                return new Quaternionf();
            }
            int last = clip.frameCount - 1;
            double fp = timeSec * clip.fps;
            if (loop) {
                fp = fp % clip.frameCount;
                if (fp < 0.0) fp += clip.frameCount;
            } else {
                fp = Math.max(0.0, Math.min(last, fp));
            }
            int f0 = (int) Math.floor(fp);
            int f1 = loop ? (f0 + 1) % clip.frameCount : Math.min(f0 + 1, last);
            float t = (float) (fp - f0);
            int o0 = f0 * 7;
            int o1 = f1 * 7;
            Quaternionf qa = new Quaternionf(clip.data[o0 + 3], clip.data[o0 + 4], clip.data[o0 + 5], clip.data[o0 + 6]).normalize();
            Quaternionf qb = new Quaternionf(clip.data[o1 + 3], clip.data[o1 + 4], clip.data[o1 + 5], clip.data[o1 + 6]).normalize();
            return qa.slerp(qb, t);
        }
    }

    public static final class MaterialFlags {
        public final boolean baseAlphaIsOpacity;
        public final boolean opacityFromMraAlpha;
        public final float alphaCutoff;
        public final boolean translucent;
        public final String profile;
        public final Map<String, String> bindings;

        public MaterialFlags(boolean baseAlphaIsOpacity, boolean opacityFromMraAlpha, float alphaCutoff, boolean translucent, String profile, Map<String, String> bindings) {
            this.baseAlphaIsOpacity = baseAlphaIsOpacity;
            this.opacityFromMraAlpha = opacityFromMraAlpha;
            this.alphaCutoff = alphaCutoff;
            this.translucent = translucent;
            this.profile = profile;
            this.bindings = bindings;
        }

        public static final MaterialFlags DEFAULT = new MaterialFlags(true, false, 0.1F, false, "default", Collections.emptyMap());

        public boolean isBloodProfile() {
            return "blood".equalsIgnoreCase(this.profile);
        }
    }

    public static final class PropClipWindow {
        public final float start;
        public final float end;

        public PropClipWindow(float start, float end) {
            this.start = start;
            this.end = end;
        }

    }

    public static final class PropDefinition {
        public final String name;
        public final String resourceRoot;
        public final java.util.List<String> materials;
        public final Map<String, PropClipWindow> clips;

        public PropDefinition(String name, String resourceRoot, java.util.List<String> materials, Map<String, PropClipWindow> clips) {
            this.name = name;
            this.resourceRoot = resourceRoot;
            this.materials = materials;
            this.clips = clips;
        }

    }

    public static final class SoundMarker {
        public final String eventId;
        public final float startSec;
        public final boolean stopOnExit;

        public SoundMarker(String eventId, float startSec, boolean stopOnExit) {
            this.eventId = eventId;
            this.startSec = startSec;
            this.stopOnExit = stopOnExit;
        }

    }

    public static final class Metadata {
        public final String displayName;
        public final Map<String, String> materialTextureFiles;
        public final Map<String, Integer> materialColors;
        public final Map<String, MaterialFlags> materialFlags;
        public final Map<String, java.util.List<SoundMarker>> clipSoundMarkers;
        public final Map<String, java.util.List<String>> soundEventSamples;
        public final java.util.List<PropDefinition> props;
        public final String defaultForm;
        public final float specialEquipProbability;
        public final float fireInterval;

        Metadata(
                String displayName,
                Map<String, String> materialTextureFiles,
                Map<String, Integer> materialColors,
                Map<String, MaterialFlags> materialFlags,
                Map<String, java.util.List<SoundMarker>> clipSoundMarkers,
                Map<String, java.util.List<String>> soundEventSamples,
                java.util.List<PropDefinition> props,
                String defaultForm,
                float specialEquipProbability,
                float fireInterval) {
            this.displayName = displayName;
            this.materialTextureFiles = materialTextureFiles;
            this.materialColors = materialColors;
            this.materialFlags = materialFlags;
            this.clipSoundMarkers = clipSoundMarkers;
            this.soundEventSamples = soundEventSamples;
            this.props = props;
            this.defaultForm = defaultForm;
            this.specialEquipProbability = specialEquipProbability;
            this.fireInterval = fireInterval;
        }

        public MaterialFlags getMaterialFlags(String material) {
            if (material == null) {
                return MaterialFlags.DEFAULT;
            }
            MaterialFlags f = this.materialFlags.get(material);
            if (f != null) {
                return f;
            }
            f = this.materialFlags.get(material.toLowerCase());
            return f != null ? f : MaterialFlags.DEFAULT;
        }

        public static Metadata load(Path weaponDir, String fallbackName) {
            Map<String, String> texFiles = new LinkedHashMap<>();
            Map<String, Integer> colors = new LinkedHashMap<>();
            Map<String, MaterialFlags> matFlags = new LinkedHashMap<>();
            Map<String, java.util.List<SoundMarker>> soundMarkers = new HashMap<>();
            Map<String, java.util.List<String>> eventSamples = new HashMap<>();
            String name = fallbackName;
            float specialProb = 0.30F;
            float fireInterval = 0.45F;

            Path manifestPath = weaponDir.resolve("manifest.json");
            if (Files.isRegularFile(manifestPath)) {
                try {
                    JsonObject obj = readJson(manifestPath);
                    if (obj.has("name")) {
                        name = obj.get("name").getAsString();
                    }
                    if (obj.has("textures") && obj.get("textures").isJsonArray()) {
                        for (JsonElement el : obj.getAsJsonArray("textures")) {
                            if (!el.isJsonObject()) continue;
                            JsonObject tObj = el.getAsJsonObject();
                            String mat = tObj.has("material") ? tObj.get("material").getAsString() : null;
                            if (mat == null) continue;
                            if (tObj.has("file")) {
                                texFiles.put(mat, tObj.get("file").getAsString());
                            }
                            if (tObj.has("color") && tObj.get("color").isJsonArray()) {
                                JsonArray arr = tObj.getAsJsonArray("color");
                                if (arr.size() >= 4) {
                                    int r = clampByte(arr.get(0).getAsFloat());
                                    int g = clampByte(arr.get(1).getAsFloat());
                                    int b = clampByte(arr.get(2).getAsFloat());
                                    int a = clampByte(arr.get(3).getAsFloat());
                                    colors.put(mat, (a << 24) | (r << 16) | (g << 8) | b);
                                }
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }

            Path effectsPath = weaponDir.resolve("effects.json");
            if (Files.isRegularFile(effectsPath)) {
                try {
                    JsonObject obj = readJson(effectsPath);
                    if (obj.has("materials") && obj.get("materials").isJsonObject()) {
                        JsonObject mats = obj.getAsJsonObject("materials");
                        for (Map.Entry<String, JsonElement> entry : mats.entrySet()) {
                            if (!entry.getValue().isJsonObject()) continue;
                            JsonObject mObj = entry.getValue().getAsJsonObject();
                            String matName = entry.getKey();
                            String profile = mObj.has("profile") && !mObj.get("profile").isJsonNull()
                                    ? mObj.get("profile").getAsString() : "default";
                            boolean alphaIsOpacity = !mObj.has("baseAlphaIsOpacity") || mObj.get("baseAlphaIsOpacity").getAsBoolean();
                            boolean opacityFromMraAlpha = mObj.has("opacityFromMraAlpha") && mObj.get("opacityFromMraAlpha").getAsBoolean();
                            float alphaCutoff = mObj.has("alphaCutoff") ? mObj.get("alphaCutoff").getAsFloat() : 0.1F;
                            boolean translucent = mObj.has("translucent") && mObj.get("translucent").getAsBoolean();
                            if ("hologram".equalsIgnoreCase(profile) || "glass".equalsIgnoreCase(profile)
                                    || "motion_blur".equalsIgnoreCase(profile)) {
                                translucent = true;
                            }
                            Map<String, String> bindings = new LinkedHashMap<>();
                            if (mObj.has("bindings") && mObj.get("bindings").isJsonObject()) {
                                for (Map.Entry<String, JsonElement> bEl : mObj.getAsJsonObject("bindings").entrySet()) {
                                    if (bEl.getValue().isJsonPrimitive()) {
                                        bindings.put(bEl.getKey(), bEl.getValue().getAsString());
                                    }
                                }
                            }
                            matFlags.put(matName, new MaterialFlags(
                                    alphaIsOpacity, opacityFromMraAlpha, alphaCutoff,
                                    translucent, profile, Collections.unmodifiableMap(bindings)));
                        }
                    }
                } catch (Exception ignored) {
                }
            }

            java.util.List<PropDefinition> props = new java.util.ArrayList<>();
            Path propsPath = weaponDir.resolve("props.json");
            if (Files.isRegularFile(propsPath)) {
                try {
                    JsonObject obj = readJson(propsPath);
                    if (obj.has("props") && obj.get("props").isJsonObject()) {
                        for (Map.Entry<String, JsonElement> pEntry : obj.getAsJsonObject("props").entrySet()) {
                            if (!pEntry.getValue().isJsonObject()) continue;
                            JsonObject pObj = pEntry.getValue().getAsJsonObject();
                            String pName = pEntry.getKey();
                            String resRoot = pObj.has("resourceRoot") ? pObj.get("resourceRoot").getAsString() : ("props/" + pName + "/");
                            java.util.List<String> pMats = new java.util.ArrayList<>();
                            if (pObj.has("materials") && pObj.get("materials").isJsonArray()) {
                                for (JsonElement mEl : pObj.getAsJsonArray("materials")) {
                                    pMats.add(mEl.getAsString());
                                }
                            }
                            Map<String, PropClipWindow> clipWins = new LinkedHashMap<>();
                            if (pObj.has("clips") && pObj.get("clips").isJsonObject()) {
                                for (Map.Entry<String, JsonElement> cEl : pObj.getAsJsonObject("clips").entrySet()) {
                                    if (!cEl.getValue().isJsonObject()) continue;
                                    JsonObject wObj = cEl.getValue().getAsJsonObject();
                                    float s = wObj.has("start") ? wObj.get("start").getAsFloat() : 0.0F;
                                    float e = wObj.has("end") ? wObj.get("end").getAsFloat() : 999.0F;
                                    clipWins.put(cEl.getKey(), new PropClipWindow(s, e));
                                }
                            }
                            props.add(new PropDefinition(pName, resRoot, Collections.unmodifiableList(pMats), Collections.unmodifiableMap(clipWins)));
                        }
                    }
                } catch (Exception ignored) {
                }
            }

            String defaultForm = null;
            Path formsPath = weaponDir.resolve("forms.json");
            if (Files.isRegularFile(formsPath)) {
                try {
                    JsonObject obj = readJson(formsPath);
                    if (obj.has("default") && obj.get("default").isJsonPrimitive()) {
                        defaultForm = obj.get("default").getAsString();
                    }
                } catch (Exception ignored) {
                }
            }

            Path playbackPath = weaponDir.resolve("playback.json");
            if (Files.isRegularFile(playbackPath)) {
                try {
                    JsonObject obj = readJson(playbackPath);
                    if (obj.has("fireInterval")) {
                        fireInterval = obj.get("fireInterval").getAsFloat();
                    }
                    if (obj.has("userOverride") && obj.get("userOverride").isJsonObject()) {
                        JsonObject uo = obj.getAsJsonObject("userOverride");
                        if (uo.has("specialEquipProbability")) {
                            specialProb = uo.get("specialEquipProbability").getAsFloat();
                        }
                    }
                    if (obj.has("clips") && obj.get("clips").isJsonObject()) {
                        JsonObject clipsObj = obj.getAsJsonObject("clips");
                        for (Map.Entry<String, JsonElement> entry : clipsObj.entrySet()) {
                            if (!entry.getValue().isJsonObject()) continue;
                            JsonObject clipObj = entry.getValue().getAsJsonObject();
                            if (!clipObj.has("soundMarkers") || !clipObj.get("soundMarkers").isJsonArray()) continue;
                            java.util.List<SoundMarker> list = new java.util.ArrayList<>();
                            for (JsonElement mEl : clipObj.getAsJsonArray("soundMarkers")) {
                                if (!mEl.isJsonObject()) continue;
                                JsonObject mObj = mEl.getAsJsonObject();
                                if (!mObj.has("event")) continue;
                                String ev = mObj.get("event").getAsString();
                                float start = mObj.has("start") ? mObj.get("start").getAsFloat() : 0.0F;
                                boolean stopOnExit = !mObj.has("stopOnSequenceExit") || mObj.get("stopOnSequenceExit").getAsBoolean();
                                list.add(new SoundMarker(ev, start, stopOnExit));
                            }
                            if (!list.isEmpty()) {
                                soundMarkers.put(entry.getKey(), list);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }

            Path soundsPath = weaponDir.resolve("sounds-manifest.json");
            if (Files.isRegularFile(soundsPath)) {
                try {
                    JsonObject obj = readJson(soundsPath);
                    if (obj.has("events") && obj.get("events").isJsonObject()) {
                        JsonObject evs = obj.getAsJsonObject("events");
                        for (Map.Entry<String, JsonElement> entry : evs.entrySet()) {
                            if (!entry.getValue().isJsonObject()) continue;
                            JsonObject eObj = entry.getValue().getAsJsonObject();
                            if (!eObj.has("sampleIds") || !eObj.get("sampleIds").isJsonArray()) continue;
                            java.util.List<String> ids = new java.util.ArrayList<>();
                            for (JsonElement sEl : eObj.getAsJsonArray("sampleIds")) {
                                ids.add(sEl.getAsString());
                            }
                            if (!ids.isEmpty()) {
                                eventSamples.put(entry.getKey(), ids);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }

            return new Metadata(name, texFiles, colors, matFlags, soundMarkers, eventSamples,
                    Collections.unmodifiableList(props), defaultForm, specialProb, fireInterval);
        }

        private static int clampByte(float v) {
            return Math.max(0, Math.min(255, Math.round(v * 255.0F)));
        }
    }
}
