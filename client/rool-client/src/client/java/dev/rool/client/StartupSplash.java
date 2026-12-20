package dev.rool.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * What is drawn while the game loads: the logo appears in the middle and moves up, the name comes in under it,
 * and a thin ring turns below, the way Windows 11 starts. Pictures are made here with the Java drawing classes,
 * because the game's own fonts are not loaded yet at this point.
 */
public final class StartupSplash {
	private static long start = -1;
	private static long last;
	private static float clock;
	private static boolean backgroundReady;
	private static final Map<String, Identifier> CACHE = new HashMap<>();
	private static final Map<String, int[]> SIZES = new HashMap<>();
	private static Font base;
	private static final java.util.concurrent.ConcurrentHashMap<String, BufferedImage> READY = new java.util.concurrent.ConcurrentHashMap<>();
	private static final java.util.Set<String> STARTED = java.util.concurrent.ConcurrentHashMap.newKeySet();

	/** The picture is drawn on another thread (the first one costs a good part of a second), and used once it is done. */
	private static Identifier async(String key, java.util.function.Supplier<BufferedImage> maker) {
		Identifier id = CACHE.get(key);
		if (id != null) {
			return id;
		}
		BufferedImage done = READY.remove(key);
		if (done != null) {
			// a texture path may only hold a-z, 0-9 and a few signs, and a world's name can hold anything
			id = register("splash/" + Integer.toHexString(key.hashCode()) + "_" + key.length(), done);
			CACHE.put(key, id);
			SIZES.put(key, new int[] {done.getWidth(), done.getHeight()});
			return id;
		}
		if (STARTED.add(key)) {
			Thread th = new Thread(() -> READY.put(key, maker.get()), "rool-splash");
			th.setDaemon(true);
			th.start();
		}
		return null;
	}

	private StartupSplash() {
	}

	/** The loading screen may leave once its animation has been seen in full (the game itself is not drawing while it loads). */
	public static boolean finished() {
		if (start < 0) {
			return true;
		}
		// the chosen menu background (a video starts ffmpeg) gets loaded in the meantime, so the menu shows it at once
		boolean waited = backgroundReady || (System.nanoTime() - start) > 12_000_000_000L;
		return clock >= 2.6f && waited;
	}

	public static void reset() {
		start = -1;
	}

	private static float ease(float t) {
		t = Math.max(0f, Math.min(1f, t));
		return 1f - (1f - t) * (1f - t) * (1f - t);
	}

	private static int white(float a) {
		return (Math.round(Math.max(0f, Math.min(1f, a)) * 255) << 24) | 0xFFFFFF;
	}

	/** alpha is how much of the whole loading picture is still visible (it goes down while the game fades out). */
	public static void draw(GuiGraphicsExtractor g, float alpha) {
		long now = System.nanoTime();
		if (start < 0) {
			start = now;
			last = now;
			clock = 0f;
			RoolClient.LOGGER.info("Startup screen first drawn {} ms after the game process started", System.currentTimeMillis() - java.lang.management.ManagementFactory.getRuntimeMXBean().getStartTime());
		}
		// The loading screen is only drawn now and then while the game works, so its clock moves by the frames
		// that were drawn, at most a thirtieth of a second each; a freeze does not skip the animation.
		clock += Math.min(0.034f, (now - last) / 1_000_000_000f);
		last = now;
		float t = clock;
		if (!backgroundReady) {
			backgroundReady = LiveBackground.warm(g.guiWidth(), g.guiHeight());
		}
		int w = g.guiWidth();
		int h = g.guiHeight();
		int s = Ui.scale();
		int logo = Math.max(40, Math.min(88, Math.round(Math.min(w, h) * 0.16f)));
		int cy = h / 2;
		float move = ease((t - 0.5f) / 0.6f);
		int rise = Math.round(logo * 0.85f);
		int logoY = Math.round(cy - logo / 2f - move * rise);
		// no fade-in: the first frames come while the game is still busy, so the logo is simply there at full strength
		Ui.logo(g, (w - logo) / 2, logoY, logo, white(alpha));

		// the name, under the moved logo
		float nameIn = ease((t - 0.9f) / 0.45f);
		int nameGui = Math.max(10, logo / 3);
		int[] size = new int[2];
		Identifier name = nameTexture(nameGui * s, size);
		ringTexture(Math.max(18, logo / 3) * s * 2); // start it early so it is ready when it is needed
		ringTexture(24 * s * 2);
		int finalLogoBottom = cy - logo / 2 - rise + logo;
		int nameY = finalLogoBottom + Math.max(6, logo / 8) + Math.round((1 - nameIn) * 6);
		if (name != null && nameIn > 0.01f) {
			drawPhysical(g, name, w / 2f - size[0] / (2f * s), nameY, size[0], size[1], s, white(nameIn * alpha));
		}

		// the ring
		float ringIn = ease((t - 1.3f) / 0.45f);
		if (ringIn > 0.01f) {
			int ringGui = Math.max(18, logo / 3);
			float ry = nameY + (size[1] / (float) s) + Math.max(14, logo / 3) + ringGui / 2f;
			drawRing(g, w / 2f, ry, ringGui, t, ringIn * alpha);
		}
	}

