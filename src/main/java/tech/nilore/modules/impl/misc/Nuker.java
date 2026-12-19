package tech.nilore.modules.impl.misc;

import tech.nilore.Nilore;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.asm.patch.impl.LocalPlayerPatch;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventClick;
import tech.nilore.events.impl.EventClientTick;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.ModuleManager;
import tech.nilore.modules.impl.combat.Aura;
import tech.nilore.utils.Vector2f;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;
import tech.nilore.values.impl.StringValue;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@ModuleInfo(
        name = "Nuker",
        description = "Automatically mines the selected blocks around you",
        category = Category.MISC
)
public final class Nuker extends Module {
    private static final int ROTATION_PRIORITY = 10;
    private static final float AIM_TOLERANCE = 5.0f;

    private final FloatValue range = ValueBuilder
            .create(this, "Range")
            .setDefaultFloatValue(4.5f)
            .setMinFloatValue(1.0f)
            .setMaxFloatValue(6.0f)
            .setFloatStep(0.1f)
            .build()
            .getFloatValue();

    private final FloatValue turnSpeed = ValueBuilder
            .create(this, "Turn Speed")
            .setDefaultFloatValue(30.0f)
            .setMinFloatValue(1.0f)
            .setMaxFloatValue(180.0f)
            .setFloatStep(1.0f)
            .build()
            .getFloatValue();

    private final ModeValue sort = ValueBuilder
            .create(this, "Sort")
            .setModes("Closest", "Furthest", "Top Down", "Aim")
            .setDefaultModeIndex(0)
            .build()
            .getModeValue();

    private final BooleanValue throughPlayers = ValueBuilder
            .create(this, "Through Players")
            .setDefaultBooleanValue(true)
            .build()
            .getBooleanValue();

    private final BooleanValue throughWalls = ValueBuilder
            .create(this, "Through Walls")
            .setDefaultBooleanValue(false)
            .build()
            .getBooleanValue();

    private final StringValue blocks = ValueBuilder
            .create(this, "Blocks")
            .setDefaultStringValue("minecraft:stone,minecraft:deepslate,minecraft:dirt,minecraft:sand,minecraft:gravel,minecraft:netherrack")
            .build()
            .getStringValue();

    private final BooleanValue legacySwing = ValueBuilder
            .create(this, "Swing")
            .setDefaultBooleanValue(true)
            .setVisibility(() -> false)
            .build()
            .getBooleanValue();

    private final FloatValue aimSmoothing = ValueBuilder
            .create(this, "Aim Smoothing")
            .setDefaultFloatValue(0.4f)
            .setMinFloatValue(0.05f)
            .setMaxFloatValue(1.0f)
            .setFloatStep(0.05f)
            .build()
            .getFloatValue();

    private final BooleanValue antiBounce = ValueBuilder
            .create(this, "Anti-Bounce")
            .setDefaultBooleanValue(true)
            .build()
            .getBooleanValue();

    private final BooleanValue noBreakDelay = ValueBuilder
            .create(this, "No Break Delay")
            .setDefaultBooleanValue(true)
            .build()
            .getBooleanValue();

    private final ModeValue combatMode = ValueBuilder
            .create(this, "Combat Mode")
            .setModes("Off", "Yield", "Auto")
            .setDefaultModeIndex(1)
            .build()
            .getModeValue();

    private final Set<Block> targetBlocks = new HashSet<Block>();
    private final List<TagKey<Block>> targetTags = new ArrayList<TagKey<Block>>();
    private boolean allBlocks;
    private String lastBlockList;

    private BlockPos target;
    private boolean miningStarted;
    private boolean shouldMine;

    private HitResult originalHitResult;
    private boolean hitResultOverridden;
    private boolean attackForced;
    private boolean breakDelayReflectFailed;
    private boolean progressHoldReflectFailed;
    private boolean autoEnabledKillAura;
    private String lastCombatMode;

    @Override
    public void onEnable() {
        this.target = null;
        this.miningStarted = false;
        this.shouldMine = false;
        this.lastBlockList = null;
        this.breakDelayReflectFailed = false;
        this.progressHoldReflectFailed = false;
        this.restoreInput();
        this.autoEnabledKillAura = false;
        this.lastCombatMode = this.combatMode.getCurrentMode();
        if ("Auto".equals(this.lastCombatMode)) {
            this.enableKillAuraForCombat();
        }
    }

