package tech.nilore.utils;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/** Enchantment level lookup used by the ported item scoring. */
public final class EnchantmentUtils {
   private EnchantmentUtils() {
   }

   public static int computeInt(ResourceKey<Enchantment> enchantment, ItemStack stack) {
      return InventoryUtils.getEnchantmentLevel(enchantment, stack);
   }
}
