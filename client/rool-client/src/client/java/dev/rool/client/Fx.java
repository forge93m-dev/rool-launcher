package dev.rool.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * How the menus answer a click: the button under it is pushed in for a moment and a small ring spreads from the pointer.
 * A screen tells it where the click was (in the units it draws in), asks each button how far it is pushed in, and draws
 * the ring last.
 */
public final class Fx {
	private static final float PRESS = 0.2f; // seconds
	private static final float RING = 0.34f;
	private static double px;
	private static double py;
	private static long at;

	private Fx() {}

	private static float since() {
		return at == 0 ? 10f : (System.nanoTime() - at) / 1_000_000_000f;
	}

	public static void click(double x, double y) {
		if (RoolClient.config.flag("menus.anim", true)) {
			px = x;
			py = y;
			at = System.nanoTime();
		}
	}

	/** 0 when the button is left alone, rising to 1 and back just after it was clicked. */
	public static float press(float x, float y, float w, float h) {
		float t = since();
		if (t >= PRESS || px < x || py < y || px >= x + w || py >= y + h) {
			return 0f;
		}
		return (float) Math.sin(Math.PI * t / PRESS);
	}

	public static void ring(GuiGraphicsExtractor g) {
		float t = since() / RING;
		if (t >= 1f) {
			return;
		}
		float left = 1f - t;
		float radius = Math.round(3 + 12 * (1f - left * left * left));
		Ui.ring(g, (float) px, (float) py, radius, 1.4f, 1f, ((int) (150 * left * left)) << 24 | 0xFFFFFF);
	}
}
