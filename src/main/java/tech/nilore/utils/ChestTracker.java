package tech.nilore.utils;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventClientWorld;
import tech.nilore.events.impl.EventGlobalPacket;
import java.util.LinkedHashSet;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;

public class ChestTracker implements IMinecraft {
   public static ChestTracker INSTANCE;
   public Queue<BlockPos> pendingOpenChests = new LinkedBlockingQueue<>();
   public Queue<BlockPos> openedChests = new LinkedBlockingQueue<>();
   public Set<BlockPos> openedChestHistory = new LinkedHashSet<>();
   public Set<BlockPos> chestPositions = new LinkedHashSet<>();

   public ChestTracker() {
      INSTANCE = this;
   }

   public static ChestTracker getInstance() {
      if (INSTANCE == null) {
         INSTANCE = new ChestTracker();
         tech.nilore.Nilore.getInstance().getEventManager().register(INSTANCE);
      }

      return INSTANCE;
   }

   public void remove(BlockPos pos) {
      if (this.pendingOpenChests.remove(pos)) {
         this.openedChests.offer(pos);
      } else if (!this.openedChests.contains(pos)) {
         this.chestPositions.add(pos);
      }
   }

   public BlockPos findBlockPos() {
      Screen screen = mc.screen;
      return screen instanceof ContainerScreen && !this.openedChests.isEmpty() ? this.openedChests.peek() : null;
   }

   public Set<BlockPos> getChestPositions() {
      return this.chestPositions;
   }

   @EventTarget
   public void onClientWorld(EventClientWorld e) {
      this.pendingOpenChests.clear();
      this.openedChestHistory.clear();
      this.chestPositions.clear();
      this.openedChests.clear();
   }

   public void performAction() {
      while (!this.openedChests.isEmpty()) {
         BlockPos pos = this.openedChests.poll();
         if (pos != null) {
            this.openedChestHistory.add(pos);
            if (this.openedChests.remove(pos)) {
               this.openedChestHistory.add(pos);
            }

            this.chestPositions.add(pos);
         }
      }
   }

   public Queue<BlockPos> getPendingOpenChests() {
      return this.pendingOpenChests;
   }

   public Queue<BlockPos> getOpenedChests() {
      return this.openedChests;
   }

   public Set<BlockPos> getOpenedChestHistory() {
      return this.openedChestHistory;
   }

   @EventTarget
   public void onGlobalPacket(EventGlobalPacket e) {
      if (e.getPacket() instanceof ClientboundBlockEventPacket blockEvent) {
         if (mc.level != null) {
            BlockState state = mc.level.getBlockState(blockEvent.getPos());
            if (state.getBlock() instanceof ChestBlock && blockEvent.getB0() == 1 && blockEvent.getB1() == 1) {
               this.remove(blockEvent.getPos());
            }
         }
      } else if (e.getPacket() instanceof ServerboundUseItemOnPacket useOn) {
         BlockPos pos = useOn.getHitResult().getBlockPos();
         if (mc.level != null) {
            BlockState state = mc.level.getBlockState(pos);
            if (state.getBlock() instanceof ChestBlock && !this.openedChests.contains(pos) && !this.pendingOpenChests.contains(pos)) {
               this.pendingOpenChests.offer(pos);
            }
         }
      }
   }
}
