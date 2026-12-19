package tech.nilore.asm.patch.impl;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.events.impl.EventRayTrace;
import tech.nilore.events.impl.EventStrafe;
import tech.nilore.events.impl.EventStuckInBlock;
import tech.nilore.modules.Module;
import tech.nilore.modules.impl.move.NoPush;
import tech.nilore.utils.BlinkingPlayer;
import tech.nilore.utils.FakePlayerEntity;
import tech.nilore.utils.movement.MovementFreezeManager;

/**
 * Entity level hooks, formerly {@code tech.mixin.MixinEntity}.
 *
 * <ul>
 *     <li>{@code getViewVector} — the ray trace direction feeds every rotation module.</li>
 *     <li>{@code moveRelative} — the yaw handed to {@code getInputVector} is replaced, which is the
 *         ASM equivalent of the original {@code @ModifyArg(index = 2)}.</li>
 *     <li>{@code makeStuckInBlock} — cancelling sets {@code stuckSpeedMultiplier} to zero through
 *         {@link Access} because the field is protected.</li>
 * </ul>
 */
@Patch(Entity.class)
public final class EntityPatch {
    private EntityPatch() {
    }

    @Inject(method = "getViewVector", desc = "(F)Lnet/minecraft/world/phys/Vec3;", at = @At(At.Type.TAIL))
    public static void onGetViewVector(Entity entity, float partialTick, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null || entity != Minecraft.getInstance().player) {
            return;
        }
        float pitch = entity.getViewXRot(partialTick);
        float yaw = entity.getViewYRot(partialTick);
        EventRayTrace event = new EventRayTrace(entity, yaw, pitch);
        Nilore.getInstance().getEventManager().call(event);
        callbackInfo.result = entity.calculateViewVector(event.getPitch(), event.getYaw());
    }

    @WrapInvoke(
            method = "moveRelative",
            desc = "(FLnet/minecraft/world/phys/Vec3;)V",
            target = "net/minecraft/world/entity/Entity/getInputVector",
            targetDesc = "(Lnet/minecraft/world/phys/Vec3;FF)Lnet/minecraft/world/phys/Vec3;"
    )
    public static Vec3 onGetInputVector(Entity entity, float speed, Vec3 movement,
                                        Invocation<Entity, Vec3> invocation) throws Exception {
        // Only the local player's input is rotated: this hook runs for every entity that travels, and
        // rewriting a mob's input yaw moves it along our aim instead of its own path.
        if (entity == Minecraft.getInstance().player
                && Nilore.getInstance() != null && Nilore.getInstance().getEventManager() != null) {
            Object yawArgument = invocation.args().get(2);
            EventStrafe event = new EventStrafe(yawArgument == null ? 0.0F : (Float) yawArgument);
            Nilore.getInstance().getEventManager().call(event);
            invocation.args().set(2, event.getYaw());
        }
        return (Vec3) invocation.call();
    }

    @Inject(
            method = "makeStuckInBlock",
            desc = "(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At(At.Type.TAIL)
    )
    public static void onMakeStuckInBlock(Entity entity, BlockState state, Vec3 motion, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null || Minecraft.getInstance().player != entity) {
            return;
        }
        EventStuckInBlock event = new EventStuckInBlock(state, motion);
        Nilore.getInstance().getEventManager().call(event);
        if (event.isCancelled()) {
            Access.set(entity, "stuckSpeedMultiplier", Vec3.ZERO);
            return;
        }
        Access.set(entity, "stuckSpeedMultiplier", event.getStuckSpeedMultiplier());
    }

    @Inject(method = "push", desc = "(Lnet/minecraft/world/entity/Entity;)V", at = @At(At.Type.HEAD))
    public static void onPush(Entity entity, Entity other, CallbackInfo callbackInfo) {
        if (other instanceof BlinkingPlayer) {
            callbackInfo.cancel();
        }
    }

    @WrapInvoke(
            method = "push",
            desc = "(Lnet/minecraft/world/entity/Entity;)V",
            target = "net/minecraft/world/entity/Entity/push",
            targetDesc = "(DDD)V"
    )
    public static void onPushEntity(Entity entity, Entity other, Invocation<Entity, Void> invocation) throws Exception {
        if (Nilore.getInstance() != null && Nilore.getInstance().getModuleManager() != null) {
            Module module = Nilore.getInstance().getModuleManager().getModule(NoPush.class);
            if (module instanceof NoPush noPush && noPush.isEnabled()) {
                invocation.args().set(0, 0.0);
                invocation.args().set(2, 0.0);
            }
        }
        if (other instanceof FakePlayerEntity fp && fp.spawned) {
            invocation.args().set(0, 0.0);
            invocation.args().set(2, 0.0);
        }
        invocation.call();
    }

    @Inject(
            method = "move",
            desc = "(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At(At.Type.HEAD)
    )
    public static void onMove(Entity entity, MoverType type, Vec3 movement, CallbackInfo callbackInfo) {
        if (MovementFreezeManager.active && Minecraft.getInstance().player == entity) {
            callbackInfo.cancel();
        }
    }
}
