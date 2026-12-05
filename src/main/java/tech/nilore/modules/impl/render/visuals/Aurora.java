package tech.nilore.modules.impl.render.visuals;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.visuals.VisualConfig;

/** Aurora curtains in the night sky, also mirrored in puddles and fog. */
@ModuleInfo(name = "Aurora", description = "Aurora curtains in the night sky.", category = Category.RENDER)
public class Aurora extends Module {
    public Aurora() {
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
        VisualConfig.auroraEnabled = this.isEnabled();
        VisualConfig.refresh();
    }
}