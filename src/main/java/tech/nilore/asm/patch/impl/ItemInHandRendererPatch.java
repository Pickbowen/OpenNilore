package tech.nilore.asm.patch.impl;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.events.impl.EventUpdateHeldItem;

/**
 * Held item override, formerly {@code tech.mixin.MixinItemInHandRenderer}.
 *
 * <p>Both hands read their stack through this hook, so a module can swap the rendered item without
 * changing the inventory.</p>
 */
@Patch(ItemInHandRenderer.class)
public final class ItemInHandRendererPatch {
    private ItemInHandRendererPatch() {
    }

    @WrapInvoke(
            method = "tick",
            desc = "()V",
            target = "net/minecraft/client/player/LocalPlayer/getMainHandItem",
            targetDesc = "()Lnet/minecraft/world/item/ItemStack;"
    )
    public static ItemStack onMainHand(ItemInHandRenderer renderer, Invocation<LocalPlayer, ItemStack> invocation)
            throws Exception {
        ItemStack stack = (ItemStack) invocation.call();
        if (Nilore.getInstance() == null || invocation.instance() != net.minecraft.client.Minecraft.getInstance().player) {
            return stack;
        }
        EventUpdateHeldItem event = new EventUpdateHeldItem(InteractionHand.MAIN_HAND, stack);
        Nilore.getInstance().getEventManager().call(event);
        return event.getItem();
    }

    @WrapInvoke(
            method = "tick",
            desc = "()V",
            target = "net/minecraft/client/player/LocalPlayer/getOffhandItem",
            targetDesc = "()Lnet/minecraft/world/item/ItemStack;"
    )
    public static ItemStack onOffhand(ItemInHandRenderer renderer, Invocation<LocalPlayer, ItemStack> invocation)
            throws Exception {
        ItemStack stack = (ItemStack) invocation.call();
        if (Nilore.getInstance() == null || invocation.instance() != net.minecraft.client.Minecraft.getInstance().player) {
            return stack;
        }
        EventUpdateHeldItem event = new EventUpdateHeldItem(InteractionHand.OFF_HAND, stack);
        Nilore.getInstance().getEventManager().call(event);
        return event.getItem();
    }
}
