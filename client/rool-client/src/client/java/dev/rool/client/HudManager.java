package dev.rool.client;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** Draws the enabled HUD elements on top of the game. */
public final class HudManager {
	private static long frame;

	private HudManager() {}

	/** Counts frames; elements use it to reuse what they worked out earlier in the same frame. */
	public static long frame() {
		return frame;
	}

	public static void nextFrame() {
		frame++;
	}

	public static void init() {
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("roolclient", "hud"), (graphics, delta) -> render(graphics));
	}

	/** When the loading screen of a world was last drawn; the world then fades in from its dark. */
	public static volatile long loadingSeen;

	private static void worldFade(GuiGraphicsExtractor g) {
		if (loadingSeen == 0) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (Compat.screen(mc) != null) {
			return;
		}
		float el = (System.nanoTime() - loadingSeen) / 1_000_000_000f;
		if (el > 1.2f) {
			loadingSeen = 0;
			return;
		}
		float t = Math.max(0f, Math.min(1f, (el - 0.2f) / 0.9f));
		float a = 1f - (1f - (1f - t) * (1f - t) * (1f - t)); // eases out: the dark leaves quickly at first, then slowly
		g.fill(0, 0, g.guiWidth(), g.guiHeight(), (Math.round(a * 255) << 24) | 0x0A0D12);
	}

	private static void render(GuiGraphicsExtractor g) {
		worldFade(g);
		nextFrame();
		long started = Prof.start();
		try {
			renderElements(g);
		} finally {
			Prof.stop("hud (all elements)", started);
		}
	}

	private static final java.util.Map<String, Float> APPEAR = new java.util.HashMap<>();
	private static long lastFrameNanos;

	/** Slides an element in from the nearest side edge while growing from its centre. */
	private static void drawEntering(GuiGraphicsExtractor g, HudFeature.Context ctx, HudFeature f, float shown) {
		float e = 1f - (float) Math.pow(1f - shown, 3);
		int[] p = f.placeScaled(ctx, g.guiWidth(), g.guiHeight());
		int[] size = f.scaledSize(ctx);
		float cx = p[0] + size[0] / 2f;
		float cy = p[1] + size[1] / 2f;
		float dir = cx < g.guiWidth() / 2f ? -1f : 1f;
		float k = 0.8f + 0.2f * e;
		g.pose().pushMatrix();
		try {
			g.pose().translate(dir * (1f - e) * 24f + cx * (1f - k), cy * (1f - k));
			g.pose().scale(k, k);
			f.drawScaled(g, ctx, g.guiWidth(), g.guiHeight());
		} finally {
			g.pose().popMatrix();
		}
	}

	private static void renderElements(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || Compat.screen(mc) instanceof RoolHudEditorScreen) {
			return; // the editor draws its own previews
		}
		HudFeature.Context ctx = new HudFeature.Context(mc, mc.font, false);
		long now = System.nanoTime();
		float dt = lastFrameNanos == 0 ? 0.016f : Math.min(0.1f, (now - lastFrameNanos) / 1_000_000_000f);
		lastFrameNanos = now;
		for (HudFeature f : Features.hud()) {
			// An element glides in when switched on and glides out when switched off.
			float target = f.enabled() ? 1f : 0f;
			float shown = APPEAR.getOrDefault(f.id, target);
			shown += (target - shown) * Math.min(1f, dt * 12f);
			if (Math.abs(target - shown) < 0.01f) {
				shown = target;
			}
			APPEAR.put(f.id, shown);
			if (shown <= 0f) {
				continue;
			}
			long sized = Prof.start();
			int w = f.width(ctx);
			int h = f.height(ctx);
			if (Prof.ON) {
				Prof.stop("hud:size", sized);
			}
			if (w <= 0 || h <= 0) {
				continue;
			}
			long t = Prof.start();
			if (shown >= 1f) {
				f.drawScaled(g, ctx, g.guiWidth(), g.guiHeight());
			} else {
				drawEntering(g, ctx, f, shown);
			}
			if (Prof.ON) {
				Prof.stop("hud:" + f.id, t);
			}
		}
	}
}
