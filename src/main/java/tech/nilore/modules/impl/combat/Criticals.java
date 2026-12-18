package tech.nilore.modules.impl.combat;

import tech.nilore.Nilore;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventAttack;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.InventoryUtils;
import tech.nilore.utils.movement.MovementFreezeManager;
import tech.nilore.utils.rotation.Rotation;
import tech.nilore.utils.rotation.RotationManager;
import tech.nilore.utils.rotation.RotationUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.ModeValue;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;

@ModuleInfo(
   name = "Criticals",
   description = "Critical Hit Target",
   category = Category.COMBAT
)
public class Criticals extends Module {
   public static ModeValue mode;

   private int previousSlot = -1;
   private int attackCounter;
   private boolean fakeCritReady;

   public Criticals() {
      mode = ValueBuilder.create(this, "Mode")
         .setModes("Switch", "Stuck", "Packet")
         .setDefaultModeIndex(0)
         .build()
         .getModeValue();
   }

   @Override
   public void onDisable() {
      this.previousSlot = -1;
      this.attackCounter = 0;
      this.fakeCritReady = false;
      MovementFreezeManager.performActionEx();
   }

   @EventTarget
   public void onAttack(EventAttack event) {
      if (mc.player == null) {
         return;
      }

      if (event.getType() == EventType.PRE) {
         if (isMode("Stuck")) {
            this.attackCounter++;
            if (this.attackCounter % 2 == 0) {
               this.fakeCritReady = true;
            }
         }

         if (isMode("Switch")) {
            this.selectSword();
         }

         return;
      }

      if (isMode("Switch") && this.previousSlot != -1) {
         this.restoreSlot();
      }
   }

   @EventTarget
   public void onMotion(EventMotion event) {
      if (event.getType() != EventType.PRE || !isMode("Stuck") || mc.player == null || mc.level == null) {
         return;
      }

      if (Aura.target != null && this.isAimedAt(Aura.target)) {
         if (mc.player.fallDistance > 0.0F && !this.fakeCritReady && mc.player.getDeltaMovement().y < 0.05) {
            MovementFreezeManager.performAction();
         } else if (this.fakeCritReady) {
            this.fakeCritReady = false;
         }
      } else {
         this.attackCounter = 0;
      }
   }

   private boolean isAimedAt(Entity target) {
      if (mc.player == null || mc.screen != null) {
         return false;
      }

      Rotation active = RotationManager.getActiveRotation();
      return RotationUtils.isHovered(active.getYaw(), active.getPitch(), 3.0, target.getBoundingBox());
   }

   private void selectSword() {
      this.previousSlot = -1;
      int selected = (Integer)Access.get(mc.player.getInventory(), "selected");
      int slot = -1;
      double best = 0.0;
      InventoryMenu menu = mc.player.inventoryMenu;

      for (int i = 36; i < 45; i++) {
         ItemStack stack = menu.getSlot(i).getItem();
         if (stack.isEmpty() || selected == i - 36) {
            continue;
         }

         double score = stack.isEnchanted() ? InventoryUtils.getEnchantmentLevel(Enchantments.SHARPNESS, stack) * 0.5 : 0.0;
         if (score > best) {
            best = score;
            slot = i - 36;
         }
      }

      if (slot != -1 && selected != slot) {
         this.previousSlot = selected;
         Access.set(mc.player.getInventory(), "selected", slot);
      }
   }

   private void restoreSlot() {
      Access.set(mc.player.getInventory(), "selected", this.previousSlot);
      int selected = (Integer)Access.get(mc.player.getInventory(), "selected");
      int carried = (Integer)Access.get(mc.gameMode, "carriedIndex");
      if (selected != carried) {
         Access.set(mc.gameMode, "carriedIndex", selected);
         if (mc.getConnection() != null) {
            mc.getConnection().send(new ServerboundSetCarriedItemPacket(selected));
         }
      }

      this.previousSlot = -1;
   }

   private static boolean isMode(String name) {
      return mode != null && mode.isCurrentMode(name);
   }

   public static boolean isPacketMode() {
      Module module = Nilore.getInstance().getModuleManager().getModule(Criticals.class);
      return module instanceof Criticals criticals && criticals.isEnabled() && isMode("Packet");
   }
}
