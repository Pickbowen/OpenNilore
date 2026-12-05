package tech.nilore.modules.impl.combat;

import tech.nilore.Nilore;
import tech.nilore.asm.patch.access.Access;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventAttack;
import tech.nilore.events.impl.EventUpdate;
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
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;

@ModuleInfo(
   name = "Criticals",
   description = "Critical Hit Target",
   category = Category.COMBAT
)
public class Criticals extends Module {
   public final ModeValue mode = ValueBuilder.create(this, "Mode")
      .setModes("Switch", "Stuck", "Packet")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();

   private int previousSlot = -1;
   private int attackCounter;
   private boolean fakeCritReady;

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
         if (this.mode.isCurrentMode("Stuck")) {
            this.attackCounter++;
            if (this.attackCounter % 2 == 0) {
               this.fakeCritReady = true;
            }
         }

         if (this.mode.isCurrentMode("Switch")) {
            this.selectSword();
         }

         return;
      }

      if (this.mode.isCurrentMode("Switch") && this.previousSlot != -1) {
         this.restoreSlot();
      }
   }

   @EventTarget
   public void onUpdate(EventUpdate event) {
      if (!this.mode.isCurrentMode("Stuck") || mc.player == null || mc.level == null) {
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

   /**
    * Reference {@code KillAura.isValidTarget}: the aim ray has to actually reach the box.
    *
    * <p>The local {@code Aura.isValidTarget} is a target-class filter with no ray at all, so testing
    * it here froze the motion whenever a legal target merely existed nearby — including while the
    * crosshair pointed somewhere else entirely.</p>
    */
   private boolean isAimedAt(Entity target) {
      if (mc.player == null || mc.screen != null) {
         return false;
      }

      Rotation active = RotationManager.getActiveRotation();
      return RotationUtils.isHovered(active.getYaw(), active.getPitch(), 3.0, target.getBoundingBox());
   }

   private void selectSword() {
      this.previousSlot = -1;
      Inventory inventory = mc.player.getInventory();
      int selected = (Integer)Access.get(inventory, "selected");
      int slot = -1;
      double best = 0.0;

      for (int i = 0; i < 9; i++) {
         ItemStack stack = inventory.getItem(i);
         if (stack.isEmpty() || selected == i) {
            continue;
         }

         double score = stack.isEnchanted() ? InventoryUtils.getEnchantmentLevel(Enchantments.SHARPNESS, stack) * 0.5 : 0.0;
         if (score > best) {
            best = score;
            slot = i;
         }
      }

      if (slot != -1 && selected != slot) {
         this.previousSlot = selected;
         Access.set(inventory, "selected", slot);
      }
   }

   private void restoreSlot() {
      Inventory inventory = mc.player.getInventory();
      Access.set(inventory, "selected", this.previousSlot);
      int selected = (Integer)Access.get(inventory, "selected");
      int carried = (Integer)Access.get(mc.gameMode, "carriedIndex");
      if (selected != carried) {
         Access.set(mc.gameMode, "carriedIndex", selected);
         mc.getConnection().send(new ServerboundSetCarriedItemPacket(selected));
      }

      this.previousSlot = -1;
   }

   public static boolean isPacketMode() {
      Module module = Nilore.getInstance().getModuleManager().getModule(Criticals.class);
      return module instanceof Criticals criticals && criticals.isEnabled() && criticals.mode.isCurrentMode("Packet");
   }
}
