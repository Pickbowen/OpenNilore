package tech.nilore.commands.impl;

import tech.nilore.Nilore;
import tech.nilore.commands.Command;
import tech.nilore.commands.CommandInfo;
import tech.nilore.exceptions.NoSuchModuleException;
import tech.nilore.modules.Module;
import tech.nilore.utils.ChatUtils;

@CommandInfo(
   name = "toggle",
   description = "Toggle a module",
   aliases = {"t"}
)
public class CommandToggle extends Command {
   @Override
   public void onCommand(String[] args) {
      if (args.length != 1) {
         ChatUtils.addChatMessage("§7Usage: §b.toggle §7<module>");
         return;
      }
      String moduleName = args[0];
      try {
         Module module = Nilore.getInstance().getModuleManager().getModule(moduleName);
         if (module == null) {
            ChatUtils.addChatMessage("§cInvalid module: §f" + moduleName);
            return;
         }
         module.toggle();
         ChatUtils.addChatMessage("§aToggled §f" + module.getName() + "§a -> §f"
                 + (module.isEnabled() ? "on" : "off") + "§a.");
      } catch (NoSuchModuleException e) {
         ChatUtils.addChatMessage("§cInvalid module: §f" + moduleName);
      }
   }

   @Override
   public String[] onTab(String[] args) {
      return Nilore.getInstance()
         .getModuleManager()
         .getModules()
         .stream()
         .map(Module::getName)
         .filter(name -> name.toLowerCase().startsWith(args.length == 0 ? "" : args[0].toLowerCase()))
         .toArray(String[]::new);
   }
}
