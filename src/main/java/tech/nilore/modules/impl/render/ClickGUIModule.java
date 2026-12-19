package tech.nilore.modules.impl.render;

import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.ui.ClickGUI;
import tech.nilore.ui.panel.PanelClickGui;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.ModeValue;

@ModuleInfo(
   name = "ClickGUI",
   category = Category.RENDER,
   description = "The ClickGUI"
)
public class ClickGUIModule extends Module {
   ClickGUI clickGUI = null;
   public final ModeValue style = ValueBuilder.create(this, "Style")
      .setModes("Naven", "Panel")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();

   @Override
   protected void initModule() {
      super.initModule();
      this.setKey(344);
   }

   @Override
   public void onEnable() {
      if ("Panel".equalsIgnoreCase(this.style.getCurrentMode())) {
         mc.setScreen(PanelClickGui.panelClickGui);
      } else {
         if (this.clickGUI == null) {
            this.clickGUI = new ClickGUI();
         }

         mc.setScreen(this.clickGUI);
      }

      this.toggle();
   }
}
