package tech.nilore.asm.patch.impl;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.multiplayer.prediction.PredictiveAction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventAttack;
import tech.nilore.events.impl.EventDestroyBlock;
import tech.nilore.events.impl.EventPositionItem;
import tech.nilore.modules.impl.misc.Disabler;
import tech.nilore.utils.ItemUseDispatcher;

/** Game mode hooks, formerly {@code tech.mixin.MixinMultiPlayerGameMode}. */
@Patch(MultiPlayerGameMode.class)
public final class MultiPlayerGameModePatch {
    private MultiPlayerGameModePatch() {
    }

    /**
     * Reference hook pair around {@code useItem}: the silent angle is written onto the local player
     * for the duration of the call, so vanilla builds {@code ServerboundUseItemPacket} with exactly
     * the rotation the tick's movement packet will carry.
     */
    @Inject(
            method = "useItem",
            desc = "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;",
            at = @At(At.Type.HEAD)
    )
    public static void onUseItemHead(MultiPlayerGameMode gameMode, Player player, InteractionHand hand,
                                     CallbackInfo callbackInfo) {
        ItemUseDispatcher.applyInteractRotation(player);
    }

    @Inject(
            method = "useItem",
            desc = "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;",
            at = @At(At.Type.TAIL)
    )
    public static void onUseItemReturn(MultiPlayerGameMode gameMode, Player player, InteractionHand hand,
                                       CallbackInfo callbackInfo) {
        ItemUseDispatcher.restoreInteractRotation(player);
    }

    @Inject(
            method = "useItemOn",
            desc = "(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;",
            at = @At(At.Type.HEAD)
    )
    public static void onUseItemOnHead(MultiPlayerGameMode gameMode, LocalPlayer player, InteractionHand hand,
                                       BlockHitResult result, CallbackInfo callbackInfo) {
        ItemUseDispatcher.applyInteractRotation(player);
    }

    @Inject(
            method = "useItemOn",
            desc = "(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;",
            at = @At(At.Type.TAIL)
    )
    public static void onUseItemOnReturn(MultiPlayerGameMode gameMode, LocalPlayer player, InteractionHand hand,
                                         BlockHitResult result, CallbackInfo callbackInfo) {
        ItemUseDispatcher.restoreInteractRotation(player);
    }

    @WrapInvoke(
            method = "startPrediction",
            desc = "(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/multiplayer/prediction/PredictiveAction;)V",
            target = "net/minecraft/client/multiplayer/ClientPacketListener/send",
            targetDesc = "(Lnet/minecraft/network/protocol/Packet;)V"
    )
    public static void onSendPacket(MultiPlayerGameMode gameMode, ClientLevel level, PredictiveAction action,
                                    Invocation<ClientPacketListener, Void> invocation) throws Exception {
        Object packet = invocation.args().isEmpty() ? null : invocation.args().get(0);
        if (packet instanceof ServerboundUseItemPacket && Nilore.getInstance() != null) {
            EventPositionItem event = new EventPositionItem((Packet<?>) packet);
            Nilore.getInstance().getEventManager().call(event);
            if (event.isCancelled()) {
                return;
            }
            packet = event.getPacket();
            if (packet instanceof ServerboundUseItemPacket useItem && Disabler.isInteractWindowOpen()) {
                packet = ItemUseDispatcher.forceInteractRotation(useItem);
            }
            invocation.args().set(0, packet);
        }
        invocation.call();
    }

    @Inject(
            method = "startDestroyBlock",
            desc = "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z",
            at = @At(At.Type.HEAD)
    )
    public static void onStartDestroyBlock(MultiPlayerGameMode gameMode, BlockPos pos, Direction face,
                                          CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null) {
            return;
        }
        Nilore.getInstance().getEventManager().call(new EventDestroyBlock(pos, face));
    }

    @Inject(
            method = "attack",
            desc = "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;)V",
            at = @At(At.Type.HEAD)
    )
    public static void onAttackPre(MultiPlayerGameMode gameMode, Player player, Entity target,
                                   CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null) {
            return;
        }
        EventAttack event = new EventAttack(target, EventType.PRE);
        Nilore.getInstance().getEventManager().call(event);
        if (event.isCancelled()) {
            callbackInfo.cancel();
        }
    }

    @Inject(
            method = "attack",
            desc = "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;)V",
            at = @At(At.Type.TAIL)
    )
    public static void onAttackPost(MultiPlayerGameMode gameMode, Player player, Entity target,
                                    CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null) {
            return;
        }
        Nilore.getInstance().getEventManager().call(new EventAttack(target, EventType.POST));
    }
}
