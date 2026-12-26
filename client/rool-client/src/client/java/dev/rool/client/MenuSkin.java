package dev.rool.client;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Re-skins the title screen and the pause menu: the game's own buttons are hidden and rounded ones
 * are drawn in the same places. Pressing one presses the original button, so everything (save and
 * quit, Open to LAN, ...) keeps behaving exactly as in the game.
 */
public final class MenuSkin {
	private static final int TEXT = 0xFFEEF1F6;
	private static final int MUTED = 0xFF8B93A3;
	private static final boolean DEBUG = Boolean.getBoolean("roolclient.selftest") || System.getProperty("roolclient.capetest") != null;

	private MenuSkin() {}

	public static boolean active() {
		return RoolClient.config != null && RoolClient.config.flag("menus", true);
	}

	/** The rounded replacements for the game's own buttons, sliders and text boxes in every other menu. Off unless the player turns them on. */
	public static boolean widgetsActive() {
		return active() && RoolClient.config.flag("menus.buttons", false);
	}

	public static void init() {
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (!active()) {
				return;
			}
			if (screen instanceof TitleScreen) {
				attach(mc, screen, true);
			} else if (screen instanceof PauseScreen) {
				attach(mc, screen, false);
			}
		});
	}

	private static final class Btn {
		final AbstractWidget orig; // null for buttons of ours
		final Consumer<MouseButtonEvent> action;
		final String label;
		final boolean primary;
		String icon; // icon id for the title screen
		String sub; // second line of a card
		boolean focused; // keyboard focus
		String role = "";
		int x;
		int y;
		int w;
		int h;
		float hover;

		Btn(AbstractWidget orig, Consumer<MouseButtonEvent> action, String label, boolean primary) {
			this.orig = orig;
			this.action = action;
			this.label = label;
			this.primary = primary;
		}

		boolean enabled() {
			return orig == null || orig.active;
		}

		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	/**
	 * Buttons that other mods put on the title or pause screen sit where the game's own layout used to have room, which
	 * is now under the new buttons. They are gathered in rows in the middle, under the game's buttons.
	 */
	private static void moveStrangers(List<AbstractWidget> widgets, int screenWidth, int screenHeight) {
		List<AbstractWidget> strangers = new ArrayList<>();
		for (AbstractWidget w : widgets) {
			String k = key(w);
			boolean ours = k.startsWith("menu.") || k.startsWith("options.") || k.startsWith("gui.") || k.startsWith("narrator.") || k.startsWith("title.") || k.startsWith("selectWorld.");
			if (Compat.visible(w) && !ours && (w instanceof AbstractButton || w.getClass().getSimpleName().toLowerCase().contains("button")) && w.getWidth() <= 120) {
				strangers.add(w);
			}
		}
		if (strangers.isEmpty()) {
			return;
		}
		// rows centred under the game's buttons, well above the row of small buttons at the very bottom
		int maxRow = Math.min(screenWidth - 40, 420);
		int y = Math.min(Math.round(screenHeight * 0.68f), screenHeight - 90);
		int i = 0;
		while (i < strangers.size()) {
			int j = i;
			int rowWidth = 0;
			int rowHeight = 0;
			while (j < strangers.size() && (j == i || rowWidth + 4 + strangers.get(j).getWidth() <= maxRow)) {
				rowWidth += (j == i ? 0 : 4) + strangers.get(j).getWidth();
				rowHeight = Math.max(rowHeight, strangers.get(j).getHeight());
				j++;
			}
			int x = (screenWidth - rowWidth) / 2;
			for (int k = i; k < j; k++) {
				strangers.get(k).setPosition(x, y);
				x += strangers.get(k).getWidth() + 4;
			}
			y += rowHeight + 4;
			i = j;
		}
	}

	/** A button's text as the game has it; pictures from resource packs stay in it and are drawn by Ui.styled. */
	private static String label(AbstractWidget w) {
		return w.getMessage().getString();
	}

	/** Mod Menu normally writes "N mods loaded" on the title screen; this client does not want it there. */
	private static boolean modCountHidden;

	private static void hideModCount() {
		if (modCountHidden) {
			return;
		}
		modCountHidden = true;
		try {
			Class<?> cfg = Class.forName("com.terraformersmc.modmenu.config.ModMenuConfig");
			Object option = cfg.getField("MOD_COUNT_LOCATION").get(null);
			Class<?> where = Class.forName("com.terraformersmc.modmenu.config.ModMenuConfig$ModCountLocation");
			Object none = Enum.valueOf(where.asSubclass(Enum.class), "NONE");
			for (java.lang.reflect.Method m : option.getClass().getMethods()) {
				if (m.getName().equals("setValue") && m.getParameterCount() == 1) {
					m.invoke(option, none);
					break;
				}
			}
		} catch (Throwable ignored) {
			// Mod Menu is not installed, or it is a version we do not know: nothing to hide
		}
	}

	/** The Mods button that Mod Menu puts on the title screen, whichever style it is set to. */
	private static boolean isModMenuButton(AbstractWidget w) {
		return key(w).startsWith("modmenu.") || w.getClass().getName().contains("modmenu");
	}

	private static String pauseIcon(String key) {
		return switch (key) {
			case "menu.returnToGame" -> "play";
			case "gui.advancements" -> "sparkles";
			case "gui.stats" -> "fps";
			case "menu.options" -> "gear";
			case "options.worldOptions.button" -> "globe";
			case "menu.shareToLan", "menu.multiplayerOptions.button" -> "ping";
			case "menu.server_links" -> "globe";
			case "menu.custom_options" -> "gear";
			case "menu.quick_actions" -> "sparkles";
			case "menu.returnToMenu", "menu.disconnect" -> "logout";
			default -> null;
		};
	}

	private static String titleIcon(String key) {
		return switch (key) {
			case "menu.singleplayer" -> "play";
			case "menu.multiplayer" -> "people";
			case "menu.online" -> "cloud";
			case "menu.options" -> "gear";
			case "options.language" -> "globe";
			case "options.accessibility" -> "eye";
			default -> null;
		};
	}

	private static String key(AbstractWidget w) {
		return w.getMessage().getContents() instanceof TranslatableContents tc ? tc.getKey() : "";
	}

	private static net.minecraft.client.gui.components.PlayerSkinWidget skinWidget;
	/** How far the title screen model is turned, in degrees. */
	private static final float TITLE_TURN = Float.parseFloat(System.getProperty("roolclient.turn", "-15"));

	private static void attach(Minecraft mc, Screen screen, boolean title) {
		if (title) {
			hideModCount();
		}
		List<AbstractWidget> widgets = new ArrayList<>(Screens.getWidgets(screen));
		if (DEBUG) {
			for (AbstractWidget w : widgets) {
				RoolClient.LOGGER.info("Menu widget: {} key='{}' text='{}' active={}", w.getClass().getSimpleName(), key(w), w.getMessage().getString(), w.active);
			}
		}
		if (!title && Boolean.getBoolean("roolclient.fakeserver")) {
			// Developer check: the names these buttons have on a server.
			for (AbstractWidget w : widgets) {
				String on = switch (key(w)) {
					case "menu.returnToMenu" -> "menu.disconnect";
					case "menu.sendFeedback", "menu.feedback" -> "menu.server_links";
					case "menu.reportBugs" -> "menu.somethingNew";
					default -> null;
				};
				if (on != null) {
					w.setMessage(net.minecraft.network.chat.Component.translatable(on));
				}
			}
		}
		// Which of the game's buttons go where. Rows are laid out top to bottom.
		String[][] rows = title
			? new String[][] {{"menu.singleplayer"}, {"menu.multiplayer"}, {"menu.online"}, {"modmenu", "rool"}, {"menu.options", "menu.quit"}}
			: new String[][] {{"menu.returnToGame"}, {"gui.advancements", "gui.stats"}, {"rool"}, {"menu.options", "options.worldOptions.button", "menu.shareToLan", "menu.multiplayerOptions.button"},
				{"menu.server_links", "menu.custom_options", "menu.quick_actions"}, {"menu.returnToMenu", "menu.disconnect"}}; // on a server the way out is called "disconnect"
		String[] dockKeys = title ? new String[] {"options.language", "options.accessibility"} : new String[] {"gui.friends.open"};
		String[] dropKeys = title ? new String[] {"gui.friends.open"} : new String[] {"menu.sendFeedback", "menu.reportBugs", "menu.feedback", "menu.playerReporting", "menu.game"};

		List<List<Btn>> layout = new ArrayList<>();
		List<Btn> dock = new ArrayList<>();
		for (String[] row : rows) {
			List<Btn> line = new ArrayList<>();
			for (String k : row) {
				if (k.equals("rool")) {
					Btn rb = new Btn(null, e -> mc.setScreenAndShow(new RoolMenuScreen(screen)), title ? "Rool mods" : "Rool Menu", false);
					rb.icon = "mods";
					line.add(rb);
					continue;
				}
				if (k.equals("modmenu")) {
					for (AbstractWidget w : widgets) {
						if (isModMenuButton(w) && w instanceof AbstractButton b) {
							Compat.hide(w);
							Btn nb = new Btn(w, e -> b.onPress(e), "Mods", false);
							nb.icon = "puzzle";
							line.add(nb);
							break;
						}
					}
					continue;
				}
				if (title && k.equals("menu.quit")) {
					continue; // the quit button is drawn as a small square next to Options
				}
				for (AbstractWidget w : widgets) {
					if (key(w).equals(k) && w instanceof AbstractButton b) {
						Compat.hide(w);
						Btn nb = new Btn(w, e -> b.onPress(e), label(w), false);
						nb.icon = title ? titleIcon(k) : pauseIcon(k);
						line.add(nb);
						break;
					}
				}
			}
			if (!line.isEmpty()) {
				layout.add(line);
			}
		}
		for (String k : dockKeys) {
			for (AbstractWidget w : widgets) {
				if (key(w).equals(k) && w instanceof AbstractButton b && Compat.visible(w)) {
					Compat.hide(w);
					Btn db = new Btn(w, e -> b.onPress(e), label(w), false);
					db.icon = titleIcon(k);
					dock.add(db);
				}
			}
		}
		for (String k : dropKeys) {
			for (AbstractWidget w : widgets) {
				if (key(w).equals(k)) {
					Compat.hide(w);
				}
			}
		}
		if (Boolean.getBoolean("roolclient.fakebuttons")) {
			// Developer check: three small buttons like the ones other mods add, put where the game's own buttons are.
			for (int i = 0; i < 3; i++) {
				net.minecraft.client.gui.components.Button fake = net.minecraft.client.gui.components.Button.builder(net.minecraft.network.chat.Component.literal("M" + i), b -> {}).bounds(screen.width / 2 - 10 + i * 24, screen.height / 2 - 10, 20, 20).build();
				Screens.getWidgets(screen).add(fake);
				widgets.add(fake);
			}
		}
		List<Btn> extras = new ArrayList<>();
		if (!title && !layout.isEmpty()) {
			// A button of the game we do not know, or a wide one of another mod: a row of its own above the way out, never under our buttons.
			for (AbstractWidget w : widgets) {
				String k = key(w);
				if (Compat.visible(w) && w instanceof AbstractButton b && (k.startsWith("menu.") || w.getWidth() > 120)) {
					Compat.hide(w);
					Btn nb = new Btn(w, e -> b.onPress(e), label(w), false);
					nb.icon = "puzzle";
					layout.add(layout.size() - 1, new ArrayList<>(List.of(nb)));
				}
			}
		}
		if (!title) {
			moveStrangers(widgets, screen.width, screen.height);
		}
		if (title) {
			// Buttons that other mods add: gathered in one tray in a corner, in our style, instead of wherever they were put.
			for (AbstractWidget w : widgets) {
				String k = key(w);
				boolean ours = k.startsWith("menu.") || k.startsWith("options.") || k.startsWith("gui.") || k.startsWith("narrator.") || k.startsWith("title.") || k.startsWith("selectWorld.");
				if (Compat.visible(w) && !ours && !isModMenuButton(w) && w instanceof AbstractButton b && w.getWidth() <= 120) {
					Compat.hide(w);
					Btn tb = new Btn(w, e -> b.onPress(e), label(w), false);
					tb.icon = "puzzle";
					tb.role = "mod";
					extras.add(tb);
				}
			}
			Btn who = new Btn(null, e -> mc.setScreenAndShow(new WardrobeScreen(screen)), mc.getUser().getName(), false);
			who.role = "profile";
			extras.add(who);
			for (AbstractWidget w : widgets) {
				if (key(w).equals("menu.quit") && w instanceof AbstractButton b) {
					Compat.hide(w);
					Btn q = new Btn(w, e -> b.onPress(e), "Quit", false);
					q.icon = "logout";
					q.role = "quit";
					extras.add(q);
				}
			}
			Btn full = new Btn(null, e -> mc.options.fullscreen().set(!mc.options.fullscreen().get()), "Fullscreen", false);
			full.icon = "fullscreen";
			full.role = "full";
			extras.add(full);
			String[] recent = recentWorld(mc);
			Btn quick = new Btn(null, e -> {
				if (recent != null) {
					mc.createWorldOpenFlows().openWorld(recent[0], () -> mc.setScreenAndShow(screen));
				} else {
					mc.setScreenAndShow(new net.minecraft.client.gui.screens.worldselection.SelectWorldScreen(screen));
				}
			}, "Quickplay", false);
			quick.icon = null;
			quick.role = "quick";
			extras.add(quick);
			Btn card = new Btn(null, e -> {
				if (recent != null) {
					mc.createWorldOpenFlows().openWorld(recent[0], () -> mc.setScreenAndShow(screen));
				}
			}, recent == null ? "" : recent[0], false);
			card.sub = recent == null ? "" : recent[1];
			card.role = "recent";
			if (recent != null) {
				extras.add(card);
			} else {
				extras.remove(quick);
			}
			String[][] right = {{"Wardrobe", "-1", "shirt"}, {"Cosmetics", "1", "crown"}, {"Themes", "5", "palette"}, {"Keybinds", "4", "keyboard"}};
			for (String[] r : right) {
				int tab = Integer.parseInt(r[1]);
				Btn rbtn = new Btn(null, e -> {
					if (tab < 0) {
						mc.setScreenAndShow(new WardrobeScreen(screen));
						return;
					}
					RoolMenuScreen menu = new RoolMenuScreen(screen);
					menu.showTab(tab);
					mc.setScreenAndShow(menu);
				}, r[0], false);
				rbtn.icon = r[2];
				rbtn.role = "right";
				extras.add(rbtn);
			}
		}
		if (layout.isEmpty()) {
			return; // nothing recognised: leave the game's own menu alone
		}
		// The game's own buttons are hidden, so Tab, the arrow keys and Enter are handled here.
		List<Btn> order = new ArrayList<>();
		for (List<Btn> row : layout) {
			order.addAll(row);
		}
		for (Btn b : extras) {
			if (!b.role.equals("full") && !b.role.equals("quit")) {
				order.add(b);
			}
		}
		order.addAll(dock);
		for (Btn b : extras) {
			if (b.role.equals("full") || b.role.equals("quit")) {
				order.add(b);
			}
		}
		int[] focus = {-1};
		ScreenKeyboardEvents.allowKeyPress(screen).register((s, ev) -> {
			int k = ev.key();
			int dir = 0;
			if (k == InputConstants.KEY_TAB) {
				dir = ev.hasShiftDown() ? -1 : 1;
			} else if (k == InputConstants.KEY_DOWN || k == InputConstants.KEY_RIGHT) {
				dir = 1;
			} else if (k == InputConstants.KEY_UP || k == InputConstants.KEY_LEFT) {
				dir = -1;
			}
			if (dir != 0 && !order.isEmpty()) {
				int n = order.size();
				int i = focus[0];
				for (int tries = 0; tries < n; tries++) {
					i = i < 0 ? (dir > 0 ? 0 : n - 1) : Math.floorMod(i + dir, n);
					if (order.get(i).enabled()) {
						break;
					}
				}
				focus[0] = i;
				for (int j = 0; j < n; j++) {
					order.get(j).focused = j == i;
				}
				return false;
			}
			if ((k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER || k == InputConstants.KEY_SPACE) && focus[0] >= 0) {
				Btn b = order.get(focus[0]);
				return press(mc, b, new MouseButtonEvent(b.x + b.w / 2.0, b.y + b.h / 2.0, new net.minecraft.client.input.MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)));
			}
			return true;
		});
		long born = System.nanoTime();
		long[] last = {born};
		ScreenEvents.afterExtract(screen).register((s, g, mx, my, pt) -> {
			long now = System.nanoTime();
			float dt = Math.min(0.05f, (now - last[0]) / 1_000_000_000f);
			last[0] = now;
			float age = RoolClient.config.flag("menus.anim", true) ? (now - born) / 1_000_000_000f : 10f;
			draw(mc, s, g, mx, my, dt, age, title, layout, dock, extras);
			Fx.ring(g);
		});
		ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
			if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
				return true;
			}
			for (List<Btn> row : layout) {
				for (Btn b : row) {
					if (b.contains(event.x(), event.y())) {
						return press(mc, b, event);
					}
				}
			}
			for (Btn b : dock) {
				if (b.contains(event.x(), event.y())) {
					return press(mc, b, event);
				}
			}
				for (Btn b : extras) {
					if (b.contains(event.x(), event.y())) {
						return press(mc, b, event);
					}
				}
			return true;
		});
	}

	private static boolean press(Minecraft mc, Btn b, MouseButtonEvent event) {
		if (b.enabled()) {
			Fx.click(event.x(), event.y());
			UiSound.click();
			b.action.accept(event);
		}
		return false; // the click is ours, the hidden vanilla widgets must not see it
	}

	/** Smooth 0..1 ramp used by the opening animation. */
	static float ease(float t) {
		t = Math.max(0f, Math.min(1f, t));
		return 1f - (1f - t) * (1f - t) * (1f - t);
	}

	static int fade(int argb, float a) {
		return (Math.round(((argb >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, a))) << 24) | (argb & 0xFFFFFF);
	}

	public static int mix(int from, int to, float t) {
		int a = (int) (((from >>> 24) & 0xFF) * (1 - t) + ((to >>> 24) & 0xFF) * t);
		int r = (int) (((from >> 16) & 0xFF) * (1 - t) + ((to >> 16) & 0xFF) * t);
		int g = (int) (((from >> 8) & 0xFF) * (1 - t) + ((to >> 8) & 0xFF) * t);
		int b = (int) ((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
		return (a << 24) | (r << 16) | (g << 8) | b;
	}

	private static String iconFor(String key) {
		return switch (key) {
			case "menu.singleplayer" -> "person";
			case "menu.multiplayer" -> "people";
			case "menu.online" -> "globe";
			case "menu.options" -> "gear";
			default -> null;
		};
	}

	/** The world played most recently: {folder name, "2 hours ago"}, or null when there is none. */
	private static String[] recentWorld(Minecraft mc) {
		try (var dirs = java.nio.file.Files.list(mc.gameDirectory.toPath().resolve("saves"))) {
			java.nio.file.Path best = null;
			long bestTime = -1;
			for (java.nio.file.Path d : (Iterable<java.nio.file.Path>) dirs::iterator) {
				java.nio.file.Path dat = d.resolve("level.dat");
				if (java.nio.file.Files.isRegularFile(dat)) {
					long t = java.nio.file.Files.getLastModifiedTime(dat).toMillis();
					if (t > bestTime) {
						bestTime = t;
						best = d;
					}
				}
			}
			if (best == null) {
				return null;
			}
			long mins = Math.max(0, (System.currentTimeMillis() - bestTime) / 60000);
			String ago = mins < 2 ? "just now" : mins < 60 ? mins + " min ago" : mins < 60 * 48 ? (mins / 60) + " h ago" : (mins / 1440) + " d ago";
			return new String[] {best.getFileName().toString(), ago};
		} catch (Exception e) {
			return null;
		}
	}

	/** The title screen: logo on top, the main buttons in the middle, shortcuts at the sides, small buttons in the corners. */
	private static void drawTitle(Minecraft mc, Screen s, GuiGraphicsExtractor g, int mx, int my, float dt, float age, List<List<Btn>> layout, List<Btn> dock, List<Btn> extras) {
		var font = mc.font;
		int w = s.width;
		int h = s.height;
		float he = ease(age / 0.5f);
		int accent = Theme.accent();
		int order = 0;

		// Logo and name, centred at the top
		int logoSize = 26;
		int nameW = Math.max(Ui.widthBold(font, "ROOL"), Ui.widthBold(font, "CLIENT"));
		int groupW = logoSize + 8 + nameW;
		int bh = Math.max(18, Math.min(24, (h - 90) / 7));
		int gap = 5;
		int logoGap = Math.max(12, h / 16);
		int blockH = logoSize + logoGap + layout.size() * (bh + gap) - gap;
		// the whole block (logo and buttons) sits in the middle of the screen, clear of the small buttons at the bottom
		int logoY = Math.max(8, Math.min((h - blockH) / 2, h - 44 - blockH));
		int lx = (w - groupW) / 2;
		Ui.logo(g, lx, Math.round(logoY + (1 - he) * -6), logoSize, fade(0xFFFFFFFF, he));
		Ui.text(g, font, "ROOL", lx + logoSize + 8, Math.round(logoY + 3 + (1 - he) * -6), fade(0xFFFFFFFF, he), true, false);
		Ui.text(g, font, "CLIENT", lx + logoSize + 8, Math.round(logoY + 15 + (1 - he) * -6), fade(accent, he), true, false);

		// Main column
		int colW = Math.min(210, w - 40);
		int colX = (w - colW) / 2;
		int top = logoY + logoSize + logoGap;
		int y = top;
		boolean first = true;
		Btn quit = null;
		for (Btn b : extras) {
			if (b.role.equals("quit")) {
				quit = b;
			}
		}
		for (List<Btn> row : layout) {
			boolean last = row == layout.get(layout.size() - 1);
			int cells = row.size() + (last && quit != null ? 1 : 0);
			int avail = colW - (cells - 1) * gap;
			int quitW = last && quit != null ? bh : 0;
			int each = (avail - quitW) / row.size();
			int x = colX;
			for (Btn b : row) {
				setBounds(b, x, y, each, bh);
				float e = ease((age - 0.08f - 0.06f * order++) / 0.4f);
				drawGlass(g, font, b, mx, my, dt, e, first, false);
				first = false;
				x += each + gap;
			}
			if (last && quit != null) {
				setBounds(quit, x, y, quitW, bh);
				float e = ease((age - 0.08f - 0.06f * order++) / 0.4f);
				drawGlass(g, font, quit, mx, my, dt, e, false, true);
			}
			y += bh + gap;
		}

		// Sides: the last world on the left, the Rool shortcuts on the right
		int sideW = Math.max(104, Math.min(150, (colX - 28)));
		int sideH = 20;
		float se = ease((age - 0.3f) / 0.4f);
		int ry = top;
		for (Btn b : extras) {
			if (b.role.equals("recent")) {
				setBounds(b, 14, top, sideW, 34);
				drawCard(g, font, b, mx, my, dt, se);
			} else if (b.role.equals("quick")) {
				setBounds(b, 14, top + 34 + gap, sideW, sideH);
				drawGlass(g, font, b, mx, my, dt, se, true, false);
			} else if (b.role.equals("right")) {
				setBounds(b, w - 14 - sideW, ry, sideW, sideH);
				drawGlass(g, font, b, mx, my, dt, ease((age - 0.3f - 0.05f * (ry - top) / (sideH + gap)) / 0.4f), false, false);
				ry += sideH + gap;
			}
		}

		// Bottom left: language, accessibility, fullscreen
		int sq = 22;
		int bottom = h - 14 - sq;
		float de = ease((age - 0.45f) / 0.4f);
		List<Btn> small = new ArrayList<>(dock);
		for (Btn b : extras) {
			if (b.role.equals("full")) {
				small.add(b);
			}
		}
		if (!small.isEmpty()) {
			int total = small.size() * sq + (small.size() - 1) * 4;
			Ui.fixedRect(g, 10, bottom - 4, total + 8, sq + 8, 9, fade(0x58080B12, de));
			Ui.fixedRing(g, 10, bottom - 4, total + 8, sq + 8, 9, 1f, fade(0x26FFFFFF, de));
			int x = 14;
			for (Btn b : small) {
				setBounds(b, x, bottom, sq, sq);
				drawGlass(g, font, b, mx, my, dt, de, false, true);
				x += sq + 4;
			}
		}

		// Bottom right: buttons of other mods, in one tray
		List<Btn> mods = new ArrayList<>();
		for (Btn b : extras) {
			if (b.role.equals("mod")) {
				mods.add(b);
			}
		}
		if (!mods.isEmpty()) {
			int total = 0;
			int[] ws = new int[mods.size()];
			for (int i = 0; i < mods.size(); i++) {
				String label = mods.get(i).label;
				ws[i] = label.isEmpty() ? sq : Math.min(90, Ui.width(font, label) + 16);
				total += ws[i] + (i > 0 ? 4 : 0);
			}
			int px = w - 14 - total - 8;
			Ui.fixedRect(g, px, bottom - 4, total + 8, sq + 8, 9, fade(0x58080B12, de));
			Ui.fixedRing(g, px, bottom - 4, total + 8, sq + 8, 9, 1f, fade(0x26FFFFFF, de));
			int x = px + 4;
			for (int i = 0; i < mods.size(); i++) {
				Btn b = mods.get(i);
				setBounds(b, x, bottom, ws[i], sq);
				drawGlass(g, font, b, mx, my, dt, de, false, b.label.isEmpty());
				x += ws[i] + 4;
			}
		}

		// The player, bottom centre; opens the wardrobe
		for (Btn b : extras) {
			if (b.role.equals("profile")) {
				int pw = Ui.width(font, b.label) + 40;
				setBounds(b, (w - pw) / 2, bottom, pw, sq);
				drawProfile(g, font, b, mx, my, dt, de, accent);
			}
		}
	}

	/** A button in the glass style of the Rool menu: a soft light gradient, a thin ring and an icon with the label. */
	private static void drawGlass(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, Btn b, int mx, int my, float dt, float a, boolean primary, boolean iconOnly) {
		if (a <= 0.01f) {
			return;
		}
		boolean on = b.enabled();
		boolean over = on && (b.contains(mx, my) || b.focused);
		b.hover += ((over ? 1f : 0f) - b.hover) * Math.min(1f, dt * 14f);
		float t = b.hover;
		int accent = Theme.accent() & 0xFFFFFF;
		float press = Fx.press(b.x, b.y, b.w, b.h);
		int d = Math.round(press * 2);
		int x = b.x + d;
		int y = b.y + Math.round((1 - a) * 8) - Math.round(t) + d;
		int bw = b.w - d * 2;
		int bh = b.h - d * 2;
		float r = Math.min(7f, bh / 2f);
		Ui.fixedRect(g, x, y, bw, bh, r, fade(0x70080B12, a));
		if (primary) {
			Ui.fixedGradient(g, x, y, bw, bh, r, 0.4f, fade(mix(0xA8000000 | accent, 0xD0000000 | accent, t), a));
			Ui.fixedRing(g, x, y, bw, bh, r, 1f, fade(mix(0x80000000 | accent, 0xFFFFFFFF, t * 0.5f), a));
		} else {
			Ui.fixedGradient(g, x, y, bw, bh, r, 0.35f, fade(on ? mix(0x30FFFFFF, 0x50FFFFFF, t) : 0x18FFFFFF, a));
			Ui.fixedRing(g, x, y, bw, bh, r, 1f, fade(mix(on ? 0x2CFFFFFF : 0x16FFFFFF, 0x80000000 | accent, t), a));
		}
		int color = fade(on ? mix(0xFFE4E8F0, 0xFFFFFFFF, t) : 0xFF5C6370, a);
		int isz = Math.min(12, bh - 8);
		if (iconOnly || b.role.equals("mod")) {
			if (!iconOnly) {
				String name = b.label;
				while (name.length() > 2 && Ui.width(font, name) > bw - 8) {
					name = name.substring(0, name.length() - 1);
				}
				Ui.text(g, font, name, x + (bw - Ui.width(font, name)) / 2, y + (bh - 9) / 2 + 1, color, false, false);
				return;
			}
			String icon = b.icon == null ? "puzzle" : b.icon;
			Icons.draw(g, icon, x + (bw - isz) / 2, y + (bh - isz) / 2, isz, color);
			return;
		}
		int tx = x + 9;
		if (b.icon != null) {
			Icons.draw(g, b.icon, x + 8, y + (bh - isz) / 2, isz, color);
			tx = x + 8 + isz + 5;
		}
		String label = b.label.replaceAll("[.\\u2026\\s]+$", "");
		while (label.length() > 2 && Ui.width(font, label) > x + bw - tx - 3) {
			label = label.substring(0, label.length() - 1);
		}
		Ui.text(g, font, label, tx, y + (bh - 9) / 2 + 1, color, primary, false);
	}

	/** The player's name in a pill with a coloured dot. */
	private static void drawProfile(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, Btn b, int mx, int my, float dt, float a, int accent) {
		if (a <= 0.01f) {
			return;
		}
		boolean over = b.contains(mx, my) || b.focused;
		b.hover += ((over ? 1f : 0f) - b.hover) * Math.min(1f, dt * 14f);
		float t = b.hover;
		int y = b.y + Math.round((1 - a) * 8) - Math.round(t) + Math.round(Fx.press(b.x, b.y, b.w, b.h) * 2);
		Ui.fixedRect(g, b.x, y, b.w, b.h, b.h / 2f, fade(0x70080B12, a));
		Ui.fixedGradient(g, b.x, y, b.w, b.h, b.h / 2f, 0.35f, fade(mix(0x30FFFFFF, 0x50FFFFFF, t), a));
		Ui.fixedRing(g, b.x, y, b.w, b.h, b.h / 2f, 1f, fade(mix(0x2CFFFFFF, 0x80000000 | (accent & 0xFFFFFF), t), a));
		Ui.circle(g, b.x + 12, y + b.h / 2f, 5, fade(accent, a));
		Ui.text(g, font, b.label, b.x + 24, y + (b.h - 9) / 2 + 1, fade(0xFFE4E8F0, a), false, false);
	}

	/** One entry of the menu list: flat, with an accent bar and a soft fill on hover. */
	private static void drawRow(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, Btn b, int mx, int my, float dt, float a, boolean primary, int accent) {
		if (a <= 0.01f) {
			return;
		}
		boolean on = b.enabled();
		boolean over = on && (b.contains(mx, my) || b.focused);
		b.hover += ((over ? 1f : 0f) - b.hover) * Math.min(1f, dt * 14f);
		float t = b.hover;
		int ox = Math.round((1 - a) * -24);
		int x = b.x + ox;
		if (primary) {
			Ui.roundRect(g, x, b.y, b.w, b.h, 4, fade(mix(0x40000000 | (accent & 0xFFFFFF), 0x70000000 | (accent & 0xFFFFFF), t), a));
		} else if (t > 0.02f) {
			Ui.roundRect(g, x, b.y, b.w, b.h, 4, fade(0x28FFFFFF, a * t));
		}
		if (primary || t > 0.02f) {
			Ui.roundRect(g, x, b.y + 3, 2, b.h - 6, 1, fade(accent, a * Math.max(t, primary ? 0.9f : 0f)));
		}
		int color = fade(on ? mix(primary ? 0xFFFFFFFF : 0xFFC9CFDA, 0xFFFFFFFF, t) : 0xFF5C6370, a);
		if (b.icon != null) {
			Icons.draw(g, b.icon, x + 10, b.y + (b.h - 10) / 2, 10, color);
		}
		Ui.text(g, font, b.label, x + (b.icon == null ? 12 : 28), b.y + (b.h - 9) / 2 + 1, color, primary, false);
	}

	private static void setBounds(Btn b, int x, int y, int w, int h) {
		b.x = x;
		b.y = y;
		b.w = w;
		b.h = h;
	}

	/** A button with a thin light outline, a soft dark fill and an icon next to the label. */
	private static void drawOutlined(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, Btn b, int mx, int my, float dt, float a, int off) {
		if (a <= 0.01f) {
			return;
		}
		boolean on = b.enabled();
		boolean over = on && (b.contains(mx, my) || b.focused);
		b.hover += ((over ? 1f : 0f) - b.hover) * Math.min(1f, dt * 14f);
		float t = b.hover;
		int y = b.y + off;
		Ui.roundRect(g, b.x, y, b.w, b.h, 4, fade(mix(on ? 0x40FFFFFF : 0x24FFFFFF, Theme.accent(), t), a));
		Ui.roundRect(g, b.x + 1, y + 1, b.w - 2, b.h - 2, 3, fade(mix(0xB0080B10, 0xC0101820, t), a));
		int tw = Ui.width(font, b.label);
		int iconW = b.icon == null ? 0 : 14;
		int x = b.x + (b.w - tw - iconW) / 2;
		int color = fade(on ? mix(0xFFE6EAF2, 0xFFFFFFFF, t) : 0xFF5C6370, a);
		if (b.icon != null) {
			Icons.draw(g, b.icon, x, y + (b.h - 10) / 2, 10, color);
		}
		Ui.text(g, font, b.label, x + iconW, y + (b.h - 9) / 2 + 1, color, false, false);
	}

	/** The "recent world" card: two lines of text in an outlined box. */
	private static void drawCard(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, Btn b, int mx, int my, float dt, float a) {
		boolean over = b.contains(mx, my) || b.focused;
		b.hover += ((over ? 1f : 0f) - b.hover) * Math.min(1f, dt * 14f);
		float t = b.hover;
		int y = b.y + Math.round((1 - a) * 10) - Math.round(t * 1.5f) + Math.round(Fx.press(b.x, b.y, b.w, b.h) * 2);
		Ui.roundRect(g, b.x, y, b.w, b.h, 4, fade(mix(0x30FFFFFF, Theme.accent(), t), a));
		Ui.roundRect(g, b.x + 1, y + 1, b.w - 2, b.h - 2, 3, fade(mix(0xB0080B10, 0xC0101820, t), a));
		Ui.roundRect(g, b.x + 6, y + 7, 16, 16, 3, fade(0xFF5A8F3C, a));
		Ui.roundRect(g, b.x + 6, y + 7, 16, 6, 3, fade(0xFF6FB04A, a));
		String name = b.label;
		while (name.length() > 3 && Ui.widthBold(font, name) > b.w - 34) {
			name = name.substring(0, name.length() - 1);
		}
		Ui.text(g, font, name, b.x + 28, y + 6, fade(0xFFFFFFFF, a), true, false);
		String sub = b.sub;
		while (sub.length() > 3 && Ui.width(font, sub) > b.w - 34) {
			sub = sub.substring(0, sub.length() - 1);
		}
		Ui.text(g, font, sub, b.x + 28, y + 17, fade(MUTED, a), false, false);
	}

	/** A small square button with only an icon. */
	private static void drawIconButton(GuiGraphicsExtractor g, Btn b, int mx, int my, float dt, float a, boolean danger) {
		boolean over = b.contains(mx, my) || b.focused;
		b.hover += ((over ? 1f : 0f) - b.hover) * Math.min(1f, dt * 14f);
		float t = b.hover;
		int edge = danger ? mix(0x40FFFFFF, 0xFFE0505E, t) : mix(0x40FFFFFF, Theme.accent(), t);
		Ui.roundRect(g, b.x, b.y, b.w, b.h, 4, fade(edge, a));
		Ui.roundRect(g, b.x + 1, b.y + 1, b.w - 2, b.h - 2, 3, fade(danger && t > 0.02f ? mix(0x80000000, 0xE0B8323F, t) : mix(0x80000000, 0xA0101820, t), a));
		Icons.draw(g, b.icon, b.x + 3, b.y + 3, b.w - 6, fade(0xFFFFFFFF, a));
	}

	private static void draw(Minecraft mc, Screen s, GuiGraphicsExtractor g, int mx, int my, float dt, float age, boolean title, List<List<Btn>> layout, List<Btn> dock, List<Btn> extras) {
		if (title) {
			drawTitle(mc, s, g, mx, my, dt, age, layout, dock, extras);
			return;
		}
		// The pause menu: the logo and a heading, then the buttons in the glass style of the title screen.
		var font = mc.font;
		int w = s.width;
		int h = s.height;
		float he = ease(age / 0.5f);
		int order = 0;
		int accent = Theme.accent();
		int rows = layout.size();
		int bh = Math.max(18, Math.min(24, (h - 110) / Math.max(1, rows) - 5));
		int gap = 5;
		int logoSize = 22;
		int headH = logoSize + 8 + 10;
		int blockH = headH + 14 + rows * (bh + gap) - gap;
		int top = Math.max(8, (h - blockH) / 2 - Math.round(h * 0.07f));
		int slide = Math.round((1 - he) * -6);
		Ui.logo(g, w / 2 - logoSize / 2, top + slide, logoSize, fade(0xFFFFFFFF, he));
		String head = "Game menu";
		Ui.text(g, font, head, w / 2 - Ui.widthBold(font, head) / 2, top + logoSize + 8 + slide, fade(0xFFFFFFFF, he), true, false);
		int colW = Math.min(210, w - 40);
		int y = top + headH + 14;
		boolean first = true;
		for (List<Btn> row : layout) {
			int n = row.size();
			int each = (colW - (n - 1) * gap) / n;
			int x = w / 2 - colW / 2;
			for (Btn b : row) {
				setBounds(b, x, y, each, bh);
				x += each + gap;
				float e = ease((age - 0.08f - 0.06f * order++) / 0.4f);
				drawGlass(g, font, b, mx, my, dt, e, first, false);
				first = false;
			}
			y += bh + gap;
		}
	}

	private static void drawButton(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, Btn b, int mx, int my, float dt, boolean primary, float a, int off) {
		if (a <= 0.01f) {
			return;
		}
		boolean on = b.enabled();
		boolean over = on && (b.contains(mx, my) || b.focused);
		b.hover += ((over ? 1f : 0f) - b.hover) * Math.min(1f, dt * 14f);
		float t = b.hover;
		int grow = Math.round(t * 1.5f);
		int x = b.x - grow;
		int y = b.y - grow + off;
		int w = b.w + grow * 2;
		int h = b.h + grow * 2;
		int base = primary ? (0xE0000000 | (Theme.dim(0.34f) & 0xFFFFFF)) : 0xB0141720;
		int edgeBase = primary ? mix(0x50FFFFFF, Theme.accent(), 0.5f) : 0x30FFFFFF;
		int edge = mix(on ? edgeBase : 0x22FFFFFF, Theme.accent(), t);
		int fill = mix(base, primary ? (0xF0000000 | (Theme.dim(0.5f) & 0xFFFFFF)) : 0xC01B2029, t);
		Ui.roundRect(g, x, y, w, h, 4, fade(edge, a));
		Ui.roundRect(g, x + 1, y + 1, w - 2, h - 2, 3, fade(fill, a));
		int tw = Ui.width(font, b.label);
		Ui.text(g, font, b.label, x + (w - tw) / 2, y + (h - 9) / 2 + 1, fade(on ? mix(primary ? 0xFFFFFFFF : 0xFFC9CFDA, 0xFFFFFFFF, t) : 0xFF5C6370, a), false, on);
	}
}
