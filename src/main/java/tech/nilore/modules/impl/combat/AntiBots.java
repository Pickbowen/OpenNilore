package tech.nilore.modules.impl.combat;

import tech.nilore.Nilore;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventClientWorld;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventPacket;
import tech.nilore.events.impl.EventRespawn;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.utils.ChatUtils;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import com.mojang.authlib.GameProfile;
import it.unimi.dsi.fastutil.ints.IntListIterator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;

@ModuleInfo(
   name = "AntiBots",
   category = Category.COMBAT,
   description = "Prevents bots from attacking you"
)
public class AntiBots extends Module {
   private static final Map<UUID, String> uuidDisplayNames = new ConcurrentHashMap<>();
   private static final Map<Integer, String> entityIdDisplayNames = new ConcurrentHashMap<>();
   private static final Map<UUID, Long> uuids = new ConcurrentHashMap<>();
   private static final Set<Integer> ids = new HashSet<>();
   private static final Map<UUID, Long> respawnTime = new ConcurrentHashMap<>();
   private static final List<Player> exclude = new ArrayList<>();
   private final FloatValue respawnTimeValue = ValueBuilder.create(this, "Respawn Time")
      .setDefaultFloatValue(2500.0F)
      .setFloatStep(100.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(10000.0F)
      .build()
      .getFloatValue();
   public final BooleanValue checkShop = ValueBuilder.create(this, "Check Shop").setDefaultBooleanValue(true).build().getBooleanValue();
   public final BooleanValue checkInvisible = ValueBuilder.create(this, "Check Invisible").setDefaultBooleanValue(true).build().getBooleanValue();
   public final BooleanValue checkLatestBot = ValueBuilder.create(this, "Check LatestBot").setDefaultBooleanValue(true).build().getBooleanValue();

   public static boolean isBedWarsBot(Entity entity) {
      AntiBots module = (AntiBots)Nilore.getInstance().getModuleManager().getModule(AntiBots.class);
      if (module.respawnTimeValue.getCurrentValue() < 1.0F) {
         return false;
      } else {
         return !respawnTime.containsKey(entity.getUUID())
            ? false
            : (float)(System.currentTimeMillis() - respawnTime.get(entity.getUUID())) < module.respawnTimeValue.getCurrentValue();
      }
   }

   public static boolean isBot(Entity entity) {
      if (ids.contains(entity.getId())) {
         return true;
      }

      AntiBots module;
      try {
         module = (AntiBots)Nilore.getInstance().getModuleManager().getModule(AntiBots.class);
      } catch (Exception var3) {
         return false;
      }

      if (module == null || !module.isEnabled()) {
         return false;
      }

      if (entity instanceof Player player) {
         if (player.getGameProfile().name().isEmpty() && module.checkShop.getCurrentValue()) {
            return true;
         }

         if (module.checkLatestBot.getCurrentValue()) {
            if (exclude.contains(player)) {
               return false;
            }

            boolean noArmor = true;

            for (int slot = 36; slot <= 39; slot++) {
               if (!player.getInventory().getItem(slot).isEmpty()) {
                  noArmor = false;
                  break;
               }
            }

            boolean noWeapon = player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty();
            if (noArmor && noWeapon) {
               float yaw = Math.abs(Mth.wrapDegrees(player.getYRot()));
               if (yaw <= 0.0F || Math.abs(yaw - 90.0F) <= 0.0F || Math.abs(yaw - 180.0F) <= 0.0F) {
                  return true;
               }

               exclude.add(player);
            }
         }

         return !player.isAlive() || player.isInvisible() || player.getHealth() == 0.0F;
      } else {
         return true;
      }
   }

   @EventTarget
   public void bedWarsBot(EventPacket e) {
      if (e.getType() == EventType.RECEIVE && mc.level != null) {
         if (e.getPacket() instanceof ClientboundPlayerInfoUpdatePacket packet) {
            if (packet.actions().contains(Action.ADD_PLAYER)) {
               for (ClientboundPlayerInfoUpdatePacket.Entry entry : packet.entries()) {
                  GameProfile profile = entry.profile();
                  UUID id = profile.id();
                  respawnTime.put(id, System.currentTimeMillis());
               }
            }
         } else if (e.getPacket() instanceof ClientboundAnimatePacket packet) {
            Entity entity = mc.level.getEntity(packet.getId());
            if (entity != null && packet.getAction() == 0 && respawnTime.containsKey(entity.getUUID())) {
               respawnTime.remove(entity.getUUID());
            }
         }
      }
   }

   @EventTarget
   public void onRespawn(EventRespawn e) {
      uuidDisplayNames.clear();
      entityIdDisplayNames.clear();
      ids.clear();
      uuids.clear();
      exclude.clear();
   }

   @EventTarget
   public void onClientWorld(EventClientWorld e) {
      exclude.clear();
   }

   @Override
   public void onDisable() {
      exclude.clear();
   }

   @EventTarget
   public void onMotion(EventMotion e) {
      if (e.getType() == EventType.PRE) {
         for (Entry<UUID, Long> entry : uuids.entrySet()) {
            if (System.currentTimeMillis() - entry.getValue() > 500L) {
               ChatUtils.addChatMessage("Fake Staff Detected! (" + uuidDisplayNames.get(entry.getKey()) + ")");
               uuids.remove(entry.getKey());
            }
         }
      }
   }

   @EventTarget
   public void onPacket(EventPacket e) {
      if (e.getType() == EventType.RECEIVE) {
         if (e.getPacket() instanceof ClientboundPlayerInfoUpdatePacket packet) {
            if (packet.actions().contains(Action.ADD_PLAYER)) {
               for (ClientboundPlayerInfoUpdatePacket.Entry entry : packet.entries()) {
                  if (entry.displayName() != null && entry.displayName().getSiblings().isEmpty() && entry.gameMode() == GameType.SURVIVAL) {
                     UUID uuid = entry.profile().id();
                     uuids.put(uuid, System.currentTimeMillis());
                     uuidDisplayNames.put(uuid, entry.displayName().getString());
                  }
               }
            }
         } else if (e.getPacket() instanceof ClientboundAddEntityPacket packet) {
            if (packet.getType() == EntityType.PLAYER && uuids.containsKey(packet.getUUID())) {
               String displayName = uuidDisplayNames.get(packet.getUUID());
               ChatUtils.addChatMessage("Bot Detected! (" + displayName + ")");
               entityIdDisplayNames.put(packet.getId(), displayName);
               uuids.remove(packet.getUUID());
               ids.add(packet.getId());
            }
         } else if (e.getPacket() instanceof ClientboundRemoveEntitiesPacket packet) {
            IntListIterator iterator = packet.getEntityIds().iterator();

            while (iterator.hasNext()) {
               int entityId = iterator.nextInt();
               if (ids.contains(entityId)) {
                  String displayName = entityIdDisplayNames.get(entityId);
                  ChatUtils.addChatMessage("Bot Removed! (" + displayName + ")");
                  ids.remove(entityId);
               }
            }
         }
      }
   }
}
