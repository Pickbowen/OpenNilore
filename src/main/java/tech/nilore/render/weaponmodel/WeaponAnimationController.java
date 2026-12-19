package tech.nilore.render.weaponmodel;

import java.util.concurrent.ThreadLocalRandom;
import org.joml.Quaternionf;

/**
 * First-person and third-person weapon action state machine:
 * handles equip / special-equip on hotbar switch, attack1->attack2->attack3 combo chaining,
 * inspect flourish trigger, smooth cross-fades, and idle looping.
 */
public final class WeaponAnimationController {
    private static final float BLEND_SECONDS = 0.14F;

    private String currentWeaponId = "";
    private boolean wasHoldingWeapon;

    private String currentClip = "idle";
    private double clipStartSec;
    private String prevClip;
    private double prevClipElapsedSec;
    private double blendStartSec;

    private int comboStep;
    private double lastAttackSec = Double.NEGATIVE_INFINITY;
    private double lastSoundCursorSec = -1.0;
    private String lastSoundClip = "";

    private final WeaponAnimationSet.HandPose currHandPose = new WeaponAnimationSet.HandPose();
    private final WeaponAnimationSet.HandPose prevHandPose = new WeaponAnimationSet.HandPose();
    private final WeaponAnimationSet.HandPose blendedHandPose = new WeaponAnimationSet.HandPose();

    public void reset() {
        this.currentClip = "idle";
        this.prevClip = null;
        this.comboStep = 0;
        this.wasHoldingWeapon = false;
        this.lastAttackSec = Double.NEGATIVE_INFINITY;
        this.lastSoundCursorSec = -1.0;
        this.lastSoundClip = "";
        WeaponSoundEngine.getInstance().stopAll();
    }

    public void updateHeldWeapon(String weaponId, BlockDeltaAssetManager.LoadedWeapon weapon) {
        boolean holding = weapon != null;
        double now = nowSec();
        boolean weaponChanged = !weaponId.equals(this.currentWeaponId);
        if (weaponChanged) {
            this.currentWeaponId = weaponId;
            this.currentClip = "idle";
            this.prevClip = null;
            this.clipStartSec = now;
            this.comboStep = 0;
            this.lastSoundCursorSec = -1.0;
            this.lastSoundClip = "";
            WeaponSoundEngine.getInstance().stopAll();
        }

        if (holding && (!this.wasHoldingWeapon || weaponChanged)) {
            this.triggerEquip(weapon, now);
        } else if (!holding && this.wasHoldingWeapon) {
            this.comboStep = 0;
            this.currentClip = "idle";
            this.prevClip = null;
            this.lastSoundCursorSec = -1.0;
            this.lastSoundClip = "";
            WeaponSoundEngine.getInstance().stopSequenceSounds();
        }

        this.wasHoldingWeapon = holding;
    }

    /** Advances timeline sound markers and triggers frame-synced OpenAL weapon sounds. */
    public void tickSounds(BlockDeltaAssetManager.LoadedWeapon weapon, boolean playSounds, float volume, float speed) {
        if (!playSounds || volume <= 0.001F || weapon == null || weapon.metadata == null || !this.wasHoldingWeapon) {
            return;
        }
        String clip = this.currentClip;
        double elapsed = Math.max(0.0, (nowSec() - this.clipStartSec) * speed);
        if (!clip.equals(this.lastSoundClip)) {
            this.lastSoundClip = clip;
            this.lastSoundCursorSec = -0.001;
        }
        java.util.List<WeaponAnimationSet.SoundMarker> markers = weapon.metadata.clipSoundMarkers.get(clip);
        if (markers != null && !markers.isEmpty()) {
            for (WeaponAnimationSet.SoundMarker marker : markers) {
                if (marker.startSec > this.lastSoundCursorSec && marker.startSec <= elapsed) {
                    WeaponSoundEngine.getInstance().playEvent(weapon.id, marker.eventId, weapon.metadata, volume, marker.stopOnExit);
                }
            }
        }
        this.lastSoundCursorSec = elapsed;
    }

    private boolean preferSheathedForm;

    public void setPreferSheathedForm(boolean preferSheathed) {
        this.preferSheathedForm = preferSheathed;
    }

