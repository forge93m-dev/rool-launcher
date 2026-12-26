package dev.rool.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.DoubleConsumer;

/**
 * The Rool Client menu, in the style of Feather Client: a header with tabs, filter chips and a search
 * box, and a scrollable grid of mod cards with a favorite heart, an options button and an
 * Enabled/Disabled button. Everything is drawn by hand with smooth, anti-aliased shapes and a smooth font.
 */
public class RoolMenuScreen extends Screen {
	private static final int ACCENT_2 = 0xFF35D3E0;
	private static final int PANEL = 0x940E121E;
	private static final int BORDER = 0x2EFFFFFF;
	private static final int CARD = 0x80060812;
	private static final int CARD_HOVER = 0x99202842;
	private static final int CARD_BORDER = 0x18FFFFFF;
	private static final int TEXT = 0xFFF5F5F7;
	private static final int MUTED = 0xFFB9C0D0;
	private static final int OFF = 0xFF3A404C;
	/** Dark text on a white pill. */
	private static final int INK = 0xFF191536;
	private static final int HEART = 0xFFFF5D6C;

	private static final String[] NAV = {"All mods", "HUD", "Movement", "Camera", "Favorites", "Cosmetics", "Settings", "About"};
	private static final int SIDEBAR = 128;
	private static final String[] NAV_SUB = {"Everything Rool Client can do.", "Elements drawn on your screen.", "Walk, sprint and sneak your way.", "Zoom and look around.", "Mods you marked with a heart.", "Capes and extras.", "How the menus and HUD behave.", "Keys and version."};
	private static final String[] FILTERS = {"All", "HUD", "Movement", "Camera", "Performance", "Quality", "Visuals", "Utility", "Favorites"};

	/** Average time spent drawing the menu, for the developer self-test. */
	static double averageFrameMillis;
	static double maxFrameMillis;
	static int lastRects;
	static int lastTexts;
	private static int frames;

	private final Screen parent;
	private int tab = 7; // 7 is the Home page
	private Feature open;
	private String filter = "All";
	private int savedBlur = -1;
	/** The mod whose card is opened out in the grid to show its settings, and how tall those settings were last measured. */
	private Feature expanded;
	/** Settings inside an opened card are plain rows on the card, not boxes of their own. */
	private boolean flatRows;
	private final Map<String, Float> settingsHeight = new HashMap<>();

	private final StringBuilder search = new StringBuilder();
	private boolean searchFocus;
	private boolean textInputOn;

	private float scroll;
	private float scrollTarget;
	private float maxScroll;
	private int gridTop;
	private int gridBottom;

	private long lastFrame = System.nanoTime();
	private float openT;
	private float openE;
	private boolean closing;
	private float pageScroll; // a mod's settings page scrolls on its own
	private float pageTarget;
	private float pageVel;
	private int panelBottom;
	private float scrollVel; // momentum: each wheel notch adds speed, friction slows it
	private Feature.Setting binding; // the key setting waiting for a key press
	private String expandedColor; // the colour row whose sliders are open
	private float fadeMul = 1f; // extra fade for the page that is animating in
	private long viewStart = System.nanoTime();
	private String lastView = "";
	private float navPillY = -1;
	private float navTargetY = -1;
	private final Map<String, Float> anims = new HashMap<>();
	private final Map<String, ItemStack> stacks = new HashMap<>();
	private final List<Hit> hits = new ArrayList<>();
	private Hit dragging;
	/** Where the mouse was at the last press or drag. */
	private float pointerX;

	public RoolMenuScreen(Screen parent) {
		super(Component.literal("Rool Client"));
		this.parent = parent;
	}

	/** Used by the developer self-test: clicks the centre of the first drawn control (a sidebar entry). */
	/** Opens on a given page: 0 Mods, 1 Cosmetics, 2 About, 3 Settings, 4 Keybinds, 5 Themes. */
	/** Opens straight on one mod's settings page. */
	void showFeature(Feature f) {
		this.tab = 0;
		this.open = f;
	}

	void showTab(int t) {
		this.tab = t;
		this.open = null;
	}

	void debugExpand(String key) {
		expandedColor = key;
	}

	void debugScrollTo(float y) {
		scrollTarget = y;
		scroll = y;
	}

	String debugScroll() {
		return "scroll=" + scroll + " target=" + scrollTarget + " max=" + maxScroll + " gridTop=" + gridTop + " gridBottom=" + gridBottom;
	}

