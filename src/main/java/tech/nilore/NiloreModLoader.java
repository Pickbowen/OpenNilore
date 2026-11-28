package tech.nilore;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import tech.nilore.asm.patch.PatchBootstrap;

@Mod(value = "nilore", dist = Dist.CLIENT)
public class NiloreModLoader {
   public NiloreModLoader(IEventBus modEventBus, Dist dist) {
      // Bytecode patches are installed before any gameplay hook can fire. Targets that are already
      // loaded are retransformed here; the rest are rewritten as they load.
      PatchBootstrap.install();
      NiloreClientSetup.init(modEventBus);
   }
}