	/** The turning ring, centred on cx, cy; time sets where it is. */
	private static void drawRing(GuiGraphicsExtractor g, float cx, float cy, int ringGui, float time, float alpha) {
		int s = Ui.scale();
		Identifier ring = ringTexture(ringGui * s * 2);
		if (ring == null) {
			return;
		}
		float u = (time * 0.85f) % 1f;
		float angle = (float) (2 * Math.PI * (u + 0.12 * Math.sin(2 * Math.PI * u)));
		g.pose().pushMatrix();
		try {
			g.pose().translate(cx, cy);
			g.pose().rotate(angle);
			g.pose().scale(1f / s, 1f / s);
			int px = ringGui * s;
			int big = px * 2;
			Compat.blit(g, ring, -px / 2, -px / 2, 0f, 0f, px, px, big, big, big, big, white(alpha));
		} finally {
			g.pose().popMatrix();
		}
	}

	private static long worldLast = -1;
	private static long worldFirst;
	private static int worldFrames;
	private static long worldMaxGap;
	private static float worldClock;

	/** While a world loads: a dark screen, the world's name and the ring. */
	public static void drawLoading(GuiGraphicsExtractor g, net.minecraft.client.Minecraft mc, String fallback) {
		long now = System.nanoTime();
		if (worldLast < 0 || now - worldLast > 1_500_000_000L) {
			if (worldFrames > 0) {
				RoolClient.LOGGER.info("World loading screen: {} frames in {} ms, longest wait between frames {} ms", worldFrames, (worldLast - worldFirst) / 1_000_000L, worldMaxGap / 1_000_000L);
			}
			worldClock = 0f; // a new loading screen starts its animation again
			worldFrames = 0;
			worldMaxGap = 0;
			worldFirst = now;
			worldLast = now;
		}
		long gap = now - worldLast;
		worldFrames++;
		worldMaxGap = Math.max(worldMaxGap, gap);
		// a long pause in drawing (the game is busy) must not make the ring jump when drawing starts again
		worldClock += Math.min(0.05f, gap / 1_000_000_000f);
		worldLast = now;
		HudManager.loadingSeen = now;
		int w = g.guiWidth();
		int h = g.guiHeight();
		g.fill(0, 0, w, h, 0xFF0A0D12);
		String name = fallback;
		try {
			var server = mc.getSingleplayerServer();
			if (server != null) {
				name = server.getWorldData().getLevelName();
			} else if (mc.getCurrentServer() != null) {
				name = mc.getCurrentServer().name;
			}
		} catch (Throwable ignored) {
			// the name is only decoration
		}
		float in = ease(worldClock / 0.4f);
		int s = Ui.scale();
		int cy = h / 2;
		int[] size = new int[2];
		Identifier tex = plainNameTexture(name, 22 * s, size);
		if (tex != null) {
			drawPhysical(g, tex, w / 2f - size[0] / (2f * s), cy - 28 + (1 - in) * 6, size[0], size[1], s, white(in));
		}
		drawRing(g, w / 2f, cy + 16, 24, worldClock, in);
	}

	private static void drawPhysical(GuiGraphicsExtractor g, Identifier tex, float x, float y, int pw, int ph, int s, int argb) {
		g.pose().pushMatrix();
		try {
			g.pose().translate(x, y);
			g.pose().scale(1f / s, 1f / s);
			Compat.blit(g, tex, 0, 0, 0f, 0f, pw, ph, pw, ph, pw, ph, argb);
		} finally {
			g.pose().popMatrix();
		}
	}

	private static Font font() {
		if (base == null) {
			try (java.io.InputStream in = StartupSplash.class.getResourceAsStream("/assets/roolclient/font/outfit_semibold.ttf")) {
				base = Font.createFont(Font.TRUETYPE_FONT, in);
			} catch (Exception e) {
				base = new Font(Font.SANS_SERIF, Font.BOLD, 12);
			}
		}
		return base;
	}

	/** "Rool Client" with the second word in the accent colour, drawn at the size it will be shown at. */
	private static Identifier nameTexture(int px, int[] size) {
		int accent = Theme.accent();
		String key = "name" + px + "_" + Integer.toHexString(accent);
		Identifier id = async(key, () -> makeName(px, accent));
		int[] sz = SIZES.get(key);
		if (sz != null) {
			size[0] = sz[0];
			size[1] = sz[1];
		} else {
			size[0] = px * 5;
			size[1] = Math.round(px * 1.4f);
		}
		return id;
	}

