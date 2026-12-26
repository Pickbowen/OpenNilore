package tech.nilore.modules.impl.render;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.events.impl.EventShader;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.render.watermark.BlurRect;
import tech.nilore.modules.impl.render.watermark.ExhibitionStyle;
import tech.nilore.modules.impl.render.watermark.NavenStyle;
import tech.nilore.modules.impl.render.watermark.NeverloseStyle;
import tech.nilore.modules.impl.render.watermark.SimpleStyle;
import tech.nilore.utils.RenderUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;

@ModuleInfo(
   name = "Watermark",
   description = "Displays the client watermark",
   category = Category.RENDER
)
public class Watermark extends Module {
   public ModeValue style = ValueBuilder.create(this, "Style")
      .setDefaultModeIndex(2)
      .setModes("Neverlose", "Naven", "Exhibition", "Simple")
      .build()
      .getModeValue();
   public BooleanValue showFps = ValueBuilder.create(this, "Show FPS")
      .setDefaultBooleanValue(true)
      .setVisibility(() -> this.style.isCurrentMode("Exhibition"))
      .build()
      .getBooleanValue();
   public BooleanValue showMs = ValueBuilder.create(this, "Show MS")
      .setDefaultBooleanValue(true)
      .setVisibility(() -> this.style.isCurrentMode("Exhibition"))
      .build()
      .getBooleanValue();
   public BooleanValue watermarkNlLogo = neverloseOption("Watermark NL logo", true);
   public BooleanValue watermarkFps = neverloseOption("Watermark FPS", true);
   public BooleanValue watermarkPing = neverloseOption("Watermark Ping", true);
   public BooleanValue watermarkUsername = neverloseOption("Watermark Username", true);
   public BooleanValue watermarkAvatar = neverloseOption("Watermark Avatar", true);
   public FloatValue watermarkSize = ValueBuilder.create(this, "Watermark Size")
      .setDefaultFloatValue(0.4F)
      .setFloatStep(0.01F)
      .setMinFloatValue(0.1F)
      .setMaxFloatValue(1.0F)
      .setVisibility(() -> this.style.isCurrentMode("Naven"))
      .build()
      .getFloatValue();
   private final List<BlurRect> blurRects = new ArrayList<>();
   private final NeverloseStyle neverloseStyle = new NeverloseStyle();
   private final NavenStyle navenStyle = new NavenStyle();
   private final ExhibitionStyle exhibitionStyle = new ExhibitionStyle();
   private final SimpleStyle simpleStyle = new SimpleStyle();

   private BooleanValue neverloseOption(String name, boolean defaultValue) {
      return ValueBuilder.create(this, name)
         .setDefaultBooleanValue(defaultValue)
         .setVisibility(() -> this.style.isCurrentMode("Neverlose"))
         .build()
         .getBooleanValue();
   }

   @EventTarget
   public void onRender(EventRender2D e) {
      this.blurRects.clear();
      if (mc.player == null) {
         return;
      }

      GuiGraphics guiGraphics = e.getGuiGraphics();
      switch (this.style.getCurrentMode()) {
         case "Neverlose" -> this.neverloseStyle.render(guiGraphics, this, this.blurRects);
         case "Naven" -> this.navenStyle.render(guiGraphics, this, this.blurRects);
         case "Simple" -> this.simpleStyle.render(guiGraphics, this, this.blurRects);
         case "Exhibition" -> this.exhibitionStyle.render(guiGraphics, this, this.blurRects);
      }
   }

   @EventTarget
   public void onShader(EventShader e) {
      if (e.getType() != EventType.BLUR && e.getType() != EventType.SHADOW && e.getType() != EventType.GLOW) {
         return;
      }

      if (this.blurRects.isEmpty()) {
         return;
      }

       for (BlurRect rect : this.blurRects) {
          if (rect.width() <= 0.0F || rect.height() <= 0.0F) continue;
          if (e.getType() == EventType.GLOW && !rect.glow()) continue;
          if (e.getType() == EventType.BLUR && rect.glow()) continue;
          RenderUtils.drawRoundedRect(e.getStack(), rect.x(), rect.y(), rect.width(), rect.height(), rect.radius(), Integer.MIN_VALUE);
       }
   }
}
