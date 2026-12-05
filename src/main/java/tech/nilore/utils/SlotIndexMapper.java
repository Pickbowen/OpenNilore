package tech.nilore.utils;

import tech.nilore.asm.patch.access.Access;
import net.minecraft.world.inventory.AbstractMountInventoryMenu;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen.ItemPickerMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.animal.equine.SkeletonHorse;
import net.minecraft.world.entity.animal.equine.ZombieHorse;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.BeaconMenu;
import net.minecraft.world.inventory.BlastFurnaceMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.HorseInventoryMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.LecternMenu;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.SmokerMenu;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

public class SlotIndexMapper implements IMinecraft {
   public static final int DEFAULT_INT = 0;
   public static final int DEFAULT_INT_VALUE = 8;
   public static final int DEFAULT_INT_DATA = 45;
   public static final int DEFAULT_INT_REF = 9;
   public static final int DEFAULT_INT_PRIMARY = 35;
   public static final int DEFAULT_INT_SECONDARY = 36;
   public static final int DEFAULT_INT_TERTIARY = 39;

   public static int computeInt(int n) {
      if (mc.player == null) {
         return -1;
      } else {
         AbstractContainerMenu currentScreenHandler = mc.player.containerMenu;
         if (currentScreenHandler instanceof InventoryMenu) {
            return computeIntAlt(n);
         } else if (currentScreenHandler instanceof ItemPickerMenu) {
            return computeIntV2(n);
         } else if (currentScreenHandler instanceof ChestMenu genericContainerScreenHandler) {
            return computeIntEx(n, genericContainerScreenHandler.getRowCount());
         } else if (currentScreenHandler instanceof CraftingMenu) {
            return computeIntDirect(n);
         } else if (currentScreenHandler instanceof FurnaceMenu || currentScreenHandler instanceof BlastFurnaceMenu || currentScreenHandler instanceof SmokerMenu) {
            return computeIntV3(n);
         } else if (currentScreenHandler instanceof DispenserMenu) {
            return computeIntWithOffset(n);
         } else if (currentScreenHandler instanceof EnchantmentMenu) {
            return computeIntHelper(n);
         } else if (currentScreenHandler instanceof BrewingStandMenu) {
            return computeIntV5(n);
         } else if (currentScreenHandler instanceof MerchantMenu) {
            return computeIntV4(n);
         } else if (currentScreenHandler instanceof BeaconMenu) {
            return computeIntImpl(n);
         } else if (currentScreenHandler instanceof AnvilMenu) {
            return computeIntCustom(n);
         } else if (currentScreenHandler instanceof HopperMenu) {
            return computeIntInternal(n);
         } else if (currentScreenHandler instanceof ShulkerBoxMenu) {
            return computeIntEx(n, 3);
         } else if (currentScreenHandler instanceof HorseInventoryMenu) {
            return computeInt(currentScreenHandler, n);
         } else if (currentScreenHandler instanceof CartographyTableMenu) {
            return computeIntV6(n);
         } else if (currentScreenHandler instanceof GrindstoneMenu) {
            return computeIntSafe(n);
         } else if (currentScreenHandler instanceof LecternMenu) {
            return -1;
         } else if (currentScreenHandler instanceof LoomMenu) {
            return computeIntByIndex(n);
         } else {
            return currentScreenHandler instanceof StonecutterMenu ? computeIntEx(n) : -1;
         }
      }
   }

   public static boolean isKeyDown(int n) {
      return n >= 36 && n <= 39;
   }

   private static int computeInt(int n, int n2) {
      if (isKeyDownEx(n)) {
         return n2 + 27 + n;
      } else {
         return isKeyDownAlt(n) ? n2 + n - 9 : -1;
      }
   }

   public static int computeIntEx(int n) {
      return computeInt(n, 2);
   }

   public static int computeIntAlt(int n) {
      if (isKeyDownEx(n)) {
         return 36 + n;
      } else {
         return isKeyDown(n) ? 5 + n - 36 : n;
      }
   }

   public static int computeIntImpl(int n) {
      return computeInt(n, 1);
   }

   public static boolean isValidBlock(Block block) {
      BlockState defaultState = block.defaultBlockState();
      if (!(block instanceof FallingBlock)
         && !(block instanceof AirBlock)
         && !(block instanceof LiquidBlock)
         && !(block instanceof ScaffoldingBlock)
         && !(block instanceof TorchBlock)
         && !(block instanceof CarpetBlock)
         && !(block instanceof DoorBlock)
         && !(block instanceof TrapDoorBlock)
         && !(block instanceof FenceBlock)
         && !(block instanceof WallBlock)
         && !(block instanceof IronBarsBlock)
         && !(block instanceof SlabBlock)
         && !(block instanceof StairBlock)
         && !(block instanceof BushBlock)
         && !(block instanceof SugarCaneBlock)
         && !(block instanceof TntBlock)
         && !(block instanceof CactusBlock)
         && !(block instanceof CampfireBlock)) {
         VoxelShape collisionShape = defaultState.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
         return Block.isShapeFullBlock(collisionShape);
      } else {
         return false;
      }
   }

   public static int computeIntDirect(int n) {
      return computeInt(n, 10);
   }

   public static boolean isValid(Item item) {
      return item instanceof BlockItem blockItem && isValidBlock(blockItem.getBlock());
   }

   public static int computeIntEx(int n, int n2) {
      return computeInt(n, n2 * 9);
   }

   public static boolean isKeyDownEx(int n) {
      return n >= 0 && n <= 8;
   }

   public static int computeIntSafe(int n) {
      return computeInt(n, 3);
   }

   public static int computeIntCustom(int n) {
      return computeInt(n, 3);
   }

   public static int computeIntWithOffset(int n) {
      return computeInt(n, 9);
   }

   public static int computeIntByIndex(int n) {
      return computeInt(n, 4);
   }

   public static int computeIntInternal(int n) {
      return computeInt(n, 5);
   }

   public static int computeIntHelper(int n) {
      return computeInt(n, 2);
   }

   public static int computeIntV2(int n) {
      return mc.screen instanceof CreativeModeInventoryScreen
            && Access.getStaticObject(CreativeModeInventoryScreen.class, "selectedTab") == BuiltInRegistries.CREATIVE_MODE_TAB.getValue(CreativeModeTabs.INVENTORY)
         ? computeIntAlt(n)
         : -1;
   }

   public static int computeIntV3(int n) {
      return computeInt(n, 3);
   }

   public static int computeIntV4(int n) {
      return computeInt(n, 3);
   }

   public static int computeIntV5(int n) {
      return computeInt(n, 5);
   }

   public static boolean isKeyDownAlt(int n) {
      return n >= 9 && n <= 35;
   }

   public static int computeIntV6(int n) {
      return computeInt(n, 3);
   }

   public static int computeInt(AbstractContainerMenu handler, int n) {
      LivingEntity mount = Access.getObject(AbstractMountInventoryMenu.class, handler, "mount");
      AbstractHorse entity = mount instanceof AbstractHorse horse ? horse : null;
      if (entity instanceof Llama llamaEntity) {
         return computeInt(n, 3 + 3 * llamaEntity.getStrength());
      } else if (entity instanceof Horse || entity instanceof SkeletonHorse || entity instanceof ZombieHorse) {
         return computeInt(n, 2);
      } else {
         return entity instanceof AbstractChestedHorse abstractDonkeyEntity ? computeInt(n, abstractDonkeyEntity.hasChest() ? 17 : 2) : -1;
      }
   }
}