	private static BufferedImage makeName(int px, int accent) {
		Font f = font().deriveFont(Font.PLAIN, (float) px);
		BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		Graphics2D pg = probe.createGraphics();
		pg.setFont(f);
		java.awt.FontMetrics fm = pg.getFontMetrics();
		int w1 = fm.stringWidth("Rool ");
		int w2 = fm.stringWidth("Client");
		int tw = w1 + w2 + 4;
		int th = fm.getHeight() + 4;
		int ascent = fm.getAscent();
		pg.dispose();
		BufferedImage img = new BufferedImage(tw, th, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g2 = img.createGraphics();
		g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g2.setFont(f);
		g2.setColor(Color.WHITE);
		g2.drawString("Rool ", 2, ascent + 2);
		g2.setColor(new Color(accent & 0xFFFFFF));
		g2.drawString("Client", 2 + w1, ascent + 2);
		g2.dispose();
		return img;
	}

	/** A world's name in white at the size it is shown, drawn smooth (made off the render thread like the others). */
	private static Identifier plainNameTexture(String text, int px, int[] size) {
		String key = "wn" + px + "_" + text;
		Identifier id = async(key, () -> makePlain(text, px));
		int[] sz = SIZES.get(key);
		if (sz == null) {
			return null;
		}
		size[0] = sz[0];
		size[1] = sz[1];
		return id;
	}

	/** Letters the main font does not have (Cyrillic, for one) come from the system's own font. */
	private static BufferedImage makePlain(String text, int px) {
		Font main = font().deriveFont(Font.PLAIN, (float) px);
		Font backup = new Font(Font.SANS_SERIF, Font.BOLD, px);
		// split the text into runs that one font can draw
		java.util.List<String> runs = new java.util.ArrayList<>();
		java.util.List<Font> fonts = new java.util.ArrayList<>();
		StringBuilder run = new StringBuilder();
		Font current = null;
		for (int i = 0; i < text.length(); ) {
			int cp = text.codePointAt(i);
			i += Character.charCount(cp);
			Font use = main.canDisplay(cp) ? main : backup;
			if (current != null && use != current) {
				runs.add(run.toString());
				fonts.add(current);
				run.setLength(0);
			}
			current = use;
			run.appendCodePoint(cp);
		}
		if (current != null) {
			runs.add(run.toString());
			fonts.add(current);
		}
		BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		Graphics2D pg = probe.createGraphics();
		int tw = 4;
		int ascent = 0;
		int height = 0;
		for (int i = 0; i < runs.size(); i++) {
			java.awt.FontMetrics fm = pg.getFontMetrics(fonts.get(i));
			tw += fm.stringWidth(runs.get(i));
			ascent = Math.max(ascent, fm.getAscent());
			height = Math.max(height, fm.getHeight());
		}
		pg.dispose();
		BufferedImage img = new BufferedImage(Math.max(4, tw), height + 4, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g2 = img.createGraphics();
		g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g2.setColor(Color.WHITE);
		int x = 2;
		for (int i = 0; i < runs.size(); i++) {
			g2.setFont(fonts.get(i));
			g2.drawString(runs.get(i), x, ascent + 2);
			x += g2.getFontMetrics().stringWidth(runs.get(i));
		}
		g2.dispose();
		return img;
	}

	/** A thin open ring, like the one Windows 11 turns while it starts. */
	private static Identifier ringTexture(int px) {
		return async("ring" + px, () -> makeRing(px));
	}

	private static BufferedImage makeRing(int px) {
		int ss = 4;
		int n = px * ss;
		BufferedImage big = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g2 = big.createGraphics();
		g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		float stroke = Math.max(2f, px * 0.09f) * ss;
		g2.setStroke(new java.awt.BasicStroke(stroke, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
		g2.setColor(Color.WHITE);
		float pad = stroke / 2f + ss;
		g2.draw(new Arc2D.Float(pad, pad, n - 2 * pad, n - 2 * pad, 20, 250, Arc2D.OPEN));
		g2.dispose();
		BufferedImage small = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < px; y++) {
			for (int x = 0; x < px; x++) {
				int sum = 0;
				for (int dy = 0; dy < ss; dy++) {
					for (int dx = 0; dx < ss; dx++) {
						sum += big.getRGB(x * ss + dx, y * ss + dy) >>> 24;
					}
				}
				small.setRGB(x, y, ((sum / (ss * ss)) << 24) | 0xFFFFFF);
			}
		}
		return small;
	}

	private static Identifier register(String path, BufferedImage img) {
		NativeImage image = new NativeImage(NativeImage.Format.RGBA, img.getWidth(), img.getHeight(), false);
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				int argb = img.getRGB(x, y);
				int a = argb >>> 24;
				int r = (argb >> 16) & 0xFF;
				int gr = (argb >> 8) & 0xFF;
				int b = argb & 0xFF;
				image.setPixelABGR(x, y, (a << 24) | (b << 16) | (gr << 8) | r);
			}
		}
		return Ui.register(path, image);
	}
}
