package tech.nilore.asm.patch.impl;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.modules.impl.render.NameProtect;
import tech.nilore.modules.impl.render.NameTags;

/**
 * Name tag hiding / protection, formerly {@code tech.mixin.MixinEntityRenderer}.
 *
 * <p>Runs at the end of {@code extractRenderState}, after vanilla has filled {@code state.nameTag}.</p>
 */
@Patch(EntityRenderer.class)
public final class EntityRendererPatch {
    private EntityRendererPatch() {
    }

    @Inject(
            method = "extractRenderState",
            desc = "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
            at = @At(At.Type.TAIL)
    )
    public static void onExtractRenderState(EntityRenderer<?, ?> renderer, Entity entity, EntityRenderState state,
                                            float partialTick, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null) {
            return;
        }
        if (entity instanceof Player
                && Nilore.getInstance().getModuleManager().getModule(NameTags.class).isEnabled()) {
            state.nameTag = null;
            return;
        }
        state.nameTag = NameProtect.hookNameTag(entity, state.nameTag);
    }
}
