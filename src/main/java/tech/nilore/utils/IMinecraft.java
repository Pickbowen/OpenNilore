package tech.nilore.utils;

import net.minecraft.client.Minecraft;

/** Shared client handle for ported utilities. */
public interface IMinecraft {
   Minecraft mc = Minecraft.getInstance();
}
