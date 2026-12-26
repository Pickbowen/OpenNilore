package tech.nilore.asm.patch.impl;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Overwrite;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.Slice;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventClick;
import tech.nilore.events.impl.EventClientTick;
import tech.nilore.events.impl.EventClientWorld;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.events.impl.EventShutdown;
import tech.nilore.modules.impl.misc.Disabler;
import tech.nilore.modules.impl.render.Glow;
import tech.nilore.utils.AnimationUtils;
import tech.nilore.utils.ItemUseDispatcher;
import tech.nilore.utils.network.ServerPacketManager;
import tech.nilore.utils.rotation.RotationManager;

/**
 * Tick, shutdown and click hooks, formerly {@code tech.mixin.MixinMinecraft}.
 *
 * <p>The client used to bootstrap itself from {@code Minecraft.<init>}. Patches are installed from
 * mod code, which can run after the constructor already executed, so bootstrap is driven from the
 * first {@code tick} instead: patches applied by retransformation only affect code that runs from
 * that point on.</p>
 *
 * <p>{@code handleKeybinds} calls {@code isUsingItem()} twice; the click event is anchored on the
 * first occurrence (index 1), which is the one the original mixin used via {@code ordinal = 0}.</p>
 */
@Patch(Minecraft.class)
public final class MinecraftPatch {
    private static long lastFrame;
    private static boolean bootstrapped;

    private MinecraftPatch() {
    }

