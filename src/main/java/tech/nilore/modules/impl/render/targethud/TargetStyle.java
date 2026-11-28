package tech.nilore.modules.impl.render.targethud;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import tech.nilore.events.impl.EventRender2D;

public abstract class TargetStyle {
   protected static final Minecraft mc = Minecraft.getInstance();
   protected static final float FONT_BASE = 32.0F;
   private static final List<TargetStyle> REGISTRY = new ArrayList<>();
   private static float blurX;
   private static float blurY;
   private static float blurWidth;
   private static float blurHeight;
   private static float blurRadius;
   private final String name;

   protected TargetStyle(String name) {
      this.name = name;
   }

   public String getName() {
      return this.name;
   }

   public abstract void render(EventRender2D event, LivingEntity target, SmoothTimer healthAnim, SmoothTimer healthLagAnim, float healthPct, float x, float y);

   public static void initStyles() {
      if (!REGISTRY.isEmpty()) {
         return;
      }

      REGISTRY.add(new ExhibitionTargetStyle());
      REGISTRY.add(new NavenTargetStyle());
      REGISTRY.add(new SimpleTargetStyle());
   }

   public static TargetStyle getByName(String name) {
      if (name == null) {
         return null;
      }

      for (TargetStyle style : REGISTRY) {
         if (style.name.equals(name)) {
            return style;
         }
      }

      return null;
   }

   protected static float fontScale(float pixels) {
      return pixels / FONT_BASE;
   }

   protected static Color withAlpha(Color color, float fade) {
      int alpha = Math.max(0, Math.min(255, (int)((float)color.getAlpha() * fade)));
      return new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha);
   }

   protected static Color tint(Color color, float fade) {
      int alpha = Math.max(0, Math.min(255, (int)(255.0F * fade)));
      return new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha);
   }

   protected static void setBlurBounds(float x, float y, float width, float height, float radius) {
      blurX = x;
      blurY = y;
      blurWidth = width;
      blurHeight = height;
      blurRadius = radius;
   }

   public static float[] getBlurBounds() {
      return new float[]{blurX, blurY, blurWidth, blurHeight, blurRadius};
   }

   public static void clearBlurBounds() {
      blurWidth = 0.0F;
      blurHeight = 0.0F;
   }
}
