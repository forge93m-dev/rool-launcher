package dev.rool.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.network.chat.Component;

/** Always-sprint and a toggleable sneak. Both work by holding the normal vanilla key down for the player. */
public final class Movement {
	private static boolean sprintForced;
	private static boolean sneakLatched;
	private static boolean sneakForced;

	private Movement() {}

	public static void tick(Minecraft mc) {
		RoolConfig c = RoolClient.config;
		Options o = mc.options;
		boolean inGame = mc.player != null && Compat.screen(mc) == null;

		while (RoolClient.sneakKey.consumeClick()) {
			if (c.toggleSneak && mc.player != null) {
				sneakLatched = !sneakLatched;
				PlayStats.used("Toggle Sneak");
				mc.player.sendOverlayMessage(Component.literal("Toggle sneak: " + (sneakLatched ? "ON" : "OFF")));
			}
		}
		if (!c.toggleSneak || mc.player == null) {
			sneakLatched = false;
		}
		// Pressing the real sneak key while latched turns it off again.
		if (sneakLatched && inGame) {
			boolean pressed = false;
			while (o.keyShift.consumeClick()) {
				pressed = true;
			}
			if (pressed) {
				sneakLatched = false;
				mc.player.sendOverlayMessage(Component.literal("Toggle sneak: OFF"));
			}
		}
		if (sneakLatched && inGame) {
			o.keyShift.setDown(true);
			sneakForced = true;
		} else if (sneakForced) {
			o.keyShift.setDown(false);
			sneakForced = false;
		}

		if (c.alwaysSprint && inGame) {
			o.keySprint.setDown(true);
			sprintForced = true;
		} else if (sprintForced) {
			o.keySprint.setDown(false);
			sprintForced = false;
		}
	}
}
