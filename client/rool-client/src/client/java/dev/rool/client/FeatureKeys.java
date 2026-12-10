package dev.rool.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;

import java.util.HashMap;
import java.util.Map;

/** Switches a mod on or off when the key the player bound to it is pressed in the game. */
public final class FeatureKeys {
	private static final Map<String, Boolean> DOWN = new HashMap<>();

	private FeatureKeys() {}

	public static void tick(Minecraft mc) {
		if (RoolClient.config.keys.isEmpty()) {
			return; // no key is bound: nothing to look at
		}
		boolean inGame = mc.player != null && Compat.screen(mc) == null;
		for (Feature f : Features.all()) {
			if (f instanceof Feature.Installed) {
				continue;
			}
			int key = RoolClient.config.key(f.id);
			if (key < 0) {
				continue;
			}
			boolean down = inGame && Compat.keyDown(key);
			boolean was = DOWN.getOrDefault(f.id, false);
			DOWN.put(f.id, down);
			if (down && !was) {
				f.setEnabled(!f.enabled());
				RoolClient.config.save();
			}
		}
	}
}
