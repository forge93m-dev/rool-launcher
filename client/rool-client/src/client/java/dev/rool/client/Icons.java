package dev.rool.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * Flat icons for the mods, drawn from simple shapes. Each icon is rendered once into a small white
 * texture with smooth edges, then tinted to any colour and scaled where it is used.
 */
public final class Icons {
	private static final Map<String, Identifier> CACHE = new HashMap<>();

	private Icons() {}

	/* ------------------------------------------------------------- shapes */

	/** A signed distance: negative inside the shape, positive outside, in units of the 0..1 icon square. */
	private interface Sdf {
		double d(double x, double y);
	}

	private static Sdf circle(double cx, double cy, double r) {
		return (x, y) -> Math.hypot(x - cx, y - cy) - r;
	}

	private static Sdf ring(double cx, double cy, double r, double w) {
		return (x, y) -> Math.abs(Math.hypot(x - cx, y - cy) - r) - w / 2;
	}

	private static Sdf box(double cx, double cy, double hw, double hh, double r) {
		return (x, y) -> {
			double qx = Math.abs(x - cx) - (hw - r);
			double qy = Math.abs(y - cy) - (hh - r);
			return Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - r;
		};
	}

	private static Sdf boxRing(double cx, double cy, double hw, double hh, double r, double w) {
		Sdf b = box(cx, cy, hw, hh, r);
		return (x, y) -> Math.abs(b.d(x, y)) - w / 2;
	}

	private static Sdf seg(double ax, double ay, double bx, double by, double w) {
		return (x, y) -> {
			double px = x - ax;
			double py = y - ay;
			double ex = bx - ax;
			double ey = by - ay;
			double t = Math.max(0, Math.min(1, (px * ex + py * ey) / (ex * ex + ey * ey)));
			return Math.hypot(px - ex * t, py - ey * t) - w / 2;
		};
	}

	/** A filled polygon; points are x0, y0, x1, y1, ... */
	private static Sdf poly(double... p) {
		int n = p.length / 2;
		return (x, y) -> {
			double d = Double.MAX_VALUE;
			double s = 1;
			for (int i = 0, j = n - 1; i < n; j = i++) {
				double ix = p[i * 2];
				double iy = p[i * 2 + 1];
				double jx = p[j * 2];
				double jy = p[j * 2 + 1];
				double ex = jx - ix;
				double ey = jy - iy;
				double wx = x - ix;
				double wy = y - iy;
				double t = Math.max(0, Math.min(1, (wx * ex + wy * ey) / (ex * ex + ey * ey)));
				double bx = wx - ex * t;
				double by = wy - ey * t;
				d = Math.min(d, bx * bx + by * by);
				boolean c1 = y >= iy;
				boolean c2 = y < jy;
				boolean c3 = ex * wy > ey * wx;
				if ((c1 && c2 && c3) || (!c1 && !c2 && !c3)) {
					s = -s;
				}
			}
			return s * Math.sqrt(d);
		};
	}

	/** Part of a ring between two angles in degrees (0 is east, angles grow clockwise on screen). */
	private static Sdf arc(double cx, double cy, double r, double w, double fromDeg, double toDeg) {
		double a0 = Math.toRadians(fromDeg);
		double span = Math.toRadians(toDeg - fromDeg);
		double twoPi = Math.PI * 2;
		return (x, y) -> {
			double dx = x - cx;
			double dy = y - cy;
			double rel = (((Math.atan2(dy, dx) - a0) % twoPi) + twoPi) % twoPi;
			if (rel <= span) {
				return Math.abs(Math.hypot(dx, dy) - r) - w / 2;
			}
			double e1 = Math.hypot(x - (cx + r * Math.cos(a0)), y - (cy + r * Math.sin(a0)));
			double e2 = Math.hypot(x - (cx + r * Math.cos(a0 + span)), y - (cy + r * Math.sin(a0 + span)));
			return Math.min(e1, e2) - w / 2;
		};
	}

	private static Sdf hexagon(double cx, double cy, double r) {
		double[] p = new double[12];
		for (int i = 0; i < 6; i++) {
			double a = Math.toRadians(60 * i - 30);
			p[i * 2] = cx + r * Math.cos(a);
			p[i * 2 + 1] = cy + r * Math.sin(a);
		}
		return poly(p);
	}

	/* ------------------------------------------------------------- canvas */

	private static final class Canvas {
		final int N;
		final double[] cov;

		Canvas(int n) {
			N = n;
			cov = new double[n * n];
		}

		void fill(Sdf s) {
			apply(s, false);
		}

		void erase(Sdf s) {
			apply(s, true);
		}

