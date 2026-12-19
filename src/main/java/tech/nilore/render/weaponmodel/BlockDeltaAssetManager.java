package tech.nilore.render.weaponmodel;

import java.io.InputStream;
import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

/**
 * Lazy-loading external asset manager for Block Delta's 27-bone player motion library
 * and currently active weapon (models, camera-space accessory props like w06 hat/pendant
 * & w14 harmonica, animations, diffuse, MRA, normal, special_mask & energy_pattern textures).
 */
public final class BlockDeltaAssetManager {
    private static final BlockDeltaAssetManager INSTANCE = new BlockDeltaAssetManager();
    private static final Identifier DEFAULT_MRA_ID = Identifier.fromNamespaceAndPath("nilore", "weaponmodel/default_mra");
    private static final Identifier DEFAULT_NORMAL_ID = Identifier.fromNamespaceAndPath("nilore", "weaponmodel/default_normal");

    public static final class LoadedProp {
        public final String name;
        public final RbmModel model;
        public final WeaponAnimationSet.BoneTrackSet anims;
        public final Map<String, WeaponAnimationSet.PropClipWindow> clipWindows;
        public final float[] boneTrsScratch;

        LoadedProp(
                String name,
                RbmModel model,
                WeaponAnimationSet.BoneTrackSet anims,
                Map<String, WeaponAnimationSet.PropClipWindow> clipWindows) {
            this.name = name;
            this.model = model;
            this.anims = anims;
            this.clipWindows = clipWindows;
            this.boneTrsScratch = model != null ? new float[model.bones.length * 10] : new float[0];
        }
    }

    public static final class LoadedWeapon {
        public final String id;
        public final WeaponAnimationSet.Metadata metadata;
        public final RbmModel firstPersonModel;
        public final RbmModel worldModel;
        public final WeaponAnimationSet.BoneTrackSet firstPersonAnims;
        public final WeaponAnimationSet.BoneTrackSet thirdPersonAnims;
        public final WeaponAnimationSet.HandTrackSet handTracks;
        public final WeaponAnimationSet.CameraTrackSet cameraTracks;
        public final List<LoadedProp> props;
        public final Map<String, Identifier> materialTextures;
        public final Map<String, Identifier> materialMraTextures;
        public final Map<String, Identifier> materialNormalTextures;
        public final Map<String, Identifier> materialMaskTextures;
        public final Map<String, Identifier> materialPatternTextures;
        public final float[] fpBoneTrsScratch;
        public final float[] tpBoneTrsScratch;

        LoadedWeapon(
                String id,
                WeaponAnimationSet.Metadata metadata,
                RbmModel firstPersonModel,
                RbmModel worldModel,
                WeaponAnimationSet.BoneTrackSet firstPersonAnims,
                WeaponAnimationSet.BoneTrackSet thirdPersonAnims,
                WeaponAnimationSet.HandTrackSet handTracks,
                WeaponAnimationSet.CameraTrackSet cameraTracks,
                List<LoadedProp> props,
                Map<String, Identifier> materialTextures,
                Map<String, Identifier> materialMraTextures,
                Map<String, Identifier> materialNormalTextures,
                Map<String, Identifier> materialMaskTextures,
                Map<String, Identifier> materialPatternTextures) {
            this.id = id;
            this.metadata = metadata;
            this.firstPersonModel = firstPersonModel;
            this.worldModel = worldModel;
            this.firstPersonAnims = firstPersonAnims;
            this.thirdPersonAnims = thirdPersonAnims;
            this.handTracks = handTracks;
            this.cameraTracks = cameraTracks;
            this.props = props;
            this.materialTextures = materialTextures;
            this.materialMraTextures = materialMraTextures;
            this.materialNormalTextures = materialNormalTextures;
            this.materialMaskTextures = materialMaskTextures;
            this.materialPatternTextures = materialPatternTextures;
            this.fpBoneTrsScratch = firstPersonModel != null ? new float[firstPersonModel.bones.length * 10] : new float[0];
            this.tpBoneTrsScratch = worldModel != null ? new float[worldModel.bones.length * 10] : new float[0];
        }
    }

    private BdpMotionLibrary motionLibrary;
    private boolean motionLoadAttempted;
    private boolean defaultMraRegistered;
    private boolean defaultNormalRegistered;

    private LoadedWeapon activeWeapon;
    private String failedWeaponId;

