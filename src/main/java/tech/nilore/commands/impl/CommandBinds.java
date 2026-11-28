package tech.nilore.commands.impl;

import java.util.ArrayList;
import java.util.List;
import tech.nilore.Nilore;
import tech.nilore.commands.Command;
import tech.nilore.commands.CommandInfo;
import tech.nilore.configs.KeyNames;
import tech.nilore.modules.Module;
import tech.nilore.utils.ChatUtils;

@CommandInfo(
   name = "binds",
   description = "Show every bound key",
   aliases = {}
)
public class CommandBinds extends Command {
   @Override
   public void onCommand(String[] args) {
      List<String> lines = new ArrayList<>();
      for (Module module : Nilore.getInstance().getModuleManager().getModules()) {
         String key = KeyNames.display(module.getKey());
         if (!key.isEmpty()) {
            lines.add("§f" + key + " §7-> §b" + module.getName() + (module.isEnabled() ? "§a*" : ""));
         }
      }
      if (lines.isEmpty()) {
         ChatUtils.addChatMessage("§7No bound keys. §b.bind <module>§7 sets one.");
         return;
      }
      lines.sort(String.CASE_INSENSITIVE_ORDER);
      ChatUtils.addChatMessage("§7Bound keys (§f" + lines.size() + "§7):");
      for (String line : lines) {
         ChatUtils.addChatMessage(" §7- " + line);
      }
   }

   @Override
   public String[] onTab(String[] args) {
      return new String[0];
   }
}
