package tech.nilore.modules.impl.render.visuals;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.visuals.VisualConfig;

/** Torches, burning mobs and projectiles light the world around them. */
@ModuleInfo(name = "Entity Lights", description = "Held and burning entities light the scene.", category = Category.RENDER)
public class EntityLightsModule extends Module {
    public EntityLightsModule() {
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
        VisualConfig.entityLightsEnabled = this.isEnabled();
        VisualConfig.refresh();
    }
}
