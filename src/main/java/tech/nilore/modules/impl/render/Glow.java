package tech.nilore.modules.impl.render;

import tech.nilore.Nilore;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.InventoryUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.ModeValue;
import java.awt.Color;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.scores.PlayerTeam;

@ModuleInfo(
   name = "Glow",
   description = "Glow effect for entities",
   category = Category.RENDER
)
public class Glow extends Module {
   private static final int TEAMMATE_COLOR = new Color(0, 255, 140).getRGB();
   private static final int ENEMY_COLOR = new Color(255, 70, 70).getRGB();
   private static final int FALLBACK_COLOR = new Color(255, 255, 255).getRGB();
   private static final int CUSTOM_PLAYER_COLOR = new Color(90, 255, 120).getRGB();
   private static final int CUSTOM_ANIMAL_COLOR = new Color(120, 220, 255).getRGB();
   private static final int CUSTOM_MONSTER_COLOR = new Color(0, 210, 80).getRGB();
   private static final int CUSTOM_ITEM_COLOR = new Color(255, 215, 0).getRGB();
   private static final int GOD_CRYSTAL_COLOR = new Color(170, 60, 255).getRGB();
   private static final int GOD_AXE_COLOR = new Color(255, 215, 0).getRGB();
   private static final int GOD_TOTEM_COLOR = new Color(255, 150, 60).getRGB();
   private static final int GOD_BALL_COLOR = new Color(90, 255, 120).getRGB();
   BooleanValue players = ValueBuilder.create(this, "Player").setDefaultBooleanValue(true).build().getBooleanValue();
   BooleanValue items = ValueBuilder.create(this, "Items").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue mobs = ValueBuilder.create(this, "Mobs").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue animals = ValueBuilder.create(this, "Animals").setDefaultBooleanValue(false).build().getBooleanValue();
   BooleanValue arrows = ValueBuilder.create(this, "Arrows").setDefaultBooleanValue(false).build().getBooleanValue();
   public ModeValue mode = ValueBuilder.create(this, "Mode")
      .setModes("Teams", "Bedwars", "Custom")
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();
   public BooleanValue useArmorColor = ValueBuilder.create(this, "Use Armor Color")
      .setDefaultBooleanValue(true)
      .setVisibility(() -> this.mode.isCurrentMode("Bedwars"))
      .build()
      .getBooleanValue();
   public BooleanValue itemsGlow = ValueBuilder.create(this, "Items Glow").setDefaultBooleanValue(false).build().getBooleanValue();
   public BooleanValue godItems = ValueBuilder.create(this, "God Items")
      .setDefaultBooleanValue(true)
      .setVisibility(() -> this.itemsGlow.getCurrentValue())
      .build()
      .getBooleanValue();
   public BooleanValue bedwarsItems = ValueBuilder.create(this, "Bedwars Items")
      .setDefaultBooleanValue(false)
      .setVisibility(() -> this.itemsGlow.getCurrentValue())
      .build()
      .getBooleanValue();

   public static boolean shouldGlow(Entity entity) {
      Glow module = (Glow)Nilore.getInstance().getModuleManager().getModule(Glow.class);
      if (!module.isEnabled()) {
         return false;
      } else if (entity instanceof Player && module.players.getCurrentValue()) {
         return true;
      } else if (entity instanceof ItemEntity && module.items.getCurrentValue()) {
         return true;
      } else if (entity instanceof Mob && module.mobs.getCurrentValue()) {
         return true;
      } else {
         return entity instanceof Animal && module.animals.getCurrentValue() ? true : entity instanceof Arrow && module.arrows.getCurrentValue();
      }
   }

   public boolean isValidTarget(Entity entity) {
      if (!this.isEnabled() || entity == null || mc.player == null || entity == mc.player) {
         return false;
      } else if (entity instanceof Player player) {
         return player.isAlive();
      } else {
         return this.itemsGlow.getCurrentValue() && entity instanceof ItemEntity itemEntity
            ? this.getItemColor(itemEntity.getItem()) != -1
            : this.mode.isCurrentMode("Custom") && entity instanceof LivingEntity living && living.isAlive() && (entity instanceof Animal || entity instanceof Mob);
      }
   }

