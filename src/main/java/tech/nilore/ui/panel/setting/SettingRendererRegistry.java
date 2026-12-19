package tech.nilore.ui.panel.setting;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.values.Value;

public class SettingRendererRegistry {
   private static final SettingRendererRegistry INSTANCE = new SettingRendererRegistry();
   private final List<SettingRenderer> renderers = new ArrayList<>();

   private SettingRendererRegistry() {
      this.register(new ModeSettingRenderer());
      this.register(new BooleanSettingRenderer());
      this.register(new NumberSettingRenderer());
   }

   public static SettingRendererRegistry getInstance() {
      return INSTANCE;
   }

   public void register(SettingRenderer settingRenderer) {
      this.renderers.add(settingRenderer);
   }

   public SettingRenderer findRenderer(Value setting) {
      for (SettingRenderer renderer : this.renderers) {
         if (renderer.supports(setting)) {
            return renderer;
         }
      }

      return null;
   }

   public int render(GuiGraphics guiGraphics, Value setting, int x, int y, int width, int mouseX, int mouseY, float alpha, float scale) {
      SettingRenderer renderer = this.findRenderer(setting);
      return renderer != null ? renderer.render(guiGraphics, setting, x, y, width, mouseX, mouseY, alpha, scale) : 0;
   }

   public boolean onClick(Value setting, int x, int y, int width, int mouseX, int mouseY, int button, float scale) {
      SettingRenderer renderer = this.findRenderer(setting);
      return renderer != null && renderer.onClick(setting, x, y, width, mouseX, mouseY, button, scale);
   }

   public int getHeight(Value setting, float scale) {
      SettingRenderer renderer = this.findRenderer(setting);
      return renderer != null ? renderer.getHeight(setting, scale) : 0;
   }

   public int getHeightForScroll(Value setting, float scale) {
      return this.getHeight(setting, scale);
   }
}
