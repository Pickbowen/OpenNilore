package tech.nilore.asm.patch.impl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.Invocation;

/**
 * Entity tick skip / deferred task hook, formerly {@code tech.mixin.MixinClientLevel}.
 *
 * <p>Skipping {@code Entity#tick} for the local player is how the timer modules freeze their own
 * tick without touching the rest of the world.</p>
 */
@Patch(ClientLevel.class)
public final class ClientLevelPatch {
    private ClientLevelPatch() {
    }

    @WrapInvoke(
            method = "tickNonPassenger",
            desc = "(Lnet/minecraft/world/entity/Entity;)V",
            target = "net/minecraft/world/entity/Entity/tick",
            targetDesc = "()V"
    )
    public static void onEntityTick(ClientLevel level, Entity entity, Invocation<Entity, Void> invocation)
            throws Exception {
        if (entity != Minecraft.getInstance().player) {
            invocation.call();
            return;
        }
        if (Nilore.skipTicks > 0) {
            Nilore.skipTicks--;
            return;
        }
        if (!Nilore.skipTasks.isEmpty()) {
            Runnable task = Nilore.skipTasks.poll();
            if (task != null) {
                task.run();
            }
            return;
        }
        invocation.call();
    }
}
