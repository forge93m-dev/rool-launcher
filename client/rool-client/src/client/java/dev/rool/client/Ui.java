package dev.rool.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * Smooth drawing helpers. Shapes are drawn at the screen's real pixel resolution (not in blocky GUI
 * pixels) using small anti-aliased corner textures that are generated once and tinted to any color, and
 * text uses a bundled smooth font instead of Minecraft's pixel font.
 */
public final class Ui {
	/**
	 * One copy of the font per whole number of screen pixels per unit, rasterised at exactly that size, so it is shown
	 * one texel to one pixel and stays sharp whatever the GUI scale is.
	 */
	private static final Style[] REGULARS = new Style[7];
	private static final Style[] BOLDS = new Style[7];

	static {
		for (int k = 1; k <= 6; k++) {
			REGULARS[k] = Style.EMPTY.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("roolclient", "ui_" + k)));
			BOLDS[k] = Style.EMPTY.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("roolclient", "ui_bold_" + k)));
		}
	}

	private static final Style HUD = Style.EMPTY.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("roolclient", "hud")));
	private static final Style HUD_BOLD = Style.EMPTY.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("roolclient", "hud_bold")));

	/** White anti-aliased discs by radius in device pixels; each corner of a rounded rectangle is a quarter of one. */
	private static final Map<Integer, Identifier> DISCS = new HashMap<>();
	private static final Map<Integer, Identifier> HEARTS = new HashMap<>();

	/** Counters for the developer self-test. */
	static int rectCalls;
	static int textCalls;

	private Ui() {}

	/* ------------------------------------------------------------------- text */

	private static boolean isIcon(char c) {
		return c >= '' && c <= '';
	}

	/**
	 * The text in the menus' font. Pictures that a resource pack or a mod puts into text (they are private-use
	 * letters of the game's own font) are kept in the game's font, so they still show.
	 */
	public static Component styled(String s, boolean bold) {
		int k = Math.max(1, Math.min(6, scale()));
		Style base = bold ? BOLDS[k] : REGULARS[k];
		boolean any = false;
		for (int i = 0; i < s.length() && !any; i++) {
			any = isIcon(s.charAt(i));
		}
		if (!any) {
			return Component.literal(s).withStyle(base);
		}
		net.minecraft.network.chat.MutableComponent out = Component.empty();
		StringBuilder run = new StringBuilder();
		boolean inIcon = false;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (isIcon(c) != inIcon && run.length() > 0) {
				out.append(Component.literal(run.toString()).withStyle(inIcon ? Style.EMPTY : base));
				run.setLength(0);
			}
			inIcon = isIcon(c);
			run.append(c);
		}
		out.append(Component.literal(run.toString()).withStyle(inIcon ? Style.EMPTY : base));
		return out;
	}

	public static int width(Font font, String s) {
		return font.width(styled(s, false));
	}

	public static int widthBold(Font font, String s) {
		return font.width(styled(s, true));
	}

	public static void text(GuiGraphicsExtractor g, Font font, String s, int x, int y, int color, boolean bold, boolean shadow) {
		textCalls++;
		g.text(font, styled(s, bold), x, y, color, shadow);
	}

	/** The HUD uses Inter, a more neutral font than the menus' Poppins. */
	public static int hudWidth(Font font, String s) {
		return font.width(Component.literal(s).withStyle(HUD));
	}

	public static int hudWidthBold(Font font, String s) {
		return font.width(Component.literal(s).withStyle(HUD_BOLD));
	}

	public static void hudText(GuiGraphicsExtractor g, Font font, String s, int x, int y, int color, boolean bold, boolean shadow) {
		textCalls++;
		g.text(font, Component.literal(s).withStyle(bold ? HUD_BOLD : HUD), x, y, color, shadow);
	}

	private static final Map<Integer, Identifier> LOGOS = new HashMap<>();
	private static int[] logoPixels;
	private static int logoSize;

	/**
	 * The Rool logo at exactly the size it is drawn (in screen pixels), shrunk from the big picture with
	 * an area average so the edges stay smooth. Tinted by argb (white keeps its own colours).
	 */
	public static void logo(GuiGraphicsExtractor g, int x, int y, int size, int argb) {
		int s = scale();
		int px = Math.max(8, size * s);
		Identifier tex = LOGOS.computeIfAbsent(px, Ui::makeLogo);
		if (tex == null) {
			return;
		}
		g.pose().pushMatrix();
		try {
			g.pose().scale(1f / s, 1f / s);
			Compat.blit(g, tex, x * s, y * s, 0f, 0f, px, px, px, px, px, px, argb);
		} finally {
			g.pose().popMatrix();
		}
	}

	private static Identifier makeLogo(int px) {
		try {
			if (logoPixels == null) {
				try (var in = Ui.class.getResourceAsStream("/assets/roolclient/textures/logo.png"); NativeImage src = NativeImage.read(in)) {
					logoSize = src.getWidth();
					logoPixels = src.getPixelsABGR();
				}
			}
			NativeImage out = new NativeImage(NativeImage.Format.RGBA, px, px, false);
			double step = logoSize / (double) px;
			for (int ty = 0; ty < px; ty++) {
				for (int tx = 0; tx < px; tx++) {
					int x0 = (int) Math.floor(tx * step);
					int x1 = Math.max(x0 + 1, (int) Math.ceil((tx + 1) * step));
					int y0 = (int) Math.floor(ty * step);
					int y1 = Math.max(y0 + 1, (int) Math.ceil((ty + 1) * step));
					double a = 0;
					double r = 0;
					double gr = 0;
					double b = 0;
					int n = 0;
					for (int sy = y0; sy < Math.min(y1, logoSize); sy++) {
						for (int sx = x0; sx < Math.min(x1, logoSize); sx++) {
							int p = logoPixels[sy * logoSize + sx];
							double al = ((p >>> 24) & 0xFF) / 255.0;
							a += al;
							r += (p & 0xFF) * al;
							gr += ((p >> 8) & 0xFF) * al;
							b += ((p >> 16) & 0xFF) * al;
							n++;
						}
					}
					int alpha = n == 0 ? 0 : (int) Math.round(a / n * 255);
					int rr = a == 0 ? 0 : (int) Math.round(r / a);
					int gg = a == 0 ? 0 : (int) Math.round(gr / a);
					int bb = a == 0 ? 0 : (int) Math.round(b / a);
					out.setPixelABGR(tx, ty, (alpha << 24) | (bb << 16) | (gg << 8) | rr);
				}
			}
			return register("logo/" + px, out);
		} catch (Exception e) {
			RoolClient.LOGGER.debug("Could not build the logo texture: {}", e.toString());
			return null;
		}
	}

	/* ----------------------------------------------------------------- shapes */

	/** Set to 2 while something is drawn at a fixed look (the menu, the HUD), whatever the real GUI scale is. */
	public static int scaleOverride;

	public static int scale() {
		if (scaleOverride > 0) {
			return scaleOverride;
		}
		return Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
	}

	/** Anti-aliased rounded rectangle. Coordinates and radius are in GUI units and may be fractional. */
	public static void roundRect(GuiGraphicsExtractor g, float x, float y, float w, float h, float r, int argb) {
		if ((argb >>> 24) == 0 || w <= 0 || h <= 0) {
			return;
		}
		rectCalls++;
		int s = scale();
		int px = Math.round(x * s);
		int py = Math.round(y * s);
		int pw = Math.round(w * s);
		int ph = Math.round(h * s);
		int pr = Math.max(0, Math.min(Math.round(r * s), Math.min(pw, ph) / 2));
		g.pose().pushMatrix();
		try {
			g.pose().scale(1f / s, 1f / s);
			if (pr < 2) {
				g.fill(px, py, px + pw, py + ph, argb);
				return;
			}
			g.fill(px + pr, py, px + pw - pr, py + pr, argb);
			g.fill(px, py + pr, px + pw, py + ph - pr, argb);
			g.fill(px + pr, py + ph - pr, px + pw - pr, py + ph, argb);
			Identifier disc = disc(pr);
			int size = pr * 2;
			Compat.blit(g, disc, px, py, 0f, 0f, pr, pr, size, size, argb);
			Compat.blit(g, disc, px + pw - pr, py, (float) pr, 0f, pr, pr, size, size, argb);
			Compat.blit(g, disc, px, py + ph - pr, 0f, (float) pr, pr, pr, size, size, argb);
			Compat.blit(g, disc, px + pw - pr, py + ph - pr, (float) pr, (float) pr, pr, pr, size, size, argb);
		} finally {
			g.pose().popMatrix();
		}
	}

	public static void circle(GuiGraphicsExtractor g, float cx, float cy, float radius, int argb) {
		roundRect(g, cx - radius, cy - radius, radius * 2, radius * 2, radius, argb);
	}

	/** A soft glow around a rounded rectangle, made of a few faint layers. */
	public static void shadow(GuiGraphicsExtractor g, float x, float y, float w, float h, float r, int spread, int maxAlpha) {
		for (int i = spread; i >= 1; i--) {
			float t = 1f - (i - 1f) / spread;
			int a = Math.round(maxAlpha * t * t / spread * 1.6f);
			roundRect(g, x - i, y - i, w + i * 2, h + i * 2, r + i, Math.min(a, 255) << 24);
		}
	}

	/** A smooth heart. */
	public static void heart(GuiGraphicsExtractor g, float x, float y, float size, int argb) {
		if ((argb >>> 24) == 0) {
			return;
		}
		int s = scale();
		int px = Math.round(x * s);
		int py = Math.round(y * s);
		int pixels = Math.max(4, Math.round(size * s));
		Identifier tex = HEARTS.computeIfAbsent(pixels, Ui::makeHeart);
		g.pose().pushMatrix();
		try {
			g.pose().scale(1f / s, 1f / s);
			Compat.blit(g, tex, px, py, 0f, 0f, pixels, pixels, pixels, pixels, argb);
		} finally {
			g.pose().popMatrix();
		}
	}

	/* --------------------------------------------------------------- textures */

	private static Identifier disc(int radius) {
		return DISCS.computeIfAbsent(radius, r -> {
			int size = r * 2;
			NativeImage image = new NativeImage(NativeImage.Format.RGBA, size, size, false);
			for (int py = 0; py < size; py++) {
				for (int px = 0; px < size; px++) {
					int inside = 0;
					for (int sy = 0; sy < 4; sy++) {
						for (int sx = 0; sx < 4; sx++) {
							double dx = px + (sx + 0.5) / 4 - r;
							double dy = py + (sy + 0.5) / 4 - r;
							if (dx * dx + dy * dy <= (double) r * r) {
								inside++;
							}
						}
					}
					image.setPixelABGR(px, py, (inside * 255 / 16) << 24 | 0x00FFFFFF);
				}
			}
			return register("disc/" + r, image);
		});
	}

	/** One soft white radial glow (opaque in the middle, fading out), tinted and scaled where it is drawn. */
	private static Identifier glowTexture;

	static Identifier glow() {
		if (glowTexture == null) {
			int n = 128;
			NativeImage image = new NativeImage(NativeImage.Format.RGBA, n, n, false);
			for (int py = 0; py < n; py++) {
				for (int px = 0; px < n; px++) {
					double d = Math.hypot(px + 0.5 - n / 2.0, py + 0.5 - n / 2.0) / (n / 2.0);
					double a = d >= 1 ? 0 : Math.pow(1 - d, 2.2);
					image.setPixelABGR(px, py, ((int) Math.round(a * 255)) << 24 | 0x00FFFFFF);
				}
			}
			glowTexture = register("glow", image);
		}
		return glowTexture;
	}

	private static Identifier makeHeart(int size) {
		NativeImage image = new NativeImage(NativeImage.Format.RGBA, size, size, false);
		for (int py = 0; py < size; py++) {
			for (int px = 0; px < size; px++) {
				int inside = 0;
				for (int sy = 0; sy < 3; sy++) {
					for (int sx = 0; sx < 3; sx++) {
						double x = ((px + (sx + 0.5) / 3) / size - 0.5) * 2.7;
						double y = (0.5 - (py + (sy + 0.5) / 3) / size) * 2.7 + 0.12;
						double v = x * x + y * y - 1;
						if (v * v * v - x * x * y * y * y <= 0) {
							inside++;
						}
					}
				}
				image.setPixelABGR(px, py, (inside * 255 / 9) << 24 | 0x00FFFFFF);
			}
		}
		return register("heart/" + size, image);
	}

	static Identifier register(String path, NativeImage image) {
		Identifier id = Identifier.fromNamespaceAndPath("roolclient", path);
		Compat.texture(id, () -> "roolclient " + path, image, true);
		return id;
	}
}
