package tech.nilore.asm.patch.impl;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.Slice;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventClick;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.events.impl.EventShutdown;
import tech.nilore.modules.impl.render.Glow;
import tech.nilore.utils.AnimationUtils;
import tech.nilore.utils.network.ServerPacketManager;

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
    }

    @Inject(method = "tick", desc = "()V", at = @At(At.Type.TAIL))
    public static void onTickPost(Minecraft minecraft, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return;
        }
        Nilore.getInstance().getEventManager().call(new EventRunTicks(EventType.POST));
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
