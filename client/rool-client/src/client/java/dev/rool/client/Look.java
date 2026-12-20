package dev.rool.client;

import net.minecraft.resources.Identifier;

/** Rool Look: a colour style laid over the finished world picture, made with the game's own post-effect system. */
public final class Look {
	private Look() {}

	/** The presets, in the order the menu shows them. The names match the files made by scripts/gen-look.js. */
	public static final String[] PRESETS = {"vivid", "cinematic", "warm", "cool", "soft"};
	public static final String[] LABELS = {"Vivid", "Cinematic", "Warm", "Cool", "Soft"};
	public static final String[] STRENGTHS = {"Light", "Normal", "Strong"};

	public static int preset() {
		return Math.max(0, Math.min(PRESETS.length - 1, Math.round(RoolClient.config.number("look.preset", 0f))));
	}

	public static int strength() {
		return Math.max(0, Math.min(STRENGTHS.length - 1, Math.round(RoolClient.config.number("look.strength", 1f))));
	}

	/** The post effect to draw this frame, or null when Rool Look is off. */
	public static Identifier effect() {
		if (!RoolClient.config.flag("look", false)) {
			return null;
		}
		return Identifier.fromNamespaceAndPath("roolclient", "look_" + PRESETS[preset()] + "_" + (strength() + 1) + (RoolClient.config.flag("look.glow", false) ? "g" : ""));
	}
}