   public int computeInt(Entity entity) {
      if (entity == null) {
         return -1;
      }

      if (entity instanceof Player player && player.isAlive()) {
         int armorColor = this.getArmorColor(player);
         if (this.mode.isCurrentMode("Bedwars")) {
            return this.useArmorColor.getCurrentValue() ? armorColor : FALLBACK_COLOR;
         } else {
            return this.mode.isCurrentMode("Custom") ? CUSTOM_PLAYER_COLOR : (this.isTeammate(player) ? TEAMMATE_COLOR : ENEMY_COLOR);
         }
      } else {
         if (this.itemsGlow.getCurrentValue() && entity instanceof ItemEntity itemEntity) {
            int itemColor = this.getItemColor(itemEntity.getItem());
            if (itemColor != -1) {
               return itemColor;
            }
         }

         if (this.mode.isCurrentMode("Custom")) {
            if (entity instanceof Animal) {
               return CUSTOM_ANIMAL_COLOR;
            }

            if (entity instanceof Mob) {
               return CUSTOM_MONSTER_COLOR;
            }
         }

         PlayerTeam team = entity.getTeam();
         Integer color = team == null ? null : team.getColor().getColor();
         return color == null ? -1 : 0xFF000000 | color;
      }
   }

   private int getArmorColor(Player player) {
      for (int slot = 3; slot >= 2; slot--) {
         ItemStack stack = player.getInventory().getItem(36 + slot);
         if (InventoryUtils.isArmor(stack) && stack.is(ItemTags.DYEABLE)) {
            int color = DyedItemColor.getOrDefault(stack, 0);
            if (color != 0) {
               return color | 0xFF000000;
            }
         }
      }

      return FALLBACK_COLOR;
   }

   private int getItemColor(ItemStack stack) {
      if (stack.isEmpty()) {
         return -1;
      }

      if (this.godItems.getCurrentValue()) {
         int color = this.getGodItemColor(stack);
         if (color != -1) {
            return color;
         }
      }

      if (this.bedwarsItems.getCurrentValue()) {
         if (stack.is(Items.DIAMOND)) {
            return CUSTOM_ANIMAL_COLOR;
         }

         if (stack.is(Items.EMERALD)) {
            return CUSTOM_MONSTER_COLOR;
         }
      }

      return this.mode.isCurrentMode("Custom") ? CUSTOM_ITEM_COLOR : -1;
   }

   private int getGodItemColor(ItemStack stack) {
      if (stack.isEmpty()) {
         return -1;
      } else if (stack.is(Items.END_CRYSTAL)) {
         return GOD_CRYSTAL_COLOR;
      } else if (InventoryUtils.isGodAxe(stack)) {
         return GOD_AXE_COLOR;
      } else if (stack.is(Items.TOTEM_OF_UNDYING)) {
         return GOD_TOTEM_COLOR;
      } else {
         return InventoryUtils.isKBBall(stack) ? GOD_BALL_COLOR : -1;
      }
   }

   private boolean isTeammate(Player player) {
      PlayerTeam own = this.getTeam(mc.player);
      PlayerTeam other = this.getTeam(player);
      if (own != null && other != null) {
         if (own.getName().equals(other.getName())) {
            return true;
         }

         Integer ownColor = own.getColor() == null ? null : own.getColor().getColor();
         Integer otherColor = other.getColor() == null ? null : other.getColor().getColor();
         return ownColor != null && ownColor.equals(otherColor);
      } else {
         return false;
      }
   }

   private PlayerTeam getTeam(Player player) {
      if (player == null || mc.getConnection() == null) {
         return null;
      }

      PlayerInfo info = mc.getConnection().getPlayerInfo(player.getUUID());
      return info == null ? null : info.getTeam();
   }
}
