package tech.nilore.asm.patch.impl;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.annotation.WrapInvoke;
import tech.nilore.asm.patch.runtime.Invocation;
import tech.nilore.utils.BlinkingPlayer;

/**
 * Projectile hit detection filter, formerly {@code tech.mixin.MixinProjectileUtil}.
 *
 * <p>Blinking players are removed from the candidate list, which keeps projectiles from locking
 * onto a player the client is hiding.</p>
 */
@Patch(ProjectileUtil.class)
public final class ProjectileUtilPatch {
    private ProjectileUtilPatch() {
    }

    @WrapInvoke(
            method = "getEntityHitResult",
            desc = "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;",
            target = "net/minecraft/world/level/Level/getEntities",
            targetDesc = "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"
    )
    @SuppressWarnings("unchecked")
    public static List<Entity> onGetEntities(Entity shooter, Vec3 start, Vec3 end, AABB box,
                                             Predicate<Entity> predicate, double maxDistance,
                                             Invocation<Level, List<Entity>> invocation) throws Exception {
        List<Entity> entities = (List<Entity>) invocation.call();
        if (entities != null) {
            entities.removeIf(entity -> entity instanceof BlinkingPlayer);
        }
        return entities;
    }
}
