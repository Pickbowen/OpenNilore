package tech.nilore;

import tech.nilore.modules.impl.render.EspRenderTypes;
import tech.nilore.modules.impl.render.Render3DUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ConfigureMainRenderTargetEvent;

public final class NiloreClientSetup {
   private NiloreClientSetup() {
   }

   public static void init(IEventBus modEventBus) {
      modEventBus.addListener(NiloreClientSetup::onConfigureMainRenderTarget);
      modEventBus.addListener(EspRenderTypes::registerPipelines);
      Render3DUtils.register();
      tech.nilore.visuals.WorldVisuals.install();
   }

   private static void onConfigureMainRenderTarget(ConfigureMainRenderTargetEvent event) {
      event.enableStencil();
   }
}
