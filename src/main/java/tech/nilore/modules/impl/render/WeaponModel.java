package tech.nilore.modules.impl.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventAttack;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.render.weaponmodel.BlockDeltaAssetManager;
import tech.nilore.render.weaponmodel.BlockDeltaPaths;
import tech.nilore.render.weaponmodel.FirstPersonWeaponRenderer;
import tech.nilore.render.weaponmodel.WeaponAnimationController;
import tech.nilore.render.weaponmodel.WeaponAnimationSet;
import tech.nilore.utils.InventoryUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;

/** Block Delta weapon models, hand animations, camera props and sounds. */
@ModuleInfo(name = "Weapon Model", description = "Block Delta weapon models and animations", category = Category.RENDER)
public class WeaponModel extends Module {
    private static final int[] INSPECT_KEYS = {GLFW.GLFW_KEY_Y, GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_G,
            GLFW.GLFW_KEY_H, GLFW.GLFW_KEY_V, GLFW.GLFW_KEY_X, GLFW.GLFW_KEY_Z, GLFW.GLFW_KEY_UNKNOWN};

    public final ModeValue weapon = ValueBuilder.create(this, "Weapon")
            .setModes("w01 重塑", "w02 信条", "w03 北极星", "w04 坠星者", "w05 暗星", "w06 黑伤", "w07 龙牙",
                    "w08 怜悯", "w09 黑海", "w10 赤枭", "w11 影锋", "w12 黑鹰", "w13 战术匕首", "w14 挽歌",
                    "w15 电锯惊魂", "w16 处刑者1阶", "w17 处刑者2阶", "w18 处刑者3阶", "w19 处刑者4阶")
            .setDefaultModeIndex(0).build().getModeValue();
    public final BooleanValue firstPerson = ValueBuilder.create(this, "First-person weapon")
            .setDefaultBooleanValue(true).build().getBooleanValue();
    public final BooleanValue ysmHands = ValueBuilder.create(this, "Use YSM hands")
            .setDefaultBooleanValue(false).build().getBooleanValue();
    public final BooleanValue sheathed = ValueBuilder.create(this, "Sheathed form")
            .setDefaultBooleanValue(true).build().getBooleanValue();
    public final BooleanValue playSounds = ValueBuilder.create(this, "Weapon sounds")
            .setDefaultBooleanValue(true).build().getBooleanValue();
    public final FloatValue soundVolume = ValueBuilder.create(this, "Weapon sound volume")
            .setDefaultFloatValue(0.85F).setMinFloatValue(0.0F).setMaxFloatValue(1.5F).setFloatStep(0.01F)
            .setVisibility(() -> playSounds.getCurrentValue()).build().getFloatValue();
    public final ModeValue inspectKey = ValueBuilder.create(this, "Inspect weapon key")
            .setModes("Y", "R", "F", "G", "H", "V", "X", "Z", "None").setDefaultModeIndex(0)
            .build().getModeValue();
    public final FloatValue weaponScale = ValueBuilder.create(this, "Weapon scale")
            .setDefaultFloatValue(1.0F).setMinFloatValue(0.5F).setMaxFloatValue(1.8F).setFloatStep(0.01F)
            .build().getFloatValue();
    public final FloatValue handScale = ValueBuilder.create(this, "Hand scale")
            .setDefaultFloatValue(1.0F).setMinFloatValue(0.6F).setMaxFloatValue(1.5F).setFloatStep(0.01F)
            .setVisibility(() -> firstPerson.getCurrentValue()).build().getFloatValue();
    public final FloatValue animationSpeed = ValueBuilder.create(this, "Weapon animation speed")
            .setDefaultFloatValue(1.0F).setMinFloatValue(0.5F).setMaxFloatValue(2.0F).setFloatStep(0.01F)
            .build().getFloatValue();
    public final FloatValue attackAnimationLimit = ValueBuilder.create(this, "Attack animation limit")
            .setDefaultFloatValue(20.0F).setMinFloatValue(1.0F).setMaxFloatValue(20.0F).setFloatStep(1.0F)
            .build().getFloatValue();

    private final WeaponAnimationController animation = new WeaponAnimationController();
    private final BlockDeltaAssetManager assets = BlockDeltaAssetManager.getInstance();
    private boolean busRegistered;
    private boolean inspectHeld;
    private boolean useHeld;
    private LocalPlayer lastPlayer;
    private boolean lastSwing;
    private int lastSwingTick;
    private float renderTick;

    @Override
    public void onEnable() {
        if (!this.busRegistered) {
            NeoForge.EVENT_BUS.register(this);
            this.busRegistered = true;
        }
        this.animation.reset();
        this.lastSwing = false;
        this.inspectHeld = false;
        this.useHeld = false;
    }

