package tech.nilore.utils.heypixel;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetCursorItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

public final class HeypixelViaversionItemTransfer {
   private HeypixelViaversionItemTransfer() {
   }

   public static Packet<?> transferStack(Packet<?> packet) {
      if (packet instanceof ClientboundContainerSetContentPacket inventoryS2CPacket) {
         return transferStack(inventoryS2CPacket);
      } else {
         if (packet instanceof ClientboundContainerSetSlotPacket screenHandlerSlotUpdateS2CPacket) {
            ItemStack stack = transferStack(screenHandlerSlotUpdateS2CPacket.getItem());
            if (stack != screenHandlerSlotUpdateS2CPacket.getItem()) {
               return new ClientboundContainerSetSlotPacket(screenHandlerSlotUpdateS2CPacket.getContainerId(), screenHandlerSlotUpdateS2CPacket.getStateId(), screenHandlerSlotUpdateS2CPacket.getSlot(), stack);
            }
         }

         if (packet instanceof ClientboundSetPlayerInventoryPacket setPlayerInventoryS2CPacket) {
            ItemStack stack2 = transferStack(setPlayerInventoryS2CPacket.contents());
            if (stack2 != setPlayerInventoryS2CPacket.contents()) {
               return new ClientboundSetPlayerInventoryPacket(setPlayerInventoryS2CPacket.slot(), stack2);
            }
         }

         if (packet instanceof ClientboundSetCursorItemPacket setCursorItemS2CPacket) {
            ItemStack stack3 = transferStack(setCursorItemS2CPacket.contents());
            if (stack3 != setCursorItemS2CPacket.contents()) {
               return new ClientboundSetCursorItemPacket(stack3);
            }
         }

         if (packet instanceof ClientboundSetEquipmentPacket entityEquipmentUpdateS2CPacket) {
            return transferStack(entityEquipmentUpdateS2CPacket);
         } else {
            return packet instanceof ClientboundSetEntityDataPacket entityTrackerUpdateS2CPacket ? transferStack(entityTrackerUpdateS2CPacket) : packet;
         }
      }
   }

   public static Packet<?> transferStack(ClientboundSetEntityDataPacket entityTrackerUpdateS2CPacket) {
      boolean flag = false;
      ArrayList list = new ArrayList(entityTrackerUpdateS2CPacket.packedItems().size());

      for (DataValue serializedEntry : entityTrackerUpdateS2CPacket.packedItems()) {
         if (serializedEntry.value() instanceof ItemStack stack) {
            ItemStack stack2 = transferStack(stack);
            if (stack2 != stack) {
               list.add(getSerializedEntry(serializedEntry, stack2));
               flag = true;
               continue;
            }
         }

         list.add(serializedEntry);
      }

      return flag ? new ClientboundSetEntityDataPacket(entityTrackerUpdateS2CPacket.id(), list) : entityTrackerUpdateS2CPacket;
   }

   public static DataValue<ItemStack> getSerializedEntry(DataValue<?> serializedEntry, ItemStack stack) {
      DataValue serializedEntry2 = serializedEntry;
      return new DataValue(serializedEntry2.id(), serializedEntry2.serializer(), stack);
   }

   public static Packet<?> transferStack(ClientboundSetEquipmentPacket entityEquipmentUpdateS2CPacket) {
      boolean flag = false;
      ArrayList list = new ArrayList(entityEquipmentUpdateS2CPacket.getSlots().size());

      for (Pair pair : entityEquipmentUpdateS2CPacket.getSlots()) {
         ItemStack second = (ItemStack)pair.getSecond();
         ItemStack stack = transferStack(second);
         list.add(Pair.of((EquipmentSlot)pair.getFirst(), stack));
         flag |= stack != second;
      }

      return flag ? new ClientboundSetEquipmentPacket(entityEquipmentUpdateS2CPacket.getEntity(), list) : entityEquipmentUpdateS2CPacket;
   }

   public static Packet<?> transferStack(ClientboundContainerSetContentPacket inventoryS2CPacket) {
      boolean flag = false;
      List contents = inventoryS2CPacket.items();
      NonNullList defaultedList = NonNullList.withSize(contents.size(), ItemStack.EMPTY);

      for (int i = 0; i < contents.size(); i++) {
         ItemStack stack = (ItemStack)contents.get(i);
         ItemStack stack2 = transferStack(stack);
         defaultedList.set(i, stack2);
         flag |= stack2 != stack;
      }

      ItemStack cursorStack = inventoryS2CPacket.carriedItem();
      ItemStack stack3 = transferStack(cursorStack);
      flag |= stack3 != cursorStack;
      return flag ? new ClientboundContainerSetContentPacket(inventoryS2CPacket.containerId(), inventoryS2CPacket.stateId(), defaultedList, stack3) : inventoryS2CPacket;
   }

   public static ItemStack transferStack(ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return stack;
      } else if (isValid(stack, "1.21 Mace")) {
         return getItemStack(stack, Items.MACE);
      } else {
         return isValid(stack, "1.21 Wind Charge") ? getItemStack(stack, Items.WIND_CHARGE) : stack;
      }
   }

   public static boolean isValid(ItemStack stack, String text) {
      CustomData nbtComponent = (CustomData)stack.get(DataComponents.CUSTOM_DATA);
      return nbtComponent != null && !nbtComponent.isEmpty() && nbtComponent.copyTag().toString().contains(text);
   }

   public static ItemStack getItemStack(ItemStack stack, Item item) {
      ItemStack stack2 = new ItemStack(item, stack.getCount());
      performAction(stack, stack2);
      return stack2;
   }

   public static void performAction(ItemStack stack, ItemStack stack2) {
      copyComponent(stack, stack2, DataComponents.CUSTOM_DATA);
      copyComponent(stack, stack2, DataComponents.LORE);
      copyComponent(stack, stack2, DataComponents.ENCHANTMENTS);
      copyComponent(stack, stack2, DataComponents.UNBREAKABLE);
      copyComponent(stack, stack2, DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
      copyComponent(stack, stack2, DataComponents.REPAIR_COST);
      performActionEx(stack, stack2);
   }

   public static <T> void copyComponent(ItemStack stack, ItemStack stack2, DataComponentType<T> componentType) {
      T val = stack.get(componentType);
      if (val != null) {
         stack2.set(componentType, val);
      }
   }

   public static void performActionEx(ItemStack stack, ItemStack stack2) {
      Component customName = stack.getCustomName();
      if (customName != null) {
         String string = customName.getString();
         if (!string.contains("1.21 Mace") && !string.contains("1.21 Wind Charge")) {
            stack2.set(DataComponents.CUSTOM_NAME, customName);
         }
      }
   }
}
