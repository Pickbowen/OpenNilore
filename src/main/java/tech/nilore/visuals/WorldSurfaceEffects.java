package tech.nilore.visuals;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import java.nio.FloatBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import tech.nilore.utils.renderer.GL;
import static org.lwjgl.opengl.GL33C.*;

/** World-only color post process. The caller owns frame GL state and supplies the actual world matrices. */
public final class WorldSurfaceEffects {
    private static final String VERTEX = "surface_fullscreen.vert";
    private static final WetSurfaceMap surface = new WetSurfaceMap();
    private static final Target wetTarget = new Target(GL_RGBA16F, GL_RGBA);
    private static final Target lightTarget = new Target(GL_RGBA16F, GL_RGBA);
    private static final FloatBuffer matrix = BufferUtils.createFloatBuffer(16);
    private static final Matrix4f skyInverse = new Matrix4f();
    private static final WorldPassState skyState = new WorldPassState();
    private static FxProgram wet, light, aurora;
    private static float skyPartialTick, skyClock, auroraStrength, sunX, sunY;
    private static int sunsetColor;
    private static boolean hasSkyPass, skyFailed;
    private static int vao, nearest, linear;

    private WorldSurfaceEffects() {}

    /** Computes the sky matrices before the level render; the aurora itself draws at the vanilla sky stage. */
    public static void prepareSky(Matrix4f view, Matrix4f projection, float partialTick) {
        hasSkyPass = false;
        auroraStrength = 0f;
        sunsetColor = 0;
        sunX = 0f;
        sunY = 1f;
        skyPartialTick = partialTick;
        if (VisualConfig.auroraEnabled && !skyFailed) skyInverse.set(projection).mul(view).invert();
    }

