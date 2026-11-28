package tech.nilore.asm.patch.impl;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.events.impl.EventUseItemRayTrace;

/**
 * Item use ray trace rotation, formerly {@code tech.mixin.MixinItem}.
 *
 * <p>Both the yaw and the pitch read inside {@code getPlayerPOVHitResult} are replaced by the
 * values reported through {@link EventUseItemRayTrace}.</p>
 */
@Patch(Item.class)
public final class ItemPatch {
    private ItemPatch() {
    }

    @WrapInvoke(
            method = "getPlayerPOVHitResult",
            desc = "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/ClipContext$Fluid;)Lnet/minecraft/world/phys/BlockHitResult;",
            target = "net/minecraft/world/entity/player/Player/getYRot",
            targetDesc = "()F"
    )
    public static float onRayTraceYaw(Level level, Player player, ClipContext.Fluid fluid,
                                      Invocation<Player, Float> invocation) throws Exception {
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return (Float) invocation.call();
        }
        EventUseItemRayTrace event = new EventUseItemRayTrace(player.getYRot(), player.getXRot());
        Nilore.getInstance().getEventManager().call(event);
        return event.getYaw();
    }

    @WrapInvoke(
            method = "getPlayerPOVHitResult",
            desc = "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/ClipContext$Fluid;)Lnet/minecraft/world/phys/BlockHitResult;",
            target = "net/minecraft/world/entity/player/Player/getXRot",
            targetDesc = "()F"
    )
    public static float onRayTracePitch(Level level, Player player, ClipContext.Fluid fluid,
                                        Invocation<Player, Float> invocation) throws Exception {
        if (Nilore.getInstance() == null || Nilore.getInstance().getEventManager() == null) {
            return (Float) invocation.call();
        }
        EventUseItemRayTrace event = new EventUseItemRayTrace(player.getYRot(), player.getXRot());
        Nilore.getInstance().getEventManager().call(event);
        return event.getPitch();
    }
}
