package tech.nilore.modules.impl.render.visuals;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.visuals.VisualConfig;

/** Violet motes orbiting the first-person hands, empty or holding an item. */
@ModuleInfo(name = "Hand Orbits", description = "Particles orbiting your hands.", category = Category.RENDER)
public class HandOrbits extends Module {
    public final FloatValue intensity = ValueBuilder.create(this, "Brightness")
            .setFloatStep(0.05F).setDefaultFloatValue(1.0F).setMinFloatValue(0.2F).setMaxFloatValue(2.0F)
            .build().getFloatValue();
    /** The hand silhouette glow has no module of its own, so it follows this one. */
    public final BooleanValue glow = ValueBuilder.create(this, "Hand Glow")
            .setDefaultBooleanValue(true).build().getBooleanValue();

    public HandOrbits() {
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
        VisualConfig.handOrbitEnabled = this.isEnabled();
        VisualConfig.handOrbitBrightness = this.intensity.getCurrentValue();
        VisualConfig.handContoursEnabled = this.isEnabled() && this.glow.getCurrentValue();
        VisualConfig.refresh();
    }
}
