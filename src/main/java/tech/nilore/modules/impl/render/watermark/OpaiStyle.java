package tech.nilore.modules.impl.render.watermark;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import tech.nilore.Nilore;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleManager;
import tech.nilore.modules.impl.render.Watermark;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.utils.renderer.text.CustomTextRenderer;

public final class OpaiStyle {
   private static final float FONT_SIZE = 22.5F;
   private static final float DETAIL_SIZE = 16.0F;
   private static final float ICON_SIZE = 25.0F;
   private static final float BRAND_SIZE = 24.0F;
   private static final float INSET = 14.0F;
   private static final float RIGHT_INSET = 14.0F;
   private static final float ICON_GAP = 4.0F;
   private static final float SEPARATOR_LEAD = 1.0F;
   private static final float SEPARATOR_TRAIL = 1.0F;
   private static final float HEIGHT = 40.0F;
   private static final float TOP = 14.0F;
   private static final float ROW_RADIUS = 10.0F;
   private static final float ROW_PADDING = 8.0F;
   private static final float ROW_GAP = 6.0F;
   private static final float TILE = 40.0F;
   private static final float TILE_RADIUS = 12.0F;
   private static final float ROW_HEIGHT = TILE + ROW_PADDING * 2.0F;
   private static final float ROW_TEXT_X = ROW_PADDING + TILE + 12.0F;
   private static final float ROW_TEXT_RIGHT = 15.0F;
   private static final float TOGGLE_LINE_GAP = 8.0F;
   private static final float MIN_ROW_WIDTH = 240.0F;
   private static final int MAX_ROWS = 3;
   private static final long TOGGLE_MS = 800L;
   private static final int BODY_COLOR = 0x98000000;
   private static final int FOREGROUND = 0xFFE4E1E6;
   private static final int DEFAULT_DETAIL = 0xFFAAAAAA;
   private static final int ONLINE_COLOR = 0xFF80C810;
   private static final int PING_ORANGE_COLOR = 0xFFC87D28;
   private static final int PING_RED_COLOR = 0xFFCA3E2E;
   private static final int TILE_COLOR = 0xC8101012;
   private static final int TRACK_OFF = 0xFF3A3A42;
   private static final int KNOB_OFF = 0xFF8A8A90;
   private static final String BRAND = "Opai";
   private static final String SEPARATOR = " \u00b7 ";
   private final WmFont mark = new WmFont("/assets/nilore/fonts/nilore_mark.ttf", 24, 78, 256, "watermark_opai_mark");
   private final WmFont userIcon = new WmFont("/assets/nilore/fonts/material_icons.ttf", 25, 0xE7FD, 128, "watermark_opai_user");
   private final WmFont linkIcon = new WmFont("/assets/nilore/fonts/material_icons.ttf", 25, 0xE157, 128, "watermark_opai_link");
   private final WmFont refreshIcon = new WmFont("/assets/nilore/fonts/material_icons.ttf", 25, 0xE5D5, 128, "watermark_opai_refresh");
   private final Spring widthSpring = new Spring(300.0F, 1.2F, 20.0F, MIN_ROW_WIDTH);
   private final Spring heightSpring = new Spring(300.0F, 1.2F, 20.0F, HEIGHT);
   private final List<OpaiStyle.Notice> notices = new ArrayList<>(MAX_ROWS);
   private final Map<String, Boolean> lastEnabled = new HashMap<>();
   private final int accent = 0xFFBBC3FF;
   private long lastFrame;

   public void render(GuiGraphics guiGraphics, Watermark module, List<BlurRect> blurRects) {
      Minecraft minecraft = Minecraft.getInstance();
      CustomTextRenderer font = Fonts.opensans;
      long now = System.currentTimeMillis();
      boolean first = this.lastFrame == 0L;
      if (first) {
         this.lastFrame = now;
      }

      float delta = Math.min((float)(now - this.lastFrame) / 1000.0F, 0.033333335F);
      this.lastFrame = now;
      this.pollModules(now);
      this.notices.removeIf(notice -> now >= notice.expiresAt);
      float guiWidth = (float)minecraft.getWindow().getGuiScaledWidth();
      float available = Math.max(1.0F, guiWidth - 32.0F);
      List<OpaiStyle.Piece> pieces = new ArrayList<>();
      float idleWidth = Math.min(available, this.layoutIdle(pieces, INSET, minecraft));
      boolean resting = this.notices.isEmpty();
      float targetWidth = resting ? idleWidth : this.rowsWidth(available);
      float targetHeight = resting ? HEIGHT : this.rowsHeight();
      float width = Math.min(available, Math.max(1.0F, this.widthSpring.value()));
      float height = Math.max(HEIGHT, this.heightSpring.value());
      this.widthSpring.target(targetWidth);
      this.heightSpring.target(targetHeight);
      if (first) {
         this.widthSpring.reset(targetWidth);
         this.heightSpring.reset(targetHeight);
      }

      this.widthSpring.update(delta);
      this.heightSpring.update(delta);
      width = Math.min(available, Math.max(1.0F, this.widthSpring.value()));
      height = Math.max(HEIGHT, this.heightSpring.value());
      float radius = resting ? Math.min(height / 2.0F, HEIGHT / 2.0F) : ROW_RADIUS;
      float x = (guiWidth - width) / 2.0F;
      float y = TOP;
      RenderUtils.drawRoundedRect(guiGraphics, x - 3.0F, y - 2.0F, width + 6.0F, height + 4.0F, radius + 3.0F, 0x14000000);
      RenderUtils.drawRoundedRect(guiGraphics, x - 1.5F, y - 1.0F, width + 3.0F, height + 2.0F, radius + 1.5F, 0x1C000000);
      blurRects.add(new BlurRect(x, y, width, height, radius));
      RenderUtils.drawRoundedRect(guiGraphics, x, y, width, height, radius, BODY_COLOR);
      if (resting) {
         this.drawIdle(guiGraphics, font, pieces, y, height);
      } else {
         this.drawRows(guiGraphics, font, x, y, width, now);
      }
   }

