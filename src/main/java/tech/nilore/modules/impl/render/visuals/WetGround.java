package tech.nilore.modules.impl.render.visuals;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.visuals.VisualConfig;

/** Rain-wet ground with puddles and screen-space reflections. */
@ModuleInfo(name = "Wet Ground", description = "Rain puddles, ripples and reflections.", category = Category.RENDER)
public class WetGround extends Module {
    public WetGround() {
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
        VisualConfig.wetGroundEnabled = this.isEnabled();
        VisualConfig.refresh();
    }
}
