package tech.nilore.visuals;

import com.mojang.blaze3d.opengl.GlDevice;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.utils.renderer.GL;
import static org.lwjgl.opengl.GL33C.*;

/**
 * First-person hand glow and contour gradient for the injection path, the counterpart of the
 * WorldFX {@code HandContours} renderer.
 *
 * <p>There is no mod resource pack and no managed {@code RenderPipeline} shader resolution on this
 * path, so the two passes are reproduced with raw OpenGL: pass 1 blurs the freshly cleared hand
 * depth horizontally into a private RED8 target, pass 2 resolves that mask vertically, derives the
 * contour gradient from the same hand depth and blends additively onto the main colour target. Both
 * passes use a colour-only framebuffer, so the hand depth can be sampled without framebuffer
 * feedback. Render thread only.</p>
 */
public final class HandContours {
    private static final WorldPassState state = new WorldPassState();
    private static FxProgram maskProgram, glowProgram;
    private static int vao, nearest;
    private static int maskTexture, maskFbo, maskWidth, maskHeight;
    private static int glowFbo, glowWidth, glowHeight, glowColor;

    private HandContours() {}

    /** Called immediately after {@code ItemInHandRenderer.renderHandsWithItems} returns. */
    public static void draw() {
        if (!VisualConfig.handContoursEnabled) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getCameraEntity() != mc.player || mc.player.isScoping()) return;
        RenderTarget target = mc.getMainRenderTarget();
        int width = target.width, height = target.height;
        if (width <= 0 || height <= 0) return;
        GlTexture depth = GL.asGlTexture(target.getDepthTexture());
        int color = GL.getMainTargetColorTexture();
        if (depth == null || color <= 0) return;

