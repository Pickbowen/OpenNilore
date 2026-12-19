package tech.nilore.ui.panel.setting;

import net.minecraft.client.gui.GuiGraphics;
import tech.nilore.values.Value;

public interface SettingRenderer {
   int render(GuiGraphics guiGraphics, Value setting, int x, int y, int width, int mouseX, int mouseY, float alpha, float scale);

   boolean onClick(Value setting, int x, int y, int width, int mouseX, int mouseY, int button, float scale);

   boolean supports(Value setting);

   default int getHeight(Value setting, float scale) {
      return Math.round(20.0F * scale);
   }

   default void onMouseMove(double mouseX, double mouseY) {
   }

   void onMouseRelease(double mouseX, double mouseY, int button);
}
