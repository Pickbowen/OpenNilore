package tech.nilore.commands;

import tech.nilore.Nilore;
import tech.nilore.commands.impl.CommandBind;
import tech.nilore.commands.impl.CommandBinds;
import tech.nilore.commands.impl.CommandConfig;
import tech.nilore.commands.impl.CommandHelp;
import tech.nilore.commands.impl.CommandLanguage;
import tech.nilore.commands.impl.CommandProxy;
import tech.nilore.commands.impl.CommandReconnect;
import tech.nilore.commands.impl.CommandToggle;
import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventClientChat;
import tech.nilore.utils.ChatUtils;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;

public class CommandManager {
   public static final String PREFIX = ".";
   public final Map<String, Command> aliasMap = new HashMap<>();

   private static CommandManager instance;

   public static CommandManager getInstance() {
      return instance;
   }

   /** Every registered command once, in registration order (aliases folded). */
   public Collection<Command> getCommands() {
      return Collections.unmodifiableCollection(new LinkedHashSet<>(this.aliasMap.values()));
   }

   public CommandManager() {
      instance = this;
      try {
         this.initCommands();
      } catch (Exception var2) {
         throw new RuntimeException(var2);
      }

      Nilore.getInstance().getEventManager().register(this);
   }

   private void initCommands() {
      this.registerCommand(new CommandBind());
      this.registerCommand(new CommandBinds());
      this.registerCommand(new CommandToggle());
      this.registerCommand(new CommandConfig());
      this.registerCommand(new CommandHelp());
      this.registerCommand(new CommandLanguage());
      this.registerCommand(new CommandReconnect());
      this.registerCommand(new CommandProxy());
   }

   private void registerCommand(Command command) {
      command.initCommand();
      this.aliasMap.put(command.getName().toLowerCase(), command);

      for (String alias : command.getAliases()) {
         this.aliasMap.put(alias.toLowerCase(), command);
      }
   }

   /** Resolves a command by name or alias, or {@code null} when unknown. */
   public Command lookup(String nameOrAlias) {
      return nameOrAlias == null ? null : this.aliasMap.get(nameOrAlias.toLowerCase());
   }

   public void execute(String name, String... args) {
      Command command = this.aliasMap.get(name.toLowerCase());
      if (command != null) {
         command.onCommand(args);
      }
   }

   @EventTarget
   public void onChat(EventClientChat e) {
      if (this.dispatchChatMessage(e.getMessage())) {
         e.setCancelled(true);
      }
   }

   /**
    * Executes {@code message} if it is a client command (leading {@link #PREFIX}).
    *
    * <p>The chat screen calls this before vanilla looks at the text, and cancels the submission when
    * it returns {@code true}; the {@link EventClientChat} listener uses the same path so both entry
    * points behave identically.</p>
    *
    * @return {@code true} when the message was a client command and must not reach the server
    */
   public boolean dispatchChatMessage(String message) {
      if (message == null) {
         return false;
      }
      String trimmed = message.trim();
      if (!trimmed.startsWith(PREFIX) || trimmed.length() <= PREFIX.length()) {
         return false;
      }
      String chatMessage = trimmed.substring(PREFIX.length());
      String[] arguments = chatMessage.split(" ");
      String alias = arguments[0].toLowerCase();
      Command command = this.aliasMap.get(alias);
      if (command == null) {
         ChatUtils.addChatMessage("§cUnknown command §f." + alias + "§c. Type §b.help§c for the list.");
         return true;
      }
      String[] args = new String[arguments.length - 1];
      System.arraycopy(arguments, 1, args, 0, args.length);
      try {
         command.onCommand(args);
      } catch (RuntimeException e) {
         ChatUtils.addChatMessage("§c.command failed: §f" + e);
      }
      return true;
   }
}