    @Override
    public void onDisable() {
        this.stopMining();
        this.restoreInput();
        this.disableAutoKillAura();
        this.lastCombatMode = this.combatMode.getCurrentMode();
    }

    @EventTarget(4)
    public void onTick(EventRunTicks event) {
        if (event.getType() != EventType.PRE) {
            return;
        }
        this.restoreInput();
        this.shouldMine = false;

        if (mc.player == null || mc.level == null || mc.gameMode == null || mc.options == null) {
            this.stopMining();
            return;
        }
        if (mc.screen != null) {
            this.stopMining();
            return;
        }
        this.syncCombatMode();
        if (mc.player.isSpectator() || mc.player.isDeadOrDying()) {
            this.stopMining();
            return;
        }

        this.updateTargets();
        Vec3 eye = mc.player.getEyePosition();
        double rangeValue = this.range.getCurrentValue();
        double rangeSquared = rangeValue * rangeValue;
        boolean ignorePlayers = this.throughPlayers.getCurrentValue();
        boolean ignoreWalls = this.throughWalls.getCurrentValue();
        boolean bounceGuard = this.antiBounce.getCurrentValue();
        Vec3 lastEye = bounceGuard ? this.getLastSentEye(eye) : null;

        if (this.target != null) {
            BlockState state = mc.level.getBlockState(this.target);
            boolean invalid = state.isAir()
                    || !this.matches(state)
                    || state.getDestroySpeed(mc.level, this.target) < 0.0f;
            if (!invalid && !this.miningStarted) {
                invalid = this.distanceSquared(eye, this.target) > rangeSquared;
                if (!invalid && bounceGuard && !this.withinServerReach(eye, lastEye, this.target)) {
                    invalid = true;
                }
                if (!invalid && !ignoreWalls && !this.hasLineOfSight(eye, this.target)) {
                    invalid = true;
                }
                if (!invalid && !ignoreWalls && bounceGuard && lastEye != null
                        && !this.hasLineOfSight(lastEye, this.target)) {
                    invalid = true;
                }
                if (!invalid && !ignorePlayers && this.blockedByPlayer(eye, this.target)) {
                    invalid = true;
                }
            }
            if (invalid) {
                this.clearTarget();
            }
        }

        if (this.target == null) {
            BlockPos best = this.findTarget(eye, lastEye, rangeSquared, ignorePlayers, ignoreWalls, bounceGuard);
            if (best == null) {
                this.miningStarted = false;
                this.stopMining();
                return;
            }
            this.target = best;
            this.miningStarted = false;
        }

        boolean yieldRotation = this.shouldYieldToCombat();
        if (!yieldRotation) {
            Vec3 center = Vec3.atCenterOf(this.target);
            Rotation desired = RotationManager.computeRotation(eye, center);
            float targetYaw = desired.getYaw();
            float targetPitch = Mth.clamp(desired.getPitch(), -90.0f, 90.0f);

            float currentYaw = mc.player.getYRot();
            float currentPitch = mc.player.getXRot();
            float maxStep = this.turnSpeed.getCurrentValue();
            float smooth = Mth.clamp(this.aimSmoothing.getCurrentValue(), 0.05f, 1.0f);
            float yawDelta = Mth.wrapDegrees(targetYaw - currentYaw);
            float pitchDelta = targetPitch - currentPitch;
            float yawStep = Math.abs(yawDelta) < 0.05f ? yawDelta : Mth.clamp(yawDelta * smooth, -maxStep, maxStep);
            float pitchStep = Math.abs(pitchDelta) < 0.05f ? pitchDelta : Mth.clamp(pitchDelta * smooth, -maxStep, maxStep);
            float newYaw = Mth.wrapDegrees(currentYaw + yawStep);
            float newPitch = Mth.clamp(currentPitch + pitchStep, -90.0f, 90.0f);

            mc.player.setYRot(newYaw);
            mc.player.setXRot(newPitch);
            RotationManager.requestRotation(new Rotation(newYaw, newPitch), ROTATION_PRIORITY);

            if (!this.miningStarted && this.isAimReady(targetYaw, targetPitch)) {
                this.miningStarted = true;
            }
        }
        this.shouldMine = this.miningStarted;
    }