    private BlockDeltaAssetManager() {
    }

    public static BlockDeltaAssetManager getInstance() {
        return INSTANCE;
    }

    public Identifier getDefaultMraTexture() {
        if (!this.defaultMraRegistered) {
            Minecraft client = Minecraft.getInstance();
            if (client != null && client.getTextureManager() != null) {
                NativeImage img = new NativeImage(1, 1, false);
                img.setPixel(0, 0, 0xFFC448FF);
                DynamicTexture tex = new DynamicTexture(() -> "WeaponModel default MRA", img);
                tex.upload();
                client.getTextureManager().register(DEFAULT_MRA_ID, tex);
                this.defaultMraRegistered = true;
            }
        }
        return DEFAULT_MRA_ID;
    }

    public Identifier getDefaultNormalTexture() {
        if (!this.defaultNormalRegistered) {
            Minecraft client = Minecraft.getInstance();
            if (client != null && client.getTextureManager() != null) {
                NativeImage img = new NativeImage(1, 1, false);
                img.setPixel(0, 0, 0xFF8080FF);
                DynamicTexture tex = new DynamicTexture(() -> "WeaponModel default normal", img);
                tex.upload();
                client.getTextureManager().register(DEFAULT_NORMAL_ID, tex);
                this.defaultNormalRegistered = true;
            }
        }
        return DEFAULT_NORMAL_ID;
    }

    public BdpMotionLibrary getMotionLibrary() {
        if (this.motionLibrary != null) {
            return this.motionLibrary;
        }
        if (this.motionLoadAttempted) {
            return null;
        }
        this.motionLoadAttempted = true;
        Path root = BlockDeltaPaths.root();
        if (root == null) {
            return null;
        }
        Path motionPath = root.resolve("player").resolve("motion.bin");
        if (!Files.isRegularFile(motionPath)) {
            return null;
        }
        try {
            this.motionLibrary = BdpMotionLibrary.load(motionPath);
        } catch (Exception e) {
            System.err.println("[WeaponModel] Failed to load player/motion.bin: " + e.getMessage());
        }
        return this.motionLibrary;
    }

    public LoadedWeapon getWeapon(String weaponId) {
        if (weaponId == null || !weaponId.matches("w(?:0[1-9]|1[0-9])")) {
            return null;
        }
        if (this.activeWeapon != null && this.activeWeapon.id.equals(weaponId)) {
            return this.activeWeapon;
        }
        if (weaponId.equals(this.failedWeaponId)) {
            return null;
        }
        this.unloadActiveWeaponTextures();
        WeaponSoundEngine.getInstance().clearBuffers();
        this.activeWeapon = this.loadWeaponInternal(weaponId);
        if (this.activeWeapon == null) {
            this.failedWeaponId = weaponId;
        } else {
            this.failedWeaponId = null;
        }
        return this.activeWeapon;
    }

    public void reloadAll() {
        this.unloadActiveWeaponTextures();
        WeaponSoundEngine.getInstance().clearBuffers();
        this.activeWeapon = null;
        this.failedWeaponId = null;
        this.motionLibrary = null;
        this.motionLoadAttempted = false;
        BlockDeltaPaths.reset();
    }

