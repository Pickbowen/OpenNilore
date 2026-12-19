package tech.nilore.asm.patch.impl;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.Slice;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventRenderScoreboard;
import tech.nilore.events.impl.EventSetTitle;
import tech.nilore.modules.impl.render.Hotbar;
import tech.nilore.modules.impl.render.NoRender;
import tech.nilore.modules.impl.render.Scoreboard;

/**
 * HUD hooks, formerly {@code tech.mixin.MixinGui}.
 *
 * <p>The scoreboard sidebar is wrapped in a matrix push/pop pair so it can be shifted vertically, and
 * the score text draw inside it is anchored on the third {@code drawString} call (the score value
 * line). Title/subtitle overrides write the private fields through {@link Access} and cancel the
 * vanilla assignment.</p>
 */
@Patch(Gui.class)
public final class GuiPatch {
    private GuiPatch() {
    }

    @Inject(
            method = "displayScoreboardSidebar",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/scores/Objective;)V",
            at = @At(At.Type.HEAD)
    )
    public static void onScoreboardHead(Gui gui, GuiGraphics graphics, Objective objective, CallbackInfo callbackInfo) {
        graphics.pose().pushMatrix();
        if (Nilore.getInstance() == null) {
            return;
        }
        Scoreboard module = (Scoreboard) Nilore.getInstance().getModuleManager().getModule(Scoreboard.class);
        if (module.isEnabled()) {
            graphics.pose().translate(0.0F, module.down.getCurrentValue());
        }
    }

    @Inject(
            method = "displayScoreboardSidebar",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/scores/Objective;)V",
            at = @At(At.Type.TAIL)
    )
    public static void onScoreboardReturn(Gui gui, GuiGraphics graphics, Objective objective,
                                         CallbackInfo callbackInfo) {
        graphics.pose().popMatrix();
    }

    @WrapInvoke(
            method = "displayScoreboardSidebar",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/scores/Objective;)V",
            target = "net/minecraft/client/gui/GuiGraphics/drawString",
            targetDesc = "(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)V",
            slice = @Slice(startIndex = 3, endIndex = 3)
    )
    public static void onDrawScore(Gui gui, GuiGraphics graphics, Objective objective,
                                   Invocation<GuiGraphics, Void> invocation) throws Exception {
        if (Nilore.getInstance() != null) {
            Scoreboard module = (Scoreboard) Nilore.getInstance().getModuleManager().getModule(Scoreboard.class);
            if (module.isEnabled() && module.hideScore.getCurrentValue()) {
                return;
            }
        }
        invocation.call();
    }

    @WrapInvoke(
            method = "displayScoreboardSidebar",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/scores/Objective;)V",
            target = "net/minecraft/world/scores/Objective/getDisplayName",
            targetDesc = "()Lnet/minecraft/network/chat/Component;"
    )
    public static Component onScoreboardTitle(Gui gui, GuiGraphics graphics, Objective objective,
                                              Invocation<Objective, Component> invocation) throws Exception {
        Component title = (Component) invocation.call();
        if (Nilore.getInstance() == null) {
            return title;
        }
        EventRenderScoreboard event = new EventRenderScoreboard(title);
        Nilore.getInstance().getEventManager().call(event);
        return event.getComponent();
    }

    @WrapInvoke(
            method = "lambda$displayScoreboardSidebar$17",
            desc = "(Lnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/network/chat/numbers/NumberFormat;Lnet/minecraft/world/scores/PlayerScoreEntry;)Lnet/minecraft/client/gui/Gui$1DisplayEntry;",
            target = "net/minecraft/world/scores/PlayerTeam/formatNameForTeam",
            targetDesc = "(Lnet/minecraft/world/scores/Team;Lnet/minecraft/network/chat/Component;)Lnet/minecraft/network/chat/MutableComponent;"
    )
    public static MutableComponent onScoreboardName(Gui gui,
                                                    net.minecraft.world.scores.Scoreboard scoreboard,
                                                    net.minecraft.network.chat.numbers.NumberFormat format,
                                                    net.minecraft.world.scores.PlayerScoreEntry entry,
                                                    Invocation<PlayerTeam, MutableComponent> invocation)
            throws Exception {
        MutableComponent name = (MutableComponent) invocation.call();
        if (Nilore.getInstance() == null) {
            return name;
        }
        EventRenderScoreboard event = new EventRenderScoreboard(name);
        Nilore.getInstance().getEventManager().call(event);
        return (MutableComponent) event.getComponent();
    }

    @Inject(method = "setTitle", desc = "(Lnet/minecraft/network/chat/Component;)V", at = @At(At.Type.HEAD))
    public static void onSetTitle(Gui gui, Component title, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null) {
            return;
        }
        EventSetTitle event = new EventSetTitle(EventType.TITLE, title);
        Nilore.getInstance().getEventManager().call(event);
        if (event.isCancelled()) {
            return;
        }
        Access.set(gui, "title", event.getTitle());
        int fadeIn = (Integer) Access.get(gui, "titleFadeInTime");
        int stay = (Integer) Access.get(gui, "titleStayTime");
        int fadeOut = (Integer) Access.get(gui, "titleFadeOutTime");
        Access.set(gui, "titleTime", fadeIn + stay + fadeOut);
        callbackInfo.cancel();
    }

    @Inject(method = "setSubtitle", desc = "(Lnet/minecraft/network/chat/Component;)V", at = @At(At.Type.TAIL))
    public static void onSetSubtitle(Gui gui, Component subtitle, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null) {
            return;
        }
        EventSetTitle event = new EventSetTitle(EventType.SUBTITLE, subtitle);
        Nilore.getInstance().getEventManager().call(event);
        if (event.isCancelled()) {
            return;
        }
        Access.set(gui, "subtitle", event.getTitle());
        callbackInfo.cancel();
    }

    @Inject(
            method = "renderEffects",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At(At.Type.HEAD)
    )
    public static void onRenderEffects(Gui gui, GuiGraphics graphics, DeltaTracker deltaTracker,
                                       CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null) {
            return;
        }
        NoRender noRender = (NoRender) Nilore.getInstance().getModuleManager().getModule(NoRender.class);
        if (noRender.isEnabled() && noRender.disableEffects.getCurrentValue()) {
            callbackInfo.cancel();
        }
    }

    @Inject(
            method = "renderItemHotbar",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At(At.Type.HEAD)
    )
    public static void onRenderItemHotbar(Gui gui, GuiGraphics graphics, DeltaTracker deltaTracker,
                                          CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null) {
            return;
        }
        Hotbar hotbar = (Hotbar) Nilore.getInstance().getModuleManager().getModule(Hotbar.class);
        if (hotbar != null && hotbar.isCustomHotbarEnabled()) {
            callbackInfo.cancel();
        }
    }

    @Inject(
            method = "renderSelectedItemName",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;I)V",
            at = @At(At.Type.HEAD)
    )
    public static void onRenderSelectedItemNameHead(Gui gui, GuiGraphics graphics, int yShift,
                                                     CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            pushVanillaInfoTransform(graphics);
        }
    }

    @Inject(
            method = "renderSelectedItemName",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;I)V",
            at = @At(At.Type.TAIL)
    )
    public static void onRenderSelectedItemNameTail(Gui gui, GuiGraphics graphics, int yShift,
                                                     CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            popVanillaInfoTransform(graphics);
        }
    }

    private static boolean vanillaInfoShouldFollowHotbar() {
        if (Nilore.getInstance() == null) {
            return false;
        }
        Hotbar hotbar = (Hotbar) Nilore.getInstance().getModuleManager().getModule(Hotbar.class);
        return hotbar != null && hotbar.isCustomHotbarEnabled();
    }

    private static void pushVanillaInfoTransform(GuiGraphics graphics) {
        Hotbar hotbar = (Hotbar) Nilore.getInstance().getModuleManager().getModule(Hotbar.class);
        var pose = graphics.pose();
        pose.pushMatrix();
        float scale = hotbar.getScaleValue();
        float width = mcWidth();
        float height = mcHeight();
        pose.translate(width * 0.5F + hotbar.getXOffsetValue(), height + hotbar.getYOffsetValue());
        pose.scale(scale, scale);
        pose.translate(-width * 0.5F, -height);
    }

    private static float mcWidth() {
        return net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScaledWidth();
    }

    private static float mcHeight() {
        return net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScaledHeight();
    }

    private static void popVanillaInfoTransform(GuiGraphics graphics) {
        graphics.pose().popMatrix();
    }

    @Inject(method = "renderHealthLevel", desc = "(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At(At.Type.HEAD))
    public static void onHealthHead(Gui gui, GuiGraphics graphics, CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            pushVanillaInfoTransform(graphics);
        }
    }

    @Inject(method = "renderHealthLevel", desc = "(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At(At.Type.TAIL))
    public static void onHealthTail(Gui gui, GuiGraphics graphics, CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            popVanillaInfoTransform(graphics);
        }
    }

    @Inject(method = "renderArmorLevel", desc = "(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At(At.Type.HEAD))
    public static void onArmorHead(Gui gui, GuiGraphics graphics, CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            pushVanillaInfoTransform(graphics);
        }
    }

    @Inject(method = "renderArmorLevel", desc = "(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At(At.Type.TAIL))
    public static void onArmorTail(Gui gui, GuiGraphics graphics, CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            popVanillaInfoTransform(graphics);
        }
    }

    @Inject(method = "renderFoodLevel", desc = "(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At(At.Type.HEAD))
    public static void onFoodHead(Gui gui, GuiGraphics graphics, CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            pushVanillaInfoTransform(graphics);
        }
    }

    @Inject(method = "renderFoodLevel", desc = "(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At(At.Type.TAIL))
    public static void onFoodTail(Gui gui, GuiGraphics graphics, CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            popVanillaInfoTransform(graphics);
        }
    }

    @Inject(method = "renderAirLevel", desc = "(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At(At.Type.HEAD))
    public static void onAirHead(Gui gui, GuiGraphics graphics, CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            pushVanillaInfoTransform(graphics);
        }
    }

    @Inject(method = "renderAirLevel", desc = "(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At(At.Type.TAIL))
    public static void onAirTail(Gui gui, GuiGraphics graphics, CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            popVanillaInfoTransform(graphics);
        }
    }

    @Inject(method = "renderContextualInfoBarBackground",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At(At.Type.HEAD))
    public static void onContextualBackgroundHead(Gui gui, GuiGraphics graphics, DeltaTracker deltaTracker,
                                                   CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            pushVanillaInfoTransform(graphics);
        }
    }

    @Inject(method = "renderContextualInfoBarBackground",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At(At.Type.TAIL))
    public static void onContextualBackgroundTail(Gui gui, GuiGraphics graphics, DeltaTracker deltaTracker,
                                                   CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            popVanillaInfoTransform(graphics);
        }
    }

    @Inject(method = "renderContextualInfoBar",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At(At.Type.HEAD))
    public static void onContextualBarHead(Gui gui, GuiGraphics graphics, DeltaTracker deltaTracker,
                                            CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            pushVanillaInfoTransform(graphics);
        }
    }

    @Inject(method = "renderContextualInfoBar",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At(At.Type.TAIL))
    public static void onContextualBarTail(Gui gui, GuiGraphics graphics, DeltaTracker deltaTracker,
                                            CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            popVanillaInfoTransform(graphics);
        }
    }

    @Inject(method = "renderExperienceLevel",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At(At.Type.HEAD))
    public static void onExperienceLevelHead(Gui gui, GuiGraphics graphics, DeltaTracker deltaTracker,
                                              CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            pushVanillaInfoTransform(graphics);
        }
    }

    @Inject(method = "renderExperienceLevel",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At(At.Type.TAIL))
    public static void onExperienceLevelTail(Gui gui, GuiGraphics graphics, DeltaTracker deltaTracker,
                                              CallbackInfo callbackInfo) {
        if (vanillaInfoShouldFollowHotbar()) {
            popVanillaInfoTransform(graphics);
        }
    }
}
