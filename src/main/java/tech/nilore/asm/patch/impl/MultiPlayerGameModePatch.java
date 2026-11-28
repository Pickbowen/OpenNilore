package tech.nilore.asm.patch.impl;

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

/** Game mode hooks, formerly {@code tech.mixin.MixinMultiPlayerGameMode}. */
@Patch(MultiPlayerGameMode.class)
public final class MultiPlayerGameModePatch {
    private MultiPlayerGameModePatch() {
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
            invocation.args().set(0, event.getPacket());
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
