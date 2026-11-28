package tech.nilore.modules.impl.render.targethud;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import tech.nilore.modules.impl.render.watermark.RoundedSkinRenderState;

public final class HeadRenderer {
   private static final float FACE_SIZE = 8.0F;
   private static final float TEXTURE_SIZE = 64.0F;
   private static final float FEATHER = 0.35F;

   private HeadRenderer() {
   }

   public static void drawHead(GuiGraphics guiGraphics, AbstractClientPlayer player, float x, float y, float size, float alpha, float radius, int cornerColor) {
      if (guiGraphics == null || player == null || size <= 0.0F || alpha <= 0.01F) {
         return;
      }

      Identifier texture = player.getSkin().body().texturePath();
      if (texture == null) {
         return;
      }

      AbstractTexture skin = net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(texture);
      float guiScale = (float)net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale();
      float feather = Mth.clamp(FEATHER / Math.max(0.25F, guiScale), 0.08F, FEATHER);
      guiGraphics.submitGuiElementRenderState(
         new RoundedSkinRenderState(guiGraphics, skin, x, y, size, Math.min(radius, size * 0.5F), feather, 8.0F, 8.0F, FACE_SIZE, TEXTURE_SIZE, alpha, true)
      );
   }
}