        state.capture();
        try {
            ensureMask(width, height);
            ensureGlow(width, height, color);
            if (maskProgram == null) init();
            glDisable(GL_SCISSOR_TEST);
            glDisable(GL_STENCIL_TEST);
            glDisable(GL_CULL_FACE);
            glDisable(GL_DEPTH_TEST);
            glDepthMask(false);
            glBindVertexArray(vao);

            // Pass 1: horizontal Gaussian over the hand silhouette into the private mask target.
            // The fragment shader writes every pixel, so the target needs no clear.
            glBindFramebuffer(GL_FRAMEBUFFER, maskFbo);
            glViewport(0, 0, width, height);
            glDisable(GL_BLEND);
            glColorMask(true, true, true, true);
            maskProgram.bind();
            glUniform1i(maskProgram.uniform("HandDepth"), 0);
            texture(0, depth.glId());
            glDrawArrays(GL_TRIANGLES, 0, 3);

            // Pass 2: the vertical resolve of that mask plus the contour gradient, on top of the main
            // colour target. ONE_MINUS_DST_COLOR, ONE is the WorldFX GLOW blend; only RGB is written
            // because the frame's colour already exists and only that colour is meant to change.
            glBindFramebuffer(GL_FRAMEBUFFER, glowFbo);
            glViewport(0, 0, width, height);
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);
            glBlendFuncSeparate(GL_ONE_MINUS_DST_COLOR, GL_ONE, GL_ONE_MINUS_DST_COLOR, GL_ONE);
            glColorMask(true, true, true, false);
            glowProgram.bind();
            glUniform1i(glowProgram.uniform("HandDepth"), 0);
            glUniform1i(glowProgram.uniform("SoftMask"), 1);
            texture(0, depth.glId());
            texture(1, maskTexture);
            glDrawArrays(GL_TRIANGLES, 0, 3);
        } finally {
            // Puts every cached GL state back to the value it had on entry, so Blaze3D's own caches
            // still describe reality even when an allocation above threw.
            state.restore();
            invalidateEncoderCaches();
        }
    }

    /**
     * Forces the command encoder to re-apply the next pass's program and pipeline state.
     *
     * <p>The raw calls above changed state the encoder tracks separately from GL. Restoring the GL
     * state keeps them logically consistent; this reset covers the case where a later vanilla pass
     * takes a "nothing changed" shortcut. Development builds wrap the device in NeoForge's
     * validation layer, so the real device is queried instead of the wrapper.</p>
     */
    private static void invalidateEncoderCaches() {
        GL.invalidateRenderCommandEncoderCache();
        var device = GL.realDevice(RenderSystem.getDevice());
        if (device instanceof GlDevice) {
            var encoder = device.createCommandEncoder();
            // Both caches live on the real GlCommandEncoder; the validation wrapper (development
            // builds) has neither field, which is why the real device is used here.
            Access.set(encoder, "lastPipeline", null);
            Access.set(encoder, "lastProgram", null);
        }
    }

    private static void texture(int slot, int id) {
        glActiveTexture(GL_TEXTURE0 + slot);
        glBindTexture(GL_TEXTURE_2D, id);
        glBindSampler(slot, nearest);
    }

    private static void ensureMask(int width, int height) {
        if (maskFbo != 0 && maskWidth == width && maskHeight == height) return;
        releaseMask();
        // Host code can leave a pixel unpack buffer or a strided unpack store active. The texture
        // has no source data, but an active PBO would turn the null offset into a buffer read.
        int unpackBuffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        int rowLength = glGetInteger(GL_UNPACK_ROW_LENGTH);
        int skipRows = glGetInteger(GL_UNPACK_SKIP_ROWS);
        int skipPixels = glGetInteger(GL_UNPACK_SKIP_PIXELS);
        int swapBytes = glGetInteger(GL_UNPACK_SWAP_BYTES);
        int alignment = glGetInteger(GL_UNPACK_ALIGNMENT);
        try {
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            glPixelStorei(GL_UNPACK_SWAP_BYTES, 0);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glActiveTexture(GL_TEXTURE0);
            maskTexture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, maskTexture);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            // RED8: one byte of coverage is all the mask carries.
            glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, width, height, 0, GL_RED, GL_UNSIGNED_BYTE, 0L);
        } finally {
            glPixelStorei(GL_UNPACK_ALIGNMENT, alignment);
            glPixelStorei(GL_UNPACK_SWAP_BYTES, swapBytes);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, skipPixels);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, skipRows);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, rowLength);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
        }
        maskFbo = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, maskFbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, maskTexture, 0);
        int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
        if (status != GL_FRAMEBUFFER_COMPLETE) {
            releaseMask();
            throw new IllegalStateException("Hand contour mask framebuffer incomplete: 0x"
                    + Integer.toHexString(status));
        }
        maskWidth = width;
        maskHeight = height;
    }

    /**
     * Colour-only attachment holding the main target's colour texture. Binding the main framebuffer
     * itself would also attach its depth texture, and sampling that while it is attached is a
     * feedback loop; the WorldFX render pass binds the colour view only and this mirrors it.
     */
    private static void ensureGlow(int width, int height, int colorId) {
        if (glowFbo != 0 && glowWidth == width && glowHeight == height && glowColor == colorId) return;
        releaseGlow();
        glowFbo = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, glowFbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, colorId, 0);
        int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
        if (status != GL_FRAMEBUFFER_COMPLETE) {
            releaseGlow();
            throw new IllegalStateException("Hand contour glow framebuffer incomplete: 0x"
                    + Integer.toHexString(status));
        }
        glowWidth = width;
        glowHeight = height;
        glowColor = colorId;
    }

    private static void init() {
        try {
            maskProgram = new FxProgram("hand_contours.vert", "hand_contour_mask.frag");
            glowProgram = new FxProgram("hand_contours.vert", "hand_contours.frag");
            vao = glGenVertexArrays(); // Corners derive from gl_VertexID, so the VAO needs no buffers.
            nearest = glGenSamplers();
            glSamplerParameteri(nearest, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glSamplerParameteri(nearest, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glSamplerParameteri(nearest, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glSamplerParameteri(nearest, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    private static void releaseMask() {
        if (maskFbo != 0) glDeleteFramebuffers(maskFbo);
        if (maskTexture != 0) glDeleteTextures(maskTexture);
        maskFbo = maskTexture = maskWidth = maskHeight = 0;
    }

    private static void releaseGlow() {
        if (glowFbo != 0) glDeleteFramebuffers(glowFbo);
        glowFbo = glowWidth = glowHeight = glowColor = 0;
    }

    /** Call on the render thread during resource reload and shutdown. */
    public static void close() {
        if (maskProgram != null) maskProgram.close();
        if (glowProgram != null) glowProgram.close();
        if (vao != 0) glDeleteVertexArrays(vao);
        if (nearest != 0) glDeleteSamplers(nearest);
        maskProgram = glowProgram = null;
        vao = nearest = 0;
        releaseMask();
        releaseGlow();
    }
}