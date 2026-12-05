package tech.nilore.asm.patch.impl;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import tech.nilore.Nilore;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.asm.patch.annotation.At;
import tech.nilore.asm.patch.annotation.Inject;
import tech.nilore.asm.patch.annotation.Patch;
import tech.nilore.asm.patch.runtime.CallbackInfo;
import tech.nilore.events.impl.EventRender;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.events.impl.EventRenderAfterWorld;
import tech.nilore.modules.impl.render.FullBright;
import tech.nilore.modules.impl.render.MotionBlur;
import tech.nilore.modules.impl.render.NoHurtCam;
import tech.nilore.modules.impl.render.PostProcess;

/**
 * World / HUD render hooks, formerly {@code tech.mixin.MixinGameRenderer}.
 *
 * <p>{@code renderLevel} tail publishes the world render event with the camera rotation applied,
 * {@code render} brackets the vanilla HUD pass to publish the 2D event, and the tail of {@code render}
 * drives the motion blur post process.</p>
 */
@Patch(GameRenderer.class)
public final class GameRendererPatch {
    private GameRendererPatch() {
    }

    @Inject(method = "renderLevel", desc = "(Lnet/minecraft/client/DeltaTracker;)V", at = @At(At.Type.TAIL))
    public static void onRenderWorldTail(GameRenderer renderer, DeltaTracker deltaTracker, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null) {
            return;
        }
        Camera mainCamera = (Camera) Access.get(renderer, "mainCamera");
        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);
        PoseStack stack = new PoseStack();
        Quaternionf rotation = mainCamera.rotation().conjugate(new Quaternionf());
        stack.mulPose(new Matrix4f().rotation(rotation));

        // Vanilla builds the level projection as getProjectionMatrix(getFov(camera, tick, true))
        // multiplied by the hurt-cam and view-bob stack. Rebuilding it here (instead of reading
        // whatever RenderSystem holds at TAIL, which is already the 3D HUD projection used for the
        // hand) is what keeps world overlays aligned when the FOV moves: sprinting, fovEffectScale,
        // and the FOV modifier modules all land in getFov(camera, tick, true).
        PoseStack bob = new PoseStack();
        NoHurtCam noHurtCam = (NoHurtCam) Nilore.getInstance().getModuleManager().getModule(NoHurtCam.class);
        if (noHurtCam == null || !noHurtCam.isEnabled()) {
            Access.call(renderer, "bobHurt", bob, partialTick);
        }
        Access.call(renderer, "bobView", bob, partialTick);

        float fov = (Float) Access.callExact(renderer, "getFov",
                new Class<?>[]{Camera.class, float.class, boolean.class}, mainCamera, partialTick, true);
        Matrix4f levelProjection = (Matrix4f) Access.callExact(renderer, "getProjectionMatrix",
                new Class<?>[]{float.class}, fov);
        levelProjection.mul(bob.last().pose());
        tech.nilore.modules.impl.render.Render3DUtils.setLevelProjection(
                levelProjection, com.mojang.blaze3d.ProjectionType.PERSPECTIVE);

        Nilore.getInstance().getEventManager().call(
                new EventRender(deltaTracker.getGameTimeDeltaPartialTick(true), stack));
        Nilore.getInstance().getEventManager().call(new EventRenderAfterWorld());
    }

    @Inject(
            method = "getNightVisionScale",
            desc = "(Lnet/minecraft/world/entity/LivingEntity;F)F",
            at = @At(At.Type.HEAD)
    )
    public static void onGetNightVisionScale(LivingEntity entity, float partialTick, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null) {
            return;
        }
        FullBright module = (FullBright) Nilore.getInstance().getModuleManager().getModule(FullBright.class);
        if (module.isEnabled()) {
            callbackInfo.result = module.brightness.getCurrentValue();
            callbackInfo.cancel();
        }
    }

    /**
     * 2D pass. Anchored after vanilla's {@code gui.render} has queued the HUD and before
     * {@code Minecraft.getOverlay}: everything drawn here is submitted after the hotbar, chat and
     * boss bar, so it lands on top of them.
     *
     * <p>{@code GuiRenderState} batches draw commands and only flushes inside
     * {@code GuiRenderer.render}. Flushing before the event pushes vanilla's queued HUD out first,
     * flushing after it submits ours; without the pair the event's quads sit in the state until the
     * next vanilla flush and get drawn underneath the HUD that also queued itself there.</p>
     *
     * <p>The mouse coordinates come from the window scaling rather than {@code 0, 0}: widgets that
     * size themselves against the cursor read the real position.</p>
     */
    @Inject(
            method = "render",
            desc = "(Lnet/minecraft/client/DeltaTracker;Z)V",
            at = @At(
                    value = At.Type.BEFORE_INVOKE,
                    method = "net/minecraft/client/Minecraft/getOverlay",
                    desc = "()Lnet/minecraft/client/gui/screens/Overlay;"
            )
    )
    public static void onRender2D(GameRenderer renderer, DeltaTracker deltaTracker, boolean renderLevel,
                                  CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null) {
            return;
        }
        Minecraft minecraft = (Minecraft) Access.get(renderer, "minecraft");
        GuiRenderState guiRenderState = (GuiRenderState) Access.get(renderer, "guiRenderState");
        GuiRenderer guiRenderer = (GuiRenderer) Access.get(renderer, "guiRenderer");
        FogRenderer fogRenderer = (FogRenderer) Access.get(renderer, "fogRenderer");
        if (minecraft == null || guiRenderState == null || guiRenderer == null || fogRenderer == null) {
            return;
        }

        GpuBufferSlice noFog = fogRenderer.getBuffer(FogRenderer.FogMode.NONE);
        guiRenderer.render(noFog);

        int mouseX = 0;
        int mouseY = 0;
        if (minecraft.mouseHandler != null) {
            mouseX = (int) minecraft.mouseHandler.getScaledXPos(minecraft.getWindow());
            mouseY = (int) minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
        }
        GuiGraphics graphics = new GuiGraphics(minecraft, guiRenderState, mouseX, mouseY);
        PoseStack stack = new PoseStack();
        Nilore.getInstance().getEventManager().call(new EventRender2D(stack, graphics));

        if (renderLevel) {
            PostProcess postProcess = (PostProcess) Nilore.getInstance().getModuleManager().getModule(PostProcess.class);
            if (postProcess != null && postProcess.isEnabled()) {
                postProcess.applyHudPostProcess(stack);
            }
        }

        guiRenderer.render(noFog);
    }

    @Inject(method = "render", desc = "(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At(At.Type.TAIL))
    public static void onRenderTail(GameRenderer renderer, DeltaTracker deltaTracker, boolean renderLevel,
                                    CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null) {
            return;
        }
        MotionBlur module = (MotionBlur) Nilore.getInstance().getModuleManager().getModule(MotionBlur.class);
        if (module != null) {
            module.applyMotionBlur(renderLevel);
        }
    }

    @Inject(
            method = "bobHurt",
            desc = "(Lcom/mojang/blaze3d/vertex/PoseStack;F)V",
            at = @At(At.Type.HEAD)
    )
    public static void onBobHurt(GameRenderer renderer, PoseStack stack, float partialTick, CallbackInfo callbackInfo) {
        if (Nilore.getInstance() == null) {
            return;
        }
        NoHurtCam module = (NoHurtCam) Nilore.getInstance().getModuleManager().getModule(NoHurtCam.class);
        if (module.isEnabled()) {
            callbackInfo.cancel();
        }
    }
}
