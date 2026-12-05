package tech.nilore.asm.patch.impl;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.visuals.HandOrbit;

/**
 * First-person hand orbits for the DLL injection path, the counterpart of the WorldFX mixin.
 *
 * <p>The orbit anchor has to come from the poses the game itself uses, so the handler set brackets
 * the whole hand pass: it opens and closes capture around {@code renderHandsWithItems}, records the
 * arm pose at {@code renderPlayerArm}/map hand, and takes the resolved item bounds from
 * {@code ItemStackRenderState.submit}. The single draw happens at the pass return, after the solid
 * hand geometry has been submitted and flushed, with the 3D HUD projection still bound.</p>
 */
@Patch(ItemInHandRenderer.class)
public final class HandOrbitPatch {
    private HandOrbitPatch() {
    }

    @Inject(
            method = "renderHandsWithItems",
            desc = "(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V",
            at = @At(At.Type.HEAD)
    )
    public static void onBegin(ItemInHandRenderer renderer, float partialTick, PoseStack pose,
                                SubmitNodeCollector nodes, LocalPlayer player, int light, CallbackInfo callbackInfo) {
        HandOrbit.begin(player);
    }

    @Inject(
            method = "renderHandsWithItems",
            desc = "(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V",
            at = @At(At.Type.TAIL)
    )
    public static void onEnd(ItemInHandRenderer renderer, float partialTick, PoseStack pose,
                              SubmitNodeCollector nodes, LocalPlayer player, int light, CallbackInfo callbackInfo) {
        HandOrbit.draw(partialTick);
    }

    @Inject(
            method = "renderArmWithItem",
            desc = "(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
            at = @At(At.Type.HEAD)
    )
    public static void onSelect(ItemInHandRenderer renderer, AbstractClientPlayer player, float partialTick, float pitch,
                                 InteractionHand hand, float swing, ItemStack item, float equip, PoseStack pose,
                                 SubmitNodeCollector nodes, int light, CallbackInfo callbackInfo) {
        HandOrbit.select(hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite());
    }

    @Inject(
            method = "renderPlayerArm",
            desc = "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;IFFLnet/minecraft/world/entity/HumanoidArm;)V",
            at = @At(At.Type.TAIL)
    )
    public static void onArm(ItemInHandRenderer renderer, PoseStack pose, SubmitNodeCollector nodes, int light,
                              float equip, float swing, HumanoidArm arm, CallbackInfo callbackInfo) {
        HandOrbit.palm(pose, arm);
    }

    @Inject(
            method = "renderMapHand",
            desc = "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/world/entity/HumanoidArm;)V",
            at = @At(value = At.Type.BEFORE_INVOKE, method = "com/mojang/blaze3d/vertex/PoseStack/popPose", desc = "()V")
    )
    public static void onMapHand(ItemInHandRenderer renderer, PoseStack pose, SubmitNodeCollector nodes, int light,
                                  HumanoidArm arm, CallbackInfo callbackInfo) {
        HandOrbit.palm(pose, arm);
    }

    @Inject(
            method = "renderMap",
            desc = "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/world/item/ItemStack;)V",
            at = @At(At.Type.HEAD)
    )
    public static void onMap(ItemInHandRenderer renderer, PoseStack pose, SubmitNodeCollector nodes, int light,
                              ItemStack item, CallbackInfo callbackInfo) {
        HandOrbit.map(pose);
    }

    /** Sole call site in {@code renderItem}: the render state instance carries the model bounds. */
    @WrapInvoke(
            method = "renderItem",
            desc = "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
            target = "net/minecraft/client/renderer/item/ItemStackRenderState/submit",
            targetDesc = "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"
    )
    public static void onSubmit(ItemInHandRenderer renderer, net.minecraft.world.entity.LivingEntity entity,
                                 ItemStack item, ItemDisplayContext context, PoseStack pose,
                                 SubmitNodeCollector nodes, int light,
                                 Invocation<ItemStackRenderState, Void> invocation) throws Exception {
        if (context == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND || context == ItemDisplayContext.FIRST_PERSON_LEFT_HAND) {
            HandOrbit.item(pose, invocation.instance(), context.leftHand() ? HumanoidArm.LEFT : HumanoidArm.RIGHT);
        }
        invocation.call();
    }
}
