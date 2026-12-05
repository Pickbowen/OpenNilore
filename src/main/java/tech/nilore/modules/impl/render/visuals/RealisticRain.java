package tech.nilore.modules.impl.render.visuals;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.visuals.VisualConfig;

/** Wind-slanted rain streaks that replace the vanilla ones. */
@ModuleInfo(name = "Realistic Rain", description = "Falling rain with wind and distance fade.", category = Category.RENDER)
public class RealisticRain extends Module {
    public RealisticRain() {
        this.setEnabled(true);
        sync();
    }

    @EventTarget
    public void onTick(EventRunTicks event) {
        sync();
    }

    @Override
    public void onEnable() {
        sync();
    }

    @Override
    public void onDisable() {
        sync();
    }

    public void sync() {
        VisualConfig.realisticRainEnabled = this.isEnabled();
        VisualConfig.refresh();
    }
}
