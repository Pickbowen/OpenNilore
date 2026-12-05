package tech.nilore.modules.impl.render.visuals;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.visuals.VisualConfig;

/** Glowing ribbon trails behind moving entities. */
@ModuleInfo(name = "Entity Trails", description = "Glowing ribbon behind moving entities.", category = Category.RENDER)
public class EntityTrails extends Module {
    public EntityTrails() {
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
        VisualConfig.trailsEnabled = this.isEnabled();
        VisualConfig.refresh();
    }
}
