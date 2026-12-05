package tech.nilore.modules.impl.render.visuals;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventRunTicks;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.visuals.VisualConfig;

/** Floating glowing motes around the player, with a density multiplier. */
@ModuleInfo(name = "Motes", description = "Drifting ambient light motes.", category = Category.RENDER)
public class Motes extends Module {
    public final FloatValue density = ValueBuilder.create(this, "Density")
            .setFloatStep(0.1F).setDefaultFloatValue(1.0F).setMinFloatValue(0.0F).setMaxFloatValue(4.0F)
            .build().getFloatValue();

    public Motes() {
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
        float value = this.density.getCurrentValue();
        VisualConfig.particlesEnabled = this.isEnabled() && value > 0.0F;
        VisualConfig.particleMultiplier = value;
        VisualConfig.refresh();
    }
}
