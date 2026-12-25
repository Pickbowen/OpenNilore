package tech.nilore.utils.renderer;

import tech.nilore.events.api.types.EventType;
import tech.nilore.utils.TimeHelper;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

public class ShadowUtils {
   private static final Logger LOGGER = LogUtils.getLogger();
   private static final float[] DEFAULT_COLOR = {0.90F, 0.90F, 0.90F};
   private static final TimeHelper shadowTimer = new TimeHelper();
   private static Framebuffer fbo1;
   private static Framebuffer fbo2;
   private static final MaskTarget maskTarget = new MaskTarget();
   private static Shader shader;
   private static int lastWidth = -1;
   private static int lastHeight = -1;
   private static boolean unavailable = false;

   public static void onRenderAfterWorld(PoseStack stack, float fps) {
      if (unavailable || stack == null) {
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null) {
         return;
      }

      RenderTarget main = mc.getMainRenderTarget();
      int width = Math.max(1, main.width);
      int height = Math.max(1, main.height);
      int mainFramebuffer = GL.getMainTargetFramebuffer();
      if (mainFramebuffer <= 0 || !ensureResources() || !maskTarget.ensure(width, height)) {
         return;
      }

      GL.State previous = GL.captureState();
      boolean began = false;

      try {
         GL.disableScissorTest();
         GL.stencilTest(false);
         GL.colorMask(true, true, true, true);

         boolean resized = lastWidth != width || lastHeight != height;
         if (resized) {
            fbo1.resizeTo(width, height);
            fbo2.resizeTo(width, height);
            lastWidth = width;
            lastHeight = height;
         }

         boolean shouldRefreshMask = resized;
         if (!shouldRefreshMask && shadowTimer.delay((double)(1000.0F / Math.max(1.0F, fps)))) {
            shouldRefreshMask = true;
         }

         if (shouldRefreshMask) {
            shadowTimer.reset();
            maskTarget.paintMask(stack, EventType.SHADOW);
            GL.enableBlend();
            GL.defaultBlendFunc();
            GL.disableDepth();
            GL.depthMask(false);
         }

         shader.bind();
         shader.set("u_Size", (double)width, (double)height);
         shader.set("u_Texture", 0);
         shader.set("u_Apply", 0.0);
         PostProcessRenderer.beginRender(stack);
         began = true;

         if (shouldRefreshMask) {
            int maskTexture = maskTarget.glTextureId();
            if (maskTexture <= 0) {
               return;
            }

            GL.disableBlend();
            blurPass(stack, fbo1, maskTexture, 1.0F, 0.0F);
            blurPass(stack, fbo2, fbo1.texture, 0.0F, 1.0F);
            blurPass(stack, fbo1, fbo2.texture, 1.0F, 0.0F);
         }

         int maskTexture = maskTarget.glTextureId();
         if (maskTexture <= 0) {
            return;
         }

         GL.bindFramebuffer(mainFramebuffer);
         GL.viewport(0, 0, width, height);
         GL.disableDepth();
         GL.depthMask(false);
         GL.enableBlend();
         GL.defaultBlendFunc();
         GL.bindPostProcessSampler(0);
         GL.bindPostProcessSampler(1);
         shader.bind();
         shader.set("u_Size", (double)width, (double)height);
         shader.set("u_Texture", 0);
         shader.set("u_MaskTexture", 1);
         shader.set("u_Direction", 0.0, 1.0);
         shader.set("u_Apply", 1.0);
         shader.set("u_Strength", 1.0);
         shader.set("u_Color", DEFAULT_COLOR[0], DEFAULT_COLOR[1], DEFAULT_COLOR[2]);
         GL.bindTexture(fbo1.texture, 0);
         GL.bindTexture(maskTexture, 1);
         PostProcessRenderer.render(stack);
         GL.resetTextureSlot();
      } catch (Throwable throwable) {
         unavailable = true;
         LOGGER.error("HUD shadow/glow pass failed and has been disabled for this session", throwable);
      } finally {
         try {
            GL.disableBlend();
            GL.defaultBlendFunc();
            if (began) {
               PostProcessRenderer.endRender();
            }
         } catch (Throwable ignored) {
         }

         try {
            GL.restoreState(previous);
            GL.resetTextureSlot();
         } catch (Throwable ignored) {
         }
      }
   }

   private static void blurPass(PoseStack stack, Framebuffer target, int sourceTexture, float directionX, float directionY) {
      target.bind();
      target.setViewport();
      shader.bind();
      shader.set("u_Size", (double)target.width, (double)target.height);
      shader.set("u_Texture", 0);
      shader.set("u_Apply", 0.0);
      GL.bindTexture(sourceTexture, 0);
      shader.set("u_Direction", (double)directionX, (double)directionY);
      PostProcessRenderer.render(stack);
   }

   private static boolean ensureResources() {
      if (shader != null) {
         return true;
      }

      try {
         shader = new Shader("shadow.vert", "shadow.frag");
         fbo1 = new Framebuffer();
         fbo2 = new Framebuffer();
         PostProcessRenderer.init();
         return true;
      } catch (Throwable throwable) {
         shader = null;
         unavailable = true;
         LOGGER.error("Could not initialise the shadow shaders; effect disabled", throwable);
         return false;
      }
   }
}
