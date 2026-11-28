package tech.nilore.modules.impl.render.targethud;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix3x2fStack;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.utils.RenderUtils;

public class ExhibitionTargetStyle extends TargetStyle {
   private static final float WIDTH = 120.0F;
   private static final float HEIGHT = 45.0F;
   private static final float AVATAR_SIZE = 38.0F;
   private static final float AVATAR_X = 2.5F;
   private static final int COLOR_BG = 0xFF0A0A0A;
   private static final int COLOR_BORDER = 0xFF282828;
   private static final int COLOR_BAR_BG = 0xFF282828;
   private static final int COLOR_BAR_DIVIDER = 0xFF0A0A0A;
   private static final float BAR_SEGMENT = 4.0F;
   private static final float BAR_DIVIDER = 1.0F;

   public ExhibitionTargetStyle() {
      super("Exhibition");
   }

   @Override
   public void render(EventRender2D event, LivingEntity target, SmoothTimer healthAnim, SmoothTimer healthLagAnim, float healthPct, float x, float y) {
      if (target == null) {
         return;
      }

      GuiGraphics guiGraphics = event.getGuiGraphics();
      float infoX = x + AVATAR_X + AVATAR_SIZE + 2.0F;
      float infoWidth = WIDTH - (infoX - x) - 5.0F;
      float nameY = y + 5.0F;
      float infoY = nameY + 9.0F + 2.0F;
      float barY = infoY + 8.0F;
      float barHeight = 5.0F;

      RenderUtils.drawRoundedRect(guiGraphics, x, y, WIDTH, HEIGHT, 0.0F, COLOR_BG);
      RenderUtils.drawRoundedRect(guiGraphics, x, y, WIDTH, 1.0F, 0.0F, COLOR_BORDER);
      RenderUtils.drawRoundedRect(guiGraphics, x, y + HEIGHT - 1.0F, WIDTH, 1.0F, 0.0F, COLOR_BORDER);
      RenderUtils.drawRoundedRect(guiGraphics, x, y, 1.0F, HEIGHT, 0.0F, COLOR_BORDER);
      RenderUtils.drawRoundedRect(guiGraphics, x + WIDTH - 1.0F, y, 1.0F, HEIGHT, 0.0F, COLOR_BORDER);

      if (target instanceof AbstractClientPlayer player) {
         HeadRenderer.drawHead(guiGraphics, player, x + AVATAR_X, y + (HEIGHT - AVATAR_SIZE) / 2.0F, AVATAR_SIZE, 1.0F, 0.0F, COLOR_BG);
      }

      RenderUtils.drawRoundedRect(guiGraphics, infoX, barY, infoWidth, barHeight, 0.0F, COLOR_BAR_BG);
      float ratio = Mth.clamp(healthAnim.getValueF(), 0.0F, 1.0F);
      int barColor = ratio > 2.0F / 3.0F ? 0xFF00B400 : (ratio > 1.0F / 3.0F ? 0xFFFFFF00 : 0xFFFF0000);
      float fill = infoWidth * ratio;
      if (fill > 0.0F) {
         RenderUtils.drawRoundedRect(guiGraphics, infoX, barY, fill, barHeight, 0.0F, barColor);
      }

      float cursor = infoX + BAR_SEGMENT;
      while (cursor < infoX + infoWidth) {
         RenderUtils.drawRoundedRect(guiGraphics, cursor, barY, BAR_DIVIDER, barHeight, 0.0F, COLOR_BAR_DIVIDER);
         cursor += BAR_SEGMENT + BAR_DIVIDER;
      }

      guiGraphics.drawString(mc.font, target.getName().getString(), (int)infoX, (int)nameY, 0xFFFFFFFF);
      String infoText = "HP: " + String.format("%.1f", target.getHealth()) + " | Dist: " + String.format("%.1f", this.getDistance(target));
      Matrix3x2fStack pose = guiGraphics.pose();
      pose.pushMatrix();
      pose.translate(infoX, infoY);
      pose.scale(0.8F, 0.8F);
      guiGraphics.drawString(mc.font, infoText, 0, 0, 0xFFFFFFFF);
      pose.popMatrix();
   }

   private double getDistance(LivingEntity target) {
      return mc.player != null ? mc.player.distanceTo(target) : 0.0;
   }
}