    @EventTarget(-128)
    public void onBeforeHandleKeybinds(EventClientTick event) {
        if (!this.shouldMine || this.target == null || mc.player == null || mc.options == null
                || mc.level == null || mc.gameMode == null) {
            return;
        }
        if (mc.player.isUsingItem() || mc.screen != null) {
            return;
        }
        if (!this.isTargetStillBreakable()) {
            return;
        }
        if (this.antiBounce.getCurrentValue()) {
            this.holdProgressWhenOutOfReach();
        }
        if (this.noBreakDelay.getCurrentValue() && !this.breakDelayReflectFailed) {
            try {
                Access.set(mc.gameMode, "destroyDelay", Integer.valueOf(0));
            } catch (Throwable t) {
                this.breakDelayReflectFailed = true;
            }
        }

        if (!this.hitResultOverridden) {
            this.originalHitResult = mc.hitResult;
            this.hitResultOverridden = true;
        }

        Vec3 center = Vec3.atCenterOf(this.target);
        Vec3 eye = mc.player.getEyePosition();
        Direction face = this.faceTowardEye(eye, center);
        mc.hitResult = new BlockHitResult(center, face, this.target, false);

        if (!mc.options.keyAttack.isDown()) {
            mc.options.keyAttack.setDown(true);
            this.attackForced = true;
        }
    }

    @EventTarget(127)
    public void onTickPost(EventRunTicks event) {
        if (event.getType() == EventType.POST) {
            this.restoreInput();
        }
    }

    @EventTarget(127)
    public void onHandleKeybinds(EventClick event) {
        if (!this.shouldMine || this.target == null || mc.player == null || mc.gameMode == null) {
            return;
        }
        try {
            Access.set(mc.gameMode, "destroyingItem", mc.player.getMainHandItem());
        } catch (Throwable ignored) {
        }
    }

    private boolean isAimReady(float targetYaw, float targetPitch) {
        if (!RotationManager.active || RotationManager.currentRotation == null) {
            return false;
        }
        Rotation current = RotationManager.currentRotation;
        if (this.angleDiff(current.getYaw(), targetYaw) > AIM_TOLERANCE
                || Math.abs(current.getPitch() - targetPitch) > AIM_TOLERANCE) {
            return false;
        }
        Vector2f last = RotationManager.lastRotations;
        if (last == null) {
            return false;
        }
        return this.angleDiff(last.x, targetYaw) <= AIM_TOLERANCE
                && Math.abs(last.y - targetPitch) <= AIM_TOLERANCE;
    }

    private boolean isTargetStillBreakable() {
        if (this.target == null || mc.player == null || mc.level == null) {
            return false;
        }
        BlockState state = mc.level.getBlockState(this.target);
        return !state.isAir()
                && this.matches(state)
                && state.getDestroySpeed(mc.level, this.target) >= 0.0f;
    }

    private void holdProgressWhenOutOfReach() {
        if (this.progressHoldReflectFailed || mc.player == null || mc.gameMode == null
                || mc.level == null || this.target == null || !mc.gameMode.isDestroying()) {
            return;
        }
        Vec3 eye = mc.player.getEyePosition();
        Vec3 lastEye = this.getLastSentEye(eye);
        if (this.withinServerReach(eye, lastEye, this.target)) {
            return;
        }
        try {
            Object value = Access.get(mc.gameMode, "destroyProgress");
            if (!(value instanceof Number)) {
                return;
            }
            BlockState state = mc.level.getBlockState(this.target);
            if (state.isAir()) {
                return;
            }
            float step = state.getDestroyProgress(mc.player, mc.level, this.target);
            if (step <= 0.0f || step >= 1.0f) {
                return;
            }
            float progress = ((Number)value).floatValue();
            if (progress + step >= 1.0f) {
                float held = Math.max(0.0f, 1.0f - step - 0.001f);
                Access.set(mc.gameMode, "destroyProgress", Float.valueOf(held));
            }
        } catch (Throwable t) {
            this.progressHoldReflectFailed = true;
        }
    }

    private boolean shouldYieldToCombat() {
        String mode = this.combatMode.getCurrentMode();
        if ("Off".equals(mode)) {
            return false;
        }
        Aura aura = this.getKillAura();
        return aura != null && aura.isEnabled() && Aura.target != null;
    }

    private void syncCombatMode() {
        String mode = this.combatMode.getCurrentMode();
        if (mode == null) {
            mode = "Off";
        }
        if (mode.equals(this.lastCombatMode)) {
            return;
        }
        if ("Auto".equals(mode)) {
            this.enableKillAuraForCombat();
        } else {
            this.disableAutoKillAura();
        }
        this.lastCombatMode = mode;
    }