    /**
     * Renders the aurora at the vanilla sky stage so terrain and clouds occlude it, exactly as in the
     * standalone mod. Rain does not suppress it: vanilla zeroes star brightness in rain, so twilight is
     * derived from solar elevation instead and rain only attenuates the curtains.
     */
    @SubscribeEvent
    public static void afterSky(RenderLevelStageEvent.AfterSky event) {
        var state = event.getLevelRenderState();
        var sky = state.skyRenderState;
        if (sky.skybox != DimensionType.Skybox.OVERWORLD || state.customSkyboxRenderer != null) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        var eye = mc.gameRenderer.getMainCamera();
        if (level == null || !level.dimensionType().hasSkyLight() || eye.getFluidInCamera() != FogType.NONE) return;
        hasSkyPass = true;
        sunX = -(float) Math.sin(sky.sunAngle);
        sunY = (float) Math.cos(sky.sunAngle);
        sunsetColor = sky.sunriseAndSunsetColor;
        if (!VisualConfig.auroraEnabled || skyFailed) return;
        float night = Math.clamp((-sunY - 0.08f) / 0.42f, 0f, 1f);
        night = night * night * (3f - 2f * night);
        float exposure = level.getBrightness(LightLayer.SKY, eye.blockPosition()) / 15f;
        auroraStrength = night * exposure * (0.40f + 0.60f * sky.rainBrightness);
        if (auroraStrength <= 0.001f) return;
        skyClock = (float) (((level.getGameTime() & 65535L) + skyPartialTick) * (2.0 * Math.PI / 65536.0));
        var main = mc.getMainRenderTarget();
        if (main.width <= 0 || main.height <= 0) return;
        skyState.capture();
        try {
            int framebuffer = GL.getMainTargetFramebuffer();
            if (framebuffer == 0) {
                auroraStrength = 0f;
                return;
            }
            if (aurora == null) aurora = new FxProgram(VERTEX, "aurora.frag");
            if (vao == 0) vao = glGenVertexArrays();
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            glViewport(0, 0, main.width, main.height);
            glDisable(GL_SCISSOR_TEST);
            glDisable(GL_STENCIL_TEST);
            glDisable(GL_DEPTH_TEST);
            glDisable(GL_CULL_FACE);
            glDepthMask(false);
            glColorMask(true, true, true, false);
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);
            glBlendFunc(GL_ONE, GL_ONE);
            glBindVertexArray(vao);
            aurora.bind();
            matrix(aurora, "invVP", skyInverse);
            glUniform2f(aurora.uniform("viewportSize"), main.width, main.height);
            glUniform1f(aurora.uniform("auroraStrength"), auroraStrength);
            glUniform1f(aurora.uniform("skyClock"), skyClock);
            draw();
        } catch (RuntimeException ex) {
            skyFailed = true;
            auroraStrength = 0f;
            com.mojang.logging.LogUtils.getLogger().error("WorldFX aurora paused until resource reload", ex);
        } finally {
            skyState.restore();
        }
    }

    public static void render(Matrix4f viewProjection, Matrix4f inverseViewProjection, Vec3 camera,
                              float partialTick, float wetness, int skyColor, boolean zeroToOne) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        boolean drawWet = VisualConfig.wetGroundEnabled && wetness > 0.001f;
        // Collected here so the lights follow the same tickDelta as the entity models drawn this frame.
        boolean drawLight = level != null && EntityLights.collect(camera, partialTick) > 0;
        if (level == null || (!drawWet && !drawLight)) return;
        RenderTarget main = mc.getMainRenderTarget();
        int width = main.width, height = main.height;
        GlTexture depth = GL.asGlTexture(main.getDepthTexture());
        int scene = GL.getMainTargetColorTexture();
        if (width <= 0 || height <= 0 || scene <= 0 || depth == null) return;
        int original = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        try {
            if (vao == 0) vao = glGenVertexArrays();
            if (nearest == 0) nearest = sampler(GL_NEAREST);
            if (linear == 0) linear = sampler(GL_LINEAR);
            glBindVertexArray(vao);
            glDisable(GL_SCISSOR_TEST);
            glDisable(GL_BLEND);
            glDisable(GL_CULL_FACE);
            glDisable(GL_DEPTH_TEST);
            glDisable(GL_STENCIL_TEST);
            glDepthMask(false);
            glColorMask(true, true, true, true);
            glActiveTexture(GL_TEXTURE0);
            // Host code can leave a PBO or a strided pixel store active. Scope CPU texture uploads
            // locally, even when allocation fails. Draw-only frames need no pixel-store queries.
            int coverage;
            boolean uploading = drawLight && !lightTarget.fits(width, height) ||
                    drawWet && (surface.needsUpdate(level, camera) || !wetTarget.fits(width, height));
            try (Unpack ignored = uploading ? new Unpack() : null) {
                if (drawLight) lightTarget.ensure(width, height);
                if (drawWet) wetTarget.ensure(width, height);
                coverage = drawWet ? surface.update(level, camera) : 0;
            }
            texture(1, depth.glId(), nearest);
            Target output = lightTarget;
            if (drawLight) {
                if (light == null) light = new FxProgram(VERTEX, "entity_light.frag");
                lightTarget.begin();
                light.bind();
                depthUniforms(light, inverseViewProjection, zeroToOne);
                matrix(light, "vp", viewProjection);
                glUniform1i(light.uniform("scene"), 0);
                EntityLights.bind(light);
                texture(0, scene, nearest);
                draw();
                scene = lightTarget.texture;
            }
            if (drawWet) {
                if (wet == null) wet = new FxProgram(VERTEX, "wet_terrain.frag");
                wetTarget.begin();
                wet.bind();
                depthUniforms(wet, inverseViewProjection, zeroToOne);
                matrix(wet, "vp", viewProjection);
                positionPhase(wet, camera);
                surface.bindMapping(wet, camera);
                glUniform1i(wet.uniform("scene"), 0);
                glUniform1i(wet.uniform("surfaceMap"), 2);
                glUniform1f(wet.uniform("wetness"), Math.min(1f, wetness));
                glUniform1f(wet.uniform("rain"), level.getRainLevel(partialTick));
                glUniform1f(wet.uniform("rainClock"), (level.getGameTime() & 65535L) + partialTick);
                EntityLights.bind(wet);
                glUniform1f(wet.uniform("auroraStrength"), auroraStrength);
                glUniform1f(wet.uniform("skyClock"), skyClock);
                glUniform3f(wet.uniform("sunDirection"), sunX, sunY, 0f);
                glUniform4f(wet.uniform("sunset"), ((sunsetColor >>> 16) & 255)/255f, ((sunsetColor >>> 8) & 255)/255f, (sunsetColor & 255)/255f, (sunsetColor >>> 24)/255f);
                glUniform3f(wet.uniform("sky"), ((skyColor >> 16) & 255) / 255f,
                        ((skyColor >> 8) & 255) / 255f, (skyColor & 255) / 255f);
                texture(0, scene, linear);
                texture(2, coverage, nearest);
                draw();
                scene = wetTarget.texture;
                output = wetTarget;
            }
            glBindFramebuffer(GL_READ_FRAMEBUFFER, output.fbo);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, original);
            glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
        } finally {
            glBindFramebuffer(GL_FRAMEBUFFER, original);
        }
    }

    private static void draw() {
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    private static void texture(int slot, int id, int sampler) {
        glActiveTexture(GL_TEXTURE0 + slot);
        glBindTexture(GL_TEXTURE_2D, id);
        glBindSampler(slot, sampler);
    }

    private static int sampler(int filter) {
        int id = glGenSamplers();
        glSamplerParameteri(id, GL_TEXTURE_MIN_FILTER, filter);
        glSamplerParameteri(id, GL_TEXTURE_MAG_FILTER, filter);
        glSamplerParameteri(id, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glSamplerParameteri(id, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        return id;
    }

    private static void depthUniforms(FxProgram program, Matrix4f inverse, boolean zeroToOne) {
        matrix(program, "invVP", inverse);
        glUniform1i(program.uniform("depthMap"), 1);
        glUniform1i(program.uniform("zeroToOne"), zeroToOne ? 1 : 0);
    }

    private static void matrix(FxProgram program, String name, Matrix4f value) {
        value.get(matrix);
        glUniformMatrix4fv(program.uniform(name), false, matrix);
    }

    private static void positionPhase(FxProgram program, Vec3 camera) {
        double x = camera.x - Math.floor(camera.x / 4096.0) * 4096.0;
        double z = camera.z - Math.floor(camera.z / 4096.0) * 4096.0;
        glUniform3f(program.uniform("cameraPhase"), (float) x, (float) camera.y, (float) z);
    }

    /** Release references on disconnect, dimension change or master switch-off, even in dry weather. */
    public static void resetWorld() {
        surface.clearWorld();
    }

    public static void close() {
        surface.close();
        lightTarget.close();
        wetTarget.close();
        if (vao != 0) glDeleteVertexArrays(vao);
        if (nearest != 0) glDeleteSamplers(nearest);
        if (linear != 0) glDeleteSamplers(linear);
        vao = nearest = linear = 0;
        if (light != null) light.close();
        if (wet != null) wet.close();
        if (aurora != null) aurora.close();
        wet = light = aurora = null;
        skyFailed = hasSkyPass = false;
        auroraStrength = 0f;
    }

    private static final class Target {
        final int internalFormat, format;
        int width, height, fbo, texture;
        Target(int internalFormat, int format) {
            this.internalFormat = internalFormat;
            this.format = format;
        }
        boolean fits(int w, int h) { return fbo != 0 && width == w && height == h; }
        void ensure(int w, int h) {
            if (fits(w, h)) return;
            close();
            texture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexImage2D(GL_TEXTURE_2D, 0, internalFormat, w, h, 0, format, GL_HALF_FLOAT, 0L);
            fbo = glGenFramebuffers();
            glBindFramebuffer(GL_FRAMEBUFFER, fbo);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
            if (status != GL_FRAMEBUFFER_COMPLETE) {
                close();
                throw new IllegalStateException("World effects framebuffer incomplete: 0x" + Integer.toHexString(status));
            }
            width = w;
            height = h;
        }
        void begin() {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fbo);
            glViewport(0, 0, width, height);
        }
        void close() {
            if (fbo != 0) glDeleteFramebuffers(fbo);
            if (texture != 0) glDeleteTextures(texture);
            fbo = texture = width = height = 0;
        }
    }

    private static final class Unpack implements AutoCloseable {
        final int buffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        final int length = glGetInteger(GL_UNPACK_ROW_LENGTH), rows = glGetInteger(GL_UNPACK_SKIP_ROWS);
        final int pixels = glGetInteger(GL_UNPACK_SKIP_PIXELS), swap = glGetInteger(GL_UNPACK_SWAP_BYTES);
        Unpack() {
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            glPixelStorei(GL_UNPACK_SWAP_BYTES, 0);
        }
        @Override public void close() {
            glPixelStorei(GL_UNPACK_SWAP_BYTES, swap);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, pixels);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, rows);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, length);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, buffer);
        }
    }
}
