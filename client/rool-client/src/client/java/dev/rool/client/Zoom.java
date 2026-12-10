package dev.rool.client;

import net.minecraft.client.Minecraft;

/** Hold-to-zoom with a quick animation and optional scroll-wheel adjustment. */
public final class Zoom {
	private static double previous = 1.0;
	private static double current = 1.0;
	private static boolean zooming;

	private Zoom() {}

	public static boolean active() {
		return zooming;
	}

	/** Zoom factor to divide the field of view by, interpolated between ticks. */
	public static double factor(float partialTick) {
		return previous + (current - previous) * partialTick;
	}

	public static void scroll(double amount) {
		RoolConfig c = RoolClient.config;
		c.zoomLevel = RoolConfig.clampZoom(c.zoomLevel * (amount > 0 ? 1.12 : 1.0 / 1.12));
	}

	public static void tick(Minecraft mc) {
		RoolConfig c = RoolClient.config;
		boolean held = c.zoomEnabled && mc.player != null && Compat.screen(mc) == null && RoolClient.zoomKey.isDown();
		if (zooming && !held) {
			c.save(); // keeps a zoom level changed with the scroll wheel
		}
		zooming = held;

		double target = held ? c.zoomLevel : 1.0;
		previous = current;
		current = c.zoomSmooth ? current + (target - current) * 0.8 : target;
		if (Math.abs(current - target) < 0.001) {
			current = target;
		}
	}
}
