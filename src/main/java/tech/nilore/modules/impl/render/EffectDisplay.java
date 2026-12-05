package tech.nilore.modules.impl.render;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.events.impl.EventShader;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.RenderUtils;
import tech.nilore.modules.impl.render.watermark.WmDraw;
import tech.nilore.utils.SmoothAnimationTimer;
import tech.nilore.utils.StencilUtils;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.utils.renderer.text.CustomTextRenderer;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.ModeValue;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Holder;
import net.minecraft.util.StringUtil;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import org.joml.Vector4f;

@ModuleInfo(name = "EffectDisplay", description = "Displays potion effects on the HUD", category = Category.RENDER)
public class EffectDisplay extends Module {
   private static final int SIMPLE_X = 6;
   private static final int SIMPLE_NAME_TIME_GAP = 4;
   private static final int SIMPLE_Y = 6;
   private static final int SIMPLE_WIDTH = 146;
   private static final int SIMPLE_HEADER_HEIGHT = 19;
   private static final int SIMPLE_ROW_HEIGHT = 17;
   private static final int SIMPLE_PAD_X = 7;
   private static final int SIMPLE_TITLE_SIZE = 11;
   private static final int SIMPLE_ROW_SIZE = 10;
   private static final int SIMPLE_ICON_SIZE = 11;
   private static final int SIMPLE_RADIUS = 6;
   private static final int SIMPLE_PANEL_TOP = 0x6B000000;
   private static final int SIMPLE_PANEL_BOTTOM = 0x52000000;
   private static final int SIMPLE_ROW_GAP = 3;
   private static final int SIMPLE_BOTTOM_PAD = 4;
   private static final String POTION_GLYPH = "\uE798";
   private static final int TITLE_COLOR = 0xFFF1F3F8;
   private static final int TITLE_ICON_COLOR = 0xFFB9C6DA;
   private static final int DIVIDER_COLOR = 0x40FFFFFF;
   private static final int NAME_COLOR = 0xFFE5E7EB;
   private static final int TIME_COLOR = 0xFF9CA3AF;
   private final Map<Holder<MobEffect>, MobEffectInfo> infos = new ConcurrentHashMap<>();
   private final Color headerColor = new Color(150, 45, 45, 255);
   private final Color bodyColor = new Color(0, 0, 0, 50);
   private final List<Vector4f> blurMatrices = new ArrayList<>();
   private final ModeValue style = ValueBuilder.create(this, "Style")
      .setModes("Naven", "Simple")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();

   @EventTarget
   public void onShader(EventShader event) {
      if (event.getType() != EventType.BLUR && event.getType() != EventType.SHADOW) return;
      for (Vector4f matrix : blurMatrices) {
         if (matrix.z() > 0.0F && matrix.w() > 0.0F) {
            RenderUtils.drawRoundedRect(event.getStack(), matrix.x(), matrix.y(), matrix.z(), matrix.w(),
               this.style.isCurrentMode("Simple") ? SIMPLE_RADIUS : 5.0F, 1073741824);
         }
      }
   }

   @EventTarget
   public void onRender(EventRender2D event) {
      if (mc.player == null || mc.level == null) return;
      GuiGraphics graphics = event.getGuiGraphics();
      CustomTextRenderer simpleFont = Fonts.opensans;
      CustomTextRenderer navenFont = Fonts.harmony;
      blurMatrices.clear();

      for (MobEffectInstance effect : mc.player.getActiveEffects()) {
         MobEffectInfo info = infos.computeIfAbsent(effect.getEffect(), ignored -> new MobEffectInfo());
         info.maxDuration = Math.max(info.maxDuration, effect.getDuration());
         info.duration = effect.getDuration();
         info.amplifier = effect.getAmplifier();
         info.shouldDisappear = false;
      }

      if (style.isCurrentMode("Simple")) {
         renderSimple(graphics, simpleFont);
      } else {
         renderNaven(graphics, navenFont);
      }
   }

