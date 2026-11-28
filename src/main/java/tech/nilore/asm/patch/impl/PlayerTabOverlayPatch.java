package tech.nilore.asm.patch.impl;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.Slice;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventRenderTabOverlay;

/**
 * Tab list rewrite, formerly {@code tech.mixin.MixinPlayerTabOverlay}.
 *
 * <p>{@code render} calls {@code Font.split} twice — header first, footer second — so the header hook
 * is pinned to occurrence 1 and the footer hook to occurrence 2.</p>
 */
@Patch(PlayerTabOverlay.class)
public final class PlayerTabOverlayPatch {
    private PlayerTabOverlayPatch() {
    }

    @WrapInvoke(
            method = "render",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
            target = "net/minecraft/client/gui/Font/split",
            targetDesc = "(Lnet/minecraft/network/chat/FormattedText;I)Ljava/util/List;",
            slice = @Slice(startIndex = 1, endIndex = 1)
    )
    @SuppressWarnings("unchecked")
    public static List<FormattedCharSequence> onHeaderSplit(PlayerTabOverlay overlay,
                                                            net.minecraft.client.gui.GuiGraphics graphics,
                                                            int width,
                                                            net.minecraft.world.scores.Scoreboard scoreboard,
                                                            net.minecraft.world.scores.Objective objective,
                                                            Invocation<Font, List<FormattedCharSequence>> invocation)
            throws Exception {
        Font font = invocation.instance();
        Object text = invocation.args().get(0);
        if (Nilore.getInstance() == null || !(text instanceof Component component)) {
            return (List<FormattedCharSequence>) invocation.call();
        }
        EventRenderTabOverlay event = new EventRenderTabOverlay(EventType.HEADER, component);
        Nilore.getInstance().getEventManager().call(event);
        return font.split(event.getComponent(), (Integer) invocation.args().get(1));
    }

    @WrapInvoke(
            method = "render",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
            target = "net/minecraft/client/gui/Font/split",
            targetDesc = "(Lnet/minecraft/network/chat/FormattedText;I)Ljava/util/List;",
            slice = @Slice(startIndex = 2, endIndex = 2)
    )
    @SuppressWarnings("unchecked")
    public static List<FormattedCharSequence> onFooterSplit(PlayerTabOverlay overlay,
                                                            net.minecraft.client.gui.GuiGraphics graphics,
                                                            int width,
                                                            net.minecraft.world.scores.Scoreboard scoreboard,
                                                            net.minecraft.world.scores.Objective objective,
                                                            Invocation<Font, List<FormattedCharSequence>> invocation)
            throws Exception {
        Font font = invocation.instance();
        Object text = invocation.args().get(0);
        if (Nilore.getInstance() == null || !(text instanceof Component component)) {
            return (List<FormattedCharSequence>) invocation.call();
        }
        EventRenderTabOverlay event = new EventRenderTabOverlay(EventType.FOOTER, component);
        Nilore.getInstance().getEventManager().call(event);
        return font.split(event.getComponent(), (Integer) invocation.args().get(1));
    }

    @WrapInvoke(
            method = "render",
            desc = "(Lnet/minecraft/client/gui/GuiGraphics;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
            target = "net/minecraft/client/gui/components/PlayerTabOverlay/getNameForDisplay",
            targetDesc = "(Lnet/minecraft/client/multiplayer/PlayerInfo;)Lnet/minecraft/network/chat/Component;"
    )
    public static Component onNameForDisplay(PlayerTabOverlay overlay,
                                             net.minecraft.client.gui.GuiGraphics graphics,
                                             int width,
                                             net.minecraft.world.scores.Scoreboard scoreboard,
                                             net.minecraft.world.scores.Objective objective,
                                             Invocation<PlayerTabOverlay, Component> invocation) throws Exception {
        Component name = (Component) invocation.call();
        if (Nilore.getInstance() == null) {
            return name;
        }
        EventRenderTabOverlay event = new EventRenderTabOverlay(EventType.NAME, name);
        Nilore.getInstance().getEventManager().call(event);
        return event.getComponent();
    }
}