    @Override
    public void onDisable() {
        if (this.busRegistered) {
            NeoForge.EVENT_BUS.unregister(this);
            this.busRegistered = false;
        }
        this.animation.reset();
        this.lastSwing = false;
        this.inspectHeld = false;
        this.useHeld = false;
        this.lastPlayer = null;
    }

    private String weaponId() {
        String value = this.weapon.getCurrentMode();
        return value.length() >= 3 ? value.substring(0, 3) : "w01";
    }

    private float speed() {
        return this.animationSpeed.getCurrentValue();
    }

    private boolean replaces(LocalPlayer player) {
        if (!this.isEnabled() || player == null || player != mc.player || player.isSpectator()) return false;
        ItemStack stack = player.getMainHandItem();
        return InventoryUtils.isSword(stack) || stack.getItem() instanceof AxeItem;
    }

    /** True while the first-person hand is owned by Weapon Model and other hand modules must yield. */
    public boolean isFirstPersonReplacing() {
        return this.firstPerson.getCurrentValue() && this.replaces(mc.player);
    }

    private BlockDeltaAssetManager.LoadedWeapon updateWeapon(LocalPlayer player) {
        String id = this.weaponId();
        boolean holding = this.replaces(player) && this.firstPerson.getCurrentValue();
        BlockDeltaAssetManager.LoadedWeapon loaded = holding ? this.assets.getWeapon(id) : null;
        this.animation.setPreferSheathedForm(this.sheathed.getCurrentValue());
        this.animation.updateHeldWeapon(id, loaded);
        return loaded;
    }

    @EventTarget
    public void onRunTick(tech.nilore.events.impl.EventRunTicks event) {
        if (!this.isEnabled() || event.getType() != EventType.PRE) return;
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        if (this.lastPlayer != player) {
            this.animation.reset();
            this.lastPlayer = player;
            this.lastSwing = false;
            this.useHeld = false;
        }
        if (mc.isPaused()) return;
        BlockDeltaAssetManager.LoadedWeapon loaded = this.updateWeapon(player);
        boolean freshSwing = player.swinging && (!this.lastSwing || player.swingTime < this.lastSwingTick);
        this.lastSwing = player.swinging;
        this.lastSwingTick = player.swingTime;
        if (loaded != null && freshSwing) {
            this.animation.triggerAttack(loaded, Math.max(1, Math.round(this.attackAnimationLimit.getCurrentValue())));
        }
        int key = INSPECT_KEYS[Math.max(0, Math.min(INSPECT_KEYS.length - 1, this.inspectKey.getCurrentValue()))];
        boolean pressed = key != GLFW.GLFW_KEY_UNKNOWN && mc.getWindow() != null
                && GLFW.glfwGetKey(mc.getWindow().handle(), key) == GLFW.GLFW_PRESS;
        if (loaded != null && this.firstPerson.getCurrentValue() && mc.screen == null && pressed && !this.inspectHeld) {
            this.animation.triggerInspect(loaded);
        }
        this.inspectHeld = pressed;
        boolean using = player.isUsingItem() || (mc.screen == null && mc.options.keyUse.isDown());
        if (loaded != null && this.replaces(player) && using && !this.useHeld) {
            this.animation.triggerUse(loaded);
        }
        this.useHeld = using && this.replaces(player);
        this.animation.tickSounds(loaded, this.playSounds.getCurrentValue(), this.soundVolume.getCurrentValue(), this.speed());
        this.animation.advance(loaded, this.speed());
        this.renderTick = player.tickCount + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
    }

    @EventTarget
    public void onAttack(EventAttack event) {
        if (!this.isEnabled() || event.getType() != EventType.PRE || !this.replaces(mc.player)) return;
        this.animation.triggerAttack(this.updateWeapon(mc.player),
                Math.max(1, Math.round(this.attackAnimationLimit.getCurrentValue())));
    }

    @SubscribeEvent
    public void onRenderHand(RenderHandEvent event) {
        if (!this.isEnabled() || event.getHand() != InteractionHand.MAIN_HAND) return;
        LocalPlayer player = mc.player;
        if (!this.firstPerson.getCurrentValue() || !this.replaces(player)) return;
        BlockDeltaAssetManager.LoadedWeapon loaded = this.updateWeapon(player);
        if (loaded == null || loaded.firstPersonModel == null || loaded.handTracks == null) return;
        WeaponAnimationSet.HandPose pose = this.animation.evaluateFirstPerson(loaded, this.speed());
        if (pose == null) return;
        event.setCanceled(true);
        FirstPersonWeaponRenderer.render(event.getPoseStack(), loaded, pose, this.animation.getCurrentClip(),
                this.animation.getCurrentElapsedSeconds() * this.speed(),
                this.weaponScale.getCurrentValue(), 1.0F, event.getPackedLight());
    }

    @Override
    public String getSuffix() {
        return this.weaponId();
    }
}