    private Aura getKillAura() {
        Nilore client = Nilore.getInstance();
        if (client == null) {
            return null;
        }
        ModuleManager manager = client.getModuleManager();
        if (manager == null) {
            return null;
        }
        Module module = manager.getModule(Aura.class);
        return module instanceof Aura ? (Aura)module : null;
    }

    private void enableKillAuraForCombat() {
        if (this.autoEnabledKillAura) {
            return;
        }
        Aura aura = this.getKillAura();
        if (aura != null && !aura.isEnabled()) {
            aura.setEnabled(true);
            this.autoEnabledKillAura = true;
        }
    }

    private void disableAutoKillAura() {
        if (!this.autoEnabledKillAura) {
            return;
        }
        Aura aura = this.getKillAura();
        if (aura != null && aura.isEnabled()) {
            aura.setEnabled(false);
        }
        this.autoEnabledKillAura = false;
    }

    private Vec3 getLastSentEye(Vec3 currentEye) {
        if (mc.player == null || mc.player.isPassenger() || !LocalPlayerPatch.hasLastSent) {
            return null;
        }
        double eyeHeight = currentEye.y - mc.player.getY();
        return new Vec3(LocalPlayerPatch.lastSentX,
                LocalPlayerPatch.lastSentY + eyeHeight,
                LocalPlayerPatch.lastSentZ);
    }

    private boolean withinServerReach(Vec3 eye, Vec3 lastEye, BlockPos pos) {
        double reach = mc.player.blockInteractionRange() + 1.0;
        double reachSquared = reach * reach;
        AABB box = new AABB(pos);
        if (!(box.distanceToSqr(eye) < reachSquared)) {
            return false;
        }
        return lastEye == null || box.distanceToSqr(lastEye) < reachSquared;
    }

    private float angleDiff(float a, float b) {
        return Math.abs(Mth.wrapDegrees(a - b));
    }

    private Direction faceTowardEye(Vec3 eye, Vec3 center) {
        double dx = eye.x - center.x;
        double dy = eye.y - center.y;
        double dz = eye.z - center.z;
        if (Math.abs(dx) >= Math.abs(dy) && Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0.0 ? Direction.EAST : Direction.WEST;
        }
        if (Math.abs(dy) >= Math.abs(dz)) {
            return dy >= 0.0 ? Direction.UP : Direction.DOWN;
        }
        return dz >= 0.0 ? Direction.SOUTH : Direction.NORTH;
    }

    private void restoreInput() {
        if (this.hitResultOverridden) {
            mc.hitResult = this.originalHitResult;
            this.originalHitResult = null;
            this.hitResultOverridden = false;
        }
        if (this.attackForced && mc.options != null) {
            mc.options.keyAttack.setDown(false);
            this.attackForced = false;
        }
    }

    private void clearTarget() {
        this.target = null;
        this.miningStarted = false;
        this.shouldMine = false;
    }

    private void stopMining() {
        this.clearTarget();
        if (mc.gameMode != null && mc.gameMode.isDestroying()) {
            mc.gameMode.stopDestroyBlock();
        }
    }

    private void updateTargets() {
        String value = this.blocks.getCurrentValue();
        if (value == null) {
            value = "";
        }
        if (value.equals(this.lastBlockList)) {
            return;
        }
        this.lastBlockList = value;
        this.targetBlocks.clear();
        this.targetTags.clear();
        this.allBlocks = false;

        for (String rawToken : value.split("[,\\s]+")) {
            if (rawToken.isEmpty()) {
                continue;
            }
            String token = rawToken.toLowerCase(Locale.ROOT);
            if (token.equals("*") || token.equals("all")) {
                this.allBlocks = true;
                continue;
            }
            if (token.startsWith("#")) {
                Identifier id = Identifier.tryParse(token.substring(1));
                if (id != null) {
                    this.targetTags.add(TagKey.create(Registries.BLOCK, id));
                }
                continue;
            }
            Identifier id = Identifier.tryParse(token.indexOf(':') >= 0 ? token : "minecraft:" + token);
            if (id == null) {
                continue;
            }
            BuiltInRegistries.BLOCK.getOptional(id).ifPresent(this.targetBlocks::add);
        }
    }

    private boolean matches(BlockState state) {
        if (this.allBlocks) {
            return true;
        }
        Block block = state.getBlock();
        if (this.targetBlocks.contains(block)) {
            return true;
        }
        for (TagKey<Block> tag : this.targetTags) {
            if (state.is(tag)) {
                return true;
            }
        }
        return false;
    }

