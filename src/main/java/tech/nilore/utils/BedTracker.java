package tech.nilore.utils;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventClientWorld;
import tech.nilore.events.impl.EventRunTicks;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;

public final class BedTracker {
   public static final BedTracker INSTANCE = new BedTracker();
   private static final Minecraft mc = Minecraft.getInstance();
   private BlockPos bedPosition;

   private BedTracker() {
   }

   public boolean isValid() {
      return this.bedPosition != null;
   }

   public BlockPos getBedPosition() {
      return this.bedPosition;
   }

   @EventTarget
   public void onClientWorld(EventClientWorld e) {
      this.bedPosition = null;
   }

   @EventTarget
   public void onTick(EventRunTicks e) {
      if (e.getType() == EventType.PRE && mc.player != null && mc.level != null && this.bedPosition == null) {
         if (this.hasWoodenSword()) {
            BlockPos origin = mc.player.blockPosition();

            for (int i = -20; i <= 20; i++) {
               for (int j = -20; j <= 20; j++) {
                  for (int k = -20; k <= 20; k++) {
                     BlockPos pos = origin.offset(i, j, k);
                     if (mc.level.getBlockState(pos).getBlock() instanceof BedBlock) {
                        this.bedPosition = pos;
                        return;
                     }
                  }
               }
            }
         }
      }
   }

   private boolean hasWoodenSword() {
      for (int i = 0; i < 9; i++) {
         if (mc.player.getInventory().getItem(i).getItem() == Items.WOODEN_SWORD) {
            return true;
         }
      }

      return false;
   }
}
