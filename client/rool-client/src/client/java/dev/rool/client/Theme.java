package dev.rool.client;

/** The menu's accent colour. The player picks one of the presets, or makes their own, on the Themes page. */
public final class Theme {
	public static final int[] COLORS = {0xFF2CDD85, 0xFF4C7DFF, 0xFFA78BFA, 0xFFEC4899, 0xFFF59E0B, 0xFF35D3E0};
	public static final String[] NAMES = {"Green", "Blue", "Purple", "Pink", "Orange", "Cyan", "Custom"};
	/** Presets plus the custom colour. */
	public static final int COUNT = 7;
	public static final int CUSTOM = 6;
	private static int cached = -1;

	private Theme() {}

	public static int index() {
		if (cached < 0) {
			cached = 1; // blue until the player picks another colour
			for (int i = 0; i < COUNT; i++) {
				if (RoolClient.config.flag("accent." + i, false)) {
					cached = i;
				}
			}
		}
		return cached;
	}

	public static void set(int i) {
		for (int j = 0; j < COUNT; j++) {
			RoolClient.config.setFlag("accent." + j, j == i);
		}
		cached = i;
		RoolClient.config.save();
	}

	/** The colour of one choice (the custom one is whatever the player mixed). */
	public static int swatch(int i) {
		return i == CUSTOM ? 0xFF000000 | RoolClient.config.color("accent.custom", 0x2CDD85) : COLORS[i];
	}

	public static int accent() {
		return swatch(index());
	}

	/** The accent blended toward the dark panel colour: 1 is the accent, 0 is the panel. */
	public static int dim(float f) {
		return mix(0xFF0D1016, accent(), f);
	}

	public static int mix(int from, int to, float t) {
		int a = (int) (((from >>> 24) & 0xFF) * (1 - t) + ((to >>> 24) & 0xFF) * t);
		int r = (int) (((from >> 16) & 0xFF) * (1 - t) + ((to >> 16) & 0xFF) * t);
		int g = (int) (((from >> 8) & 0xFF) * (1 - t) + ((to >> 8) & 0xFF) * t);
		int b = (int) ((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
		return (a << 24) | (r << 16) | (g << 8) | b;
	}
}
