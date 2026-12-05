package tech.nilore.visuals;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.dimension.DimensionType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL45C;
import tech.nilore.utils.renderer.GL;
import static org.lwjgl.opengl.GL33C.*;

public final class WorldVisuals {
    private static final Matrix4f vp = new Matrix4f(), inverse = new Matrix4f();
    private static final WorldPassState state = new WorldPassState();
    private static ClientLevel world;
    private static float wet, lastWet, dryingStep;
    private static int skyColor;
    private static boolean failed;
    private static int lastFrame = Integer.MIN_VALUE;
    private static boolean installed;

    private WorldVisuals() {}

    /**
     * Registers the tick and sky listeners once.
     *
     * <p>Called from the client constructor because the DLL route never reaches the mod-loader
     * setup; the mod route calls the same method, and the flag keeps it to a single registration.</p>
     */
    public static void install() {
        if (installed) return;
        installed = true;
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.register(WorldVisuals.class);
        // The aurora is drawn from the vanilla sky stage; the DLL path never runs NiloreClientSetup,
        // so both startup routes register the class here. The flag keeps it to a single registration.
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.register(WorldSurfaceEffects.class);
    }

    /**
     * Claims the visual pass for the current frame.
     *
     * <p>Both the Mixin and the bytecode patch inject at the same point: on the mod path both are
     * installed, so without a claim the effects would be drawn twice per frame. The client frame
     * counter identifies the frame; when it cannot be read the pass is simply allowed.</p>
     */
    public static boolean beginFrame() {
        try {
            int frame = (int) tech.nilore.asm.patch.access.Access.get(Minecraft.getInstance(), "frames");
            if (frame == lastFrame) return false;
            lastFrame = frame;
            return true;
        } catch (Throwable unreadable) {
            return true;
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (world != mc.level || !VisualConfig.enabled) {
            if (world != null) {
                WorldSurfaceEffects.resetWorld();
                AmbientMotes.reset();
                EntityRibbons.reset();
                HandOrbit.reset();
            }
            world = VisualConfig.enabled ? mc.level : null;
            wet = lastWet = world == null ? 0 : world.getRainLevel(1f);
            skyColor = 0;
        }
        if (world == null || mc.isPaused()) return;
        lastWet = wet;
        float rain = world.getRainLevel(1f);
        // Latch the starting film thickness when precipitation recedes. A light shower
        // then dries over the same 100 ticks as a downpour, including abrupt weather changes.
        if (rain >= wet) {
            wet = rain;
            dryingStep = rain / 100f;
        } else {
            wet = Math.max(rain, wet - dryingStep);
        }
        AmbientMotes.tick();
        EntityRibbons.tick();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void extractSky(ExtractLevelRenderStateEvent event) {
        var sky = event.getRenderState().skyRenderState;
        skyColor = sky == null || sky.skybox == DimensionType.Skybox.NONE ? 0 : sky.skyColor;
    }

    public static void render(Matrix4f view, Matrix4f projection, Camera camera, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (failed || !VisualConfig.enabled || mc.level == null || world != mc.level) return;
        if (!VisualConfig.particlesEnabled && !VisualConfig.trailsEnabled
                && !VisualConfig.entityLightsEnabled
                && (!VisualConfig.wetGroundEnabled || wet <= 0 && lastWet <= 0)) return;
        var target = mc.getMainRenderTarget();
        if (target.width <= 0 || target.height <= 0 || GL.asGlTexture(target.getDepthTexture()) == null) return;
        vp.set(projection).mul(view);
        vp.invert(inverse);
        Vec3 eye = camera.position();
        state.capture();
        try {
            int framebuffer = GL.getMainTargetFramebuffer();
            if (framebuffer == 0) return;
            glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
            glViewport(0, 0, target.width, target.height);
            glActiveTexture(GL_TEXTURE0);
            glDisable(GL_SCISSOR_TEST);
            glDisable(GL_STENCIL_TEST);
            glDisable(GL_CULL_FACE);
            glDepthMask(false);
            glColorMask(true, true, true, true);
            var caps = org.lwjgl.opengl.GL.getCapabilities();
            boolean zeroToOne = (caps.OpenGL45 || caps.GL_ARB_clip_control)
                    && glGetInteger(GL45C.GL_CLIP_DEPTH_MODE) == GL45C.GL_ZERO_TO_ONE;
            WorldSurfaceEffects.render(vp, inverse, eye, partialTick,
                    lastWet + (wet - lastWet) * partialTick, skyColor, zeroToOne);
            glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
            glViewport(0, 0, target.width, target.height);
            glEnable(GL_DEPTH_TEST);
            glDepthFunc(GL_LEQUAL);
            glDepthMask(false);
            glDisable(GL_CULL_FACE);
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE, GL_ZERO, GL_ONE);
            AmbientMotes.render(vp, eye, partialTick);
            EntityRibbons.render(vp, eye, partialTick);
        } catch (RuntimeException ex) {
            failed = true;
            LogUtils.getLogger().error("World effects paused until resource reload", ex);
        } finally {
            state.restore();
        }
    }

    /** Invoked on the render thread by LevelRenderer's initial and subsequent resource reloads. */
    public static void reload() {
        WorldSurfaceEffects.close();
        EntityRibbons.close();
        HandOrbit.close();
        failed = false;
        AmbientMotes.initTexture();
        RainTexture.register();
    }

    public static void close() {
        WorldSurfaceEffects.close();
        EntityRibbons.close();
        AmbientMotes.close();
        HandOrbit.close();
        RainTexture.release();
        world = null;
    }
}