   private float layoutIdle(List<OpaiStyle.Piece> pieces, float start, Minecraft minecraft) {
      String server = WmDraw.server();
      boolean singleplayer = minecraft.isSingleplayer();
      int ping = WmDraw.ping();
      float x = start;
      x = this.piece(pieces, this.mark, this.accent, x);
      x = this.label(pieces, BRAND, this.accent, x);
      x = this.separator(pieces, x);
      x = this.piece(pieces, this.userIcon, FOREGROUND, x);
      x = this.label(pieces, WmDraw.user(), FOREGROUND, x);
      x = this.separator(pieces, x);
      int pingColor = ping < 0 ? FOREGROUND : this.pingColor(ping);
      x = this.piece(pieces, this.linkIcon, singleplayer ? FOREGROUND : pingColor, x);
      if (!singleplayer) {
         x = this.label(pieces, ping < 0 ? "...ms" : ping + "ms", pingColor, x);
         x = this.label(pieces, " to ", FOREGROUND, x);
      }

      x = this.label(pieces, server, FOREGROUND, x);
      x = this.separator(pieces, x);
      x = this.piece(pieces, this.refreshIcon, FOREGROUND, x);
      x = this.label(pieces, minecraft.getFps() + " fps", FOREGROUND, x);
      return x + RIGHT_INSET;
   }

   private float piece(List<OpaiStyle.Piece> pieces, WmFont icon, int color, float x) {
      pieces.add(new OpaiStyle.Piece("", icon, color, x));
      return x + icon.width() + ICON_GAP;
   }

   private float label(List<OpaiStyle.Piece> pieces, String text, int color, float x) {
      pieces.add(new OpaiStyle.Piece(text, null, color, x));
      return x + WmDraw.width(Fonts.opensans, text, FONT_SIZE);
   }

   private float separator(List<OpaiStyle.Piece> pieces, float x) {
      pieces.add(new OpaiStyle.Piece(SEPARATOR, null, FOREGROUND, x + SEPARATOR_LEAD));
      return x + SEPARATOR_LEAD + WmDraw.width(Fonts.opensans, SEPARATOR, FONT_SIZE) + SEPARATOR_TRAIL;
   }

   private void drawIdle(GuiGraphics guiGraphics, CustomTextRenderer font, List<OpaiStyle.Piece> pieces, float y, float height) {
      float centerY = y + height / 2.0F;

      for (OpaiStyle.Piece piece : pieces) {
         if (piece.icon() != null) {
            piece.icon().renderCentered(guiGraphics, (double)piece.x(), (double)centerY, piece.icon() == this.mark ? BRAND_SIZE : ICON_SIZE, piece.color());
         } else {
            float textY = centerY - WmDraw.cap(FONT_SIZE) / 2.0F;
            WmDraw.text(guiGraphics, font, piece.text(), (double)piece.x(), (double)textY, FONT_SIZE, piece.color(), false);
         }
      }
   }

   private void drawRows(GuiGraphics guiGraphics, CustomTextRenderer font, float x, float y, float width, long now) {
      float rowY = y;

      for (OpaiStyle.Notice notice : this.notices) {
         float contentTop = rowY + ROW_PADDING;
         float tileX = x + ROW_PADDING;
         float tileCenterY = contentTop + TILE / 2.0F;
         float titleCap = WmDraw.cap(FONT_SIZE);
         float detailCap = WmDraw.cap(DETAIL_SIZE);
         float blockHeight = titleCap + TOGGLE_LINE_GAP + detailCap;
         float textTop = contentTop + (TILE - blockHeight) / 2.0F;
         RenderUtils.drawRoundedRect(guiGraphics, tileX, tileCenterY - TILE / 2.0F, TILE, TILE, TILE_RADIUS, TILE_COLOR);
         this.drawToggle(guiGraphics, tileX + TILE / 2.0F, tileCenterY, notice.value(now));
         float textX = x + ROW_TEXT_X;
         WmDraw.text(guiGraphics, font, notice.title, (double)textX, (double)textTop, FONT_SIZE, FOREGROUND, false);
         WmDraw.text(guiGraphics, font, notice.detail, (double)textX, (double)(textTop + titleCap + TOGGLE_LINE_GAP), FONT_SIZE, FOREGROUND, false);
         WmDraw.text(
            guiGraphics,
            font,
            notice.status,
            (double)(textX + WmDraw.width(font, notice.detail, FONT_SIZE)),
            (double)(textTop + titleCap + TOGGLE_LINE_GAP),
            FONT_SIZE,
            notice.enabled ? ONLINE_COLOR : PING_RED_COLOR,
            false
         );
         rowY += ROW_HEIGHT + ROW_GAP;
      }
   }

