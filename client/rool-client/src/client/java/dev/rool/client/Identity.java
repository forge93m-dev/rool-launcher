package dev.rool.client;

import dev.rool.client.mixin.MinecraftUserAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.core.UUIDUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Optional;

/**
 * Changing the player's name from inside the game (offline accounts only have a name). The new name is used from now
 * on, for chat, servers and cosmetics, and is written to config/roolname.txt so the launcher can keep it.
 */
public final class Identity {
	private Identity() {}

	public static boolean valid(String name) {
		return name != null && name.matches("[A-Za-z0-9_]{3,16}");
	}

	public static boolean rename(String name) {
		if (!valid(name)) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		User old = mc.getUser();
		if (old.getName().equals(name)) {
			return true;
		}
		User next = new User(name, UUIDUtil.createOfflinePlayerUUID(name), old.getAccessToken(), old.getClientId(), old.getXuid());
		((MinecraftUserAccessor) mc).roolclient$setUser(next);
		try {
			Files.writeString(FabricLoader.getInstance().getConfigDir().resolve("roolname.txt"), name, StandardCharsets.UTF_8);
		} catch (IOException e) {
			RoolClient.LOGGER.warn("Could not remember the new name: {}", e.toString());
		}
		return true;
	}
}