    @Inject(method = "tick", desc = "()V", at = @At(At.Type.HEAD))
    public static void onTick(Minecraft minecraft, CallbackInfo callbackInfo) {
        if (!bootstrapped) {
            bootstrapped = true;
            bootstrap();
        }
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return;
        }
        ServerPacketManager.performActionAlt();
        // A tick that sends no movement packet must not keep the interaction window open.
        Disabler.forceCloseInteractWindow();
        Nilore.getInstance().getEventManager().call(new EventRunTicks(EventType.PRE));
    }

    @Inject(
            method = "tick",
            desc = "()V",
            at = @At(
                    value = At.Type.BEFORE_INVOKE,
                    method = "net/minecraft/client/Minecraft/handleKeybinds",
                    desc = "()V"
            )
    )
    public static void onBeforeHandleKeybinds(Minecraft minecraft, CallbackInfo callbackInfo) {
        ServerPacketManager.performActionEx();
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return;
        }
        Nilore.getInstance().getEventManager().call(new EventClientTick());
    }

    @Inject(method = "tick", desc = "()V", at = @At(At.Type.TAIL))
    public static void onTickPost(Minecraft minecraft, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return;
        }
        Nilore.getInstance().getEventManager().call(new EventRunTicks(EventType.POST));
    }

    /**
     * World swap hook. {@code updateLevelInEngines(ClientLevel)} is the overload the client runs on
     * join and on dimension change, so both raise the same event. The two-argument overload it
     * delegates to is not hooked: it is also the disconnect path, and the one-argument call would
     * then raise the event twice.
     *
     * <p>Every module that keys its per-world state off the client world listens here. The packet
     * hold is cleared first: a held knockback packet belongs to the old level and replaying it
     * against the new one feeds it a packet it never asked for.</p>
     */
    @Inject(
            method = "updateLevelInEngines",
            desc = "(Lnet/minecraft/client/multiplayer/ClientLevel;)V",
            at = @At(At.Type.HEAD)
    )
    public static void onUpdateLevelInEngines(Minecraft minecraft, ClientLevel level, CallbackInfo callbackInfo) {
        ServerPacketManager.clear();
        tech.nilore.utils.MovementUtils.active = false;
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return;
        }
        Nilore.getInstance().getEventManager().call(new EventClientWorld(level));
    }

    /**
     * Rotation pass anchor. The angle for this tick is settled right before the crosshair ray is
     * cast, so {@code pick} and every consumer of {@code hitResult} this tick see the same view the
     * interact packet will carry.
     *
     * <p>The reference project anchors the same pass on this exact call site
     * ({@code CoreHooks#beforePick}). Running it from the head of {@code tick} instead let the
     * crosshair resolve against a view the rotation pass had not produced yet.</p>
     */
    @Inject(
            method = "tick",
            desc = "()V",
            at = @At(
                    value = At.Type.BEFORE_INVOKE,
                    method = "net/minecraft/client/renderer/GameRenderer/pick",
                    desc = "(F)V"
            )
    )
    public static void onBeforePick(Minecraft minecraft, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return;
        }
        tech.nilore.utils.scaffold.BlockLookUtils.performAction();
        RotationManager.updateRotations();
    }

    @Inject(method = "runTick", desc = "(Z)V", at = @At(At.Type.HEAD))
    public static void onRunTick(Minecraft minecraft, boolean renderLevel, CallbackInfo callbackInfo) {
        long now = System.nanoTime() / 1_000_000L;
        int delta = (int) (now - lastFrame);
        lastFrame = now;
        AnimationUtils.delta = delta;
    }

    @Inject(method = "close", desc = "()V", at = @At(At.Type.HEAD))
    public static void onClose(Minecraft minecraft, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() != null && Nilore.getInstance().getEventManager() != null) {
            Nilore.getInstance().getEventManager().call(new EventShutdown());
        }
    }

    @Inject(
            method = "handleKeybinds",
            desc = "()V",
            at = @At(
                    value = At.Type.BEFORE_INVOKE,
                    method = "net/minecraft/client/player/LocalPlayer/isUsingItem",
                    desc = "()Z"
            ),
            slice = @Slice(startIndex = 1, endIndex = 1)
    )
    public static void onHandleKeybinds(Minecraft minecraft, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return;
        }
        EventClick event = new EventClick();
        Nilore.getInstance().getEventManager().call(event);
        if (event.isCancelled()) {
            callbackInfo.cancel();
        }
    }

    /**
     * The keybind pass is moved into {@code LocalPlayer.tick}, right before the player's own tick, so
     * attack and use packets are produced after the aura rotation for the tick is final. The call in
     * {@code Minecraft.tick} is skipped and {@link LocalPlayerPatch#onUpdate} runs it instead.
     */
    @WrapInvoke(
            method = "tick",
            desc = "()V",
            target = "net/minecraft/client/Minecraft/handleKeybinds",
            targetDesc = "()V"
    )
    public static void onHandleKeybindsCall(Minecraft minecraft, Invocation<Minecraft, Void> invocation) throws Exception {
    }

    /**
     * The right-click pass is taken over entirely, as in the reference: vanilla's body is replaced
     * by {@link ItemUseDispatcher#performAction()}. That is what makes the pass cancellable per
     * click ({@code EventRightClick}) and per hand ({@code EventItemUse}), and it is the only place
     * where the player's rotation is briefly set to the tick's rotation so the use-item packet and
     * the movement packet of the same tick carry one identical angle.
     */
    @Overwrite(method = "startUseItem", desc = "()V")
    public static void startUseItem(Minecraft minecraft) {
        ItemUseDispatcher.performAction();
    }

    @Inject(
            method = "shouldEntityAppearGlowing",
            desc = "(Lnet/minecraft/world/entity/Entity;)Z",
            at = @At(At.Type.TAIL)
    )
    public static void onShouldEntityAppearGlowing(Minecraft minecraft, Entity entity, CallbackInfo callbackInfo) {
        if (Glow.shouldGlow(entity)) {
            callbackInfo.result = Boolean.TRUE;
        }
    }

    /**
     * One-shot client bootstrap: hides the mod from the loaded mod list (as the original client
     * did), then starts the client runtime.
     */
    private static void bootstrap() {
        System.setProperty("java.awt.headless", "false");
        try {
            ModList.get().getMods().removeIf(info -> info.getModId().contains("nilore"));
            List<IModFileInfo> toRemove = new ArrayList<>();
            for (IModFileInfo fileInfo : ModList.get().getModFiles()) {
                for (IModInfo modInfo : fileInfo.getMods()) {
                    if (modInfo.getModId().contains("nilore")) {
                        toRemove.add(fileInfo);
                    }
                }
            }
            ModList.get().getModFiles().removeAll(toRemove);
        } catch (UnsupportedOperationException ignored) {
            // Mod list is unmodifiable in this environment; nothing to hide.
        }
        Nilore.modRegister();
    }
}