		private void apply(Sdf s, boolean erase) {
			for (int py = 0; py < N; py++) {
				for (int px = 0; px < N; px++) {
					double c = Math.max(0, Math.min(1, 0.5 - s.d((px + 0.5) / N, (py + 0.5) / N) * N));
					int i = py * N + px;
					cov[i] = erase ? Math.min(cov[i], 1 - c) : Math.max(cov[i], c);
				}
			}
		}
	}

	private static void paint(String id, Canvas c) {
		switch (id) {
			case "zoom" -> {
				c.fill(ring(.44, .44, .28, .1));
				c.fill(seg(.65, .65, .88, .88, .13));
			}
			case "sprint" -> c.fill(poly(.62, .05, .22, .55, .47, .55, .38, .95, .78, .42, .53, .42));
			case "sneak" -> {
				c.fill(seg(.2, .3, .5, .55, .1));
				c.fill(seg(.5, .55, .8, .3, .1));
				c.fill(seg(.2, .55, .5, .8, .1));
				c.fill(seg(.5, .8, .8, .55, .1));
			}
			case "menus" -> {
				c.fill(boxRing(.5, .5, .38, .3, .07, .09));
				c.fill(seg(.14, .38, .86, .38, .08));
				c.fill(box(.32, .62, .1, .06, .02));
				c.fill(box(.64, .62, .16, .06, .02));
			}
			case "fps" -> {
				c.fill(arc(.5, .56, .34, .1, 150, 390));
				c.fill(seg(.5, .56, .68, .36, .09));
				c.fill(circle(.5, .56, .08));
			}
			case "ping" -> {
				double[] hs = {.1, .2, .32, .46};
				for (int i = 0; i < 4; i++) {
					c.fill(box(.2 + .2 * i, .88 - hs[i], .07, hs[i], .03));
				}
			}
			case "coords" -> {
				c.fill(circle(.5, .38, .26));
				c.fill(poly(.27, .5, .73, .5, .5, .92));
				c.erase(circle(.5, .38, .1));
			}
			case "armor" -> {
				c.fill(poly(.18, .14, .82, .14, .82, .52, .5, .92, .18, .52));
				c.erase(seg(.5, .28, .5, .66, .07));
			}
			case "potions" -> {
				c.fill(box(.5, .2, .1, .14, .03));
				c.fill(circle(.5, .62, .3));
				c.erase(circle(.42, .66, .06));
				c.erase(circle(.58, .55, .04));
			}
			case "target" -> {
				c.fill(ring(.5, .5, .26, .08));
				c.fill(seg(.5, .08, .5, .28, .08));
				c.fill(seg(.5, .72, .5, .92, .08));
				c.fill(seg(.08, .5, .28, .5, .08));
				c.fill(seg(.72, .5, .92, .5, .08));
				c.fill(circle(.5, .5, .06));
			}
			case "biome" -> {
				c.fill(poly(.5, .08, .76, .46, .24, .46));
				c.fill(poly(.5, .3, .86, .76, .14, .76));
				c.fill(box(.5, .86, .06, .1, .01));
			}
			case "compass" -> {
				c.fill(ring(.5, .5, .4, .08));
				c.fill(poly(.5, .2, .62, .5, .5, .8, .38, .5));
				c.erase(circle(.5, .5, .05));
			}
			case "itemcount" -> {
				c.fill(box(.5, .6, .36, .26, .06));
				c.fill(box(.5, .28, .2, .08, .04));
				c.erase(seg(.14, .52, .86, .52, .05));
				c.erase(box(.5, .66, .05, .06, .01));
			}
			case "sodium" -> {
				c.fill(hexagon(.5, .5, .44));
				c.erase(hexagon(.5, .5, .3));
				c.fill(circle(.5, .5, .1));
			}
			case "lithium" -> {
				c.fill(box(.5, .5, .24, .24, .05));
				for (int i = 0; i < 3; i++) {
					double v = .38 + .12 * i;
					c.fill(seg(v, .14, v, .28, .06));
					c.fill(seg(v, .72, v, .86, .06));
					c.fill(seg(.14, v, .28, v, .06));
					c.fill(seg(.72, v, .86, v, .06));
				}
				c.erase(box(.5, .5, .1, .1, .02));
			}
			case "ferritecore" -> {
				c.fill(box(.5, .45, .42, .2, .05));
				for (int i = 0; i < 5; i++) {
					c.fill(box(.2 + .15 * i, .78, .04, .08, .01));
				}
				for (int i = 0; i < 3; i++) {
					c.erase(box(.3 + .2 * i, .45, .07, .09, .02));
				}
			}
			case "immediatelyfast" -> {
				c.fill(seg(.2, .25, .48, .5, .11));
				c.fill(seg(.48, .5, .2, .75, .11));
				c.fill(seg(.5, .25, .78, .5, .11));
				c.fill(seg(.78, .5, .5, .75, .11));
			}
			case "entityculling" -> {
				c.fill(boxRing(.5, .5, .42, .22, .22, .09));
				c.fill(circle(.5, .5, .12));
			}
			case "person" -> {
				c.fill(circle(.5, .3, .2));
				c.fill(box(.5, .8, .32, .2, .1));
			}
			case "people" -> {
				c.fill(circle(.36, .32, .16));
				c.fill(box(.36, .8, .24, .17, .08));
				c.fill(circle(.7, .36, .14));
				c.fill(box(.7, .82, .2, .15, .07));
			}
			case "globe" -> {
				c.fill(ring(.5, .5, .4, .07));
				c.fill(ring(.5, .5, .17, .06));
				c.fill(seg(.1, .5, .9, .5, .06));
				c.fill(seg(.5, .1, .5, .9, .06));
			}
			case "gear" -> {
				c.fill(ring(.5, .5, .2, .14));
				for (int i = 0; i < 8; i++) {
					double a = Math.toRadians(i * 45);
					c.fill(seg(.5 + .3 * Math.cos(a), .5 + .3 * Math.sin(a), .5 + .42 * Math.cos(a), .5 + .42 * Math.sin(a), .12));
				}
			}
			case "mods" -> {
				c.fill(seg(.1, .3, .9, .3, .08));
				c.fill(circle(.35, .3, .13));
				c.fill(seg(.1, .7, .9, .7, .08));
				c.fill(circle(.65, .7, .13));
			}
			case "shirt" -> {
				c.fill(poly(.35, .14, .65, .14, .92, .3, .8, .48, .68, .41, .68, .86, .32, .86, .32, .41, .2, .48, .08, .3));
				c.erase(circle(.5, .12, .1));
			}
			case "crown" -> {
				c.fill(poly(.1, .76, .1, .28, .3, .5, .5, .2, .7, .5, .9, .28, .9, .76));
				c.erase(box(.5, .85, .4, .05, .01));
			}
			case "palette" -> {
				c.fill(circle(.5, .5, .42));
				c.erase(circle(.33, .4, .07));
				c.erase(circle(.55, .3, .07));
				c.erase(circle(.72, .48, .07));
				c.erase(circle(.62, .72, .1));
			}
			case "cube" -> {
				c.fill(hexagon(.5, .5, .44));
				c.erase(hexagon(.5, .5, .33));
				c.fill(seg(.5, .5, .5, .92, .08));
				c.fill(seg(.5, .5, .12, .28, .08));
				c.fill(seg(.5, .5, .88, .28, .08));
			}
			case "close" -> {
				c.fill(seg(.22, .22, .78, .78, .11));
				c.fill(seg(.78, .22, .22, .78, .11));
			}
			case "fullscreen" -> {
				c.fill(seg(.14, .14, .14, .38, .09));
				c.fill(seg(.14, .14, .38, .14, .09));
				c.fill(seg(.86, .14, .86, .38, .09));
				c.fill(seg(.86, .14, .62, .14, .09));
				c.fill(seg(.14, .86, .14, .62, .09));
				c.fill(seg(.14, .86, .38, .86, .09));
				c.fill(seg(.86, .86, .86, .62, .09));
				c.fill(seg(.86, .86, .62, .86, .09));
			}
			case "play" -> c.fill(poly(.3, .18, .84, .5, .3, .82));
			case "keyboard" -> {
				c.fill(boxRing(.5, .5, .42, .28, .08, .09));
				c.fill(circle(.3, .42, .055));
				c.fill(circle(.5, .42, .055));
				c.fill(circle(.7, .42, .055));
				c.fill(seg(.3, .62, .7, .62, .08));
			}
			default -> {
				// no picture for this id
			}
		}
	}

