package tech.nilore.commands.impl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import tech.nilore.commands.Command;
import tech.nilore.commands.CommandInfo;
import tech.nilore.utils.ChatUtils;

/**
 * Reconnects to the server the player is currently on: {@code .reconnect} / {@code .rc}.
 *
 * <p>1.21.11 has no public {@code Connection#setListener}, so the old connection is simply closed and
 * {@code ConnectScreen} builds a fresh one. Suppressing the disconnect screen is not worth reaching
 * into the private field for — the connect screen replaces it immediately anyway.</p>
 */
@CommandInfo(
        name = "reconnect",
        description = "Reconnect to the current server",
        aliases = {"rc", "r"}
)
public class CommandReconnect extends Command {
    @Override
    public void onCommand(String[] args) {
        Minecraft minecraft = Minecraft.getInstance();
        ServerData serverData = minecraft.getCurrentServer();
        if (serverData == null || serverData.ip == null || serverData.ip.isEmpty()) {
            ChatUtils.addChatMessage("Not connected to a multiplayer server.");
            return;
        }

        if (minecraft.getConnection() != null) {
            Connection connection = minecraft.getConnection().getConnection();
            connection.disconnect(Component.literal("Reconnecting"));
        }

        ConnectScreen.startConnecting(new TitleScreen(), minecraft,
                ServerAddress.parseString(serverData.ip), serverData, false, null);
        ChatUtils.addChatMessage("Reconnecting to " + serverData.ip + "...");
    }

    @Override
    public String[] onTab(String[] args) {
        return new String[0];
    }
}
