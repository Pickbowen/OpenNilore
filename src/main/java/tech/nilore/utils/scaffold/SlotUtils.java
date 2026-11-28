package tech.nilore.utils.scaffold;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.BaseTorchBlock;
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
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

public class SlotUtils {
   public static final int HOTBAR_START = 0;
   public static final int HOTBAR_END = 8;
   public static final int OFFHAND = 45;
   public static final int OFFHAND_INVENTORY = 40;
   public static final int MAIN_START = 9;
   public static final int MAIN_END = 35;
   public static final int ARMOR_START = 36;
   public static final int ARMOR_END = 39;

   public static boolean isFullBlock(ItemStack stack) {
      return stack != null && !stack.isEmpty() && stack.getItem() instanceof BlockItem;
   }

   public static boolean isGoodForBridging(Block block) {
      return isGoodForBridging(block.asItem());
   }

   public static boolean isGoodForBridging(Item item) {
      if (item instanceof BlockItem blockItem) {
         Block block = blockItem.getBlock();
         BlockState state = block.defaultBlockState();
         if (!(block instanceof FallingBlock)
            && !(block instanceof AirBlock)
            && !(block instanceof LiquidBlock)
            && !(block instanceof ScaffoldingBlock)
            && !(block instanceof BaseTorchBlock)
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
            VoxelShape shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            return Block.isShapeFullBlock(shape);
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean isHotbar(int i) {
      return i >= 0 && i <= 8;
   }

   public static boolean isMain(int i) {
      return i >= 9 && i <= 35;
   }

   public static boolean isArmor(int i) {
      return i >= 36 && i <= 39;
   }
}
