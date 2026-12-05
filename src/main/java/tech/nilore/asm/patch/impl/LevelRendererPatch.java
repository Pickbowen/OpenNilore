package tech.nilore.asm.patch.impl;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.visuals.WorldVisuals;

/**
 * World visual hook for the DLL injection path, the counterpart of the Mixin config.
 *
 * <p>Injection never reads {@code neoforge.mods.toml}, so the Mixin is not applied there. This patch
 * covers the same three points with the project's own framework: after the world frame, after a
 * resource reload, and on renderer shutdown. Rendering is claimed once per frame, so having both
 * routes installed cannot draw the effects twice.</p>
 */
@Patch(LevelRenderer.class)
public final class LevelRendererPatch {
    private LevelRendererPatch() {
    }

    @Inject(
            method = "renderLevel",
            desc = "(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V",
            at = @At(At.Type.HEAD)
    )
    public static void onRenderLevelHead(LevelRenderer renderer, GraphicsResourceAllocator allocator,
                                         DeltaTracker delta, boolean outline, Camera camera,
                                         Matrix4f view, Matrix4f projection, Matrix4f cullingProjection,
                                         GpuBufferSlice fogBuffer, Vector4f fogColor, boolean sky,
                                         CallbackInfo callbackInfo) {
        // The aurora is drawn at the vanilla sky stage, so release the sky matrix before the level render.
        tech.nilore.visuals.WorldSurfaceEffects.prepareSky(view, projection, delta.getGameTimeDeltaPartialTick(false));
    }

    @Inject(
            method = "renderLevel",
            desc = "(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V",
            at = @At(At.Type.TAIL)
    )
    public static void onRenderLevelTail(LevelRenderer renderer, GraphicsResourceAllocator allocator,
                                         DeltaTracker delta, boolean outline, Camera camera,
                                         Matrix4f view, Matrix4f projection, Matrix4f cullingProjection,
                                         GpuBufferSlice fogBuffer, Vector4f fogColor, boolean sky,
                                         CallbackInfo callbackInfo) {
        // TAIL runs once per frame; the claim is what keeps the Mixin route from doubling it.
        if (!WorldVisuals.beginFrame()) return;
        WorldVisuals.render(view, projection, camera, delta.getGameTimeDeltaPartialTick(false));
    }

    @Inject(
            method = "onResourceManagerReload",
            desc = "(Lnet/minecraft/server/packs/resources/ResourceManager;)V",
            at = @At(At.Type.TAIL)
    )
    public static void onReload(LevelRenderer renderer, ResourceManager resources, CallbackInfo callbackInfo) {
        WorldVisuals.reload();
    }

    @Inject(method = "close", desc = "()V", at = @At(At.Type.HEAD))
    public static void onClose(LevelRenderer renderer, CallbackInfo callbackInfo) {
        WorldVisuals.close();
    }
}