    private String resolveFormClip(BlockDeltaAssetManager.LoadedWeapon weapon, String baseName) {
        if (this.preferSheathedForm && weapon != null && weapon.handTracks != null
                && weapon.metadata != null && "sheathed".equalsIgnoreCase(weapon.metadata.defaultForm)) {
            String sheathed = "sheathed_" + baseName;
            if (weapon.handTracks.getClip(sheathed) != null) {
                return sheathed;
            }
        }
        return baseName;
    }

    public void triggerAttack(BlockDeltaAssetManager.LoadedWeapon weapon, int maxAttacksPerSecond) {
        if (weapon == null || !this.wasHoldingWeapon) {
            return;
        }
        double now = nowSec();
        // Drop excess cosmetic requests before changing the pose, combo, or sound cursor.
        if (now - this.lastAttackSec < 1.0 / maxAttacksPerSecond) {
            return;
        }
        if (now - this.lastAttackSec > 1.35) {
            this.comboStep = 0;
        }
        this.comboStep = (this.comboStep % 3) + 1;
        String candidate = this.resolveFormClip(weapon, "attack" + this.comboStep);
        if (weapon.handTracks != null && weapon.handTracks.getClip(candidate) == null) {
            candidate = this.resolveFormClip(weapon, "attack1");
            if (weapon.handTracks.getClip(candidate) == null) {
                candidate = "attack1";
            }
            this.comboStep = 1;
        }
        this.lastAttackSec = now;
        this.transitionTo(candidate, now);
    }

    public void triggerInspect(BlockDeltaAssetManager.LoadedWeapon weapon) {
        if (weapon == null || !this.wasHoldingWeapon) {
            return;
        }
        if (this.currentClip.contains("attack") || this.currentClip.contains("equip")) {
            return;
        }
        String clip = this.resolveFormClip(weapon, "inspect");
        if (weapon.handTracks != null && weapon.handTracks.getClip(clip) != null) {
            this.transitionTo(clip, nowSec());
        } else if (weapon.handTracks != null && weapon.handTracks.getClip("inspect") != null) {
            this.transitionTo("inspect", nowSec());
        }
    }

    /** Right-click use-item action. Uses an authored {@code use} clip when present, else inspect. */
    public void triggerUse(BlockDeltaAssetManager.LoadedWeapon weapon) {
        if (weapon == null || !this.wasHoldingWeapon) {
            return;
        }
        if (this.currentClip.contains("attack") || this.currentClip.contains("equip")) {
            return;
        }
        String clip = this.resolveFormClip(weapon, "use");
        if (weapon.handTracks != null && weapon.handTracks.getClip(clip) != null) {
            this.transitionTo(clip, nowSec());
        } else {
            this.triggerInspect(weapon);
        }
    }

    private void triggerEquip(BlockDeltaAssetManager.LoadedWeapon weapon, double now) {
        this.comboStep = 0;
        WeaponSoundEngine.getInstance().stopSequenceSounds();
        String clip = this.resolveFormClip(weapon, "equip");
        String specialClip = this.resolveFormClip(weapon, "equip_special");
        if (weapon != null && weapon.handTracks != null && weapon.handTracks.getClip(specialClip) != null) {
            float prob = weapon.metadata != null ? weapon.metadata.specialEquipProbability : 0.30F;
            if (ThreadLocalRandom.current().nextFloat() < prob) {
                clip = specialClip;
            }
        }
        if (weapon != null && weapon.handTracks != null && weapon.handTracks.getClip(clip) == null) {
            clip = this.resolveFormClip(weapon, "idle");
            if (weapon.handTracks.getClip(clip) == null) {
                clip = "idle";
            }
        }
        this.prevClip = null;
        this.currentClip = clip;
        this.clipStartSec = now;
        this.blendStartSec = now;
        this.lastSoundClip = "";
        this.lastSoundCursorSec = -0.001;
    }

    private void transitionTo(String nextClip, double now) {
        WeaponSoundEngine.getInstance().stopSequenceSounds();
        this.prevClip = this.currentClip;
        this.prevClipElapsedSec = now - this.clipStartSec;
        this.currentClip = nextClip;
        this.clipStartSec = now;
        this.blendStartSec = now;
        this.lastSoundClip = "";
        this.lastSoundCursorSec = -0.001;
    }