    private void unloadActiveWeaponTextures() {
        if (this.activeWeapon == null) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.getTextureManager() != null) {
            TextureManager tm = client.getTextureManager();
            Set<Identifier> destroyed = new HashSet<>();
            destroyMap(tm, this.activeWeapon.materialTextures, destroyed);
            destroyMap(tm, this.activeWeapon.materialMraTextures, destroyed);
            destroyMap(tm, this.activeWeapon.materialNormalTextures, destroyed);
            destroyMap(tm, this.activeWeapon.materialMaskTextures, destroyed);
            destroyMap(tm, this.activeWeapon.materialPatternTextures, destroyed);
        }
    }

    private static void destroyMap(TextureManager tm, Map<String, Identifier> map, Set<Identifier> destroyed) {
        if (map == null) {
            return;
        }
        for (Identifier id : map.values()) {
            if (id != null && !DEFAULT_MRA_ID.equals(id) && !DEFAULT_NORMAL_ID.equals(id) && destroyed.add(id)) {
                try {
                    tm.release(id);
                } catch (Exception ignored) {
                }
            }
        }
    }

    private LoadedWeapon loadWeaponInternal(String weaponId) {
        Path root = BlockDeltaPaths.root();
        if (root == null) {
            return null;
        }
        Path weaponDir = root.resolve("weapon").resolve(weaponId);
        if (!Files.isDirectory(weaponDir)) {
            return null;
        }
        try {
            WeaponAnimationSet.Metadata meta = WeaponAnimationSet.Metadata.load(weaponDir, weaponId);
            Path fpPath = weaponDir.resolve("first_person.bin");
            Path wpPath = weaponDir.resolve("world.bin");
            Path animPath = weaponDir.resolve("animations.bin");
            Path tpAnimPath = weaponDir.resolve("third_person_animations.bin");
            Path handsPath = weaponDir.resolve("hands.bin");
            Path camPath = weaponDir.resolve("camera.bin");

            RbmModel fpModel = Files.isRegularFile(fpPath) ? RbmModel.load(fpPath) : null;
            RbmModel worldModel = Files.isRegularFile(wpPath) ? RbmModel.load(wpPath) : fpModel;
            WeaponAnimationSet.BoneTrackSet fpAnims = Files.isRegularFile(animPath) ? WeaponAnimationSet.BoneTrackSet.load(animPath) : null;
            WeaponAnimationSet.BoneTrackSet tpAnims = Files.isRegularFile(tpAnimPath) ? WeaponAnimationSet.BoneTrackSet.load(tpAnimPath) : fpAnims;
            WeaponAnimationSet.HandTrackSet handTracks = Files.isRegularFile(handsPath) ? WeaponAnimationSet.HandTrackSet.load(handsPath) : null;
            WeaponAnimationSet.CameraTrackSet camTracks = Files.isRegularFile(camPath) ? WeaponAnimationSet.CameraTrackSet.load(camPath) : null;

            // Load camera-space accessory props (e.g. w06 bamboo hat & pendant bell, w14 harmonica)
            List<LoadedProp> loadedProps = new ArrayList<>();
            if (meta != null && meta.props != null) {
                for (WeaponAnimationSet.PropDefinition pDef : meta.props) {
                    Path propDir = AssetInput.within(weaponDir, pDef.resourceRoot);
                    Path pModelPath = propDir.resolve("model.bin");
                    Path pAnimPath = propDir.resolve("animations.bin");
                    if (Files.isRegularFile(pModelPath)) {
                        try {
                            RbmModel pModel = RbmModel.load(pModelPath);
                            WeaponAnimationSet.BoneTrackSet pAnims = Files.isRegularFile(pAnimPath)
                                    ? WeaponAnimationSet.BoneTrackSet.load(pAnimPath) : null;
                            loadedProps.add(new LoadedProp(pDef.name, pModel, pAnims, pDef.clips));
                        } catch (Exception e) {
                            System.err.println("[WeaponModel] Failed to load prop " + pDef.name + ": " + e.getMessage());
                        }
                    }
                }
            }

            List<RbmModel> allModels = new ArrayList<>();
            if (fpModel != null) allModels.add(fpModel);
            if (worldModel != null && worldModel != fpModel) allModels.add(worldModel);
            for (LoadedProp lp : loadedProps) {
                if (lp.model != null) allModels.add(lp.model);
            }

            Map<String, Path> mraPaths = resolveMaterialAuxiliaryPaths(root, weaponId, meta, allModels, "mra", "mra.png");
            Map<String, Identifier> textures = this.registerWeaponTextures(root, weaponId, meta, allModels, mraPaths);
            Map<String, Identifier> mraTextures = this.registerAuxTextures(weaponId, "mra", mraPaths, this.getDefaultMraTexture());
            Map<String, Path> normalPaths = resolveMaterialAuxiliaryPaths(root, weaponId, meta, allModels, "normal", "normal.png");
            Map<String, Identifier> normalTextures = this.registerAuxTextures(weaponId, "nrm", normalPaths, this.getDefaultNormalTexture());
            Map<String, Path> maskPaths = resolveMaterialAuxiliaryPaths(root, weaponId, meta, allModels, "special_mask", "special_mask.png");
            Map<String, Identifier> maskTextures = this.registerAuxTextures(weaponId, "msk", maskPaths, null);
            Map<String, Path> patternPaths = resolveMaterialAuxiliaryPaths(root, weaponId, meta, allModels, "energy_pattern", "energy_pattern.png");
            Map<String, Identifier> patternTextures = this.registerAuxTextures(weaponId, "pat", patternPaths, null);

            if (textures.isEmpty() || fpModel == null && worldModel == null) return null;
            return new LoadedWeapon(
                    weaponId, meta, fpModel, worldModel, fpAnims, tpAnims, handTracks, camTracks,
                    Collections.unmodifiableList(loadedProps),
                    textures, mraTextures, normalTextures, maskTextures, patternTextures);
        } catch (Exception e) {
            System.err.println("[WeaponModel] Failed to load weapon " + weaponId + ": " + e.getMessage());
            return null;
        }
    }

    private Map<String, Identifier> registerWeaponTextures(
            Path root, String weaponId, WeaponAnimationSet.Metadata meta, List<RbmModel> models, Map<String, Path> mraPaths) {
        Map<String, Path> resolvedPaths = resolveMaterialTexturePaths(root, weaponId, meta, models);
        Map<String, Identifier> registered = new LinkedHashMap<>();
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.getTextureManager() == null) {
            return registered;
        }
        TextureManager tm = client.getTextureManager();
        for (Map.Entry<String, Path> entry : resolvedPaths.entrySet()) {
            String mat = entry.getKey();
            Path pngPath = entry.getValue();
            try (InputStream is = Files.newInputStream(pngPath)) {
                NativeImage image = NativeImage.read(is);
                if (image == null) continue;
                String safeMat = mat.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_\\-]", "_");
                Identifier texId = Identifier.fromNamespaceAndPath("nilore", "weaponmodel/" + weaponId + "/base_" + safeMat);
                DynamicTexture tex = new DynamicTexture(() -> "WeaponModel texture", image);
                tex.upload();
                tm.register(texId, tex);
                registered.put(mat, texId);
            } catch (Exception e) {
                System.err.println("[WeaponModel] Texture load failed (" + pngPath + "): " + e.getMessage());
            }
        }
        return registered;
    }

    private Map<String, Identifier> registerAuxTextures(
            String weaponId, String prefix, Map<String, Path> paths, Identifier fallbackId) {
        Map<String, Identifier> registered = new LinkedHashMap<>();
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.getTextureManager() == null) {
            return registered;
        }
        TextureManager tm = client.getTextureManager();
        Map<Path, Identifier> pathDedup = new LinkedHashMap<>();
        for (Map.Entry<String, Path> entry : paths.entrySet()) {
            String mat = entry.getKey();
            Path pngPath = entry.getValue();
            if (pngPath == null) {
                if (fallbackId != null) {
                    registered.put(mat, fallbackId);
                }
                continue;
            }
            Identifier existing = pathDedup.get(pngPath);
            if (existing != null) {
                registered.put(mat, existing);
                continue;
            }
            try (InputStream is = Files.newInputStream(pngPath)) {
                NativeImage image = NativeImage.read(is);
                if (image == null) continue;
                String safeMat = mat.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_\\-]", "_");
                Identifier texId = Identifier.fromNamespaceAndPath("nilore", "weaponmodel/" + weaponId + "/" + prefix + "_" + safeMat);
                DynamicTexture tex = new DynamicTexture(() -> "WeaponModel texture", image);
                tex.upload();
                tm.register(texId, tex);
                pathDedup.put(pngPath, texId);
                registered.put(mat, texId);
            } catch (Exception e) {
                if (fallbackId != null) {
                    registered.put(mat, fallbackId);
                }
            }
        }
        return registered;
    }

    public static Map<String, Path> resolveMaterialTexturePaths(
            Path root, String weaponId, WeaponAnimationSet.Metadata meta, List<RbmModel> models) {
        Map<String, Path> resolved = new LinkedHashMap<>();
        Path texDir = root.resolve("textures").resolve("weapon").resolve(weaponId);

        for (RbmModel model : models) {
            if (model == null) continue;
            for (RbmModel.Primitive prim : model.primitives) {
                String mat = prim.material;
                if (resolved.containsKey(mat)) continue;

                if ("screen".equalsIgnoreCase(mat)) {
                    Path s2 = texDir.resolve("screen02.png");
                    Path s1 = texDir.resolve("screen01.png");
                    if (isNonTinyPng(s2)) {
                        resolved.put(mat, s2);
                        continue;
                    }
                    if (isNonTinyPng(s1)) {
                        resolved.put(mat, s1);
                        continue;
                    }
                }

                // 1. Explicit effects.json blade binding (e.g. hat_blade, pendant_01_blade, sheath_blade)
                WeaponAnimationSet.MaterialFlags flags = meta != null ? meta.getMaterialFlags(mat) : null;
                if (flags != null && flags.bindings != null && flags.bindings.containsKey("blade")) {
                    Path bound = texturePath(texDir, flags.bindings.get("blade") + ".png");
                    if (Files.isRegularFile(bound)) {
                        resolved.put(mat, bound);
                        continue;
                    }
                }

                // 2. Sub-material convention: <material>_blade.png
                Path subBlade = texturePath(texDir, mat + "_blade.png");
                if (Files.isRegularFile(subBlade)) {
                    resolved.put(mat, subBlade);
                    continue;
                }
                Path subBladeLower = texturePath(texDir, mat.toLowerCase(java.util.Locale.ROOT) + "_blade.png");
                if (Files.isRegularFile(subBladeLower)) {
                    resolved.put(mat, subBladeLower);
                    continue;
                }

                // 3. Direct <material>.png
                Path direct = texturePath(texDir, mat + ".png");
                if (Files.isRegularFile(direct)) {
                    resolved.put(mat, direct);
                    continue;
                }
                Path lower = texturePath(texDir, mat.toLowerCase(java.util.Locale.ROOT) + ".png");
                if (Files.isRegularFile(lower)) {
                    resolved.put(mat, lower);
                    continue;
                }

                // 4. Manifest explicit mapping
                if (meta != null && meta.materialTextureFiles.containsKey(mat)) {
                    Path mp = texturePath(root, meta.materialTextureFiles.get(mat));
                    if (Files.isRegularFile(mp)) {
                        resolved.put(mat, mp);
                        continue;
                    }
                }

                // 5. Fallback
                Path bladeFallback = texDir.resolve("blade.png");
                if (Files.isRegularFile(bladeFallback)) {
                    resolved.put(mat, bladeFallback);
                }
            }
        }
        return resolved;
    }

    private static Map<String, Path> resolveMaterialAuxiliaryPaths(
            Path root, String weaponId, WeaponAnimationSet.Metadata meta, List<RbmModel> models,
            String bindingKey, String defaultFileName) {
        Map<String, Path> resolved = new LinkedHashMap<>();
        Path texDir = root.resolve("textures").resolve("weapon").resolve(weaponId);
        Path mainFallback = texDir.resolve(defaultFileName);

        for (RbmModel model : models) {
            if (model == null) continue;
            for (RbmModel.Primitive prim : model.primitives) {
                String mat = prim.material;
                if (resolved.containsKey(mat)) continue;

                WeaponAnimationSet.MaterialFlags flags = meta != null ? meta.getMaterialFlags(mat) : null;
                if (flags != null && flags.bindings != null && flags.bindings.containsKey(bindingKey)) {
                    Path bound = texturePath(texDir, flags.bindings.get(bindingKey) + ".png");
                    if (isNonTinyPng(bound)) {
                        resolved.put(mat, bound);
                        continue;
                    }
                }

                Path sub = texturePath(texDir, mat + "_" + bindingKey + ".png");
                if (isNonTinyPng(sub)) {
                    resolved.put(mat, sub);
                    continue;
                }
                Path subLower = texturePath(texDir, mat.toLowerCase(java.util.Locale.ROOT) + "_" + bindingKey + ".png");
                if (isNonTinyPng(subLower)) {
                    resolved.put(mat, subLower);
                    continue;
                }
                if ("blade".equalsIgnoreCase(mat) && isNonTinyPng(mainFallback)) {
                    resolved.put(mat, mainFallback);
                } else if ("mra".equals(bindingKey) && isNonTinyPng(mainFallback)) {
                    resolved.put(mat, mainFallback);
                } else {
                    resolved.put(mat, null);
                }
            }
        }
        return resolved;
    }

    private static Path texturePath(Path directory, String relativePath) {
        try {
            return AssetInput.within(directory, relativePath);
        } catch (java.io.IOException | RuntimeException e) {
            return directory;
        }
    }

    private static boolean isNonTinyPng(Path p) {
        try {
            return Files.isRegularFile(p) && Files.size(p) > 256L;
        } catch (Exception e) {
            return false;
        }
    }
}
