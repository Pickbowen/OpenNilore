package tech.nilore.commands;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.Arrays;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;
import tech.nilore.Nilore;
import tech.nilore.modules.Module;

public final class ClientCommands {
   private static final List<String> KEY_NAMES = Arrays.asList(
      "none", "a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k", "l", "m",
      "n", "o", "p", "q", "r", "s", "t", "u", "v", "w", "x", "y", "z",
      "0", "1", "2", "3", "4", "5", "6", "7", "8", "9",
      "space", "tab", "enter", "escape", "backspace",
      "left.shift", "right.shift", "left.control", "right.control", "left.alt", "right.alt",
      "f1", "f2", "f3", "f4", "f5", "f6", "f7", "f8", "f9", "f10", "f11", "f12"
   );

   private static final SuggestionProvider<CommandSourceStack> MODULES = (context, builder) ->
      SharedSuggestionProvider.suggest(
         Nilore.getInstance().getModuleManager().getModules().stream().map(Module::getName), builder
      );

   private static final SuggestionProvider<CommandSourceStack> KEYS = (context, builder) ->
      SharedSuggestionProvider.suggest(KEY_NAMES, builder);

   private ClientCommands() {
   }

   public static void register() {
      NeoForge.EVENT_BUS.addListener(ClientCommands::onRegister);
   }

   private static void onRegister(RegisterClientCommandsEvent event) {
      event.getDispatcher().register(
         Commands.literal("bind")
            .then(
               Commands.argument("module", StringArgumentType.word())
                  .suggests(MODULES)
                  .executes(context -> run("bind", string(context, "module")))
                  .then(
                     Commands.argument("key", StringArgumentType.word())
                        .suggests(KEYS)
                        .executes(context -> run("bind", string(context, "module"), string(context, "key")))
                  )
            )
      );
      event.getDispatcher().register(
         Commands.literal("toggle")
            .then(
               Commands.argument("module", StringArgumentType.word())
                  .suggests(MODULES)
                  .executes(context -> run("toggle", string(context, "module")))
            )
      );
      event.getDispatcher().register(
         Commands.literal("config")
            .then(
               Commands.argument("action", StringArgumentType.greedyString())
                  .executes(context -> run("config", StringArgumentType.getString(context, "action").split(" ")))
            )
      );
      event.getDispatcher().register(
         Commands.literal("language")
            .then(
               Commands.argument("language", StringArgumentType.greedyString())
                  .executes(context -> run("language", StringArgumentType.getString(context, "language").split(" ")))
            )
      );
      event.getDispatcher().register(
         Commands.literal("proxy")
            .then(
               Commands.argument("address", StringArgumentType.greedyString())
                  .executes(context -> run("proxy", StringArgumentType.getString(context, "address").split(" ")))
            )
      );
   }

   private static String string(CommandContext<CommandSourceStack> context, String name) {
      return StringArgumentType.getString(context, name);
   }

   private static int run(String name, String... args) {
      Nilore.getInstance().getCommandManager().execute(name, args);
      return 1;
   }
}
