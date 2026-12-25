package tech.nilore.modules.impl.render;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventRender2D;
import tech.nilore.events.impl.EventShader;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.ModuleManager;
import tech.nilore.modules.impl.render.arraylist.ArrayListRowRenderer;
import tech.nilore.utils.RenderUtils;
import tech.nilore.utils.renderer.GradientTheme;
import tech.nilore.utils.SmoothAnimationTimer;
import tech.nilore.utils.renderer.Fonts;
import tech.nilore.utils.renderer.text.CustomTextRenderer;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import org.joml.Vector4f;

@ModuleInfo(
   name = "HUD",
   description = "Displays information on your screen",
   category = Category.RENDER
)
public class HUD extends Module {
   public static final int headerColor = new Color(150, 45, 45, 255).getRGB();
   public static final int bodyColor = new Color(0, 0, 0, 120).getRGB();
   public static final int backgroundColor = new Color(0, 0, 0, 40).getRGB();
   public BooleanValue moduleToggleSound = ValueBuilder.create(this, "Module Toggle Sound").setDefaultBooleanValue(true).build().getBooleanValue();
   public BooleanValue notification = ValueBuilder.create(this, "Notification").setDefaultBooleanValue(true).build().getBooleanValue();
   public FloatValue notificationMargin = ValueBuilder.create(this, "Margin")
      .setVisibility(this.notification::getCurrentValue)
      .setDefaultFloatValue(18.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(100.0F)
      .build()
      .getFloatValue();
   public FloatValue notificationDuration = ValueBuilder.create(this, "Duration (ms)")
      .setVisibility(this.notification::getCurrentValue)
      .setDefaultFloatValue(1200.0F)
      .setFloatStep(100.0F)
      .setMinFloatValue(500.0F)
      .setMaxFloatValue(10000.0F)
      .build()
      .getFloatValue();
   public FloatValue notificationMaxCount = ValueBuilder.create(this, "Max Notifications")
      .setVisibility(this.notification::getCurrentValue)
      .setDefaultFloatValue(6.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(10.0F)
      .build()
      .getFloatValue();
   public BooleanValue notificationSound = ValueBuilder.create(this, "Sound")
      .setVisibility(this.notification::getCurrentValue)
      .setDefaultBooleanValue(true)
      .build()
      .getBooleanValue();
   public ModeValue notificationStyle = ValueBuilder.create(this, "Style")
      .setVisibility(this.notification::getCurrentValue)
      .setModes("Akarin", "Naven", "Liquid")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();
   public BooleanValue arrayList = ValueBuilder.create(this, "Array List").setDefaultBooleanValue(true).build().getBooleanValue();
   public BooleanValue prettyModuleName = ValueBuilder.create(this, "Pretty Module Name")
      .setOnUpdate(value -> Module.update = true)
      .setVisibility(this.arrayList::getCurrentValue)
      .setDefaultBooleanValue(false)
      .build()
      .getBooleanValue();
   public BooleanValue hideRenderModules = ValueBuilder.create(this, "Hide Render Modules")
      .setOnUpdate(value -> Module.update = true)
      .setVisibility(this.arrayList::getCurrentValue)
      .setDefaultBooleanValue(false)
      .build()
      .getBooleanValue();
   public BooleanValue rainbow = ValueBuilder.create(this, "Rainbow")
      .setDefaultBooleanValue(true)
      .setVisibility(this.arrayList::getCurrentValue)
      .build()
      .getBooleanValue();
   public FloatValue rainbowSpeed = ValueBuilder.create(this, "Rainbow Speed")
      .setVisibility(this.arrayList::getCurrentValue)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(20.0F)
      .setDefaultFloatValue(10.0F)
      .setFloatStep(0.1F)
      .build()
      .getFloatValue();
   public ModeValue gradientTheme = ValueBuilder.create(this, "Gradient Theme")
      .setDefaultModeIndex(0)
      .setModes(GradientTheme.getNames())
      .setVisibility(() -> this.arrayList.getCurrentValue() && this.rainbow.getCurrentValue())
      .build()
      .getModeValue();
   public FloatValue gradientSaturation = ValueBuilder.create(this, "Gradient Saturation")
      .setVisibility(() -> this.arrayList.getCurrentValue() && this.rainbow.getCurrentValue())
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(100.0F)
      .setDefaultFloatValue(90.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   public FloatValue gradientBrightness = ValueBuilder.create(this, "Gradient Brightness")
      .setVisibility(() -> this.arrayList.getCurrentValue() && this.rainbow.getCurrentValue())
      .setMinFloatValue(10.0F)
      .setMaxFloatValue(100.0F)
      .setDefaultFloatValue(100.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   public FloatValue rainbowOffset = ValueBuilder.create(this, "Rainbow Offset")
      .setVisibility(this.arrayList::getCurrentValue)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(20.0F)
      .setDefaultFloatValue(10.0F)
      .setFloatStep(0.1F)
      .build()
      .getFloatValue();
   public FloatValue customColor1R = ValueBuilder.create(this, "Custom Color 1 R")
      .setVisibility(() -> this.arrayList.getCurrentValue() && this.rainbow.getCurrentValue() && this.gradientTheme.isCurrentMode(ArrayListRowRenderer.CUSTOM_THEME))
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(255.0F)
      .setDefaultFloatValue(255.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   public FloatValue customColor1G = ValueBuilder.create(this, "Custom Color 1 G")
      .setVisibility(() -> this.arrayList.getCurrentValue() && this.rainbow.getCurrentValue() && this.gradientTheme.isCurrentMode(ArrayListRowRenderer.CUSTOM_THEME))
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(255.0F)
      .setDefaultFloatValue(214.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   public FloatValue customColor1B = ValueBuilder.create(this, "Custom Color 1 B")
      .setVisibility(() -> this.arrayList.getCurrentValue() && this.rainbow.getCurrentValue() && this.gradientTheme.isCurrentMode(ArrayListRowRenderer.CUSTOM_THEME))
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(255.0F)
      .setDefaultFloatValue(10.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   public FloatValue customColor2R = ValueBuilder.create(this, "Custom Color 2 R")
      .setVisibility(() -> this.arrayList.getCurrentValue() && this.rainbow.getCurrentValue() && this.gradientTheme.isCurrentMode(ArrayListRowRenderer.CUSTOM_THEME))
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(255.0F)
      .setDefaultFloatValue(10.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   public FloatValue customColor2G = ValueBuilder.create(this, "Custom Color 2 G")
      .setVisibility(() -> this.arrayList.getCurrentValue() && this.rainbow.getCurrentValue() && this.gradientTheme.isCurrentMode(ArrayListRowRenderer.CUSTOM_THEME))
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(255.0F)
      .setDefaultFloatValue(132.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   public FloatValue customColor2B = ValueBuilder.create(this, "Custom Color 2 B")
      .setVisibility(() -> this.arrayList.getCurrentValue() && this.rainbow.getCurrentValue() && this.gradientTheme.isCurrentMode(ArrayListRowRenderer.CUSTOM_THEME))
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(255.0F)
      .setDefaultFloatValue(255.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   public BooleanValue background = ValueBuilder.create(this, "Background")
      .setVisibility(this.arrayList::getCurrentValue)
      .setDefaultBooleanValue(true)
      .build()
      .getBooleanValue();
   public FloatValue backgroundAlpha = ValueBuilder.create(this, "Background Alpha")
      .setVisibility(() -> this.arrayList.getCurrentValue() && this.background.getCurrentValue())
      .setDefaultFloatValue(88.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(255.0F)
      .build()
      .getFloatValue();
   public ModeValue arrayListDirection = ValueBuilder.create(this, "ArrayList Direction")
      .setVisibility(this.arrayList::getCurrentValue)
      .setDefaultModeIndex(0)
      .setModes("Right", "Left")
      .build()
      .getModeValue();
   public FloatValue xOffset = ValueBuilder.create(this, "X Offset")
      .setVisibility(this.arrayList::getCurrentValue)
      .setMinFloatValue(-100.0F)
      .setMaxFloatValue(100.0F)
      .setDefaultFloatValue(0.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   public FloatValue yOffset = ValueBuilder.create(this, "Y Offset")
      .setVisibility(this.arrayList::getCurrentValue)
      .setMinFloatValue(1.0F)
      .setMaxFloatValue(100.0F)
      .setDefaultFloatValue(1.0F)
      .setFloatStep(1.0F)
      .build()
      .getFloatValue();
   public FloatValue arrayListSize = ValueBuilder.create(this, "ArrayList Size")
      .setVisibility(this.arrayList::getCurrentValue)
      .setDefaultFloatValue(0.4F)
      .setFloatStep(0.01F)
      .setMinFloatValue(0.1F)
      .setMaxFloatValue(1.0F)
      .build()
      .getFloatValue();
   List<Module> renderModules;
   List<Vector4f> blurMatrices = new ArrayList<>();

   public String getModuleDisplayName(Module module) {
      String name = this.prettyModuleName.getCurrentValue() ? module.getPrettyName() : module.getName();
      return name + (module.getSuffix() == null ? "" : " §7" + module.getSuffix());
   }

   @EventTarget
   public void notification(EventRender2D e) {
      if (this.notification.getCurrentValue()) {
         Nilore.getInstance().getNotificationManager().onRender(e);
      }
   }

   @EventTarget
   public void onShader(EventShader e) {
      boolean blurOrGlow = e.getType() == EventType.BLUR || e.getType() == EventType.SHADOW || e.getType() == EventType.GLOW;

      if (this.notification.getCurrentValue() && blurOrGlow) {
         Nilore.getInstance().getNotificationManager().onRenderShadow(e);
      }

      if (!blurOrGlow) {
         return;
      }

      for (Vector4f matrix : this.blurMatrices) {
         if (matrix.z() > 0.0F && matrix.w() > 0.0F) {
            RenderUtils.fill(
               e.getStack(),
               matrix.x(),
               matrix.y(),
               matrix.x() + matrix.z(),
               matrix.y() + matrix.w(),
               1073741824
            );
         }
      }
   }

   @EventTarget
   public void onRender(EventRender2D e) {
      GuiGraphics guiGraphics = e.getGuiGraphics();
      CustomTextRenderer font = Fonts.opensans;
      this.blurMatrices.clear();
      if (this.arrayList.getCurrentValue()) {
         ModuleManager moduleManager = Nilore.getInstance().getModuleManager();
         if (update || this.renderModules == null) {
            this.renderModules = new ArrayList<>();
            for (Module module : moduleManager.getModules()) {
               if (module == this || module.getName().isEmpty() || module.isHidden()) {
                  continue;
               }
               if (this.hideRenderModules.getCurrentValue() && module.getCategory() == Category.RENDER) {
                  continue;
               }
               this.renderModules.add(module);
            }

            this.renderModules.sort((o1, o2) -> {
               float o1Width = font.getWidth(this.getModuleDisplayName(o1), (double)this.arrayListSize.getCurrentValue());
               float o2Width = font.getWidth(this.getModuleDisplayName(o2), (double)this.arrayListSize.getCurrentValue());
               return Float.compare(o2Width, o1Width);
            });
         }

         float screenWidth = (float)mc.getWindow().getGuiScaledWidth();
         // Both edges sit on the screen border at offset 0; the offset is the whole margin, so the
         // list has no leftover inset of its own.
         float containerRight = screenWidth - this.xOffset.getCurrentValue();
         float containerLeft = this.xOffset.getCurrentValue();
         boolean rightAligned = this.arrayListDirection.isCurrentMode("Right");
         float arrayListY = this.yOffset.getCurrentValue();
         float height = 0.0F;
         int rowIndex = 0;
         double fontHeight = font.getHeight(true, (double)this.arrayListSize.getCurrentValue());
         float radius = 0.0F;
         float backgroundAlphaValue = this.backgroundAlpha.getCurrentValue();

         for (Module module : this.renderModules) {
            SmoothAnimationTimer animation = module.getAnimation();
            if (module.isEnabled()) {
               animation.target = 100.0F;
            } else {
               animation.target = 0.0F;
            }

            animation.update(true);
            if (animation.value > 0.0F) {
               String displayName = this.getModuleDisplayName(module);
               float stringWidth = font.getWidth(displayName, (double)this.arrayListSize.getCurrentValue());
               float progress = animation.value / 100.0F;
               float rowWidth = ArrayListRowRenderer.rowWidth(stringWidth) + (rightAligned ? 1.0F : 0.0F);
               float slide = (1.0F - progress) * stringWidth;
               float rowX = rightAligned ? containerRight - rowWidth + slide : containerLeft - slide;
               float rowY = arrayListY + height;
               float rowHeight = (float)((double)progress * fontHeight);
               if (this.background.getCurrentValue()) {
                  ArrayListRowRenderer.drawRow(
                     guiGraphics,
                     rowX,
                     rowY,
                     rowWidth,
                     rowHeight,
                     radius,
                     ArrayListRowRenderer.backgroundColor(0, backgroundAlphaValue / 255.0F * progress)
                  );
               }

               this.blurMatrices.add(new Vector4f(rowX, rowY, rowWidth, rowHeight));
               int color = -1;
               if (this.rainbow.getCurrentValue()) {
                  color = ArrayListRowRenderer.rowColor(
                     rowIndex,
                     this.gradientTheme.getCurrentMode(),
                     (int)this.rainbowSpeed.getCurrentValue(),
                     (int)this.rainbowOffset.getCurrentValue(),
                     this.gradientSaturation.getCurrentValue(),
                     this.gradientBrightness.getCurrentValue(),
                     ArrayListRowRenderer.packColor(
                        this.customColor1R.getCurrentValue(), this.customColor1G.getCurrentValue(), this.customColor1B.getCurrentValue()
                     ),
                     ArrayListRowRenderer.packColor(
                        this.customColor2R.getCurrentValue(), this.customColor2G.getCurrentValue(), this.customColor2B.getCurrentValue()
                     )
                  );
               }

               float alpha = animation.value / 100.0F;
               font.setAlpha(alpha);
               font.render(
                  guiGraphics,
                  displayName,
                  (double)(rowX + ArrayListRowRenderer.TEXT_PADDING),
                  (double)(rowY - 1.0F),
                  new Color(color),
                  true,
                  (double)this.arrayListSize.getCurrentValue()
               );
               height += rowHeight;
               rowIndex++;
            }
         }

         font.setAlpha(1.0F);
      }
   }
}