    public void advance(BlockDeltaAssetManager.LoadedWeapon weapon, float speed) {
        if (weapon == null || weapon.handTracks == null || currentClip.endsWith("idle")) return;
        WeaponAnimationSet.HandClip clip = weapon.handTracks.getClip(currentClip);
        if (clip == null || getCurrentElapsedSeconds() * speed >= clip.duration) {
            transitionTo(resolveFormClip(weapon, "idle"), nowSec());
        }
    }

    public String getCurrentClip() {
        return this.currentClip;
    }

    public double getCurrentElapsedSeconds() {
        return Math.max(0.0, nowSec() - this.clipStartSec);
    }

    /**
     * Evaluates the current frame's first-person hand pose + skins {@code weapon.firstPersonModel}.
     */
    public WeaponAnimationSet.HandPose evaluateFirstPerson(BlockDeltaAssetManager.LoadedWeapon weapon, float speed) {
        if (weapon == null || weapon.handTracks == null) {
            return null;
        }
        double now = nowSec();
        double elapsed = (now - this.clipStartSec) * speed;

        String idleClip = this.resolveFormClip(weapon, "idle");
        if (weapon.handTracks.getClip(idleClip) == null) {
            idleClip = "idle";
        }
        WeaponAnimationSet.HandClip activeHand = weapon.handTracks.getClip(this.currentClip);
        if (activeHand == null) {
            activeHand = weapon.handTracks.getClip(idleClip);
            this.currentClip = idleClip;
        }
        boolean isLoop = "idle".equals(this.currentClip) || "sheathed_idle".equals(this.currentClip);
        if (!isLoop && activeHand != null && elapsed >= activeHand.duration) {
            this.transitionTo(idleClip, now);
            elapsed = 0.0;
            activeHand = weapon.handTracks.getClip(idleClip);
            isLoop = true;
        }

        weapon.handTracks.sample(activeHand, elapsed, isLoop, this.currHandPose);

        float blendAlpha = this.prevClip != null ? (float) Math.min(1.0, (now - this.blendStartSec) / BLEND_SECONDS) : 1.0F;
        WeaponAnimationSet.HandPose resultHand;
        if (blendAlpha < 0.999F && this.prevClip != null) {
            WeaponAnimationSet.HandClip prevHand = weapon.handTracks.getClip(this.prevClip);
            if (prevHand != null) {
                weapon.handTracks.sample(prevHand, (this.prevClipElapsedSec + (now - this.blendStartSec)) * speed,
                        "idle".equals(this.prevClip), this.prevHandPose);
                WeaponAnimationSet.HandTrackSet.blend(this.prevHandPose, this.currHandPose, blendAlpha, this.blendedHandPose);
                resultHand = this.blendedHandPose;
            } else {
                resultHand = this.currHandPose;
            }
        } else {
            this.prevClip = null;
            resultHand = this.currHandPose;
        }

        // Skin first-person weapon mesh using RBA1 track (fallback to idle or bind pose)
        if (weapon.firstPersonModel != null) {
            WeaponAnimationSet.BoneClip boneClip = null;
            if (weapon.firstPersonAnims != null) {
                boneClip = weapon.firstPersonAnims.getClip(this.currentClip);
                if (boneClip == null) {
                    boneClip = weapon.firstPersonAnims.getClip("idle");
                }
            }
            if (boneClip != null && weapon.firstPersonAnims.boneCount == weapon.firstPersonModel.bones.length) {
                boolean boneLoop = "idle".equals(boneClip.name) || "sheathed_idle".equals(boneClip.name);
                weapon.firstPersonAnims.sample(boneClip, elapsed, boneLoop, weapon.fpBoneTrsScratch);
                weapon.firstPersonModel.skin(weapon.fpBoneTrsScratch);
            } else {
                weapon.firstPersonModel.skin(null);
            }
        }

        return resultHand;
    }

    public Quaternionf sampleCameraRotation(BlockDeltaAssetManager.LoadedWeapon weapon, float speed) {
        if (weapon == null || weapon.cameraTracks == null || !this.wasHoldingWeapon) {
            return null;
        }
        if ("idle".equals(this.currentClip)) {
            return null;
        }
        if (!weapon.cameraTracks.clips.containsKey(this.currentClip)) {
            return null;
        }
        double elapsed = (nowSec() - this.clipStartSec) * speed;
        return weapon.cameraTracks.sampleRotation(this.currentClip, elapsed, false);
    }

    private static double nowSec() {
        return System.nanoTime() / 1_000_000_000.0;
    }
}
