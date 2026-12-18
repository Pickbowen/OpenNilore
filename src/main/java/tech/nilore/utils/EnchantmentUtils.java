package tech.nilore.utils;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

public final class EnchantmentUtils {
   private EnchantmentUtils() {
   }

   public static int computeInt(ResourceKey<Enchantment> enchantment, ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return 0;
      }

      ItemEnchantments enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);

      for (Holder<Enchantment> holder : enchantments.keySet()) {
         if (holder.is(enchantment)) {
            return enchantments.getLevel(holder);
         }
      }

      return 0;
   }
}