   private void renderNaven(GuiGraphics graphics, CustomTextRenderer font) {
      int startY = mc.getWindow().getGuiScaledHeight() / 2 - infos.size() * 16;
      for (Entry<Holder<MobEffect>, MobEffectInfo> entry : infos.entrySet()) {
         MobEffectInfo info = entry.getValue();
         String text = getDisplayName(entry.getKey(), info);
         if (info.yTimer.value == -1.0F) info.yTimer.value = startY;
         info.width = 25.0F + font.getWidth(text, 0.3) + 20.0F;
         float x = info.xTimer.value, y = info.yTimer.value;
         info.shouldDisappear = !mc.player.hasEffect(entry.getKey());
         if (info.shouldDisappear) {
            info.xTimer.target = -info.width - 20.0F;
            if (x <= -info.width - 20.0F) { infos.remove(entry.getKey()); continue; }
         } else {
            updateDuration(info);
            info.xTimer.target = 10.0F;
            info.yTimer.target = startY;
            info.yTimer.update(true);
         }
         info.durationTimer.update(true);
         info.xTimer.update(true);
         blurMatrices.add(new Vector4f(x + 2.0F, y + 2.0F, info.width - 2.0F, 28.0F));
         StencilUtils.write(false);
         RenderUtils.drawRoundedRect(graphics, x + 2.0F, y + 2.0F, info.width - 2.0F, 28.0F, 5.0F, -1);
         StencilUtils.erase(true);
         RenderUtils.fillBound(graphics, x, y, info.width, 30.0F, bodyColor.getRGB());
         RenderUtils.fillBound(graphics, x, y, info.durationTimer.value, 30.0F, bodyColor.getRGB());
         StencilUtils.dispose();
         RenderUtils.drawRoundedRect(graphics, x + info.width - 10.0F, y + 7.0F, 5.0F, 18.0F, 2.0F, headerColor.getRGB());
         font.render(graphics, text, x + 27.0, y + 7.0, headerColor, true, 0.3);
         String duration = formatDuration(info.duration);
         font.render(graphics, duration, x + 27.0, y + 17.0, Color.WHITE, true, 0.25);
         drawIcon(graphics, entry.getKey(), (int)x + 6, (int)y + 6, 18);
         startY += 34;
      }
   }

   private void renderSimple(GuiGraphics graphics, CustomTextRenderer font) {
      List<Entry<Holder<MobEffect>, MobEffectInfo>> active = new ArrayList<>();
      for (Entry<Holder<MobEffect>, MobEffectInfo> entry : infos.entrySet()) {
         MobEffectInfo info = entry.getValue();
         if (mc.player.hasEffect(entry.getKey())) {
            info.shouldDisappear = false;
            updateDuration(info);
            info.durationTimer.update(true);
            active.add(entry);
         } else {
            info.shouldDisappear = true;
            if (info.durationTimer.value > 0.0F) {
               info.durationTimer.target = 0.0F;
               info.durationTimer.update(true);
            } else {
               infos.remove(entry.getKey());
            }
         }
      }
      active.sort((left, right) -> left.getKey().value().getDisplayName().getString()
         .compareToIgnoreCase(right.getKey().value().getDisplayName().getString()));
      if (active.isEmpty()) return;

      int height = SIMPLE_HEADER_HEIGHT + SIMPLE_ROW_GAP + active.size() * SIMPLE_ROW_HEIGHT + SIMPLE_BOTTOM_PAD;
      float x = SIMPLE_X;
      float y = Math.max(0.0F, (mc.getWindow().getGuiScaledHeight() - height) * 0.5F);
      float radius = SIMPLE_RADIUS;
      blurMatrices.add(new Vector4f(x, y, SIMPLE_WIDTH, height));
      RenderUtils.drawRoundedRect(graphics, x, y, SIMPLE_WIDTH, height, radius, 0x24FFFFFF);
      RenderUtils.drawGradientRoundedRect(graphics, x + 0.2F, y + 0.2F, SIMPLE_WIDTH - 0.4F, height - 0.4F,
         radius - 0.15F, SIMPLE_PANEL_TOP, SIMPLE_PANEL_BOTTOM);

      float headerCenter = y + SIMPLE_HEADER_HEIGHT * 0.5F;
      float iconX = x + SIMPLE_PAD_X;
      float glyphWidth = WmDraw.width(Fonts.materialIcons, POTION_GLYPH, SIMPLE_TITLE_SIZE);
      centeredSimpleText(graphics, Fonts.materialIcons, POTION_GLYPH, iconX, headerCenter, SIMPLE_TITLE_SIZE,
         TITLE_ICON_COLOR);
      centeredSimpleText(graphics, font, "Potions", iconX + glyphWidth + 5.0F, headerCenter, SIMPLE_TITLE_SIZE,
         TITLE_COLOR);

      float dividerY = y + SIMPLE_HEADER_HEIGHT - 1.0F;
      RenderUtils.fill(graphics, x + SIMPLE_PAD_X, dividerY, x + SIMPLE_WIDTH - SIMPLE_PAD_X,
         dividerY + 1.0F, DIVIDER_COLOR);

      float rowTop = y + SIMPLE_HEADER_HEIGHT + SIMPLE_ROW_GAP;
      for (Entry<Holder<MobEffect>, MobEffectInfo> entry : active) {
         MobEffectInfo info = entry.getValue();
         float centerY = rowTop + SIMPLE_ROW_HEIGHT * 0.5F;
         drawIcon(graphics, entry.getKey(), (int)(x + SIMPLE_PAD_X),
            (int)(centerY - SIMPLE_ICON_SIZE * 0.5F), SIMPLE_ICON_SIZE);
         String name = getDisplayName(entry.getKey(), info);
         float nameX = x + SIMPLE_PAD_X + SIMPLE_ICON_SIZE + 6.0F;
         String duration = formatDuration(info.duration);
         float durationWidth = font.getWidth(duration, WmDraw.sc(SIMPLE_ROW_SIZE));
         float timeX = x + SIMPLE_WIDTH - SIMPLE_PAD_X - durationWidth;
         float nameBudget = Math.max(0.0F, timeX - SIMPLE_NAME_TIME_GAP - nameX);
         String fittedName = fitSimpleText(font, name, nameBudget);
         centeredSimpleText(graphics, font, fittedName, nameX, centerY, SIMPLE_ROW_SIZE, NAME_COLOR);
         centeredSimpleText(graphics, font, duration, timeX, centerY, SIMPLE_ROW_SIZE, TIME_COLOR);
         rowTop += SIMPLE_ROW_HEIGHT;
      }
   }