	boolean debugClick() {
		if (hits.isEmpty()) {
			return false;
		}
		Hit h = hits.get(Math.min(1, hits.size() - 1)); // the "Mods" entry
		return mouseClicked(new MouseButtonEvent(h.x + h.w / 2.0, h.y + h.h / 2.0, new net.minecraft.client.input.MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
	}

	/** Developer self-test: shows a mod's settings inside the panel. */
	boolean debugEmbed(String modId) {
		for (Feature f : Features.all()) {
			if (f instanceof Feature.Installed inst && inst.modId.equals(modId)) {
				return openEmbedded(inst);
			}
		}
		return false;
	}

	private String debugHoverId;

	/** Developer self-test: pretends the mouse is over this cosmetic. */
	void debugSearch(String text) {
		for (int i = 0; i < text.length(); i++) {
			charTyped(new net.minecraft.client.input.CharacterEvent(text.charAt(i)));
		}
	}

	void debugScroll(int cards) {
		cosFlip(cards);
	}

	void debugHover(String id) {
		this.debugHoverId = id;
	}

	/** Takes hold of the player on the Cosmetics page, moves the mouse this far and comes closer. */
	void debugTurn(int by, int notches) {
		for (Hit h : hits) {
			if (h.drag && h.w == 200) {
				h.action.accept(0);
				dragging = h;
				pointerX += by;
				h.action.accept(0);
				dragging = null;
			}
		}
		CosmeticPreview.zoom(notches);
	}

	void debugCosmeticSlot(String slot) {
		this.cosmeticSlot = slot;
		cosAt.remove(slot);
		cosStripTo = -1f;
		CosmeticPreview.face(slot);
	}

	/** Used by the developer self-test to show a specific page. */
	void debugShow(int tabIndex, String featureId, String filterName) {
		this.tab = tabIndex;
		if (tabIndex == 5) {
			expandedColor = "themes.customCustom color";
		}
		this.filter = filterName;
		this.open = null;
		if (featureId != null) {
			for (Feature f : Features.all()) {
				if (f.id.equals(featureId)) {
					this.open = f;
				}
			}
		}
	}

	/* ------------------------------------------------------------------ model */

	/** A clickable area from the last drawn frame. Sliders receive the pointer position as 0..1. */
	private static final class Hit {
		final int x;
		final int y;
		final int w;
		final int h;
		final boolean drag;
		final DoubleConsumer action;
		int clipTop = Integer.MIN_VALUE;
		int clipBottom = Integer.MAX_VALUE;

		Hit(int x, int y, int w, int h, boolean drag, DoubleConsumer action) {
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			this.drag = drag;
			this.action = action;
		}

		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h && my >= clipTop && my < clipBottom;
		}

		double fraction(double mx) {
			return Math.max(0, Math.min(1, (mx - x) / (double) w));
		}
	}

	/* --------------------------------------------------------------- helpers */

	private float anim(String key, float target, float dt, float speed) {
		float v = anims.getOrDefault(key, target);
		v += (target - v) * Math.min(1f, dt * speed);
		if (Math.abs(v - target) < 0.002f) {
			v = target;
		}
		anims.put(key, v);
		return v;
	}

	private int c(int argb) {
		int a = (int) (((argb >>> 24) & 0xFF) * openE * fadeMul);
		return (a << 24) | (argb & 0xFFFFFF);
	}

	private static int mix(int from, int to, float t) {
		int a = (int) (((from >>> 24) & 0xFF) * (1 - t) + ((to >>> 24) & 0xFF) * t);
		int r = (int) (((from >> 16) & 0xFF) * (1 - t) + ((to >> 16) & 0xFF) * t);
		int g = (int) (((from >> 8) & 0xFF) * (1 - t) + ((to >> 8) & 0xFF) * t);
		int b = (int) ((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
		return (a << 24) | (r << 16) | (g << 8) | b;
	}

	/** Smooth 0..1 ramp that starts fast and settles. */
	private static float easeOut(float t) {
		t = Math.max(0f, Math.min(1f, t));
		return 1f - (1f - t) * (1f - t) * (1f - t);
	}

	private static boolean inside(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	private void round(GuiGraphicsExtractor g, float x, float y, float w, float h, int color, float r) {
		Ui.roundRect(g, x, y, w, h, r, c(color));
	}

	private int tw(String s) {
		return Ui.width(this.font, s);
	}

	private void text(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		Ui.text(g, this.font, s, x, y, c(color), false, false);
	}

	private void bold(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		Ui.text(g, this.font, s, x, y, c(color), true, false);
	}

	private void centered(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
		text(g, s, cx - tw(s) / 2, y, color);
	}

	/** Shortened texts are remembered: working out where to cut a line means measuring it many times, too slow to repeat every frame. */
	private final Map<String, String> fitted = new HashMap<>();

	private String fit(String s, int maxWidth) {
		String key = maxWidth + ":" + Ui.scale() + ":" + s;
		String known = fitted.get(key);
		if (known != null) {
			return known;
		}
		String result;
		if (tw(s) <= maxWidth) {
			result = s;
		} else {
			// cut by halving the range, not one letter at a time
			int lo = 1;
			int hi = s.length() - 1;
			while (lo < hi) {
				int mid = (lo + hi + 1) / 2;
				if (tw(s.substring(0, mid) + "..") <= maxWidth) {
					lo = mid;
				} else {
					hi = mid - 1;
				}
			}
			result = s.substring(0, lo) + "..";
		}
		if (fitted.size() > 4000) {
			fitted.clear();
		}
		fitted.put(key, result);
		return result;
	}

	private List<String> wrap(String s, int maxWidth) {
		List<String> lines = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		for (String word : s.split(" ")) {
			String test = cur.length() == 0 ? word : cur + " " + word;
			if (tw(test) > maxWidth && cur.length() > 0) {
				lines.add(cur.toString());
				cur = new StringBuilder(word);
			} else {
				cur = new StringBuilder(test);
			}
		}
		if (cur.length() > 0) {
			lines.add(cur.toString());
		}
		return lines;
	}

	private Hit click(Hit hit) {
		hits.add(hit);
		return hit;
	}

	private void playClick() {
		UiSound.click();
	}

	/** Three small sliders: the "options" icon. */
	private void drawOptionsIcon(GuiGraphicsExtractor g, float x, float y, int color) {
		round(g, x, y + 1.0f, 8, 1.0f, color, 0.5f);
		round(g, x, y + 4.0f, 8, 1.0f, color, 0.5f);
		round(g, x, y + 7.0f, 8, 1.0f, color, 0.5f);
		Ui.circle(g, x + 5.5f, y + 1.5f, 1.6f, c(color));
		Ui.circle(g, x + 2.5f, y + 4.5f, 1.6f, c(color));
		Ui.circle(g, x + 5.0f, y + 7.5f, 1.6f, c(color));
	}

	private ItemStack stackFor(Feature f) {
		ItemStack s = stacks.get(f.id);
		if (s == null) {
			try {
				s = new ItemStack(f.icon);
				stacks.put(f.id, s);
			} catch (RuntimeException e) {
				return null; // items are not ready before a world loads
			}
		}
		return s;
	}

	/** Draws the feature's item at the given scale, or a lettered tile when items are not available. */
	private void drawIcon(GuiGraphicsExtractor g, Feature f, int x, int y, float scale) {
		ItemStack stack = stackFor(f);
		int size = Math.round(16 * scale);
		if (stack != null) {
			g.pose().pushMatrix();
			try {
				g.pose().translate(x, y);
				g.pose().scale(scale, scale);
				g.item(stack, 0, 0);
			} catch (RuntimeException e) {
				stacks.remove(f.id);
			} finally {
				g.pose().popMatrix();
			}
			return;
		}
		round(g, x, y, size, size, (0x30000000 | (Theme.accent() & 0xFFFFFF)), size * 0.3f);
		String letter = f.name.substring(0, 1);
		bold(g, letter, x + size / 2 - Ui.widthBold(this.font, letter) / 2, y + size / 2 - 5, Theme.accent());
	}

	/** A small item icon at the given scale; nothing is drawn while items are not ready (before a world loads). */
	private void drawItemIcon(GuiGraphicsExtractor g, String key, Item item, int x, int y, float scale) {
		ItemStack stack = stacks.get(key);
		if (stack == null) {
			try {
				stack = new ItemStack(item);
				stacks.put(key, stack);
			} catch (RuntimeException e) {
				return;
			}
		}
		g.pose().pushMatrix();
		try {
			g.pose().translate(x, y);
			g.pose().scale(scale, scale);
			g.item(stack, 0, 0);
		} catch (RuntimeException e) {
			stacks.remove(key);
		} finally {
			g.pose().popMatrix();
		}
	}

	private static final String[] NAV_ICONS = {"fps", "person", "keyboard", "gear"};
	private static final int NAV_H = 16;

	/**
	 * One sidebar entry. Returns the y of the next one. An icon below 100 is a flat shape, from 100 on it is
	 * a drawn icon; count is the small number on the right (or null).
	 */
	private int navEntry(GuiGraphicsExtractor g, int px, int y, String label, int icon, boolean active, int mx, int my, float dt, Runnable action, String count) {
		// the entries slide in one after the other when the menu opens
		float enter = easeOut(((System.nanoTime() - shownAt) / 1_000_000_000f - 0.04f - 0.02f * navIndex++) / 0.28f);
		float savedFade = fadeMul;
		fadeMul = savedFade * enter;
		px -= Math.round((1f - enter) * 14f);
		int sw = SIDEBAR;
		boolean hover = inside(mx, my, px + 10, y, sw - 15, NAV_H);
		float t = anim("nav:" + label, active ? 1f : (hover ? 0.4f : 0f), dt, 12f);
		if (active) {
			navTargetY = y; // the highlight slides to this entry
		} else if (t > 0.02f) {
			round(g, px + 6, y, sw - 16, NAV_H, mix(0x00FFFFFF, 0x22FFFFFF, Math.min(1f, t * 2.5f)), NAV_H / 2f);
		}
		// dark only while the white highlight is really under this entry: it slides there, it does not jump
		boolean onPill = navPillY >= 0 && Math.abs(navPillY - y) < NAV_H * 0.6f;
		int labelColor = onPill ? INK : mix(MUTED, 0xFFFFFFFF, t);
		String glyph = switch (label) {
			case "Home" -> "home";
			case "All" -> "mods";
			case "HUD" -> "hud";
			case "Movement" -> "sprint";
			case "Camera" -> "camera";
			case "Performance" -> "fps";
			case "Quality" -> "cube";
			case "Visuals" -> "sparkles";
			case "Utility" -> "gear";
			case "Favorites" -> "heart";
			case "Keybinds" -> "keyboard";
			case "Themes" -> "palette";
			case "Cosmetics" -> "shirt";
			case "Profile" -> "people";
			case "Settings" -> "gear";
			default -> null;
		};
		if (glyph != null) {
			Icons.draw(g, glyph, px + 10, y + (NAV_H - 12) / 2, 12, c(onPill ? INK : glyph.equals("heart") ? HEART : mix(0xFF9AA2B8, 0xFFFFFFFF, t)));
		}
		if (t > 0.5f) {
			bold(g, label, px + 26, y + 4, labelColor);
		} else {
			text(g, label, px + 26, y + 4, labelColor);
		}
		if (count != null) {
			text(g, count, px + sw - 12 - tw(count), y + 4, onPill ? INK : 0xFF7F889E);
		}
		click(new Hit(px + 10, y, sw - 15, NAV_H, false, v -> {
			closeEmbedded();
			open = null;
			scrollTarget = 0;
			action.run();
		}));
		fadeMul = savedFade;
		return y + NAV_H + 1;
	}

	private final long shownAt = System.nanoTime();
	private boolean opened;
	private final Map<String, Boolean> switched = new java.util.HashMap<>();
	private int navIndex;

	/** How many mods a sidebar category holds. */
	private int countFor(String name) {
		int n = 0;
		for (Feature f : Features.all()) {
			boolean in = switch (name) {
				case "All" -> true;
				case "Favorites" -> RoolClient.config.isFavorite(f.id);
				default -> f.category.label.equals(name);
			};
			if (in) {
				n++;
			}
		}
		return n;
	}

	private int navHeader(GuiGraphicsExtractor g, int px, int y, String label) {
		bold(g, label, px + 12, y + 4, 0xFF7C8596); // the thin weight looked broken at this size
		return y + 15;
	}

	/** Flat white icons for the sidebar. */
	private void navIcon(GuiGraphicsExtractor g, int i, float x, float y, int color, boolean active) {
		switch (i) {
			case 0 -> {
				for (int p = 0; p < 2; p++) {
					for (int q = 0; q < 2; q++) {
						round(g, x + p * 5.5f, y + q * 5.5f, 4.5f, 4.5f, color, 1.2f);
					}
				}
			}
			case 1 -> {
				round(g, x, y + 0.5f, 10, 7, color, 1.5f);
				round(g, x + 3, y + 8.5f, 4, 1, color, 0.5f);
			}
			case 2 -> {
				round(g, x, y + 0.5f, 9, 2, color, 1f);
				round(g, x + 2, y + 4f, 8, 2, color, 1f);
				round(g, x + 1, y + 7.5f, 6, 2, color, 1f);
			}
			case 3 -> {
				Ui.circle(g, x + 5, y + 5, 5f, c(color));
				Ui.circle(g, x + 5, y + 5, 2.2f, c(active ? Theme.dim(0.78f) : 0xFF0D1016));
			}
			case 4 -> Ui.heart(g, x, y + 1, 10, c(active ? 0xFFFFFFFF : HEART));
			case 5 -> {
				round(g, x + 4, y, 2, 10, color, 1f);
				round(g, x, y + 4, 10, 2, color, 1f);
				Ui.circle(g, x + 5, y + 5, 2.6f, c(color));
			}
			case 6 -> {
				round(g, x, y + 1.5f, 10, 1.6f, color, 0.8f);
				round(g, x, y + 7f, 10, 1.6f, color, 0.8f);
				Ui.circle(g, x + 3, y + 2.3f, 2f, c(color));
				Ui.circle(g, x + 7, y + 7.8f, 2f, c(color));
			}
			default -> {
				Ui.circle(g, x + 5, y + 5, 5f, c(color));
				round(g, x + 4.2f, y + 4.2f, 1.6f, 3.8f, active ? Theme.dim(0.78f) : 0xFF0D1016, 0.8f);
				Ui.circle(g, x + 5, y + 2.8f, 0.9f, c(active ? Theme.dim(0.78f) : 0xFF0D1016));
			}
		}
	}

	/** A soft glow behind an element, from the shared glow texture. */
	private void glowAt(GuiGraphicsExtractor g, float cx, float cy, float radius, int rgb, int alpha) {
		int sc = Ui.scale();
		int size = Math.round(radius * 2 * sc);
		g.pose().pushMatrix();
		g.pose().scale(1f / sc, 1f / sc);
		Compat.blit(g, Ui.glow(), Math.round(cx * sc - size / 2f), Math.round(cy * sc - size / 2f), 0f, 0f, size, size, 128, 128, 128, 128, (Math.round(alpha * openE) << 24) | rgb);
		g.pose().popMatrix();
	}

	/** A section title: a small dot, the name and a thin line to the edge. */
	private void section(GuiGraphicsExtractor g, String label, int x, int y, int w) {
		Ui.circle(g, x + 2, y + 5.5f, 1.8f, c(Theme.accent()));
		bold(g, label, x + 8, y + 1, MUTED);
		int lw = Ui.widthBold(this.font, label);
		round(g, x + 14 + lw, y + 5, Math.max(0, w - lw - 14), 1, CARD_BORDER, 0.5f);
	}

	private void drawSwitch(GuiGraphicsExtractor g, int x, int y, String key, boolean on, float dt) {
		Boolean before = switched.put(key, on);
		if (before != null && before != on) {
			UiSound.toggle(on);
		}
		// on a page that has just opened the switches flick into place
		float age = viewAge();
		if (age < 0.6f) {
			anims.putIfAbsent("sw:" + key, 0f);
		}
		float t = anim("sw:" + key, on && age > 0.18f ? 1f : age > 0.18f ? 0f : anims.getOrDefault("sw:" + key, 0f), dt, 14f);
		Ui.fixedRect(g, x, y, 22, 11, 5.5f, c(mix(OFF, Theme.accent(), t)));
		// the knob stretches while it travels
		float s = Math.round(Math.sin(Math.PI * t) * 4);
		Ui.fixedRect(g, x + 1.9f + t * (11f - s), y + 1.9f, 7.2f + s, 7.2f, 3.6f, c(0xFFFFFFFF));
	}

	private void drawButton(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, String key, int mx, int my, float dt, Runnable action) {
		float t = anim("btn:" + key, inside(mx, my, x, y, w, h) ? 1f : 0f, dt, 12f);
		int d = Math.round(Fx.press(x, y, w, h) * 2); // pushed in for a moment after a click
		round(g, x + d, y + d, w - d * 2, h - d * 2, mix(0x1FFFFFFF, 0xFFFFFFFF, t), h / 2f);
		Ui.fixedRing(g, x + d, y + d, w - d * 2, h - d * 2, h / 2f, 1f, c(mix(BORDER, 0xFFFFFFFF, t)));
		centered(g, label, x + w / 2, y + (h - 9) / 2 + 1, mix(TEXT, INK, t));
		click(new Hit(x, y, w, h, false, v -> action.run()));
	}

	/** A pill used for tabs and filters. Returns its width. */
	private int drawPill(GuiGraphicsExtractor g, int x, int y, String label, boolean active, String key, int mx, int my, float dt, Runnable action) {
		int w = tw(label) + 16;
		float t = anim("pill:" + key, active ? 1f : (inside(mx, my, x, y, w, 14) ? 0.2f : 0f), dt, 12f);
		int d = Math.round(Fx.press(x, y, w, 14) * 1.5f);
		round(g, x + d, y + d, w - d * 2, 14 - d * 2, mix(0x1FFFFFFF, 0xFFFFFFFF, t), 7f);
		centered(g, label, x + w / 2, y + 3, mix(TEXT, INK, t));
		click(new Hit(x, y, w, 14, false, v -> action.run()));
		return w;
	}

	/* ------------------------------------------------------------------ frame */

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractBackground(g, mouseX, mouseY, partialTick);
		g.fill(0, 0, this.width, this.height, (int) (0x30 * openE) << 24);
	}

	/** The glass look needs the world behind the menu well blurred, so the blur is raised while the menu is open and put back after. */
	@Override
	protected void init() {
		super.init();
		if (!opened) {
			opened = true;
			UiSound.open();
		}
		if (savedBlur < 0 && this.minecraft != null) {
			var option = this.minecraft.options.menuBackgroundBlurriness();
			savedBlur = option.get();
			if (savedBlur < 7) {
				option.set(7);
			}
		}
	}

	@Override
	public void removed() {
		super.removed();
		if (savedBlur >= 0 && this.minecraft != null) {
			this.minecraft.options.menuBackgroundBlurriness().set(savedBlur);
			savedBlur = -1;
		}
	}

	/** Minecraft 26.x only delivers typed letters while a text box asks for text input, so the search bar asks for it too. */
	private void syncTextInput(boolean on) {
		if (on != textInputOn) {
			textInputOn = on;
			Compat.textInput(this, on);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
		syncTextInput(searchFocus);
		long now = System.nanoTime();
		float dt = Math.min(0.05f, (now - lastFrame) / 1_000_000_000f);
		lastFrame = now;
		if (!RoolClient.config.flag("menus.anim", true)) {
			openT = closing ? 0f : 1f;
		} else if (closing) {
			openT = Math.max(0f, openT - dt / 0.16f); // fades out faster than it fades in
		} else {
			openT = Math.min(1f, openT + dt / 0.22f);
		}
		if (closing && openT <= 0f) {
			this.minecraft.setScreenAndShow(this.parent);
			return;
		}
		openE = 1f - (float) Math.pow(1f - openT, 3);

		super.extractRenderState(g, mx, my, partialTick);
		partialTickNow = partialTick;
		hits.clear();
		Ui.rectCalls = 0;
		Ui.textCalls = 0;

		// The menu is laid out as if the game were at GUI scale 2 whatever the real scale is.
		float n = norm();
		int vw = Math.round(this.width / n);
		int vh = Math.round(this.height / n);
		mx = Math.round(mx / n);
		my = Math.round(my / n);
		int pw = Math.min(760, vw - 16);
		int ph = Math.min(420, vh - 16);
		int px = (vw - pw) / 2;
		int py = (vh - ph) / 2;

		// The whole panel grows in from slightly smaller while it fades in.
		float k = 0.94f + 0.06f * openE;
		g.pose().pushMatrix();
		g.pose().scale(n, n);
		g.pose().translate(vw / 2f, vh / 2f);
		g.pose().scale(k, k);
		g.pose().translate(-vw / 2f, -vh / 2f);
		Ui.scaleOverride = pixelsPerUnit();
		try {
			drawPanel(g, px, py, pw, ph, mx, my, dt);
			Fx.ring(g);
		} finally {
			Ui.scaleOverride = 0;
			g.pose().popMatrix();
		}

		double ms = (System.nanoTime() - now) / 1_000_000.0;
		frames++;
		if (frames > 60) { // skip the first frames: fonts and caches are built then
			averageFrameMillis += (ms - averageFrameMillis) / Math.min(frames - 60, 200);
			maxFrameMillis = Math.max(maxFrameMillis * 0.98, ms);
			lastRects = Ui.rectCalls;
			lastTexts = Ui.textCalls;
		}
	}

	private void drawPanel(GuiGraphicsExtractor g, int px, int py, int pw, int ph, int mx, int my, float dt) {
		// two glass panels, the list on the left and the page on the right, as in the launcher
		int glass = mix(PANEL, 0x8C000000 | (Theme.accent() & 0xFFFFFF), 0.13f);
		round(g, px, py, SIDEBAR - 4, ph, glass, 14);
		Ui.fixedRing(g, px, py, SIDEBAR - 4, ph, 14, 1f, c(BORDER));
		round(g, px + SIDEBAR + 2, py, pw - SIDEBAR - 2, ph, glass, 14);
		Ui.fixedRing(g, px + SIDEBAR + 2, py, pw - SIDEBAR - 2, ph, 14, 1f, c(BORDER));

		// Left list, with the brand on top
		int sw = SIDEBAR;
		Ui.logo(g, px + 12, py + 10, 24, c(0xFFFFFFFF));
		bold(g, "ROOL", px + 42, py + 11, 0xFFFFFFFF);
		bold(g, "CLIENT", px + 42, py + 22, Theme.accent());
		text(g, "v1.0.0", px + 42 + Ui.widthBold(this.font, "CLIENT") + 5, py + 22, 0xFF5F6879);
		if (navPillY >= 0) {
			round(g, px + 6, navPillY, sw - 16, NAV_H, 0xFFFFFFFF, NAV_H / 2f);
			round(g, px + 7.5f, navPillY + 4, 2, NAV_H - 8, Theme.accent(), 1);
		}
		navTargetY = -1;
		navIndex = 0;
		navEntry(g, px, py + 44, "Home", 0, tab == 7, mx, my, dt, () -> tab = 7, null);
		bold(g, "MODS", px + 14, py + 68, 0xFF5F6879);
		int ny = py + 82;
		int[] icons = {0, 1, 2, 3, 100, 103, 103, 103, 4};
		for (int i = 0; i < FILTERS.length; i++) {
			final String name = FILTERS[i];
			ny = navEntry(g, px, ny, name, icons[i], tab == 0 && filter.equals(name), mx, my, dt, () -> {
				tab = 0;
				filter = name;
			}, String.valueOf(countFor(name)));
		}
		ny += 6;
		bold(g, "MORE", px + 14, ny, 0xFF5F6879);
		ny += 14;
		navEntry(g, px, ny, "Keybinds", 102, tab == 4, mx, my, dt, () -> tab = 4, null);
		// Themes, Cosmetics and Settings sit together at the very bottom
		boolean card = ph >= 370; // a short window has no room for the card with your face
		int bottom = py + ph - NAV_H - (card ? 42 : 10);
		int above = card ? 2 : 3;
		bold(g, "YOU", px + 14, bottom - above * (NAV_H + 1) - 15, 0xFF5F6879);
		if (card) {
			profileCard(g, px, py + ph - 36, mx, my, dt);
		} else {
			navEntry(g, px, bottom - 3 * (NAV_H + 1), "Profile", 101, tab == 8, mx, my, dt, () -> tab = 8, null);
		}
		navEntry(g, px, bottom - 2 * (NAV_H + 1), "Themes", 5, tab == 5, mx, my, dt, () -> tab = 5, null);
		navEntry(g, px, bottom - (NAV_H + 1), "Cosmetics", 101, tab == 1, mx, my, dt, () -> {
			closeEmbedded();
			open = null;
			tab = 1;
			CosmeticPreview.face(cosmeticSlot);
		}, null);
		navEntry(g, px, bottom, "Settings", 6, tab == 3, mx, my, dt, () -> tab = 3, null);
		if (navTargetY >= 0) {
			navPillY = navPillY < 0 ? navTargetY : navPillY + (navTargetY - navPillY) * Math.min(1f, dt * 14f);
		} else {
			navPillY = -1; // the open page is not in the list (the card at the bottom marks itself)
		}

		// Close: a round button on the same line as the header row
		int closeX = px + pw - 35;
		boolean closeHover = inside(mx, my, closeX, py + 8, 22, 22);
		float closeT = anim("close", closeHover ? 1f : 0f, dt, 12f);
		Ui.circle(g, closeX + 11, py + 19, 10, c(mix(0x1AFFFFFF, 0xFFB8323F, closeT)));
		Icons.draw(g, "close", closeX + 6, py + 14, 10, c(mix(MUTED, TEXT, closeT)));
		click(new Hit(closeX, py + 8, 22, 22, false, v -> this.onClose()));

		if (tab != 0 && tab != 1) { // on the Cosmetics page the kinds are there
			headerSearch(g, closeX, py, mx, my, dt);
		}

		int cx = px + sw + 12;
		int cw = pw - sw - 24;
		panelBottom = py + ph - 8;
		String view = tab + ":" + (open == null ? "" : open.id) + ":" + filter;
		if (!view.equals(lastView)) {
			lastView = view;
			viewStart = System.nanoTime();
			anims.keySet().removeIf(k -> k.startsWith("sw:") || k.equals("homering"));
			switched.clear();
			pageScroll = 0;
			pageTarget = 0;
			pageVel = 0;
		}
		float pageE = easeOut((System.nanoTime() - viewStart) / 1_000_000_000f / 0.28f);
		fadeMul = pageE;
		g.pose().pushMatrix();
		g.pose().translate(0, Math.round((1 - pageE) * 6));
		switch (tab) {
			case 0 -> {
				if (embedded != null) {
					drawEmbedded(g, cx, py + 14, cw, mx, my, dt, partialTickNow);
				} else if (open != null) {
					drawFeaturePage(g, cx, py + 14, cw, mx, my, dt);
				} else {
					drawMods(g, px, py, pw, ph, mx, my, dt);
				}
			}
			case 1 -> drawCosmetics(g, px, py, pw, ph, mx, my, dt);
			case 3 -> drawSettingsPage(g, px, py, pw, ph, mx, my, dt);
			case 4 -> drawKeybinds(g, px, py, pw, ph, mx, my, dt);
			case 5 -> drawThemes(g, px, py, pw, ph, mx, my, dt);
			case 7 -> drawHome(g, px, py, pw, ph, mx, my, dt);
			case 8 -> drawProfile(g, px, py, pw, ph, mx, my, dt);
			default -> drawAbout(g, cx, py + 14, cw);
		}
		g.pose().popMatrix();
		fadeMul = 1f;
	}

	private int filterIndex() {
		for (int i = 0; i < FILTERS.length; i++) {
			if (FILTERS[i].equals(filter)) {
				return i;
			}
		}
		return 0;
	}

	/* ------------------------------------------------------------- mods tab */

	/** A mod matches when the words are in its name, its description, its category or the name of one of its settings. */
	private static boolean matchesSearch(Feature f, String q) {
		if (f.name.toLowerCase(Locale.ROOT).contains(q) || f.description.toLowerCase(Locale.ROOT).contains(q) || f.category.label.toLowerCase(Locale.ROOT).contains(q)) {
			return true;
		}
		for (Feature.Setting st : f.settings()) {
			if (st.label != null && st.label.toLowerCase(Locale.ROOT).contains(q)) {
				return true;
			}
		}
		return false;
	}

	private List<Feature> visibleFeatures() {
		String q = search.toString().toLowerCase(Locale.ROOT).trim();
		List<Feature> out = new ArrayList<>();
		for (Feature f : Features.all()) {
			boolean matchesFilter = switch (filter) {
				case "All" -> true;
				case "Favorites" -> RoolClient.config.isFavorite(f.id);
				default -> f.category.label.equals(filter);
			};
			if (matchesFilter && (q.isEmpty() || matchesSearch(f, q))) {
				out.add(f);
			}
		}
		return out;
	}

	/* ------------------------------------------------------------------ home */

	private final java.util.ArrayList<Integer> fpsHistory = new java.util.ArrayList<>();
	private long lastFpsSample;

	/** Goes to the list of mods, narrowed to one group. */
	private void openMods(String group) {
		tab = 0;
		filter = group;
		open = null;
		expanded = null;
		scroll = 0;
		scrollTarget = 0;
		scrollVel = 0;
	}

	private float viewAge() {
		return RoolClient.config.flag("menus.anim", true) ? (System.nanoTime() - viewStart) / 1_000_000_000f : 10f;
	}

	private float risen;

	/** Starts one block of a page: the blocks fade and float up one after another. Close each with settle(). */
	private void rise(GuiGraphicsExtractor g, int order) {
		float e = easeOut((viewAge() - 0.05f - 0.06f * order) / 0.3f);
		risen = fadeMul;
		fadeMul = risen * e;
		g.pose().pushMatrix();
		g.pose().translate(0, Math.round((1 - e) * 12));
	}

	private void settle(GuiGraphicsExtractor g) {
		g.pose().popMatrix();
		fadeMul = risen;
	}

	/** Your face and name at the bottom of the list; opens the Profile page. */
	private void profileCard(GuiGraphicsExtractor g, int px, int y, int mx, int my, float dt) {
		int x = px + 6;
		int w = SIDEBAR - 16;
		float t = anim("profileCard", tab == 8 ? 1f : inside(mx, my, x, y, w, 30) ? 0.6f : 0f, dt, 12f);
		round(g, x, y, w, 30, mix(0x12FFFFFF, 0x2CFFFFFF, t), 10);
		if (tab == 8) {
			Ui.fixedRing(g, x, y, w, 30, 10, 1f, c(Theme.accent()));
		}
		var face = CosmeticPreview.skinTexture();
		Compat.blit(g, face, x + 6, y + 6, 8f, 8f, 18, 18, 8, 8, 64, 64, c(0xFFFFFFFF));
		Compat.blit(g, face, x + 6, y + 6, 40f, 8f, 18, 18, 8, 8, 64, 64, c(0xFFFFFFFF));
		bold(g, fit(this.minecraft.getUser().getName(), w - 34), x + 29, y + 6, TEXT);
		text(g, "View profile", x + 29, y + 17, MUTED);
		click(new Hit(x, y, w, 30, false, v -> {
			closeEmbedded();
			open = null;
			tab = 8;
		}));
	}

	/** A search box on pages that have none of their own: it leads to the list of all mods, ready to type. */
	private void headerSearch(GuiGraphicsExtractor g, int closeX, int py, int mx, int my, float dt) {
		int w = 128;
		int x = closeX - w - 6;
		float t = anim("headSearch", inside(mx, my, x, py + 8, w, 22) ? 1f : 0f, dt, 12f);
		round(g, x, py + 8, w, 22, mix(CARD, CARD_HOVER, t), 11);
		Ui.fixedRing(g, x, py + 8, w, 22, 11, 1f, c(mix(BORDER, 0x8CFFFFFF, t)));
		Icons.draw(g, "search", x + 9, py + 13, 11, c(0xFF6B7384));
		text(g, "Search for a module", x + 24, py + 15, 0xFF6B7384);
		click(new Hit(x, py + 8, w, 22, false, v -> {
			tab = 0;
			filter = "All";
			open = null;
			expanded = null;
			scrollTarget = 0;
			searchFocus = true;
		}));
	}

	private void glassCard(GuiGraphicsExtractor g, float x, float y, float w, float h) {
		round(g, x, y, w, h, CARD, 14);
		Ui.fixedRing(g, x, y, w, h, 14, 1f, c(CARD_BORDER));
	}

	/** Bold numbers for the Home page, in a font made at the bigger size so they stay sharp. */
	private void big(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		Ui.textBig(g, this.font, s, x, y, c(color));
	}

	private void chip(GuiGraphicsExtractor g, int x, int y, String label) {
		int w = tw(label) + 14;
		round(g, x, y, w, 15, 0x1CFFFFFF, 7.5f);
		text(g, label, x + 7, y + 3, MUTED);
	}

	private int chipWidth(String label) {
		return tw(label) + 14;
	}

	private static String iconFor(String category) {
		return switch (category) {
			case "HUD" -> "fps";
			case "Movement" -> "sprint";
			case "Camera" -> "zoom";
			case "Visuals" -> "palette";
			case "Performance" -> "gear";
			case "Quality" -> "cube";
			default -> "mods";
		};
	}

	private void drawHome(GuiGraphicsExtractor g, int px, int py, int pw, int ph, int mx, int my, float dt) {
		int cx = px + SIDEBAR + 14;
		int cw = pw - SIDEBAR - 28;
		var mc = this.minecraft;
		int hour = java.time.LocalTime.now().getHour();
		String name = mc.getUser().getName();
		String greet = hour < 5 ? "Good night" : hour < 12 ? "Good morning" : hour < 18 ? "Good afternoon" : "Good evening";
		bold(g, greet + ", " + name, cx + 2, py + 11, TEXT);
		text(g, "Everything at a glance", cx + 2, py + 23, MUTED);

		long now = System.currentTimeMillis();
		if (now - lastFpsSample > 100) {
			lastFpsSample = now;
			fpsHistory.add(mc.getFps());
			if (fpsHistory.size() > 50) {
				fpsHistory.remove(0);
			}
		}
		List<Feature> all = Features.all();
		int enabled = 0;
		for (Feature f : all) {
			if (f.enabled()) {
				enabled++;
			}
		}

		// ---- the player: face, where they are, a few facts, and the frame rate as a live line
		int top = py + 42;
		int heroH = 60;
		rise(g, 0);
		glassCard(g, cx, top, cw, heroH);
		// a wash of the accent colour across the player's card, and a green dot: you are here
		Ui.fixedRect(g, cx + 1, top + 1, cw - 2, heroH - 2, 13, c(MenuSkin.fade(Theme.accent(), 0.13f)));
		click(new Hit(cx, top, cw, heroH, false, v -> tab = 8));
		var face = CosmeticPreview.skinTexture();
		round(g, cx + 8, top + 8, 44, 44, 0x22FFFFFF, 11);
		Compat.blit(g, face, cx + 13, top + 13, 8f, 8f, 34, 34, 8, 8, 64, 64, c(0xFFFFFFFF));
		Compat.blit(g, face, cx + 13, top + 13, 40f, 8f, 34, 34, 8, 8, 64, 64, c(0xFFFFFFFF));
		Ui.circle(g, cx + 49, top + 49, 4.5f, c(0xFF15171D));
		Ui.circle(g, cx + 49, top + 49, 3, c(0xFF3BD671));
		bold(g, name, cx + 64, top + 11, TEXT);
		String where = mc.level == null ? "In the menu" : mc.getCurrentServer() != null ? "Playing on " + mc.getCurrentServer().ip : "Playing singleplayer";
		text(g, where + "  -  " + java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)), cx + 64, top + 24, MUTED);
		long minutes = (now - java.lang.management.ManagementFactory.getRuntimeMXBean().getStartTime()) / 60000;
		String[] chips = {"Session " + (minutes >= 60 ? (minutes / 60) + "h " + (minutes % 60) + "m" : minutes + "m"), enabled + " mods on", Theme.NAMES[Theme.index()] + " accent"};
		int chipX = cx + 64;
		for (String chip : chips) {
			chip(g, chipX, top + 38, chip);
			chipX += chipWidth(chip) + 5;
		}
		String fps = String.valueOf(mc.getFps());
		big(g, fps, cx + cw - 16 - Ui.widthBig(this.font, fps) - tw(" FPS"), top + 11, TEXT);
		text(g, " FPS", cx + cw - 14 - tw(" FPS"), top + 22, MUTED);
		int graphW = 120;
		int graphX = cx + cw - 16 - graphW - 70;
		int baseY = top + heroH - 12;
		int peak = 30;
		for (int v : fpsHistory) {
			peak = Math.max(peak, v);
		}
		float prevX = 0;
		float prevY = 0;
		for (int i = 0; i < fpsHistory.size(); i++) {
			float x = graphX + i * graphW / 50f;
			float yy = baseY - fpsHistory.get(i) / (float) peak * 26;
			if (i > 0) {
				// the line between two samples, as small round dots a half pixel apart
				int steps = Math.max(1, Math.round(Math.max(Math.abs(x - prevX), Math.abs(yy - prevY)) * 2));
				for (int k = 1; k <= steps; k++) {
					float f = k / (float) steps;
					Ui.circle(g, prevX + (x - prevX) * f, prevY + (yy - prevY) * f, 0.9f, c(MenuSkin.fade(Theme.accent(), 0.9f)));
				}
			}
			prevX = x;
			prevY = yy;
		}

		settle(g);

		// ---- bottom row: three small cards
		int lowH = 48;
		int lowY = py + ph - 8 - lowH;
		int lowW = (cw - 16) / 3;
		String[] lowTitle = {"THEME", "COSMETICS", "HUD"};
		String[] lowLine = {Theme.NAMES[Theme.index()] + " accent", "Capes, hats and wings", "Move and resize your HUD"};
		String[] lowButton = {"Change", "Open", "Edit"};
		for (int i = 0; i < 3; i++) {
			rise(g, 3 + i);
			int bx = cx + i * (lowW + 8);
			boolean hover = inside(mx, my, bx, lowY, lowW, lowH);
			float t = anim("homebtn" + i, hover ? 1f : 0f, dt, 14f);
			round(g, bx, lowY, lowW, lowH, mix(CARD, CARD_HOVER, t), 14);
			Ui.fixedRing(g, bx, lowY, lowW, lowH, 14, 1f, c(mix(CARD_BORDER, 0x8CFFFFFF, t)));
			bold(g, lowTitle[i], bx + 12, lowY + 10, 0xFF6F7480);
			text(g, fit(lowLine[i], lowW - 24), bx + 12, lowY + 24, TEXT);
			text(g, lowButton[i], bx + 12, lowY + 35, mix(MUTED, Theme.accent(), t));
			if (i == 0) {
				Ui.circle(g, bx + lowW - 20, lowY + 14, 5, c(Theme.accent()));
			}
			final int index = i;
			click(new Hit(bx, lowY, lowW, lowH, false, v -> {
				switch (index) {
					case 0 -> tab = 5;
					case 1 -> {
						tab = 1;
						CosmeticPreview.face(cosmeticSlot);
					}
					default -> this.minecraft.setScreenAndShow(new RoolHudEditorScreen(this));
				}
			}));
			settle(g);
		}

		// ---- middle row: the module groups with a ring, and the active mods with their switches
		int rowTop = top + heroH + 8;
		int rowH = lowY - 8 - rowTop;
		int leftW = (int) ((cw - 8) * 0.54f);
		int rightW = cw - 8 - leftW;
		rise(g, 1);
		glassCard(g, cx, rowTop, leftW, rowH);
		bold(g, "MODULES", cx + 12, rowTop + 10, 0xFF6F7480);
		float ringCx = cx + 12 + 32;
		float ringCy = rowTop + 22 + (rowH - 22) / 2f;
		Ui.ring(g, ringCx, ringCy, 28, 3.5f, 1f, c(0x22FFFFFF));
		if (viewAge() < 0.3f) {
			anims.putIfAbsent("homering", 0f);
		}
		float frac = anim("homering", all.isEmpty() ? 0f : enabled / (float) all.size(), dt, 6f);
		Ui.ring(g, ringCx, ringCy, 28, 3.5f, Math.min(1f, frac), c(Theme.accent()));
		String en = String.valueOf(enabled);
		big(g, en, Math.round(ringCx - Ui.widthBig(this.font, en) / 2f), Math.round(ringCy - 9), TEXT);
		centered(g, "enabled", Math.round(ringCx), Math.round(ringCy + 7), MUTED);
		click(new Hit(Math.round(ringCx) - 30, Math.round(ringCy) - 30, 60, 60, false, v -> openMods("All")));
		String[] groups = {"HUD", "Movement", "Camera", "Visuals", "Performance", "Quality", "Utility"};
		int gx = cx + 12 + 76;
		int colW = (leftW - 12 - 76 - 8) / 2;
		for (int i = 0; i < groups.length; i++) {
			int gx2 = gx + (i % 2) * colW;
			int pitch = Math.min(38, (rowH - 36) / 4);
			int gy = rowTop + 28 + (i / 2) * pitch;
			if (gy + 22 > rowTop + rowH - 4) {
				continue;
			}
			int on = 0;
			int total = 0;
			for (Feature f : all) {
				if (f.category.label.equals(groups[i])) {
					total++;
					if (f.enabled()) {
						on++;
					}
				}
			}
			float gt = anim("group:" + groups[i], inside(mx, my, gx2 - 4, gy - 4, colW - 4, 30) ? 1f : 0f, dt, 14f);
			round(g, gx2 - 4, gy - 4, colW - 4, 30, mix(0x00FFFFFF, 0x18FFFFFF, gt), 8);
			final String group = groups[i];
			click(new Hit(gx2 - 4, gy - 4, colW - 4, 30, false, v -> openMods(group)));
			round(g, gx2, gy, 22, 22, 0x1CFFFFFF, 6);
			Icons.draw(g, iconFor(groups[i]), gx2 + 5, gy + 5, 12, c(mix(0xFF8B93A3, Theme.accent(), total == 0 ? 0f : on / (float) total)));
			text(g, groups[i], gx2 + 28, gy + 2, TEXT);
			text(g, on + "/" + total, gx2 + 28, gy + 12, MUTED);
		}

		settle(g);

		int ax = cx + leftW + 8;
		rise(g, 2);
		glassCard(g, ax, rowTop, rightW, rowH);
		bold(g, "ACTIVE", ax + 12, rowTop + 10, 0xFF6F7480);
		int ay = rowTop + 24;
		int shown = 0;
		for (Feature f : all) {
			if (!f.enabled() || f instanceof Feature.Installed) {
				continue;
			}
			if (ay + 16 > rowTop + rowH - 4) {
				break;
			}
			drawModIcon(g, f, ax + 12, ay + 2, 11, Theme.accent());
			text(g, fit(f.name, rightW - 84), ax + 30, ay + 3, TEXT);
			drawSwitch(g, ax + rightW - 34, ay + 2, "home:" + f.id, true, dt);
			click(new Hit(ax + rightW - 38, ay - 1, 30, 17, false, v -> {
				f.setEnabled(false);
				RoolClient.config.save();
			}));
			ay += 19;
			shown++;
		}
		if (shown == 0) {
			text(g, "Nothing is turned on yet.", ax + 12, ay + 3, MUTED);
		}
		settle(g);
	}

	private static String subtitleFor(String filter) {
		return switch (filter) {
			case "HUD" -> "Elements drawn on your screen";
			case "Movement" -> "Walk, sprint and sneak your way";
			case "Camera" -> "Zoom and look around";
			case "Performance" -> "Make the game run faster";
			case "Quality" -> "Make the game look and feel better";
			case "Visuals" -> "How the world and the things in it look";
			case "Utility" -> "Handy extras";
			case "Favorites" -> "Mods you marked with a heart";
			default -> "Everything Rool Client can do";
		};
	}

	private void drawMods(GuiGraphicsExtractor g, int px, int py, int pw, int ph, int mx, int my, float dt) {
		int sw = SIDEBAR;
		int cx = px + sw + 12;
		int cw = pw - sw - 24;

		// Header: the page title and a line under it on the left, Edit HUD and the search box on the right
		int headH = 22;
		int headY = py + 8;
		String title = filter.equals("All") ? "All Modules" : filter.equals("Favorites") ? "Favorites" : filter;
		bold(g, title, cx + 2, py + 11, TEXT);
		text(g, subtitleFor(filter), cx + 2, py + 23, MUTED);
		int editW = tw("Edit HUD") + 24;
		int searchW = Math.min(150, cw / 3);
		int searchX = cx + cw - searchW - 30;
		float ft = anim("search", searchFocus ? 1f : 0f, dt, 12f);
		round(g, searchX, headY, searchW, headH, CARD, 11f);
		Ui.fixedRing(g, searchX, headY, searchW, headH, 11, 1f, c(mix(BORDER, 0xCCFFFFFF, ft)));
		boolean empty = search.length() == 0 && !searchFocus;
		String shown = empty ? "Search for a module" : fit(search.toString(), searchW - 56) + (searchFocus && (System.currentTimeMillis() / 500) % 2 == 0 ? "|" : "");
		Icons.draw(g, "search", searchX + 9, headY + (headH - 11) / 2, 11, c(0xFF6B7384));
		text(g, shown, searchX + 24, headY + (headH - 9) / 2 + 1, empty ? 0xFF6B7384 : TEXT);
		click(new Hit(searchX, headY, searchW, headH, false, v -> searchFocus = true));
		if (search.length() > 0) {
			// a small x at the right end of the box clears the text
			Icons.draw(g, "close", searchX + searchW - 18, headY + (headH - 10) / 2, 10, c(TEXT));
			click(new Hit(searchX + searchW - 22, headY, 22, headH, false, v -> {
				search.setLength(0);
				searchFocus = true;
				scrollTarget = 0;
			}));
		}

		int editX = searchX - editW - 6;
		float et = anim("editHudBtn", inside(mx, my, editX, headY, editW, headH) ? 1f : 0f, dt, 14f);
		round(g, editX, headY, editW, headH, mix(0x1FFFFFFF, 0xFFFFFFFF, et), 11f);
		Ui.fixedRing(g, editX, headY, editW, headH, 11, 1f, c(mix(BORDER, 0xFFFFFFFF, et)));
		centered(g, "Edit HUD", editX + editW / 2, headY + (headH - 9) / 2 + 1, mix(TEXT, INK, et));
		click(new Hit(editX, headY, editW, headH, false, v -> this.minecraft.setScreenAndShow(new RoolHudEditorScreen(this))));

		gridTop = py + 42;
		gridBottom = py + ph - 8;
		List<Feature> list = visibleFeatures();
		int gap = 2;
		int cols = 2;
		gap = 8;
		int cardW = (cw - 8 - gap) / 2;
		int cardH = 44;
		// Lay the cards out in two columns. An opened card stays in its own column and grows downward; only the cards
		// below it in that column move down.
		int[] cardX = new int[list.size()];
		int[] cardY = new int[list.size()];
		int[] cardWide = new int[list.size()];
		int[] cardTall = new int[list.size()];
		float[] grown = new float[list.size()];
		int[] cursor = new int[cols];
		for (int i = 0; i < list.size(); i++) {
			Feature f = list.get(i);
			int colIndex = i % cols;
			float openT = anim("exp:" + f.id, f == expanded ? 1f : 0f, dt, 12f);
			float full = settingsHeight.getOrDefault(f.id, 30f * (f.settings().size() + 1) + 16f);
			grown[i] = openT > 0.002f ? full * openT : 0f;
			cardX[i] = cx + colIndex * (cardW + gap);
			cardY[i] = cursor[colIndex];
			cardWide[i] = cardW;
			cardTall[i] = cardH + Math.round(grown[i]);
			cursor[colIndex] += cardTall[i] + gap;
		}
		int contentH = 0;
		for (int c0 : cursor) {
			contentH = Math.max(contentH, c0 - gap + 4);
		}
		maxScroll = Math.max(0, contentH - (gridBottom - gridTop));
		// the list keeps gliding after the wheel stops, then settles
		scrollTarget += scrollVel * dt;
		scrollVel *= (float) Math.exp(-9f * dt);
		if (Math.abs(scrollVel) < 2f) {
			scrollVel = 0;
		}
		if (scrollTarget < 0 || scrollTarget > maxScroll) {
			scrollVel = 0; // hit an end: stop there
		}
		scrollTarget = Math.max(0, Math.min(maxScroll, scrollTarget));
		scroll += (scrollTarget - scroll) * (1f - (float) Math.exp(-dt * 16f)); // the same glide at any frame rate
		if (Math.abs(scrollTarget - scroll) < 0.02f) {
			scroll = scrollTarget;
		}

		if (list.isEmpty()) {
			centered(g, filter.equals("Favorites") ? "Click the heart on a mod to favorite it." : "No mods match your search.", cx + cw / 2, gridTop + 40, MUTED);
			return;
		}
		g.enableScissor(cx - 4, gridTop - 2, px + pw - 8, gridBottom);
		// the whole number of pixels moves the cards; the rest slides the picture itself, so the list moves in steps of
		// one screen pixel, not one menu pixel
		int scrollWhole = (int) Math.floor(scroll);
		float scrollFrac = scroll - scrollWhole;
		g.pose().pushMatrix();
		g.pose().translate(0, -scrollFrac);
		for (int i = 0; i < list.size(); i++) {
			int x = cardX[i];
			int y = gridTop + 4 + cardY[i] - scrollWhole;
			if (y + cardTall[i] < gridTop - 4 || y > gridBottom) {
				continue;
			}
			float e = easeOut(((System.nanoTime() - viewStart) / 1_000_000_000f - 0.03f * Math.min(i, 24)) / 0.3f);
			float savedFade = fadeMul;
			fadeMul = savedFade * e;
			Feature f = list.get(i);
			drawModRow(g, f, x, y + Math.round((1 - e) * 8), cardWide[i], cardTall[i], mx, my, dt);
			if (grown[i] > 1f) {
				// the settings, clipped to the part that has opened so far
				int sy = y + cardH;
				int cut = Math.max(gridTop, sy);
				g.enableScissor(x, cut, x + cardWide[i], Math.min(gridBottom, y + cardTall[i]));
				List<Feature.Setting> rows = new ArrayList<>();
				rows.add(Feature.Setting.keybind("Toggle key", () -> RoolClient.config.key(f.id), v -> RoolClient.config.setKey(f.id, v)));
				rows.addAll(f.settings());
				int from = hits.size();
				flatRows = true;
				int end = drawSettingRows(g, rows, f.id, x + 14, sy + 4, cardWide[i] - 34, mx, my, dt);
				flatRows = false;
				for (int k = from; k < hits.size(); k++) {
					hits.get(k).clipTop = Math.max(gridTop, cut);
					hits.get(k).clipBottom = Math.min(gridBottom, y + cardTall[i]);
				}
				settingsHeight.put(f.id, (float) (end - sy + 6));
				g.disableScissor();
			}
			fadeMul = savedFade;
		}
		g.pose().popMatrix();
		g.disableScissor();

		if (maxScroll > 0) {
			int trackH = gridBottom - gridTop;
			int barH = Math.max(14, Math.round(trackH * trackH / (float) contentH));
			int barY = gridTop + Math.round((trackH - barH) * (scroll / maxScroll));
			round(g, px + pw - 10, barY, 3, barH, 0xFF3A404C, 1.5f);
		}
	}

	/** The mod's own logo if it has one, else the Rool mark. */
	private void drawModIcon(GuiGraphicsExtractor g, Feature f, int x, int y, int size, int color) {
		if (f instanceof Feature.Installed inst && ModIcons.draw(g, inst.modId, x, y, size, c(0xFFFFFFFF))) {
			return;
		}
		Ui.logo(g, x, y, size, c(0xFFFFFFFF)); // Rool's own features carry the Rool mark
	}

	/**
	 * Draws the HUD element itself, shrunk to fit, so the card shows what you get. Returns false when it would
	 * have to be shrunk too much to read, so the caller shows a line of text instead.
	 */
	private boolean drawHudPreview(GuiGraphicsExtractor g, HudFeature hud, int x, int y, int w, int h) {
		HudFeature.Context ctx = new HudFeature.Context(this.minecraft, this.font, true);
		int fw = Math.max(1, hud.width(ctx));
		int fh = Math.max(1, hud.height(ctx));
		float s = Math.min(1f, Math.min((w - 2f) / fw, (h - 2f) / fh));
		if (s < 0.55f) {
			return false;
		}
		if (fadeMul < 0.95f) {
			return true; // the preview does not fade, so it waits until the card is fully in
		}
		g.enableScissor(x, y, x + w, y + h); // never draws outside its box
		g.pose().pushMatrix();
		try {
			g.pose().translate(x, y + (h - fh * s) / 2f);
			g.pose().scale(s, s);
			hud.draw(g, 0, 0, ctx);
		} finally {
			g.pose().popMatrix();
			g.disableScissor();
		}
		return true;
	}

	/** One mod as a slim row: logo, name with a line about it below, then category, heart and the switch. */
	/** Whether a card can open out to show settings in place (installed mods open their own settings screen instead). */
	private static boolean opensInPlace(Feature f) {
		return !(f instanceof Feature.Installed);
	}

	/** A thin chevron made of small dots; dir 1 points down, -1 points up, in between it is mid-turn. */
	private void chevron(GuiGraphicsExtractor g, float cx, float cy, float dir, int color) {
		float d = 2f * dir;
		float[][] seg = {{cx - 3.6f, cy - d, cx, cy + d}, {cx, cy + d, cx + 3.6f, cy - d}};
		for (float[] l : seg) {
			for (int i = 0; i <= 8; i++) {
				float t = i / 8f;
				Ui.circle(g, l[0] + (l[2] - l[0]) * t, l[1] + (l[3] - l[1]) * t, 0.75f, c(color));
			}
		}
	}

	private void drawModRow(GuiGraphicsExtractor g, Feature f, int x, int y, int w, int fullH, int mx, int my, float dt) {
		final int h = 44; // the header of the card; an opened card is taller than this
		boolean visible = my >= gridTop && my < gridBottom;
		boolean hover = visible && inside(mx, my, x, y, w, h);
		float ht = anim("tile:" + f.id, hover ? 1f : 0f, dt, 14f);
		boolean on = f.enabled();
		float onT = anim("on:" + f.id, on ? 1f : 0f, dt, 14f);
		y += Math.round(Fx.press(x, y, w, h) * 2.5f); // a clicked row dips
		// the card is a soft gradient: lighter at the top, melting into the glass below; an enabled one is tinted with the accent
		int fill = c(mix(mix(CARD, CARD_HOVER, ht), (0x66 << 24) | (Theme.accent() & 0xFFFFFF), onT * 0.55f));
		int edge = c(mix(mix(CARD_BORDER, 0x66FFFFFF, ht), 0x8CFFFFFF, onT));
		if (fullH == h) {
			Ui.fixedGradient(g, x + 1, y + 1, w - 2, fullH - 2, 12, 0.22f, fill);
			Ui.fixedRing(g, x, y, w, fullH, 13, 1f, edge);
		} else {
			// an opened card: the same gradient and outline, stretched from one picture, so nothing is rebuilt as it grows
			Ui.stretchCard(g, x + 1, y + 1, w - 2, fullH - 2, 12, false, fill);
			Ui.stretchCard(g, x, y, w, fullH, 13, true, edge);
		}
		drawModIcon(g, f, x + 14, y + (h - 16) / 2, 16, mix(0xFF9AA2B2, Theme.accent(), onT));
		int switchX = x + w - 36;
		boolean fav = RoolClient.config.isFavorite(f.id);
		int heartX = switchX - 20;
		int textX = x + 40;
		boolean canOpen = opensInPlace(f);
		if (canOpen) {
			// a small arrow tells that the card opens; it turns over while the card is open
			float openT = anim("exp:" + f.id, f == expanded ? 1f : 0f, dt, 12f);
			Icons.draw(g, openT > 0.5f ? "chevron-up" : "chevron-down", x + w - 18, y + (h - 12) / 2, 12, c(mix(0xFF8A8E99, TEXT, Math.max(ht, openT))));
		}
		bold(g, fit(f.name, heartX - textX - 4), textX, y + 10, TEXT);
		text(g, fit(f.description, switchX - textX - 8), textX, y + 23, MUTED);
		boolean heartHover = visible && inside(mx, my, heartX - 3, y + 7, 14, 14);
		float hh = anim("heart:" + f.id, heartHover ? 1f : 0f, dt, 12f);
		if (fav) {
			Ui.heart(g, heartX - hh * 0.5f, y + 11 - hh * 0.5f, 8 + hh, c(HEART));
		} else if (hover) {
			Icons.draw(g, "heart", heartX - 1, y + 9, 11, c(mix(OFF, 0xFF7A8292, hh)));
		}
		drawSwitch(g, switchX - (canOpen ? 6 : 0), y + (h - 11) / 2, "card:" + f.id, on, dt);

		Hit card = click(new Hit(x, y, w, h, false, v -> {
			if (f instanceof Feature.Installed inst && (inst.category == Feature.Category.QUALITY || inst.category == Feature.Category.VISUALS || inst.category == Feature.Category.UTILITY) && ModConfigScreens.has(inst.modId)) {
				if (openEmbedded(inst)) {
					return;
				}
			}
			if (opensInPlace(f)) {
				expanded = expanded == f ? null : f;
				return;
			}
			open = f;
		}));
		card.clipTop = gridTop;
		card.clipBottom = gridBottom;
		Hit heartHit = click(new Hit(heartX - 3, y + 7, 14, 14, false, v -> {
			RoolClient.config.toggleFavorite(f.id);
			RoolClient.config.save();
		}));
		heartHit.clipTop = gridTop;
		heartHit.clipBottom = gridBottom;
		if (!(f instanceof Feature.Installed)) {
			Hit sw = click(new Hit(switchX - (canOpen ? 6 : 0) - 4, y + (h - 11) / 2 - 3, 30, 17, false, v -> {
				f.setEnabled(!f.enabled());
				RoolClient.config.save();
			}));
			sw.clipTop = gridTop;
			sw.clipBottom = gridBottom;
		}
	}

	/**
	 * One mod as a card: icon, name and a heart on top, a line about it (or the HUD itself, live) in the
	 * middle, and the category with the on/off switch at the bottom.
	 */
	private void drawCard(GuiGraphicsExtractor g, Feature f, int x, int y, int w, int h, int mx, int my, float dt) {
		boolean visible = my >= gridTop && my < gridBottom;
		boolean hover = visible && inside(mx, my, x, y, w, h);
		float ht = anim("tile:" + f.id, hover ? 1f : 0f, dt, 14f);
		boolean on = f.enabled();
		float onT = anim("on:" + f.id, on ? 1f : 0f, dt, 14f);
		int cy = y - Math.round(ht * 1.5f) + Math.round(Fx.press(x, y, w, h) * 2.5f); // a hovered card lifts a little, a clicked one dips

		if (onT > 0.01f) {
			round(g, x - 1, cy - 1, w + 2, h + 2, MenuSkin.fade(Theme.accent(), 0.35f * onT), 6);
		}
		round(g, x, cy, w, h, mix(CARD_BORDER, Theme.dim(0.8f), ht), 5);
		round(g, x + 1, cy + 1, w - 2, h - 2, mix(CARD, CARD_HOVER, ht), 4);

		// icon, name, heart
		round(g, x + 10, cy + 10, 20, 20, mix(0x18FFFFFF, MenuSkin.fade(Theme.accent(), 0.22f), onT), 5);
		drawModIcon(g, f, x + 12, cy + 12, 16, mix(0xFF8B93A3, Theme.accent(), onT));
		bold(g, fit(f.name, w - 58), x + 38, cy + 14, TEXT);
		boolean fav = RoolClient.config.isFavorite(f.id);
		boolean heartHover = visible && inside(mx, my, x + w - 20, cy + 6, 14, 14);
		float hh = anim("heart:" + f.id, heartHover ? 1f : 0f, dt, 12f);
		if (fav || hover) {
			Ui.heart(g, x + w - 19 - hh * 0.5f, cy + 11 - hh * 0.5f, 8 + hh, c(fav ? HEART : mix(OFF, 0xFF7A8292, hh)));
		}

		// middle: the HUD itself for HUD mods, else one line about the mod
		if (!(f instanceof HudFeature hud && !(hud instanceof HudFeatures.Armor) && drawHudPreview(g, hud, x + 10, cy + 29, w - 20, 26))) {
			text(g, fit(f.description, w - 22), x + 11, cy + 32, MUTED);
		}

		// bottom: category and switch
		int by = cy + h - 18;
		text(g, f.category.label, x + 11, by, MenuSkin.fade(Theme.accent(), 0.9f));
		drawSwitch(g, x + w - 35, by - 1, "card:" + f.id, on, dt);

		Hit card = click(new Hit(x, cy, w, h, false, v -> {
			// A mod with its own settings screen opens it straight away; the others show their page here.
			if (f instanceof Feature.Installed inst && (inst.category == Feature.Category.QUALITY || inst.category == Feature.Category.VISUALS || inst.category == Feature.Category.UTILITY) && ModConfigScreens.has(inst.modId)) {
				if (openEmbedded(inst)) {
					return;
				}
			}
			open = f;
		}));
		card.clipTop = gridTop;
		card.clipBottom = gridBottom;
		Hit heartHit = click(new Hit(x + w - 20, cy + 6, 14, 14, false, v -> {
			RoolClient.config.toggleFavorite(f.id);
			RoolClient.config.save();
		}));
		heartHit.clipTop = gridTop;
		heartHit.clipBottom = gridBottom;
		if (!(f instanceof Feature.Installed)) {
			Hit sw = click(new Hit(x + w - 38, by - 4, 30, 16, false, v -> {
				f.setEnabled(!f.enabled());
				RoolClient.config.save();
			}));
			sw.clipTop = gridTop;
			sw.clipBottom = gridBottom;
		}
	}

	/* --------------------------------------------------------- feature page */

	/* ------------------------------------------ another mod's settings, inside the panel */

	private Screen embedded;
	private Feature.Installed embeddedFor;
	private int embX;
	private int embY;
	private int embW;
	private int embH;
	private float partialTickNow;
	private boolean embeddedDrag;
	private long embeddedStart;

	/** Shows the mod's own settings screen inside this panel. False when the mod has none. */
	private boolean openEmbedded(Feature.Installed inst) {
		Screen child = ModConfigScreens.create(inst.modId, new EmbedExitScreen(this));
		if (child == null) {
			return false;
		}
		embedded = child;
		embeddedStart = System.nanoTime();
		embeddedFor = inst;
		embW = 0; // sized on the next frame, when the panel is known
		return true;
	}

	void embeddedFinished() {
		embedded = null;
		embeddedFor = null;
		embeddedDrag = false;
	}

	private void closeEmbedded() {
		if (embedded != null) {
			try {
				embedded.removed();
			} catch (RuntimeException e) {
				RoolClient.LOGGER.debug("Settings screen did not close cleanly: {}", e.toString());
			}
			embeddedFinished();
		}
	}

	private void drawEmbedded(GuiGraphicsExtractor g, int cx, int cy, int cw, int mx, int my, float dt, float partialTick) {
		// header: Back, then the mod's icon and name
		int bw = tw("Back") + 30;
		float bt = anim("back", inside(mx, my, cx, cy - 4, bw, 16) ? 1f : 0f, dt, 12f);
		round(g, cx, cy - 4, bw, 16, mix(CARD_BORDER, Theme.accent(), bt * 0.7f), 4);
		round(g, cx + 1, cy - 3, bw - 2, 14, CARD, 3);
		Icons.draw(g, "chevron-left", cx + 6, cy - 2, 11, c(mix(MUTED, TEXT, bt)));
		text(g, "Back", cx + 20, cy - 1, mix(MUTED, TEXT, bt));
		click(new Hit(cx, cy - 4, bw, 16, false, v -> embedded.onClose()));
		drawModIcon(g, embeddedFor, cx + bw + 10, cy - 4, 16, Theme.accent());
		bold(g, embeddedFor.name, cx + bw + 32, cy - 1, TEXT);

		int top = cy + 20;
		int w = cw;
		int h = panelBottom - top;
		if (w != embW || h != embH) {
			boolean first = embW == 0;
			embW = w;
			embH = h;
			if (first) {
				embedded.init(w, h);
			} else {
				embedded.resize(w, h);
			}
		}
		embX = cx;
		embY = top;
		g.enableScissor(cx, top, cx + w, top + h);
		g.pose().pushMatrix();
		g.pose().translate(cx, top);
		EmbeddedScreens.active = true;
		try {
			embedded.extractRenderState(g, mx - cx, my - top, partialTick);
		} catch (RuntimeException e) {
			RoolClient.LOGGER.warn("A settings screen failed to draw, closing it: {}", e.toString());
			embeddedFinished();
		} finally {
			EmbeddedScreens.active = false;
			g.pose().popMatrix();
			// the settings fade in from the panel's own colour
			float veil = 1f - easeOut((System.nanoTime() - embeddedStart) / 1_000_000_000f / 0.3f);
			if (veil > 0.01f) {
				g.fill(cx, top, cx + w, top + h, ((int) (veil * 255) << 24) | 0x101319);
			}
			g.disableScissor();
		}
	}

	private boolean insideEmbedded(double x, double y) {
		return embedded != null && embW > 0 && x >= embX && x < embX + embW && y >= embY && y < embY + embH;
	}

	private MouseButtonEvent toEmbedded(MouseButtonEvent e) {
		return new MouseButtonEvent(e.x() - embX, e.y() - embY, new net.minecraft.client.input.MouseButtonInfo(e.button(), e.modifiers()));
	}

	@Override
	public void tick() {
		super.tick();
		if (embedded != null) {
			embedded.tick();
		}
	}

	private void drawFeaturePage(GuiGraphicsExtractor g, int cx, int cy, int cw, int mx, int my, float dt) {
		Feature f = open;

		// Back button, then the mod's icon, name and main switch
		int bw = tw("Back") + 30;
		float bt = anim("back", inside(mx, my, cx, cy - 4, bw, 16) ? 1f : 0f, dt, 12f);
		round(g, cx, cy - 4, bw, 16, mix(CARD_BORDER, Theme.accent(), bt * 0.7f), 4);
		round(g, cx + 1, cy - 3, bw - 2, 14, CARD, 3);
		Icons.draw(g, "chevron-left", cx + 6, cy - 2, 11, c(mix(MUTED, TEXT, bt)));
		text(g, "Back", cx + 20, cy - 1, mix(MUTED, TEXT, bt));
		click(new Hit(cx, cy - 4, bw, 16, false, v -> open = null));

		drawModIcon(g, f, cx, cy + 16, 22, Theme.accent());
		bold(g, f.name, cx + 30, cy + 18, TEXT);
		text(g, f instanceof Feature.Installed ? "installed with Rool Client" : "by Rool Client", cx + 30 + Ui.widthBold(this.font, f.name) + 8, cy + 19, 0xFF5F6879);
		if (!(f instanceof Feature.Installed)) {
			drawSwitch(g, cx + cw - 30, cy + 20, "page:" + f.id, f.enabled(), dt);
			click(new Hit(cx + cw - 34, cy + 15, 30, 20, false, v -> {
				f.setEnabled(!f.enabled());
				RoolClient.config.save();
			}));
		}
		text(g, f.description, cx, cy + 37, MUTED);

		int y = cy + 54;
		if (f instanceof Feature.Installed inst) {
			infoRow(g, cx, y, cw, "Status", inst.enabled() ? "Installed" : "Not installed");
			y += 30;
			for (String line : wrap("Added by Rool Launcher. You can turn this set of mods off in the launcher, under Settings > Rool Client.", cw)) {
				text(g, line, cx, y, 0xFF5F6879);
				y += 11;
			}
			if (inst.modId.equals("sodium") && inst.enabled()) {
				drawButton(g, cx, y + 6, 124, 16, "Open video settings", "sodiumVideo", mx, my, dt, () -> this.minecraft.setScreenAndShow(new net.minecraft.client.gui.screens.options.VideoSettingsScreen(this, this.minecraft, this.minecraft.options)));
			}
			if (inst.settingsKey != null && inst.enabled()) {
				drawButton(g, cx, y + 6, 100, 16, "Open settings", "modsettings", mx, my, dt, () -> {
					SettingsOpener.request(inst.settingsKey);
					this.minecraft.setScreenAndShow(null);
				});
			}
			return;
		}

		List<Feature.Setting> rows = new ArrayList<>();
		rows.add(Feature.Setting.keybind("Toggle key", () -> RoolClient.config.key(f.id), v -> RoolClient.config.setKey(f.id, v)));
		rows.addAll(f.settings());
		int top = cy + 50;
		int start = y;
		y = start - Math.round(pageScroll);
		g.enableScissor(cx - 4, top, cx + cw + 4, panelBottom);
		int from = hits.size();
		section(g, "General", cx, y, cw);
		y += 16;
		y = drawSettingRows(g, rows, f.id, cx, y, cw, mx, my, dt);
		if (f instanceof HudFeature hud) {
			section(g, "Position", cx, y, cw);
			y += 16;
			round(g, cx, y, cw, 22, CARD_BORDER, 4);
			round(g, cx + 1, y + 1, cw - 2, 20, CARD, 3);
			text(g, "Position and size", cx + 9, y + 5, TEXT);
			String size = String.format("%.2fx", hud.scale());
			int ew = tw("Edit in HUD editor") + 22;
			drawButton(g, cx + cw - ew - 5, y + 3, ew, 16, "Edit in HUD editor", "move", mx, my, dt, () -> this.minecraft.setScreenAndShow(new RoolHudEditorScreen(this)));
			text(g, size, cx + cw - ew - 14 - tw(size), y + 5, MUTED);
			y += 26;
		}
		g.disableScissor();
		for (int i = from; i < hits.size(); i++) {
			hits.get(i).clipTop = top; // rows scrolled out of view can not be clicked
			hits.get(i).clipBottom = panelBottom;
		}
		// How far the page can scroll, then the same glide as the mod grid.
		float contentH = (y + Math.round(pageScroll)) - start;
		float pageMax = Math.max(0, contentH - (panelBottom - start));
		pageTarget += pageVel * dt;
		pageVel *= (float) Math.exp(-9f * dt);
		if (Math.abs(pageVel) < 2f) {
			pageVel = 0;
		}
		if (pageTarget < 0 || pageTarget > pageMax) {
			pageVel = 0;
		}
		pageTarget = Math.max(0, Math.min(pageMax, pageTarget));
		pageScroll += (pageTarget - pageScroll) * Math.min(1f, dt * 18f);
		if (pageMax > 0) {
			int trackH = panelBottom - top;
			int barH = Math.max(14, Math.round(trackH * trackH / (contentH + 6)));
			int barY = top + Math.round((trackH - barH) * (pageScroll / pageMax));
			round(g, cx + cw + 3, barY, 3, barH, 0xFF3A404C, 1.5f);
		}
	}

	private static String keyName(int code) {
		try {
			return Compat.keyName(code);
		} catch (RuntimeException e) {
			return "Key " + code;
		}
	}

	/** Draws every kind of setting as bordered rows and returns the y below the last one. */
	/** A picture for a setting row, from what it is called and what kind of control it has. */
	private static String settingIcon(Feature.Setting s) {
		String l = s.label.toLowerCase();
		if (l.contains("key")) {
			return "keyboard";
		}
		if (l.contains("zoom")) {
			return "zoom";
		}
		if (l.contains("colo") || l.contains("rainbow")) {
			return "palette";
		}
		if (l.contains("size") || l.contains("scale")) {
			return "scaling";
		}
		if (l.contains("time") || l.contains("clock")) {
			return "clock";
		}
		if (l.contains("cloud")) {
			return "cloud";
		}
		if (l.contains("text") || l.contains("chat")) {
			return "type";
		}
		if (l.contains("move") || l.contains("lower")) {
			return "move";
		}
		if (l.contains("opacity") || l.contains("background") || l.contains("glow") || l.contains("dark") || l.contains("vignette")) {
			return "sun";
		}
		if (l.contains("style") || l.contains("layout")) {
			return "layers";
		}
		if (l.contains("person") || l.contains("name")) {
			return "person";
		}
		return switch (s.kind) {
			case SLIDER -> "sliders-horizontal";
			case MODE -> "layers";
			default -> "toggle-right";
		};
	}

	private int drawSettingRows(GuiGraphicsExtractor g, List<Feature.Setting> list, String prefix, int cx, int y, int cw, int mx, int my, float dt) {
		for (Feature.Setting s : list) {
			String rowKey = prefix + s.label;
			boolean rowHover = inside(mx, my, cx, y, cw, 22);
			float rt = anim("row:" + rowKey, rowHover ? 1f : 0f, dt, 12f);
			if (!flatRows) {
				round(g, cx, y, cw, 22, mix(CARD, CARD_HOVER, rt), 11);
				Ui.fixedRing(g, cx, y, cw, 22, 11, 1f, c(mix(CARD_BORDER, 0x44FFFFFF, rt)));
			}
			Icons.draw(g, settingIcon(s), cx + (flatRows ? 2 : 8), y + 4, 11, c(mix(0xFF7C8596, 0xFFC9CBD2, rt)));
			text(g, s.label, cx + (flatRows ? 17 : 23), y + 5, flatRows ? mix(0xFFC9CBD2, TEXT, rt) : TEXT);
			int extra = 0;
			switch (s.kind) {
				case SLIDER -> {
					int trackW = flatRows ? Math.max(60, cw - 150) : 110;
					int tx = cx + cw - trackW - (flatRows ? 40 : 14);
					double value = s.getNum.getAsDouble();
					float frac = (float) ((value - s.min) / (s.max - s.min));
					if (flatRows) {
						round(g, tx, y + 8.5f, trackW, 3, 0x30FFFFFF, 1.5f);
						round(g, tx, y + 8.5f, Math.max(3, Math.round(frac * trackW)), 3, mix(0xFFB9C7F5, Theme.accent(), 0.6f), 1.5f);
						Ui.circle(g, tx + frac * trackW, y + 10, 6.5f, c(0x26FFFFFF));
						Ui.circle(g, tx + frac * trackW, y + 10, 4.6f, c(0xFFFFFFFF));
					} else {
						round(g, tx, y + 9, trackW, 4, OFF, 2);
						round(g, tx, y + 9, Math.max(4, Math.round(frac * trackW)), 4, Theme.accent(), 2);
						Ui.circle(g, tx + frac * trackW, y + 11, 4.2f, c(0xFFFFFFFF));
					}
					String valueText = String.format(s.format, value);
					if (flatRows) {
						text(g, valueText, cx + cw - tw(valueText), y + 5, TEXT);
					} else {
						text(g, valueText, tx - tw(valueText) - 10, y + 5, Theme.accent());
					}
					click(new Hit(tx - 4, y + 2, trackW + 8, 18, true, fr -> s.setNum.accept(s.min + fr * (s.max - s.min))));
				}
				case TOGGLE -> {
					drawSwitch(g, flatRows ? cx + cw - 22 : cx + cw - 32, flatRows ? y + 4 : y + 5, rowKey, s.getBool.getAsBoolean(), dt);
					click(new Hit(cx, y, cw, 22, false, v -> {
						s.setBool.accept(!s.getBool.getAsBoolean());
						RoolClient.config.save();
					}));
				}
				case KEYBIND -> {
					int code = s.getInt.getAsInt();
					boolean waiting = binding == s;
					String shown = waiting ? "Press a key..." : code < 0 ? "Not set" : keyName(code);
					int bw = tw(shown) + 16;
					float bt = anim("bind:" + rowKey, waiting ? 1f : rowHover ? 0.4f : 0f, dt, 12f);
					round(g, cx + cw - bw - (flatRows ? 0 : 8), flatRows ? y + 3 : y + 4, bw, 14, flatRows ? mix(0x24FFFFFF, Theme.dim(0.78f), bt) : mix(0xFF232833, Theme.dim(0.78f), bt), 5);
					centered(g, shown, cx + cw - bw / 2 - (flatRows ? 0 : 8), flatRows ? y + 5 : y + 6, waiting ? 0xFFFFFFFF : code < 0 ? MUTED : TEXT);
					click(new Hit(cx, y, cw, 22, false, v -> binding = waiting ? null : s));
				}
				case MODE -> {
					int current = s.getInt.getAsInt();
					if (flatRows) {
						// a pill with the current choice and an arrow on each side
						int n = s.options.length;
						String shown = s.options[Math.max(0, Math.min(n - 1, current))];
						int pw = Math.max(86, tw(shown) + 44);
						int pxl = cx + cw - pw;
						round(g, pxl, y + 1, pw, 18, mix(0x1CFFFFFF, 0x2CFFFFFF, rt), 9);
						centered(g, shown, pxl + pw / 2, y + 5, TEXT);
						Icons.draw(g, "chevron-left", pxl + 4, y + 4, 11, c(MUTED));
						Icons.draw(g, "chevron-right", pxl + pw - 15, y + 4, 11, c(MUTED));
						click(new Hit(pxl, y + 1, pw / 2, 18, false, v -> {
							s.setInt.accept((current + n - 1) % n);
							RoolClient.config.save();
						}));
						click(new Hit(pxl + pw / 2, y + 1, pw / 2, 18, false, v -> {
							s.setInt.accept((current + 1) % n);
							RoolClient.config.save();
						}));
						break;
					}
					int total = -3;
					for (String o : s.options) {
						total += tw(o) + 14 + 3;
					}
					int ox = cx + cw - total - 8;
					for (int i = 0; i < s.options.length; i++) {
						String o = s.options[i];
						int ow = tw(o) + 14;
						float ot = anim("mode:" + rowKey + i, i == current ? 1f : 0f, dt, 14f);
						round(g, ox, y + 4, ow, 14, mix(0x1FFFFFFF, 0xFFFFFFFF, ot), 7);
						centered(g, o, ox + ow / 2, y + 7, mix(TEXT, INK, ot));
						final int index = i;
						click(new Hit(ox, y + 4, ow, 14, false, v -> {
							s.setInt.accept(index);
							RoolClient.config.save();
						}));
						ox += ow + 3;
					}
				}
				case COLOR -> {
					int argb = s.getInt.getAsInt();
					if (flatRows) {
						int[] dots = {0xFFFFFFFF, 0xFFF48FB1, 0xFFB39DFF, 0xFF7FB8FF, 0xFF7BE0A0, 0xFFFFD27A, 0xFF8FA8FF};
						int dx = cx + cw - dots.length * 18 + 9;
						for (int k = 0; k < dots.length; k++) {
							int cxk = dx + k * 18;
							int rgb = dots[k] & 0xFFFFFF;
							boolean picked = (argb & 0xFFFFFF) == rgb;
							float pt = anim("dot:" + rowKey + k, picked ? 1f : 0f, dt, 14f);
							if (pt > 0.01f) {
								Ui.circle(g, cxk, y + 10, 9f, MenuSkin.fade(0xFFFFFFFF, 0.55f * pt));
								Ui.circle(g, cxk, y + 10, 7.6f, c(0xFF202228));
							}
							Ui.circle(g, cxk, y + 10, 6.2f, c(dots[k]));
							click(new Hit(cxk - 8, y + 2, 16, 16, false, v -> {
								s.setInt.accept((s.getInt.getAsInt() & 0xFF000000) | rgb);
								RoolClient.config.save();
							}));
						}
						break;
					}
					String shown = String.format("#%06X  %d%%", argb & 0xFFFFFF, Math.round(((argb >>> 24) & 0xFF) * 100f / 255f));
					int swW = 26;
					int sx = cx + cw - swW - 8;
					round(g, sx, y + 5, swW, 12, 0xFF0D1016, 3);
					round(g, sx + 1, y + 6, swW - 2, 10, argb, 2.5f);
					text(g, shown, sx - tw(shown) - 8, y + 5, MUTED);
					boolean open = rowKey.equals(expandedColor);
					click(new Hit(cx, y, cw, 22, false, v -> expandedColor = open ? null : rowKey));
					if (open) {
						String[] names = {"R", "G", "B", "A"};
						int[] shifts = {16, 8, 0, 24};
						for (int k = 0; k < 4; k++) {
							int ry = y + 26 + k * 20;
							int tx = cx + 30;
							int trackW = cw - 84;
							int comp = (argb >> shifts[k]) & 0xFF;
							text(g, names[k], cx + 10, ry + 4, MUTED);
							round(g, tx, ry + 7, trackW, 4, OFF, 2);
							round(g, tx, ry + 7, Math.max(4, Math.round(comp / 255f * trackW)), 4, Theme.accent(), 2);
							Ui.circle(g, tx + comp / 255f * trackW, ry + 9, 4.2f, c(0xFFFFFFFF));
							text(g, String.valueOf(comp), tx + trackW + 10, ry + 4, TEXT);
							final int shift = shifts[k];
							click(new Hit(tx - 4, ry + 1, trackW + 8, 16, true, fr -> {
								int now = s.getInt.getAsInt();
								int component = (int) Math.round(fr * 255);
								s.setInt.accept((now & ~(0xFF << shift)) | (component << shift));
							}));
						}
						extra = 4 * 20 + 6;
					}
				}
			}
			y += (flatRows ? 24 : 26) + extra;
		}
		return y;
	}

	/* ------------------------------------------------------------ keybinds + themes */

	private void infoRow(GuiGraphicsExtractor g, int cx, int y, int cw, String label, String value) {
		round(g, cx, y, cw, 22, CARD_BORDER, 4);
		round(g, cx + 1, y + 1, cw - 2, 20, CARD, 3);
		text(g, label, cx + 9, y + 5, TEXT);
		int vw = tw(value) + 14;
		round(g, cx + cw - vw - 6, y + 4, vw, 14, 0xFF232833, 4);
		centered(g, value, cx + cw - vw / 2 - 6, y + 6, Theme.accent());
	}

	private void drawKeybinds(GuiGraphicsExtractor g, int px, int py, int pw, int ph, int mx, int my, float dt) {
		int cx = px + SIDEBAR + 12;
		int cw = pw - SIDEBAR - 24 - 8;
		bold(g, "Keybinds", cx, py + 9, TEXT);
		text(g, "Rool Client 1.0.0 for Minecraft 26.3. Change keys in Options > Controls.", cx, py + 21, MUTED);
		int y = py + 38;
		section(g, "Rool Client", cx, y, cw);
		y += 16;
		infoRow(g, cx, y, cw, "Open the menu", RoolClient.menuKey.getTranslatedKeyMessage().getString());
		infoRow(g, cx, y + 26, cw, "Zoom (hold)", RoolClient.zoomKey.getTranslatedKeyMessage().getString());
		infoRow(g, cx, y + 52, cw, "Toggle sneak", RoolClient.sneakKey.getTranslatedKeyMessage().getString());
	}

	private boolean allBackgrounds;

	private void drawThemes(GuiGraphicsExtractor g, int px, int py, int pw, int ph, int mx, int my, float dt) {
		int cx = px + SIDEBAR + 12;
		int cw = pw - SIDEBAR - 24 - 8;
		bold(g, "Themes", cx, py + 9, TEXT);
		text(g, "Pick the colour of the menu.", cx, py + 21, MUTED);
		int y = py + 38;
		if (!allBackgrounds) { // with the whole wallpaper list open, the colours step aside so it fits
			section(g, "Accent color", cx, y, cw);
			y += 18;
			int n = Theme.COUNT;
			int each = Math.min(54, (cw - (n - 1) * 6) / n);
			for (int i = 0; i < n; i++) {
				final int index = i;
				int x = cx + i * (each + 6);
				boolean active = Theme.index() == i;
				boolean hover = inside(mx, my, x, y, each, 42);
				float t = anim("theme" + i, active ? 1f : hover ? 0.5f : 0f, dt, 12f);
				round(g, x, y, each, 42, mix(CARD, CARD_HOVER, t), 10);
				Ui.fixedRing(g, x, y, each, 42, 10, active ? 1.5f : 1f, c(active ? 0xFFFFFFFF : mix(CARD_BORDER, 0x66FFFFFF, t)));
				Ui.circle(g, x + each / 2f, y + 16, 8f, c(Theme.swatch(i)));
				centered(g, Theme.NAMES[i], x + each / 2, y + 29, mix(MUTED, TEXT, t));
				click(new Hit(x, y, each, 42, false, v -> {
					Theme.set(index);
					if (index == Theme.CUSTOM) {
						expandedColor = "themes.customCustom color"; // open the mixer straight away
					}
				}));
			}
			y += 54;
			if (Theme.index() == Theme.CUSTOM) {
				List<Feature.Setting> custom = List.of(Feature.Setting.color("Custom color", () -> Theme.swatch(Theme.CUSTOM), v -> RoolClient.config.setColor("accent.custom", v | 0xFF000000)));
				y = drawSettingRows(g, custom, "themes.custom", cx, y, cw, mx, my, dt);
			}
		}
		section(g, "Menu background", cx, y, cw);
		y += 18;
		List<String> choices = new ArrayList<>();
		choices.add("");
		choices.addAll(LiveBackground.names());
		java.util.Map<String, String> titles = new java.util.HashMap<>();
		for (LiveBackground.Wallpaper w : LiveBackground.wallpaperEngine()) {
			choices.add(w.path());
			titles.put(w.path(), w.title());
		}
		// a short, even grid: three in a row, two rows until "Show all" is pressed; the chosen one is always in it
		int shownCount = allBackgrounds ? choices.size() : Math.min(6, choices.size());
		List<String> shownChoices = new ArrayList<>(choices.subList(0, shownCount));
		String chosen = LiveBackground.selected();
		if (!shownChoices.contains(chosen) && choices.contains(chosen)) {
			shownChoices.set(shownCount - 1, chosen);
		}
		int bw = (cw - 12) / 3;
		for (int i = 0; i < shownChoices.size(); i++) {
			String choice = shownChoices.get(i);
			String label = choice.isEmpty() ? "Panorama" : titles.containsKey(choice) ? titles.get(choice) : choice.replaceFirst("\\.[^.]+$", "");
			int bx = cx + (i % 3) * (bw + 6);
			int by = y + (i / 3) * 26;
			boolean on = chosen.equals(choice);
			float t = anim("bg:" + choice, on ? 1f : inside(mx, my, bx, by, bw, 20) ? 0.2f : 0f, dt, 12f);
			round(g, bx, by, bw, 20, mix(0x1FFFFFFF, 0xFFFFFFFF, t), 10);
			centered(g, fit(label, bw - 16), bx + bw / 2, by + 6, mix(TEXT, INK, t));
			click(new Hit(bx, by, bw, 20, false, v -> LiveBackground.select(choice)));
		}
		y += ((shownChoices.size() + 2) / 3) * 26;
		if (choices.size() > 6) {
			drawButton(g, cx, y, 110, 16, allBackgrounds ? "Show less" : "Show all " + choices.size(), "bgall", mx, my, dt, () -> allBackgrounds = !allBackgrounds);
			y += 22;
		}
		if (allBackgrounds) {
			return;
		}
		drawButton(g, cx, y, 110, 16, "Open folder", "bgfolder", mx, my, dt, LiveBackground::openFolder);
		text(g, "Put a GIF, PNG, JPG or video in it. Wallpaper Engine videos show up above.", cx + 118, y + 4, MUTED);
		y += 24;
		y = drawSettingRows(g, List.of(Feature.Setting.mode("Video quality", new String[] {"480p", "720p", "1080p"}, LiveBackground::quality, LiveBackground::setQuality)), "themes.bgq", cx, y, cw, mx, my, dt);
		if (LiveBackground.ffmpegMissing()) {
			text(g, "Videos need ffmpeg, which was not found. Install it and restart the game.", cx, y, 0xFFE0707A);
			y += 12;
		}
		y += 6;
		section(g, "Animations", cx, y, cw);
		y += 16;
		List<Feature.Setting> anim = List.of(
			Feature.Setting.toggle("Menu animations", () -> RoolClient.config.flag("menus.anim", true), v -> RoolClient.config.setFlag("menus.anim", v)),
			Feature.Setting.toggle("Panorama background", () -> RoolClient.config.flag("menus.bg", true), v -> RoolClient.config.setFlag("menus.bg", v)));
		drawSettingRows(g, anim, "themes.anim", cx, y, cw, mx, my, dt);
	}

	/* ------------------------------------------------------------ settings page */

	private void drawSettingsPage(GuiGraphicsExtractor g, int px, int py, int pw, int ph, int mx, int my, float dt) {
		int cx = px + SIDEBAR + 12;
		int cw = pw - SIDEBAR - 24;
		bold(g, "Settings", cx, py + 9, TEXT);
		text(g, NAV_SUB[6], cx, py + 21, MUTED);
		int y = py + 38;
		section(g, "Interface", cx, y, cw - 8);
		y += 16;
		List<Feature.Setting> ui = List.of(
			Feature.Setting.toggle("Custom menus", () -> RoolClient.config.flag("menus", true), v -> RoolClient.config.setFlag("menus", v)),
			Feature.Setting.toggle("Menu animations", () -> RoolClient.config.flag("menus.anim", true), v -> RoolClient.config.setFlag("menus.anim", v)),
			Feature.Setting.toggle("Panorama background", () -> RoolClient.config.flag("menus.bg", true), v -> RoolClient.config.setFlag("menus.bg", v)),
			Feature.Setting.toggle("Interface sounds", () -> RoolClient.config.flag("ui.sounds", true), v -> RoolClient.config.setFlag("ui.sounds", v)),
			Feature.Setting.slider("Interface volume", 0.0, 1.0, () -> RoolClient.config.number("ui.volume", 0.7f), v -> RoolClient.config.setNumber("ui.volume", (float) v), "%.2f"));
		y = drawSettingRows(g, ui, "settings.ui", cx, y, cw - 8, mx, my, dt);
		section(g, "HUD", cx, y, cw - 8);
		y += 16;
		List<Feature.Setting> hud = List.of(
			Feature.Setting.mode("HUD style", new String[] {"Classic", "Smooth"}, () -> RoolClient.config.flag("hud.classic", true) ? 0 : 1, v -> RoolClient.config.setFlag("hud.classic", v == 0)),
			Feature.Setting.toggle("Black background behind HUD elements", () -> {
				for (HudFeature h : Features.hud()) {
					if (!RoolClient.config.flag(h.id + ".bg", true)) {
						return false;
					}
				}
				return true;
			}, v -> {
				for (HudFeature h : Features.hud()) {
					RoolClient.config.setFlag(h.id + ".bg", v);
				}
			}));
		y = drawSettingRows(g, hud, "settings.hud", cx, y, cw - 8, mx, my, dt);
		drawButton(g, cx, y + 2, 110, 16, "Reset HUD positions", "resetHud", mx, my, dt, () -> {
			for (HudFeature h : Features.hud()) {
				h.resetPosition();
			}
			RoolClient.config.save();
		});
	}

	/* ------------------------------------------------------------ other tabs */

	private String cosmeticSlot = "set";


	// Cosmetics is a page of its own, laid out like the Wardrobe: glass panels, white pills, the player on the left.
	private static final int COS_GLASS = 0x940E121E;
	private static final int COS_EDGE = 0x2EFFFFFF;
	private static final int COS_CARD = 0x80060812;
	private static final int COS_CARD_HOVER = 0x99202842;
	private static final int COS_PILL = 0x1FFFFFFF;
	private static final int COS_PILL_HOVER = 0x38FFFFFF;
	private static final int COS_MUTED = 0xFFB9C0D0;
	private static final int COS_INK = 0xFF191536;
	/** A pill: white when it is the chosen or main one, glass otherwise. */
	private void cosPill(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean white, String key, int mx, int my, float dt, Runnable action) {
		float t = anim("cosp:" + key, inside(mx, my, x, y, w, h) ? 1f : 0f, dt, 12f);
		int yy = y - Math.round(t);
		round(g, x, yy, w, h, white ? mix(0xFFFFFFFF, 0xFFDDE2F0, t) : mix(COS_PILL, COS_PILL_HOVER, t), h / 2f);
		if (!white) {
			Ui.fixedRing(g, x, yy, w, h, h / 2f, 1f, c(COS_EDGE));
		}
		bold(g, label, x + w / 2 - Ui.widthBold(this.font, label) / 2, yy + (h - 9) / 2 + 1, white ? COS_INK : 0xFFFFFFFF);
		click(new Hit(x, y, w, h, false, v -> action.run()));
	}

	private float modelScale() {
		return Compat.SKIN_FOLLOWS_POSE ? norm() : 1f;
	}

	/** The 3D models are placed in the game's own coordinates, not the menu's, so their boxes are converted first. */
	private static int[] onScreen(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		if (Compat.SKIN_FOLLOWS_POSE) {
			return new int[] {x0, y0, x1, y1}; // skin() applies the pose there, only the size is scaled with modelScale()
		}
		org.joml.Vector2f a = g.pose().transformPosition(x0, y0, new org.joml.Vector2f());
		org.joml.Vector2f b = g.pose().transformPosition(x1, y1, new org.joml.Vector2f());
		return new int[] {Math.round(a.x), Math.round(a.y), Math.round(b.x), Math.round(b.y)};
	}

	/** For boxes from onScreen(): they already hold the menu's scaling, so nothing may scale them again. Ends with popMatrix(). */
	private static void plainPose(GuiGraphicsExtractor g) {
		g.pose().pushMatrix();
		if (!Compat.SKIN_FOLLOWS_POSE) {
			g.pose().identity();
		}
	}

	/** One card of the Cosmetics page: what it puts on, slot -> id. */
	private record CosCard(String key, String name, String note, java.util.Map<String, String> wear) {
		boolean worn(String player) {
			for (var e : wear.entrySet()) {
				if (!e.getValue().equals(CapeStore.wornBy(player, e.getKey()))) {
					return false;
				}
			}
			return !wear.isEmpty();
		}

		/** An outfit has something on the back, and a cape would hang through it. */
		java.util.Map<String, String> putOn() {
			java.util.Map<String, String> m = new java.util.LinkedHashMap<>(wear);
			if (wear.size() > 1 && wear.containsKey("wings")) {
				m.put("cape", null);
			}
			return m;
		}

		java.util.Map<String, String> takeOff() {
			java.util.Map<String, String> m = new java.util.LinkedHashMap<>();
			wear.keySet().forEach(slot -> m.put(slot, null));
			return m;
		}
	}

	/** Which card each kind is at, how far the row of cards is scrolled, and the last flip through them (its direction and time). */
	private final Map<String, Integer> cosAt = new HashMap<>();
	private float cosStrip;
	private float cosStripTo;
	private int cosFlip;
	private long cosFlipAt;
	private int cosCount;
	private float cosGrab;
	private float cosGrabYaw;
	private static net.minecraft.resources.Identifier glow;

	private static final String[][] COS_KINDS = {{"set", "Sets"}, {"hat", "Hat"}, {"face", "Face"}, {"body", "Body"}, {"hands", "Hands"}, {"wings", "Back"}, {"cape", "Cape"}, {"feet", "Feet"}, {"extra", "Extra"}};

	private void cosFlip(int by) {
		if (cosCount > 1) {
			cosAt.merge(cosmeticSlot, by, (old, d) -> Math.floorMod(old + d, cosCount));
			cosFlip = by;
			cosFlipAt = System.nanoTime();
			cosStripTo = -1f; // brings the card into sight
		}
	}

	/** The kinds the server has something of (all of them until it has answered). */
	private java.util.List<String[]> cosKinds() {
		java.util.List<String[]> kinds = new java.util.ArrayList<>();
		for (String[] k : COS_KINDS) {
			if (CapeStore.catalog().isEmpty() || (k[0].equals("set") ? !CapeStore.sets().isEmpty() : CapeStore.catalog().stream().anyMatch(i -> i.type().equals(k[0])))) {
				kinds.add(k);
			}
		}
		return kinds;
	}

	private java.util.List<CosCard> cosCards() {
		java.util.List<CosCard> items = new java.util.ArrayList<>();
		if (cosmeticSlot.equals("set")) {
			for (var set : CapeStore.sets().entrySet()) {
				java.util.Map<String, String> wear = new java.util.LinkedHashMap<>();
				for (CapeStore.Item item : set.getValue()) {
					wear.putIfAbsent(item.type(), item.id());
				}
				items.add(new CosCard("set:" + set.getKey(), set.getKey(), wear.size() + " items", wear));
			}
		} else {
			for (CapeStore.Item item : CapeStore.catalog()) {
				if (item.type().equals(cosmeticSlot)) {
					items.add(new CosCard(item.id(), item.name(), item.set() == null ? "" : item.set() + " set", java.util.Map.of(cosmeticSlot, item.id())));
				}
			}
		}
		return items;
	}

	/** A finished picture as large as its place; while it is being painted nothing is there yet. */
	private void cosPicture(GuiGraphicsExtractor g, net.minecraft.resources.Identifier picture, String key, int x, int y, int w, int h, float strength, float dt) {
		float there = anim("cosi:" + key, picture == null ? 0f : 1f, dt, 10f);
		if (picture != null && c(0xFFFFFFFF) >>> 24 > 3) {
			Compat.blit(g, picture, x, y, 0f, 0f, w, h, 1, 1, 1, 1, c((int) (255 * strength * there) << 24 | 0xFFFFFF));
		}
	}

	/** One player in the middle of a stage, the neighbouring choices at the sides, and all of them in a row below. */
	private void drawCosmetics(GuiGraphicsExtractor g, int px, int py, int pw, int ph, int mx, int my, float dt) {
		int left = px + SIDEBAR + 2;
		int width = pw - SIDEBAR - 2;
		int mid = left + width / 2;
		int bottom = py + ph;
		bold(g, "Cosmetics", left + 14, py + 11, TEXT);
		text(g, "Seen by everyone on Rool Client", left + 14, py + 23, MUTED);
		if (!CapeStore.enabled()) {
			text(g, "Start the game from Rool Launcher to see and share cosmetics.", left + 14, py + 50, COS_MUTED);
			return;
		}
		CapeStore.loadCatalog();
		String me = this.minecraft.getUser().getName();
		boolean canChoose = CapeStore.canChoose() && !CapeStore.refused();
		int stripH = 88;
		int stripY = bottom - stripH;
		int rowY = stripY - 28;
		int pixels = pixelsPerUnit();

		java.util.List<String[]> kinds = cosKinds();
		if (!kinds.isEmpty() && kinds.stream().noneMatch(k -> k[0].equals(cosmeticSlot))) {
			cosmeticSlot = kinds.get(0)[0];
			CosmeticPreview.face(cosmeticSlot);
		}
		java.util.List<CosCard> items = cosCards();
		cosCount = items.size();
		int worn = -1;
		for (int i = 0; i < items.size(); i++) {
			if (items.get(i).worn(me)) {
				worn = i;
			}
			if (items.get(i).key().equals(debugHoverId)) {
				cosAt.put(cosmeticSlot, i);
			}
		}
		if (cosCount > 0) {
			cosAt.putIfAbsent(cosmeticSlot, Math.max(0, worn));
		}
		int at = cosCount == 0 ? 0 : Math.min(cosCount - 1, cosAt.get(cosmeticSlot));
		CosCard now = cosCount == 0 ? null : items.get(at);

		// ---- light behind the player
		if (glow == null) {
			int[] light = new int[64 * 64];
			for (int i = 0; i < light.length; i++) {
				float far = (float) Math.hypot(i % 64 - 31.5, i / 64 - 31.5) / 31.5f;
				float l = Math.max(0f, 1f - far);
				light[i] = (int) (255 * l * l * (3 - 2 * l)) << 24 | 0xFFFFFF;
			}
			glow = Painter.upload(light, 64, 64);
		}
		int glowW = Math.min(width - 20, 420);
		int glowH = stripY - py - 10;
		Compat.blit(g, glow, mid - glowW / 2, py + 5, 0f, 0f, glowW, glowH, 1, 1, 1, 1, c(0x55000000 | Theme.accent() & 0xFFFFFF));

		// ---- the neighbours, finished pictures
		float flip = 1f - easeOut((System.nanoTime() - cosFlipAt) / 1e9f / 0.32f);
		boolean behind = cosmeticSlot.equals("wings") || cosmeticSlot.equals("cape");
		int figureH = stripY - py + 24;
		int sideH = Math.min(232, stripY - py - 74);
		int sideW = Math.min(180, (width - 210) / 2);
		int sideY = py + 40 + (stripY - py - 74 - sideH) / 2;
		boolean ready = openE > 0.95f;
		if (cosCount > 1 && sideH > 60) {
			for (int side = -1; side <= 1; side += 2) {
				if (cosCount == 2 && side < 0) {
					continue;
				}
				CosCard card = items.get(Math.floorMod(at + side, cosCount));
				int x = side < 0 ? left + 22 : left + width - 22 - sideW;
				boolean over = ready && inside(mx, my, x, sideY, sideW, sideH + 14);
				float ht = anim("cosn:" + side, over ? 1f : 0f, dt, 10f);
				int shift = Math.round(cosFlip * flip * 46);
				int up = Math.round(ht * 3);
				if (ready) {
					var picture = CosmeticPreview.outfit(CosmeticPreview.wearing(card.putOn()), sideW * pixels, sideH * pixels,
						new Painter.View(17.5f, 23f, behind ? (float) Math.PI - 0.3f : 0.25f));
					cosPicture(g, picture, side + card.key(), x + shift, sideY - up, sideW, sideH, (0.45f + 0.5f * ht) * (1f - 0.6f * flip), dt);
				}
				centered(g, fit(card.name(), sideW), x + sideW / 2 + shift, sideY + sideH + 2 - up, mix(0xFF7F889C, 0xFFFFFFFF, ht));
				final int by = side;
				click(new Hit(x, sideY, sideW, sideH + 14, false, v -> cosFlip(by)));
			}
		}

		// ---- the player itself, wearing what the row is at
		int figureW = CosmeticPreview.close() ? width - 4 : Math.min(300, width - 40); // from close by it needs the whole stage
		int figureY = py + 2;
		if (now != null || !CapeStore.catalog().isEmpty()) {
			click(new Hit(mid - 100, py + 40, 200, rowY - py - 44, true, v -> {
				if (dragging == null) { // just taken hold of
					cosGrab = pointerX;
					cosGrabYaw = CosmeticPreview.turned();
				} else {
					CosmeticPreview.turn(cosGrabYaw + (pointerX - cosGrab) * 0.025f);
				}
			}));
		}
		if (ready && figureH > 60) {
			int[] r = onScreen(g, mid - figureW / 2, figureY, mid + figureW / 2, figureY + figureH);
			plainPose(g);
			CosmeticPreview.live(g, r[0], r[1], r[2], r[3], new Painter.View(17f, 26.5f, 0.3f), now == null || worn == at ? java.util.Map.of() : now.putOn(), true,
				(mx - mid) / (float) figureH, (my - figureY - figureH * 0.27f) / figureH, modelScale(), pixels / (Compat.SKIN_FOLLOWS_POSE ? 1f : norm()));
			g.pose().popMatrix();
		}

		// ---- kinds, one pill each; a dot under those that are worn
		int pad = 8;
		int kindsW = 6;
		for (String[] k : kinds) {
			kindsW += Ui.widthBold(this.font, k[1]) + pad * 2;
		}
		int kx = Math.max(left + 90, px + pw - 44 - kindsW);
		round(g, kx, py + 8, kindsW, 24, 0xCC080C18, 12);
		Ui.fixedRing(g, kx, py + 8, kindsW, 24, 12, 1f, c(0x1AFFFFFF));
		kx += 3;
		for (String[] k : kinds) {
			String slot = k[0];
			int kw = Ui.widthBold(this.font, k[1]) + pad * 2;
			boolean on = cosmeticSlot.equals(slot);
			float t = anim("cosk:" + slot, on ? 1f : inside(mx, my, kx, py + 11, kw, 18) ? 0.12f : 0f, dt, 12f);
			round(g, kx, py + 11, kw, 18, mix(0x00FFFFFF, 0xFFFFFFFF, t), 9);
			bold(g, k[1], kx + pad, py + 16, on ? COS_INK : 0xFFC3CADB);
			if (CapeStore.wornBy(me, slot) != null) {
				round(g, kx + kw / 2f - 1, py + 26, 2, 2, Theme.accent(), 1);
			}
			click(new Hit(kx, py + 11, kw, 18, false, v -> {
				if (!cosmeticSlot.equals(slot)) {
					cosmeticSlot = slot;
					cosAt.remove(slot); // opens at what is worn
					cosStripTo = -1f;
					CosmeticPreview.face(slot);
				}
			}));
			kx += kw;
		}

		// ---- arrows
		if (cosCount > 1) {
			for (int side = -1; side <= 1; side += 2) {
				int x = side < 0 ? left + 10 : left + width - 38;
				int y = sideY + sideH / 2 - 14;
				float t = anim("cosa:" + side, inside(mx, my, x, y, 28, 28) ? 1f : 0f, dt, 12f);
				Ui.circle(g, x + 14, y + 14, 14, c(mix(0x33FFFFFF, 0xFFFFFFFF, t)));
				String arrow = side < 0 ? "<" : ">";
				bold(g, arrow, x + 14 - Ui.widthBold(this.font, arrow) / 2, y + 10, t > 0.5f ? COS_INK : 0xFFFFFFFF);
				final int by = side;
				click(new Hit(x, y, 28, 28, false, v -> cosFlip(by)));
			}
		}

		// ---- what the player does
		int bx = left + 12;
		String[] moves = {"Stand", "Walk", "Sneak", "Dance"};
		int count = CosmeticPreview.dance() == null ? 3 : 4;
		int barW = 6;
		for (int i = 0; i < count; i++) {
			barW += Ui.widthBold(this.font, moves[i]) + 12;
		}
		round(g, bx, rowY, barW, 22, 0xCC080C18, 11);
		Ui.fixedRing(g, bx, rowY, barW, 22, 11, 1f, c(0x1AFFFFFF));
		bx += 3;
		for (int i = 0; i < count; i++) {
			CosmeticPreview.Move move = CosmeticPreview.Move.values()[i];
			int w = Ui.widthBold(this.font, moves[i]) + 12;
			boolean on = CosmeticPreview.move == move;
			float t = anim("cosm:" + i, on ? 1f : inside(mx, my, bx, rowY + 3, w, 16) ? 0.12f : 0f, dt, 12f);
			round(g, bx, rowY + 3, w, 16, mix(0x00FFFFFF, 0xFFFFFFFF, t), 8);
			bold(g, moves[i], bx + 6, rowY + 7, on ? COS_INK : 0xFFC3CADB);
			click(new Hit(bx, rowY + 3, w, 16, false, v -> CosmeticPreview.move = move));
			bx += w;
		}

		// ---- its name and the button that puts it on
		if (now != null) {
			boolean on = worn == at;
			String name = fit(now.name(), 110);
			int nameW = Ui.widthBold(this.font, name);
			int noteW = now.note().isEmpty() ? 0 : tw(now.note()) + 6;
			String button = on ? "Take off" : "Wear";
			int buttonW = canChoose ? 62 : 0;
			int titleW = nameW + noteW + 18;
			int x = Math.max(bx + 10, mid - (titleW + buttonW + 6) / 2);
			round(g, x, rowY, titleW, 22, 0xE6080C18, 11);
			bold(g, name, x + 9, rowY + 7, 0xFFFFFFFF);
			if (noteW > 0) {
				text(g, now.note(), x + 9 + nameW + 6, rowY + 7, COS_MUTED);
			}
			if (canChoose) {
				CosCard card = now;
				cosPill(g, x + titleW + 6, rowY, buttonW, 22, button, !on, "wear", mx, my, dt, () -> CapeStore.choose(on ? card.takeOff() : card.putOn()));
			} else {
				text(g, CapeStore.refused() ? "Somebody else owns this nickname" : "Open from the launcher", x + titleW + 8, rowY + 7, COS_MUTED);
			}
		}
		boolean anything = false;
		for (String slot : CapeStore.SLOTS) {
			anything |= CapeStore.wornBy(me, slot) != null;
		}
		if (canChoose && anything) {
			cosPill(g, left + width - 92, rowY, 80, 22, "Take all off", false, "alloff", mx, my, dt, () -> {
				java.util.Map<String, String> none = new java.util.HashMap<>();
				CapeStore.SLOTS.stream().filter(slot -> CapeStore.wornBy(me, slot) != null).forEach(slot -> none.put(slot, null));
				CapeStore.choose(none);
			});
		}

		// ---- the row of all of them
		round(g, left + 1, stripY, width - 2, stripH - 1, 0x99080C18, 13);
		if (items.isEmpty()) {
			text(g, CapeStore.catalog().isEmpty() ? "Loading..." : "Nothing here yet.", left + 14, stripY + 14, COS_MUTED);
			return;
		}
		int cardW = 57;
		int cardH = 71;
		int step = cardW + 5;
		int stripX = left + 11;
		int stripW = width - 22;
		float most = Math.max(0, items.size() * step - 5 - stripW);
		if (cosStripTo < 0) {
			cosStripTo = at * step + cardW / 2f - stripW / 2f;
		}
		cosStripTo = Math.max(0, Math.min(most, cosStripTo));
		cosStrip += (cosStripTo - cosStrip) * Math.min(1f, dt * 12f);
		cosStrip = Math.max(0, Math.min(most, cosStrip));
		g.enableScissor(stripX - 2, stripY, stripX + stripW + 2, bottom);
		for (int i = 0; i < items.size(); i++) {
			int x = stripX + i * step - Math.round(cosStrip);
			if (x + cardW < stripX || x > stripX + stripW) {
				continue;
			}
			CosCard card = items.get(i);
			int y = stripY + 6;
			boolean here = i == at;
			boolean over = inside(mx, my, x, y, cardW, cardH) && mx >= stripX && mx < stripX + stripW;
			float t = anim("cosc:" + card.key(), here ? 1f : over ? 0.6f : 0f, dt, 12f);
			round(g, x, y, cardW, cardH, mix(0xB3111930, 0xFF24304F, t), 9);
			Ui.fixedRing(g, x, y, cardW, cardH, 9, here ? 1.5f : 1f, c(here ? 0xFFFFFFFF : mix(0x14FFFFFF, 0x66FFFFFF, t)));
			if (ready) {
				int w = cardW - 4;
				int h = 46;
				var picture = cosmeticSlot.equals("set") ? CosmeticPreview.outfit(new java.util.ArrayList<>(card.wear().values()), w * pixels, h * pixels, null)
					: CosmeticPreview.item(cosmeticSlot, card.key(), w * pixels, h * pixels);
				cosPicture(g, picture, card.key(), x + 2, y + 3, w, h, 1f, dt);
			}
			String label = fit(card.name(), cardW - 6);
			centered(g, label, x + cardW / 2, y + 49, 0xFFFFFFFF);
			if (i == worn) {
				centered(g, "Wearing", x + cardW / 2, y + 58, Theme.accent());
			}
			final int n = i;
			int x0 = Math.max(x, stripX);
			int x1 = Math.min(x + cardW, stripX + stripW);
			if (x1 > x0) {
				click(new Hit(x0, y, x1 - x0, cardH, false, v -> {
					cosFlip = Integer.signum(n - cosAt.getOrDefault(cosmeticSlot, 0));
					cosFlipAt = System.nanoTime();
					cosAt.put(cosmeticSlot, n);
				}));
			}
		}
		g.disableScissor();
		if (most > 0) {
			float barLen = stripW * stripW / (stripW + most);
			round(g, stripX + (stripW - barLen) * cosStrip / most, bottom - 6, barLen, 2, 0x66FFFFFF, 1);
		}
		cosStripTop = stripY;
	}

	private int cosStripTop;

	/* --------------------------------------------------------------- profile */

	/** You in your skin on the left; on the right the time spent with the client, day by day, and what gets used. */
	private void drawProfile(GuiGraphicsExtractor g, int px, int py, int pw, int ph, int mx, int my, float dt) {
		int cx = px + SIDEBAR + 14;
		int cw = pw - SIDEBAR - 28;
		bold(g, "Profile", cx + 2, py + 11, TEXT);
		text(g, "You and your time with Rool", cx + 2, py + 23, MUTED);
		int top = py + 42;
		int bottom = py + ph - 8;

		// ---- the player
		int lw = Math.min(180, (int) (cw * 0.31f));
		rise(g, 0);
		glassCard(g, cx, top, lw, bottom - top);
		String name = this.minecraft.getUser().getName();
		int footH = 62;
		int figureH = Math.min(bottom - top - footH - 8, Math.round((lw - 16) * 1.7f));
		int figureY = top + 4 + (bottom - top - footH - 8 - figureH) / 2;
		round(g, cx + 24, figureY + figureH - 14, lw - 48, 12, 0x30000000, 6);
		if (figureH > 30) {
			{
				int[] r = onScreen(g, cx + 6, figureY, cx + lw - 6, figureY + figureH);
				plainPose(g);
				CosmeticPreview.live(g, r[0], r[1], r[2], r[3], new Painter.View(17f, 21f, 0.3f), java.util.Map.of(), false,
					(mx - cx - lw / 2f) / figureH, (my - figureY - figureH * 0.25f) / figureH, modelScale(), pixelsPerUnit() / (Compat.SKIN_FOLLOWS_POSE ? 1f : norm()));
				g.pose().popMatrix();
			}
		}
		bold(g, fit(name, lw - 16), cx + lw / 2 - Ui.widthBold(this.font, fit(name, lw - 16)) / 2, bottom - footH + 8, TEXT);
		centered(g, "Minecraft player", cx + lw / 2, bottom - footH + 20, MUTED);
		drawButton(g, cx + 16, bottom - 28, lw - 32, 20, "Wardrobe", "profileWardrobe", mx, my, dt, () -> this.minecraft.setScreenAndShow(new WardrobeScreen(this)));

		settle(g);

		// ---- three numbers
		int rx = cx + lw + 8;
		int rw = cw - lw - 8;
		java.time.LocalDate today = java.time.LocalDate.now();
		int statW = (rw - 12) / 3;
		String[] heads = {"TODAY", "TOTAL", "SESSIONS"};
		String[] values = {PlayStats.time(PlayStats.on(today)), PlayStats.time(PlayStats.total()), String.valueOf(PlayStats.sessions())};
		for (int i = 0; i < 3; i++) {
			int x = rx + i * (statW + 6);
			rise(g, 1 + i);
			glassCard(g, x, top, statW, 42);
			bold(g, heads[i], x + 10, top + 7, 0xFF6F7480);
			big(g, values[i], x + 10, top + 24, TEXT);
			settle(g);
		}

		int y = top + 48;
		int left = bottom - y;
		boolean roomy = left >= 210;
		int chartH = roomy ? (int) (left * 0.40f) : (int) (left * 0.50f);
		int mapH = roomy ? (int) (left * 0.37f) : left - chartH - 6;
		float grow = easeOut((System.nanoTime() - viewStart) / 1_000_000_000f / 0.6f);

		// ---- the last two weeks as bars
		rise(g, 3);
		glassCard(g, rx, y, rw, chartH);
		long week = 0;
		for (int i = 0; i < 7; i++) {
			week += PlayStats.on(today.minusDays(i));
		}
		bold(g, "PLAYTIME", rx + 10, y + 7, 0xFF6F7480);
		String weekText = PlayStats.time(week);
		big(g, weekText, rx + 10, y + 24, TEXT);
		text(g, "this week  -  " + PlayStats.time(week / 7) + " a day on average", rx + 16 + Ui.widthBig(this.font, weekText), y + 24, MUTED);
		int days = 14;
		long peak = 60;
		for (int i = 0; i < days; i++) {
			peak = Math.max(peak, PlayStats.on(today.minusDays(i)));
		}
		int barsBase = y + chartH - 16;
		int barsH = barsBase - (y + 42);
		float slot = (rw - 20) / (float) days;
		for (int i = 0; i < days; i++) {
			java.time.LocalDate day = today.minusDays(days - 1 - i);
			float x = rx + 10 + i * slot;
			float bh = Math.max(2f, PlayStats.on(day) / (float) peak * barsH * grow);
			boolean hover = inside(mx, my, Math.round(x), y + 40, Math.round(slot), chartH - 42);
			round(g, x + 2, barsBase - bh, slot - 4, bh, hover ? 0xFFFFFFFF : MenuSkin.fade(Theme.accent(), i == days - 1 ? 1f : 0.65f), 3);
			String d = day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH).substring(0, 2);
			centered(g, d, Math.round(x + slot / 2), barsBase + 3, 0xFF6F7480);
			if (hover) {
				String tip = PlayStats.time(PlayStats.on(day));
				bold(g, tip, rx + rw - 10 - Ui.widthBold(this.font, tip), y + 7, TEXT);
			}
		}

		settle(g);

		// ---- which days, over twelve weeks: the brighter the square, the longer
		rise(g, 4);
		int my2 = y + chartH + 6;
		glassCard(g, rx, my2, rw, mapH);
		bold(g, "ACTIVITY", rx + 10, my2 + 7, 0xFF6F7480);
		float cell = Math.max(3f, Math.min(11f, (mapH - 26) / 7f));
		java.time.LocalDate first = today.minusWeeks(11).with(java.time.DayOfWeek.MONDAY);
		for (int w = 0; w < 12; w++) {
			for (int d = 0; d < 7; d++) {
				java.time.LocalDate day = first.plusDays(w * 7L + d);
				if (day.isAfter(today)) {
					continue;
				}
				long s = PlayStats.on(day);
				int color = s == 0 ? 0x16FFFFFF : MenuSkin.fade(Theme.accent(), 0.3f + 0.7f * Math.min(1f, s / 5400f));
				Ui.fixedRect(g, rx + 10 + w * (cell + 2), my2 + 20 + d * (cell + 2), cell, cell, 2, c(color));
			}
		}
		int sx = rx + 10 + Math.round(12 * (cell + 2)) + 14;
		int sessions = Math.max(1, PlayStats.sessions());
		String[][] facts = {
			{"Active days", String.valueOf(PlayStats.activeDays())},
			{"Longest session", PlayStats.time(PlayStats.longest())},
			{"Average session", PlayStats.time(PlayStats.total() / sessions)},
			{"Clicks", String.valueOf(PlayStats.clicks())},
		};
		float line = Math.min(17f, (mapH - 20) / 4f);
		for (int i = 0; i < facts.length; i++) {
			int ly = my2 + 16 + Math.round(i * line);
			text(g, facts[i][0], sx, ly, MUTED);
			bold(g, facts[i][1], rx + rw - 10 - Ui.widthBold(this.font, facts[i][1]), ly, TEXT);
		}

		settle(g);

		// ---- what gets used most, when the window is tall enough for it
		if (!roomy) {
			return;
		}
		int uy = my2 + mapH + 6;
		int usedH = bottom - uy;
		rise(g, 5);
		glassCard(g, rx, uy, rw, usedH);
		bold(g, "MOST USED", rx + 10, uy + 7, 0xFF6F7480);
		var tops = PlayStats.top(Math.max(1, (usedH - 20) / 13));
		if (tops.isEmpty()) {
			text(g, "Zoom, freelook and dances are counted here.", rx + 10, uy + 21, MUTED);
		}
		int most = tops.isEmpty() ? 1 : tops.get(0).getValue();
		for (int i = 0; i < tops.size(); i++) {
			int ly = uy + 20 + i * 13;
			text(g, (i + 1) + "  " + fit(tops.get(i).getKey(), 90), rx + 10, ly, TEXT);
			String count = String.valueOf(tops.get(i).getValue());
			int barX = rx + 120;
			int barW = rw - 130 - 36;
			round(g, barX, ly + 3, barW, 4, 0x18FFFFFF, 2);
			round(g, barX, ly + 3, Math.max(4f, barW * tops.get(i).getValue() / (float) most * grow), 4, Theme.accent(), 2);
			text(g, count, rx + rw - 10 - tw(count), ly, MUTED);
		}
		settle(g);
	}

	private void drawAbout(GuiGraphicsExtractor g, int cx, int cy, int cw) {
		bold(g, "Rool Client", cx, cy, TEXT);
		UpdateNotice.check();
		String newer = UpdateNotice.newer();
		text(g, "Version " + UpdateNotice.CURRENT + " for Minecraft 26.3", cx, cy + 13, MUTED);
		if (newer != null) {
			String note = "Version " + newer + " is available. Update Rool Launcher to get it.";
			text(g, note, cx, cy + 23, 0xFFF1C40F);
		}
		round(g, cx, cy + 32, cw, 106, CARD, 5);
		bold(g, "Keys", cx + 12, cy + 40, Theme.accent());
		text(g, "Open menu: " + RoolClient.menuKey.getTranslatedKeyMessage().getString(), cx + 12, cy + 55, TEXT);
		text(g, "Zoom (hold): " + RoolClient.zoomKey.getTranslatedKeyMessage().getString(), cx + 12, cy + 67, TEXT);
		text(g, "Toggle sneak: " + RoolClient.sneakKey.getTranslatedKeyMessage().getString(), cx + 12, cy + 79, TEXT);
		text(g, "Freelook (hold): " + RoolClient.freelookKey.getTranslatedKeyMessage().getString(), cx + 12, cy + 91, TEXT);
		text(g, "Change keys in Options > Controls > Rool Client.", cx + 12, cy + 116, MUTED);
	}

	/* ------------------------------------------------------------------ input */

	/** 2 divided by the real GUI scale: what the whole menu is multiplied by. */
	private float norm() {
		return pixelsPerUnit() / (float) Math.max(1, this.minecraft.getWindow().getGuiScale());
	}

	/**
	 * Screen pixels per layout unit: a whole number, so the text stays sharp. It follows the GUI scale, and drops
	 * only when the window is too small for the menu at that scale.
	 */
	private int pixelsPerUnit() {
		int gs = Math.max(1, this.minecraft.getWindow().getGuiScale());
		float fit = Math.min(1f, Math.min((this.width - 16f) / 760f, (this.height - 16f) / 420f));
		return Math.max(1, (int) Math.floor(fit * gs));
	}

	private MouseButtonEvent virt(MouseButtonEvent e) {
		float n = norm();
		return new MouseButtonEvent(e.x() / n, e.y() / n, new net.minecraft.client.input.MouseButtonInfo(e.button(), e.modifiers()));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		event = virt(event);
		if (insideEmbedded(event.x(), event.y())) {
			embeddedDrag = true;
			return embedded.mouseClicked(toEmbedded(event), doubleClick);
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			Fx.click(event.x(), event.y());
			searchFocus = false;
			binding = null; // clicking elsewhere cancels waiting for a key
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (h.contains(event.x(), event.y())) {
					playClick();
					pointerX = (float) event.x();
					h.action.accept(h.fraction(event.x()));
					if (h.drag) {
						dragging = h;
					}
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		event = virt(event);
		if (embedded != null && embeddedDrag) {
			float n = norm();
			return embedded.mouseDragged(toEmbedded(event), dragX / n, dragY / n);
		}
		if (dragging != null) {
			pointerX = (float) event.x();
			dragging.action.accept(dragging.fraction(event.x()));
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (embedded != null && embeddedDrag) {
			embeddedDrag = false;
			return embedded.mouseReleased(toEmbedded(virt(event)));
		}
		if (dragging != null) {
			dragging = null;
			RoolClient.config.save();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		mouseX /= norm();
		mouseY /= norm();
		if (insideEmbedded(mouseX, mouseY)) {
			return embedded.mouseScrolled(mouseX - embX, mouseY - embY, scrollX, scrollY);
		}
		if (tab == 1) {
			if (mouseY >= cosStripTop) {
				cosStripTo = Math.max(0f, cosStripTo - (float) scrollY * 62f);
			} else {
				CosmeticPreview.zoom((float) scrollY);
			}
			return true;
		}
		if (tab == 0 && open != null) {
			pageVel -= (float) scrollY * 240f;
			return true;
		}
		if (tab == 0 && open == null && mouseY >= gridTop && mouseY < gridBottom) {
			scrollVel -= (float) scrollY * 240f;
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (embedded != null && embedded.charTyped(event)) {
			return true;
		}
		String typed = event.codepointAsString();
		if (!searchFocus && tab == 0 && open == null && !typed.isEmpty() && Character.isLetterOrDigit(typed.codePointAt(0))) {
			searchFocus = true; // typing on the mods page starts a search, no click needed
		}
		if (searchFocus) {
			if (search.length() < 40 && !typed.isEmpty() && !Character.isISOControl(typed.codePointAt(0))) {
				search.append(typed);
				scrollTarget = 0;
			}
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (embedded != null && embedded.keyPressed(event)) {
			return true;
		}
		if (tab == 1 && binding == null && !searchFocus && (event.key() == InputConstants.KEY_LEFT || event.key() == InputConstants.KEY_RIGHT)) {
			cosFlip(event.key() == InputConstants.KEY_LEFT ? -1 : 1);
			return true;
		}
		if (binding != null) {
			int key = event.key();
			if (key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_DELETE) {
				binding.setInt.accept(-1); // clears the binding
			} else if (key != InputConstants.KEY_ESCAPE) {
				binding.setInt.accept(key);
			}
			RoolClient.config.save();
			binding = null;
			return true;
		}
		if (searchFocus) {
			boolean ctrl = (event.modifiers() & 2) != 0 || (event.modifiers() & 8) != 0; // Ctrl, or Cmd on a Mac
			if (ctrl && event.key() == InputConstants.KEY_V) {
				String clip = net.minecraft.client.Minecraft.getInstance().keyboardHandler.getClipboard();
				for (int i = 0; clip != null && i < clip.length() && search.length() < 40; i++) {
					char ch = clip.charAt(i);
					if (!Character.isISOControl(ch)) {
						search.append(ch);
					}
				}
				scrollTarget = 0;
				return true;
			}
			if (event.key() == InputConstants.KEY_BACKSPACE) {
				if (search.length() > 0) {
					search.setLength(search.length() - 1);
				}
				return true;
			}
			if (event.key() == InputConstants.KEY_ESCAPE) {
				searchFocus = false;
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		if (embedded != null) {
			embedded.onClose(); // the settings screen decides what leaving means, then hands back to this menu
			return;
		}
		RoolClient.config.save();
		closing = true; // the screen is left once it has faded out
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