	private static final java.util.Set<String> KNOWN = java.util.Set.of("zoom", "sprint", "sneak", "menus", "fps", "ping", "coords", "armor", "potions", "target", "biome", "compass", "itemcount", "person", "people", "globe", "gear", "mods", "close", "fullscreen", "play", "keyboard", "shirt", "crown", "palette", "cube", "puzzle", "logout");

	/** Our icon names, and the Lucide picture (ISC licence, see icons/LICENSE-Lucide.txt) that stands in for each. */
	private static final Map<String, String> LUCIDE = Map.ofEntries(
		Map.entry("zoom", "zoom-in"), Map.entry("sprint", "footprints"), Map.entry("sneak", "arrow-down-to-line"),
		Map.entry("menus", "panel-top"), Map.entry("fps", "gauge"), Map.entry("ping", "wifi"), Map.entry("coords", "map-pin"),
		Map.entry("armor", "shield"), Map.entry("potions", "flask-conical"), Map.entry("target", "crosshair"),
		Map.entry("biome", "trees"), Map.entry("compass", "compass"), Map.entry("itemcount", "hash"),
		Map.entry("person", "user"), Map.entry("people", "users"), Map.entry("globe", "globe"), Map.entry("gear", "settings"),
		Map.entry("mods", "layout-grid"), Map.entry("shirt", "shirt"), Map.entry("crown", "crown"), Map.entry("palette", "palette"),
		Map.entry("cube", "box"), Map.entry("close", "x"), Map.entry("fullscreen", "maximize"), Map.entry("play", "play"),
		Map.entry("keyboard", "keyboard"), Map.entry("home", "house"), Map.entry("search", "search"), Map.entry("hud", "layout-dashboard"),
		Map.entry("sparkles", "sparkles"), Map.entry("chevron-down", "chevron-down"), Map.entry("chevron-up", "chevron-up"),
		Map.entry("chevron-left", "chevron-left"), Map.entry("chevron-right", "chevron-right"), Map.entry("check", "check"),
		Map.entry("sliders-horizontal", "sliders-horizontal"), Map.entry("toggle-right", "toggle-right"), Map.entry("layers", "layers"), Map.entry("scaling", "scaling"), Map.entry("type", "type"), Map.entry("clock", "clock"), Map.entry("sun", "sun"), Map.entry("cloud", "cloud"), Map.entry("move", "move"), Map.entry("zap", "zap"), Map.entry("list-checks", "list-checks"), Map.entry("camera", "camera"), Map.entry("eye", "eye"), Map.entry("heart", "heart"), Map.entry("monitor", "monitor"), Map.entry("puzzle", "puzzle"), Map.entry("logout", "log-out"));