    private BlockPos findTarget(Vec3 eye, Vec3 lastEye, double rangeSquared, boolean ignorePlayers,
                                boolean ignoreWalls, boolean bounceGuard) {
        LocalPlayer player = mc.player;
        BlockPos origin = player.blockPosition();
        int radius = (int) Math.ceil(this.range.getCurrentValue());
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        List<TargetCandidate> candidates = new ArrayList<TargetCandidate>();
        boolean furthest = this.sort.isCurrentMode("Furthest");
        boolean topDown = this.sort.isCurrentMode("Top Down");
        boolean aimSort = this.sort.isCurrentMode("Aim");

        for (int dx = -radius; dx <= radius; ++dx) {
            for (int dy = -radius; dy <= radius; ++dy) {
                for (int dz = -radius; dz <= radius; ++dz) {
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    double distance = this.distanceSquared(eye, cursor);
                    if (distance > rangeSquared) {
                        continue;
                    }
                    BlockState state = mc.level.getBlockState(cursor);
                    if (state.isAir() || !this.matches(state)) {
                        continue;
                    }
                    if (state.getBlock() == Blocks.WATER || state.getBlock() == Blocks.LAVA) {
                        continue;
                    }
                    if (state.getDestroySpeed(mc.level, cursor) < 0.0f) {
                        continue;
                    }
                    if (!ignorePlayers && this.blockedByPlayer(eye, cursor)) {
                        continue;
                    }
                    if (bounceGuard && !this.withinServerReach(eye, lastEye, cursor)) {
                        continue;
                    }
                    double aimDistance = aimSort ? this.aimDistance(eye, cursor) : 0.0;
                    candidates.add(new TargetCandidate(cursor.immutable(), distance, aimDistance));
                }
            }
        }

        if (candidates.isEmpty()) {
            return null;
        }
        if (topDown) {
            candidates.sort((left, right) -> {
                int byY = Integer.compare(right.pos.getY(), left.pos.getY());
                return byY != 0 ? byY : Double.compare(left.distance, right.distance);
            });
        } else if (furthest) {
            candidates.sort((left, right) -> Double.compare(right.distance, left.distance));
        } else if (aimSort) {
            candidates.sort((left, right) -> {
                int byAim = Double.compare(left.aimDistance, right.aimDistance);
                return byAim != 0 ? byAim : Double.compare(left.distance, right.distance);
            });
        } else {
            candidates.sort((left, right) -> Double.compare(left.distance, right.distance));
        }
        for (TargetCandidate candidate : candidates) {
            if (ignoreWalls || this.hasLineOfSight(eye, candidate.pos)
                    && (lastEye == null || !bounceGuard || this.hasLineOfSight(lastEye, candidate.pos))) {
                return candidate.pos;
            }
        }
        return null;
    }

    private boolean hasLineOfSight(Vec3 eye, BlockPos pos) {
        Vec3 center = Vec3.atCenterOf(pos);
        BlockHitResult hit = mc.level.clip(new ClipContext(eye, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    private boolean blockedByPlayer(Vec3 eye, BlockPos pos) {
        Vec3 center = Vec3.atCenterOf(pos);
        List<AbstractClientPlayer> players = mc.level.players();
        for (AbstractClientPlayer player : players) {
            if (player == mc.player || player.isSpectator()) {
                continue;
            }
            if (player.getBoundingBox().clip(eye, center).isPresent()) {
                return true;
            }
        }
        return false;
    }

    private double distanceSquared(Vec3 eye, BlockPos pos) {
        double dx = pos.getX() + 0.5 - eye.x;
        double dy = pos.getY() + 0.5 - eye.y;
        double dz = pos.getZ() + 0.5 - eye.z;
        return dx * dx + dy * dy + dz * dz;
    }

    private double aimDistance(Vec3 eye, BlockPos pos) {
        Rotation desired = RotationManager.computeRotation(eye, Vec3.atCenterOf(pos));
        double yaw = Mth.wrapDegrees(desired.getYaw() - mc.player.getYRot());
        double pitch = desired.getPitch() - mc.player.getXRot();
        return Math.sqrt(yaw * yaw + pitch * pitch);
    }

    private static final class TargetCandidate {
        private final BlockPos pos;
        private final double distance;
        private final double aimDistance;

        private TargetCandidate(BlockPos pos, double distance, double aimDistance) {
            this.pos = pos;
            this.distance = distance;
            this.aimDistance = aimDistance;
        }
    }
}
