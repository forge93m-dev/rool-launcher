package dev.rool.client;

import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * Opens another mod's settings screen by pressing that mod's own "open settings" key for the player, after the
 * Rool menu has closed. Nothing happens when the key is not bound.
 */
public final class SettingsOpener {
	private static String pending;
	private static int wait;

	private SettingsOpener() {}

	public static void request(String keyName) {
		pending = keyName;
		wait = 2; // let the menu close first
	}

	public static void tick(Minecraft mc) {
		if (pending == null) {
			return;
		}
		if (wait-- > 0 || Compat.screen(mc) != null) {
			return;
		}
		String name = pending;
		pending = null;
		for (KeyMapping k : mc.options.keyMappings) {
			if (k.getName().equals(name)) {
				var key = KeyMappingHelper.getBoundKeyOf(k);
				if (key.getValue() != -1) {
					KeyMapping.click(key);
				}
				return;
			}
		}
	}
}