	private static final Map<String, java.awt.image.BufferedImage> SOURCES = new HashMap<>();

	private static java.awt.image.BufferedImage source(String lucide) {
		return SOURCES.computeIfAbsent(lucide, k -> {
			try (java.io.InputStream in = Icons.class.getResourceAsStream("/assets/roolclient/icons/" + k + ".png")) {
				return in == null ? null : javax.imageio.ImageIO.read(in);
			} catch (Exception e) {
				return null;
			}
		});
	}

	public static boolean has(String id) {
		return KNOWN.contains(id) || (LUCIDE.containsKey(id) && source(LUCIDE.get(id)) != null);
	}

	/** The Lucide picture shrunk (averaging, so the lines stay smooth) to exactly n by n. */
	private static Identifier lucideTexture(String id, int n) {
		return CACHE.computeIfAbsent("L" + id + "@" + n, k -> {
			java.awt.image.BufferedImage src = source(LUCIDE.get(id));
			int sw = src.getWidth();
			int sh = src.getHeight();
			NativeImage image = new NativeImage(NativeImage.Format.RGBA, n, n, false);
			for (int py = 0; py < n; py++) {
				for (int px = 0; px < n; px++) {
					int x0 = px * sw / n;
					int x1 = Math.max(x0 + 1, (px + 1) * sw / n);
					int y0 = py * sh / n;
					int y1 = Math.max(y0 + 1, (py + 1) * sh / n);
					long sum = 0;
					int count = 0;
					for (int yy = y0; yy < y1; yy++) {
						for (int xx = x0; xx < x1; xx++) {
							sum += src.getRGB(xx, yy) >>> 24;
							count++;
						}
					}
					image.setPixelABGR(px, py, ((int) (sum / count)) << 24 | 0x00FFFFFF);
				}
			}
			return Ui.register("icon/l_" + id + "_" + n, image);
		});
	}

	private static Identifier texture(String id, int n) {
		return CACHE.computeIfAbsent(id + "@" + n, k0 -> {
			String k = id;
			Canvas c = new Canvas(n);
			paint(k, c);
			NativeImage image = new NativeImage(NativeImage.Format.RGBA, n, n, false);
			for (int py = 0; py < n; py++) {
				for (int px = 0; px < n; px++) {
					image.setPixelABGR(px, py, ((int) Math.round(c.cov[py * n + px] * 255)) << 24 | 0x00FFFFFF);
				}
			}
			return Ui.register("icon/" + k + "_" + n, image);
		});
	}

	/** Draws the icon for a feature id in the given colour. Returns false when there is no picture for it. */
	public static boolean draw(GuiGraphicsExtractor g, String id, int x, int y, int size, int argb) {
		if (!has(id)) {
			return false;
		}
		int n = Math.max(8, size * Ui.scale()); // drawn at exactly the size it is shown, so the edges stay smooth
		Identifier tex = LUCIDE.containsKey(id) && source(LUCIDE.get(id)) != null ? lucideTexture(id, n) : texture(id, n);
		Compat.blit(g, tex, x, y, 0f, 0f, size, size, n, n, n, n, argb);
		return true;
	}
}