   private static String fitSimpleText(CustomTextRenderer font, String text, float maxWidth) {
      String ellipsis = "...";
      double scale = WmDraw.sc(SIMPLE_ROW_SIZE);
      if (font.getWidth(text, scale) <= maxWidth) return text;
      if (font.getWidth(ellipsis, scale) > maxWidth) return "";
      int end = text.length();
      while (end > 0 && font.getWidth(text.substring(0, end) + ellipsis, scale) > maxWidth) {
         end = text.offsetByCodePoints(end, -1);
      }
      return text.substring(0, end) + ellipsis;
   }

   private static void centeredSimpleText(GuiGraphics graphics, CustomTextRenderer font, String text, float x,
                                          float centerY, float size, int color) {
      WmDraw.text(graphics, font, text, Math.rint((double)x),
         Math.rint((double)(centerY - WmDraw.height(font, size) * 0.5F)), size, color, false);
   }

   private void updateDuration(MobEffectInfo info) {
      info.durationTimer.target = info.maxDuration > 0
         ? (float)info.duration / info.maxDuration * Math.max(1.0F, info.width) : 0.0F;
      if (info.durationTimer.value <= 0.0F) info.durationTimer.value = info.durationTimer.target;
   }

   private String formatDuration(int duration) {
      return StringUtil.formatTickDuration(duration, mc.level.tickRateManager().tickrate());
   }

   private static void drawIcon(GuiGraphics graphics, Holder<MobEffect> effect, int x, int y, int size) {
      graphics.blitSprite(RenderPipelines.GUI_TEXTURED, Gui.getMobEffectSprite(effect), x, y, size, size);
   }

   public String getDisplayName(Holder<MobEffect> effect, MobEffectInfo info) {
      String name = effect.value().getDisplayName().getString();
      String level = switch (info.amplifier) {
         case 0 -> "";
         case 1 -> " " + I18n.get("enchantment.level.2");
         case 2 -> " " + I18n.get("enchantment.level.3");
         case 3 -> " " + I18n.get("enchantment.level.4");
         default -> " " + (info.amplifier + 1);
      };
      return name + level;
   }

   public static class MobEffectInfo {
      public SmoothAnimationTimer xTimer = new SmoothAnimationTimer(-60.0F, 0.2F);
      public SmoothAnimationTimer yTimer = new SmoothAnimationTimer(-1.0F, 0.2F);
      public SmoothAnimationTimer durationTimer = new SmoothAnimationTimer(-1.0F, 0.2F);
      public int maxDuration = -1;
      public int duration;
      public int amplifier;
      public boolean shouldDisappear;
      public float width;
   }
}
