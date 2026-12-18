package tech.nilore.modules.impl.misc;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.api.types.EventType;
import tech.nilore.events.impl.EventAttack;
import tech.nilore.events.impl.EventClientWorld;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.events.impl.EventPacket;
import tech.nilore.events.impl.EventRespawn;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.modules.impl.combat.AntiBots;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.files.FileManager;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

@ModuleInfo(
   name = "KillSay",
   description = "击杀玩家后发送自定义消息",
   category = Category.MISC
)
public class KillSay extends Module {
   private static final String DEFAULT_TEXT = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
   private static final Pattern RANDOM_PATTERN = Pattern.compile("\\{random(?::(\\d+))?\\}");
   private static final List<String> defaultMessages = List.of(
      "# KillSay新建文本文档。{name} 是击杀玩家名称占位符, {random} 随机5个字符, {random:10} 随机10个字符",
      "Ｌ {name}!",
      "ＦＷ {name}",
      "{name} 不要忘记每天朗读《欣欣茎》！",
      "{name} 一破！卧龙出山 你已被 southside 客户端击毙",
      "{name} 双连！一战成名 你已被 southside 客户端击毙",
      "{name} 三连！举世皆惊 你已被 southside 客户端击毙",
      "{name} 四连！天下无敌 你已被 southside 客户端击毙",
      "{name} 五连！诛天灭地 你已被 southside 客户端击毙"
   );
   public static Set<String> attackedPlayers = new CopyOnWriteArraySet<>();
   private final List<BooleanValue> values = new ArrayList<>();
   private final Map<Integer, Long> lastAttackTimes = new ConcurrentHashMap<>();
   private final Random random = new Random();
   private volatile List<String> killMessages = List.of();

   public KillSay() {
      createFile();
   }

   private static Path getPath() {
      return FileManager.clientFolder.toPath().resolve("killsay.txt");
   }

   private static void createFile() {
      Path path = getPath();
      if (!Files.exists(path)) {
         try {
            Files.createDirectories(path.getParent());
            Files.write(path, defaultMessages, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
         } catch (IOException var2) {
         }
      }
   }

   @Override
   public void onEnable() {
      loadFile();
      this.lastAttackTimes.clear();
   }

   @Override
   public void onDisable() {
      this.lastAttackTimes.clear();
      attackedPlayers.clear();
   }

   private void loadFile() {
      Path path = getPath();
      List<String> list = new ArrayList<>();

      try {
         if (Files.exists(path)) {
            for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
               String text = line.trim();
               if (!text.isEmpty() && !text.startsWith("#")) {
                  list.add(text);
               }
            }
         }
      } catch (IOException var5) {
      }

      if (list.isEmpty()) {
         for (BooleanValue value : this.values) {
            if (value.getCurrentValue()) {
               list.add(value.getName());
            }
         }
      }

      this.killMessages = List.copyOf(list);
   }

   private String formatText(String text) {
      Matcher matcher = RANDOM_PATTERN.matcher(text);
      StringBuilder builder = new StringBuilder();

      while (matcher.find()) {
         int length = 5;
         if (matcher.group(1) != null) {
            try {
               length = Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException var10) {
               length = 50;
            }
         }

         length = Math.max(1, Math.min(50, length));
         StringBuilder builder2 = new StringBuilder(length);

         for (int i = 0; i < length; i++) {
            builder2.append(DEFAULT_TEXT.charAt(this.random.nextInt(DEFAULT_TEXT.length())));
         }

         matcher.appendReplacement(builder, builder2.toString());
      }

      matcher.appendTail(builder);
      return builder.toString();
   }

   @EventTarget
   public void onAttack(EventAttack e) {
      if (e.getType() == EventType.POST && e.getTarget() instanceof Player player && player != mc.player && !AntiBots.isBot(player)) {
         this.lastAttackTimes.put(player.getId(), System.currentTimeMillis());
      }
   }

   @EventTarget
   public void onPacket(EventPacket e) {
      if (e.getType() != EventType.RECEIVE || mc.level == null || mc.player == null) {
         return;
      }

      if (e.getPacket() instanceof ClientboundEntityEventPacket packet) {
         if (packet.getEventId() == 3) {
            this.updateEntity(packet.getEntity(mc.level));
         }
      } else if (e.getPacket() instanceof ClientboundRemoveEntitiesPacket packet) {
         for (int id : packet.getEntityIds()) {
            Entity entity = mc.level.getEntity(id);
            if (entity != null) {
               this.updateEntity(entity);
            }
         }
      }
   }

   private void updateEntity(Entity entity) {
      if (entity instanceof Player player
         && mc.level != null
         && mc.player != null
         && player != mc.player
         && !AntiBots.isBot(player)
         && (this.lastAttackTimes.remove(player.getId()) != null || attackedPlayers.contains(player.getGameProfile().name()))) {
         List<String> messages = this.killMessages;
         if (mc.getConnection() != null && !messages.isEmpty()) {
            String name = player.getGameProfile() != null ? player.getGameProfile().name() : player.getName().getString();
            String message = messages.get(this.random.nextInt(messages.size())).replace("{name}", name);
            attackedPlayers.remove(name);
            if (message.contains("%s")) {
               message = String.format(message, name);
            }
            mc.getConnection().sendChat(this.formatText(message));
         }
      }
   }

   @EventTarget
   public void onMotion(EventMotion e) {
      if (e.getType() == EventType.PRE && !this.lastAttackTimes.isEmpty()) {
         long now = System.currentTimeMillis();
         this.lastAttackTimes.entrySet().removeIf(entry -> now - entry.getValue() > 15000L);
      }
   }

   @EventTarget
   public void onClientWorld(EventClientWorld e) {
      this.lastAttackTimes.clear();
      attackedPlayers.clear();
   }

   @EventTarget
   public void onRespawn(EventRespawn e) {
      this.lastAttackTimes.clear();
      attackedPlayers.clear();
   }

   public List<BooleanValue> getValues() {
      return this.values;
   }
}