   private void drawToggle(GuiGraphics guiGraphics, float centerX, float centerY, float toggle) {
      float trackWidth = 32.0F;
      float trackHeight = 20.0F;
      float trackX = centerX - trackWidth / 2.0F;
      float trackY = centerY - trackHeight / 2.0F;
      RenderUtils.drawRoundedRect(guiGraphics, trackX, trackY, trackWidth, trackHeight, trackHeight / 2.0F, WmDraw.mix(TRACK_OFF, this.accent, toggle));
      float knob = 15.0F;
      float knobX = trackX + 2.5F + (trackWidth - knob - 5.0F) * toggle;
      RenderUtils.drawRoundedRect(guiGraphics, knobX, trackY + (trackHeight - knob) / 2.0F, knob, knob, knob / 2.0F, WmDraw.mix(KNOB_OFF, 0xFFFFFFFF, toggle));
   }

   private float rowsWidth(float available) {
      float widest = 0.0F;

      for (OpaiStyle.Notice notice : this.notices) {
         float titleWidth = WmDraw.width(Fonts.opensans, notice.title, FONT_SIZE);
         float detailWidth = WmDraw.width(Fonts.opensans, notice.detail + notice.status, FONT_SIZE);
         widest = Math.max(widest, ROW_TEXT_X + Math.max(titleWidth, detailWidth) + ROW_TEXT_RIGHT);
      }

      return Math.min(available, Math.max(MIN_ROW_WIDTH, widest));
   }

   private float rowsHeight() {
      float total = 0.0F;

      for (int i = 0; i < this.notices.size(); i++) {
         total += ROW_HEIGHT;
      }

      total += ROW_GAP * (float)Math.max(0, this.notices.size() - 1);
      return total;
   }

   private int pingColor(int ping) {
      if (ping < 100) {
         return ONLINE_COLOR;
      }

      return ping <= 400 ? PING_ORANGE_COLOR : PING_RED_COLOR;
   }

   private void pollModules(long now) {
      Nilore nilore = Nilore.getInstance();
      if (nilore == null) {
         return;
      }

      ModuleManager manager = nilore.getModuleManager();
      if (manager == null) {
         return;
      }

      for (Module module : manager.getModules()) {
         boolean enabled = module.isEnabled();
         Boolean previous = this.lastEnabled.put(module.getName(), enabled);
         if (previous != null && previous != enabled) {
            String label = module.getName().replaceAll("(?<=[a-z])(?=[A-Z])", " ");
            this.post("module:" + module.getName(), "Module Toggled", label + " has been ", enabled ? "Enabled" : "Disabled", enabled, now);
         }
      }
   }

   private void post(String key, String title, String detail, String status, boolean enabled, long now) {
      OpaiStyle.Notice notice = null;

      for (OpaiStyle.Notice candidate : this.notices) {
         if (candidate.key.equals(key)) {
            notice = candidate;
            break;
         }
      }

      if (notice == null) {
         notice = new OpaiStyle.Notice(key);
         this.notices.add(notice);
      }

      notice.title = title;
      notice.detail = detail;
      notice.status = status;
      notice.enabled = enabled;
      notice.expiresAt = now + TOGGLE_MS;
      notice.target(enabled ? 1.0F : 0.0F, now);

      while (this.notices.size() > MAX_ROWS) {
         this.notices.remove(0);
      }
   }

   private record Piece(String text, WmFont icon, int color, float x) {
   }

   private static final class Notice {
      final String key;
      String title;
      String detail;
      String status;
      boolean enabled;
      float from;
      float to;
      long started;
      long expiresAt;

      Notice(String key) {
         this.key = key;
      }

      void target(float value, long now) {
         if (value != this.to) {
            this.from = this.value(now);
            this.to = value;
            this.started = now;
         }
      }

      float value(long now) {
         float progress = Mth.clamp((float)(now - this.started) / 200.0F, 0.0F, 1.0F);
         float eased = this.to < this.from
            ? progress
            : (progress >= 1.0F ? 1.0F : 1.0F - (float)Math.pow(2.0, -10.0 * (double)progress));
         return this.from + (this.to - this.from) * eased;
      }
   }
}
