package tech.nilore.utils.scaffold;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

public record SlotData(int slot, InteractionHand hand) {
   private static final Minecraft mc = Minecraft.getInstance();

   public boolean check() {
      if (mc.player == null) {
         return false;
      } else if (this.hand == InteractionHand.OFF_HAND) {
         ItemStack stack = mc.player.getOffhandItem();
         return stack.isEmpty() || !(stack.getItem() instanceof BlockItem);
      } else {
         ItemStack stack = mc.player.getInventory().getItem(this.slot);
         return stack.isEmpty() || !(stack.getItem() instanceof BlockItem);
      }
   }
}
