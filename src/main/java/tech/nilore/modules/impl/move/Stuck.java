package tech.nilore.modules.impl.move;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventMoveInput;
import tech.nilore.events.impl.EventPacket;
import tech.nilore.events.impl.EventRespawn;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.NetworkUtils;
import tech.nilore.utils.Vector2f;
import tech.nilore.utils.rotation.RotationManager;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Pos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

@ModuleInfo(
   name = "Stuck",
   description = "Stuck in air!",
   category = Category.MOVEMENT
)
public class Stuck extends Module {
   int stage = 0;
   Packet<?> packet;
   float lastYaw;
   float lastPitch;
   Queue<ServerboundPongPacket> packets = new ConcurrentLinkedQueue<>();

   @Override
   public void onEnable() {
      this.stage = 0;
      this.packet = null;
      Vector2f rots = RotationManager.rotations;
      this.lastYaw = rots != null ? rots.x : mc.player != null ? mc.player.getYRot() : 0.0F;
      this.lastPitch = rots != null ? rots.y : mc.player != null ? mc.player.getXRot() : 0.0F;
   }

   @Override
   public void setEnabled(boolean enabled) {
      if (enabled) {
         super.setEnabled(true);
         return;
      }
      // Disabling used to be deferred until a teleport/respawn moved stage to 3, which in normal
      // play never happens - the module stayed on and the movement packets stayed cancelled.
      // Release what was captured first, then switch off unconditionally.
      if (mc.player != null) {
         flushCapture();
      }
      super.setEnabled(false);
      this.stage = 0;
      this.packet = null;
   }

   /** Sends anything this module swallowed while enabled, so the server state stays coherent. */
   private void flushCapture() {
      while (!this.packets.isEmpty()) {
         NetworkUtils.sendPacketNoEvent(this.packets.poll());
      }
      if (this.packet != null) {
         NetworkUtils.sendPacketNoEvent(this.packet);
         this.packet = null;
      }
   }

   @EventTarget
   public void onMotion(EventMotion e) {
      Module scaffold = Nilore.getInstance().getModuleManager().getModule(Scaffold.class);
      if (scaffold.isEnabled()) {
         scaffold.toggle();
      } else {
         if (e.getType() == EventType.PRE) {
            mc.player.setDeltaMovement(0.0, 0.0, 0.0);
            if (this.stage == 1) {
               this.stage = 2;
               float rotationYaw = mc.player.getYRot();
               float rotationPitch = mc.player.getXRot();
               if (this.shouldRotate() && (this.lastYaw != rotationYaw || this.lastPitch != rotationPitch)) {
                  NetworkUtils.sendPacketNoEvent(new Rot(rotationYaw, rotationPitch, mc.player.onGround(), mc.player.horizontalCollision));

                  while (!this.packets.isEmpty()) {
                     NetworkUtils.sendPacketNoEvent((Packet<?>)this.packets.poll());
                  }

                  this.lastYaw = rotationYaw;
                  this.lastPitch = rotationPitch;
               }

               NetworkUtils.sendPacketNoEvent(this.packet);
            }

         }
      }
   }

   private static boolean isBowlFood(ItemStack stack) {
      return stack.is(Items.MUSHROOM_STEW) || stack.is(Items.RABBIT_STEW) || stack.is(Items.BEETROOT_SOUP) || stack.is(Items.SUSPICIOUS_STEW);
   }

   private boolean shouldRotate() {
      if (this.packet instanceof ServerboundUseItemPacket blockPlacement) {
         ItemStack item = mc.player.getItemInHand(blockPlacement.getHand());
         return !isBowlFood(item) && !(item.getItem() instanceof BowItem);
      } else {
         return this.packet instanceof ServerboundPlayerActionPacket playerDigging
            ? playerDigging.getAction() == Action.RELEASE_USE_ITEM && mc.player.getUseItem().getItem() instanceof BowItem
            : false;
      }
   }

   @EventTarget
   public void onMoveInput(EventMoveInput e) {
      e.setForward(0.0F);
      e.setStrafe(0.0F);
      e.setJump(false);
      e.setSneak(false);
   }

   @EventTarget
   public void onRespawn(EventRespawn e) {
      this.stage = 3;
      this.packet = null;
      this.toggle();
   }

   @EventTarget(1)
   public void onPacket(EventPacket e) {
      if (e.getPacket() instanceof ServerboundMovePlayerPacket) {
         e.setCancelled(true);
      } else if (e.getPacket() instanceof ServerboundPongPacket) {
         this.packets.offer((ServerboundPongPacket)e.getPacket());
         e.setCancelled(true);
      } else if (e.getPacket() instanceof ServerboundUseItemPacket || e.getPacket() instanceof ServerboundPlayerActionPacket) {
         this.packet = e.getPacket();
         this.stage = 1;
         e.setCancelled(true);
      } else if (e.getPacket() instanceof ClientboundPlayerPositionPacket) {
         while (!this.packets.isEmpty()) {
            NetworkUtils.sendPacketNoEvent((Packet<?>)this.packets.poll());
         }

         this.stage = 3;
         this.toggle();
      }
   }
}
