package tech.nilore.visuals;

import java.nio.ByteBuffer;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL33C.*;

/** A single, non-nested scope on the render thread. Restore actual GL state, including bindings
 * cached by Blaze3D, even when shader creation or a framebuffer resize fails. */
final class WorldPassState {
    private final int[] textures = new int[8], samplers = new int[8], viewport = new int[4];
    private final ByteBuffer colorMask = BufferUtils.createByteBuffer(4);
    private boolean blend, depth, writeDepth, cull, scissor, stencil, srgb;
    private int draw, read, shader, active, vao, buffer, depthFunc, rgbSrc, rgbDst, alphaSrc, alphaDst;
    private int eqRgb, eqAlpha;

    void capture() {
        draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        glGetIntegerv(GL_VIEWPORT, viewport);
        glGetBooleanv(GL_COLOR_WRITEMASK, colorMask);
        blend = glIsEnabled(GL_BLEND);
        depth = glIsEnabled(GL_DEPTH_TEST);
        writeDepth = glGetBoolean(GL_DEPTH_WRITEMASK);
        depthFunc = glGetInteger(GL_DEPTH_FUNC);
        cull = glIsEnabled(GL_CULL_FACE);
        scissor = glIsEnabled(GL_SCISSOR_TEST);
        stencil = glIsEnabled(GL_STENCIL_TEST);
        srgb = glIsEnabled(GL_FRAMEBUFFER_SRGB);
        rgbSrc = glGetInteger(GL_BLEND_SRC_RGB);
        rgbDst = glGetInteger(GL_BLEND_DST_RGB);
        alphaSrc = glGetInteger(GL_BLEND_SRC_ALPHA);
        alphaDst = glGetInteger(GL_BLEND_DST_ALPHA);
        eqRgb = glGetInteger(GL_BLEND_EQUATION_RGB);
        eqAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        shader = glGetInteger(GL_CURRENT_PROGRAM);
        vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        buffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        active = glGetInteger(GL_ACTIVE_TEXTURE);
        for (int i = 0; i < textures.length; ++i) {
            glActiveTexture(GL_TEXTURE0 + i);
            textures[i] = glGetInteger(GL_TEXTURE_BINDING_2D);
            samplers[i] = glGetIntegeri(GL_SAMPLER_BINDING, i);
        }
        glActiveTexture(active);
    }

    void restore() {
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        glColorMask(colorMask.get(0) != 0, colorMask.get(1) != 0, colorMask.get(2) != 0, colorMask.get(3) != 0);
        glUseProgram(shader);
        glBindVertexArray(vao); // Element buffer binding belongs to this VAO.
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        for (int i = 0; i < textures.length; ++i) {
            glActiveTexture(GL_TEXTURE0 + i);
            glBindTexture(GL_TEXTURE_2D, textures[i]);
            glBindSampler(i, samplers[i]);
        }
        glActiveTexture(active);
        glDepthMask(writeDepth);
        glDepthFunc(depthFunc);
        glBlendFuncSeparate(rgbSrc, rgbDst, alphaSrc, alphaDst);
        glBlendEquationSeparate(eqRgb, eqAlpha);
        set(GL_DEPTH_TEST, depth);
        set(GL_BLEND, blend);
        set(GL_CULL_FACE, cull);
        set(GL_SCISSOR_TEST, scissor);
        set(GL_STENCIL_TEST, stencil);
        set(GL_FRAMEBUFFER_SRGB, srgb);
    }

    private static void set(int flag, boolean enabled) {
        if (enabled) glEnable(flag);
        else glDisable(flag);
    }
}
