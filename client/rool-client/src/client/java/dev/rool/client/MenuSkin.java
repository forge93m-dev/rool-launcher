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

	private static String key(AbstractWidget w) {
		return w.getMessage().getContents() instanceof TranslatableContents tc ? tc.getKey() : "";
	}

	private static net.minecraft.client.gui.components.PlayerSkinWidget skinWidget;
	/** How far the title screen model is turned, in degrees. */
	private static final float TITLE_TURN = Float.parseFloat(System.getProperty("roolclient.turn", "-15"));

	private static void attach(Minecraft mc, Screen screen, boolean title) {
		List<AbstractWidget> widgets = new ArrayList<>(Screens.getWidgets(screen));
		if (DEBUG) {
			for (AbstractWidget w : widgets) {
				RoolClient.LOGGER.info("Menu widget: {} key='{}' text='{}' active={}", w.getClass().getSimpleName(), key(w), w.getMessage().getString(), w.active);
			}
		}
		// Which of the game's buttons go where. Rows are laid out top to bottom.
		String[][] rows = title
			? new String[][] {{"menu.singleplayer"}, {"menu.multiplayer"}, {"menu.online"}, {"menu.options"}, {"rool"}}
			: new String[][] {{"menu.returnToGame"}, {"gui.advancements", "gui.stats"}, {"rool"}, {"menu.options", "options.worldOptions.button", "menu.shareToLan"}, {"menu.returnToMenu"}};
		String[] dockKeys = title ? new String[] {"options.language", "options.accessibility", "gui.friends.open"} : new String[] {"gui.friends.open"};
		String[] dropKeys = title ? new String[0] : new String[] {"menu.sendFeedback", "menu.reportBugs", "menu.playerReporting", "menu.game"};

		List<List<Btn>> layout = new ArrayList<>();
		List<Btn> dock = new ArrayList<>();
		for (String[] row : rows) {
			List<Btn> line = new ArrayList<>();
			for (String k : row) {
				if (k.equals("rool")) {
					Btn rb = new Btn(null, e -> mc.setScreenAndShow(new RoolMenuScreen(screen)), title ? "Mods" : "Rool Menu", false);
					rb.icon = null;
					line.add(rb);
					continue;
				}
				for (AbstractWidget w : widgets) {
					if (key(w).equals(k) && w instanceof AbstractButton b) {
						Compat.hide(w);
						Btn nb = new Btn(w, e -> b.onPress(e), label(w), false);
						nb.icon = null;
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
					dock.add(new Btn(w, e -> b.onPress(e), label(w), false));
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
		moveStrangers(widgets, screen.width, screen.height);
		List<Btn> extras = new ArrayList<>();
		if (title) {
			for (AbstractWidget w : widgets) {
				if (key(w).equals("menu.quit") && w instanceof AbstractButton b) {
					Compat.hide(w);
					Btn q = new Btn(w, e -> b.onPress(e), "Quit", false);
					q.icon = "close";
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
			}, recent == null ? "Nothing played yet" : recent[0], false);
			card.sub = recent == null ? "Recents show up here" : recent[1];
			card.role = "recent";
			extras.add(card);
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
				rbtn.icon = null;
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
			mc.getSoundManager().play(Compat.click());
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

	/** The title screen: a dark side panel on the left with the logo and a list of menu rows, the player on the right. */
	private static void drawTitle(Minecraft mc, Screen s, GuiGraphicsExtractor g, int mx, int my, float dt, float age, List<List<Btn>> layout, List<Btn> dock, List<Btn> extras) {
		var font = mc.font;
		int w = s.width;
		int h = s.height;
		float he = ease(age / 0.5f);
		int order = 0;
		int accent = Theme.accent();

		int panelW = Math.max(170, Math.min(230, (int) (w * 0.30)));
		int pad = 16;
		int inner = panelW - pad * 2;
		float pe = ease(age / 0.35f);
		int slide = Math.round((1 - pe) * -panelW);
		g.fill(slide, 0, slide + panelW, h, fade(0xC00A0D12, pe));
		g.fill(slide + panelW - 1, 0, slide + panelW, h, fade(accent, pe * 0.5f));

		// Logo and name
		int logoY = Math.max(10, Math.min(22, h / 14));
		Ui.logo(g, pad, logoY, 26, fade(0xFFFFFFFF, he));
		Ui.text(g, font, "ROOL", pad + 34, logoY + 3, fade(0xFFFFFFFF, he), true, false);
		Ui.text(g, font, "CLIENT", pad + 34, logoY + 15, fade(accent, he), true, false);

		// Space from the bottom: small buttons, then the Rool shortcuts
		List<Btn> chips = new ArrayList<>();
		for (Btn b : extras) {
			if (b.role.equals("right")) {
				chips.add(b);
			}
		}
		int chipH = 18;
		int chipGap = 4;
		int chipRows = (chips.size() + 1) / 2;
		int dockTop = h - 12;
		int chipsTop = dockTop - 6 - chipRows * (chipH + chipGap);
		List<Btn> rowsList = new ArrayList<>();
		for (List<Btn> row : layout) {
			rowsList.addAll(row);
		}
		int rowH = Math.max(18, Math.min(26, (chipsTop - (logoY + 60)) / Math.max(1, rowsList.size())));
		int menuTop = Math.max(logoY + 44, Math.min(logoY + 58, chipsTop - 8 - rowsList.size() * rowH));

		// Menu rows
		int y = menuTop;
		for (Btn b : rowsList) {
			b.x = pad - 6;
			b.y = y;
			b.w = inner + 12;
			b.h = rowH - 2;
			float e = ease((age - 0.1f - 0.07f * order++) / 0.4f);
			drawRow(g, font, b, mx, my, dt, e, b == rowsList.get(0), accent);
			y += rowH;
		}

		// Rool shortcuts in two columns
		int chipW = (inner - chipGap) / 2;
		int ci = 0;
		for (Btn b : chips) {
			setBounds(b, pad + (ci % 2) * (chipW + chipGap), chipsTop + (ci / 2) * (chipH + chipGap), chipW, chipH);
			float e = ease((age - 0.25f - 0.05f * ci) / 0.4f);
			drawOutlined(g, font, b, mx, my, dt, e, Math.round((1 - e) * 8));
			ci++;
		}

		// Small buttons along the top of the free area
		{
			int x = panelW + 14;
			int limit = w - 50;
			int dy = 10;
			float de = ease((age - 0.4f) / 0.4f);
			for (Btn b : dock) {
				int bw = Ui.width(font, b.label) + 8;
				if (x > panelW + 14 && x + bw > limit) {
					x = panelW + 14;
					dy += chipH + chipGap;
				}
				b.x = x;
				b.y = dy;
				b.w = bw;
				b.h = chipH;
				x += bw + chipGap;
				drawButton(g, font, b, mx, my, dt, false, de, Math.round((1 - de) * 8));
			}
		}

		// Corner buttons, top right
		for (Btn b : extras) {
			switch (b.role) {
				case "quit" -> setBounds(b, w - 26, 10, 16, 16);
				case "full" -> setBounds(b, w - 46, 10, 16, 16);
				default -> {
				}
			}
			if (b.role.equals("quit") || b.role.equals("full")) {
				drawIconButton(g, b, mx, my, dt, he, b.role.equals("quit"));
			}
		}

		// The player stands in the free area on the right, with the account chip under the feet
		int areaX = panelW;
		int areaW = w - panelW;
		int sideW = Math.max(100, Math.min(150, areaW / 3));
		int modelH = Math.max(80, Math.min(220, h - 170));
		int modelW = Math.max(60, modelH * 6 / 10);
		int cx = areaX + areaW / 2;
		int modelY = Math.max(36, (h - modelH) / 2 - 24);
		if (skinWidget == null || skinWidget.getHeight() != modelH) {
			skinWidget = new net.minecraft.client.gui.components.PlayerSkinWidget(modelW, modelH, mc.getEntityModels(), LocalSkin::current);
		}
		var access = (dev.rool.client.mixin.SkinWidgetAccessor) skinWidget;
		access.roolclient$setRotationX(0f);
		access.roolclient$setRotationY(TITLE_TURN);
		skinWidget.setPosition(cx - modelW / 2, modelY);
		skinWidget.extractRenderState(g, mx, my, dt);
		String user = mc.getUser().getName();
		int uw = Ui.width(font, user) + 34;
		int uy = modelY + modelH + 8;
		Ui.roundRect(g, cx - uw / 2f, uy, uw, 18, 9, fade(0xB00D1016, he));
		Ui.circle(g, cx - uw / 2f + 11, uy + 9, 4.5f, fade(accent, he));
		Ui.text(g, font, user, cx - uw / 2 + 22, uy + 5, fade(TEXT, he), false, false);

		// Quickplay and the last world, bottom right
		for (Btn b : extras) {
			float e = ease((age - 0.3f) / 0.4f);
			if (b.role.equals("recent")) {
				setBounds(b, w - 14 - sideW - 40, h - 14 - 30, sideW + 40, 30);
				drawCard(g, font, b, mx, my, dt, e);
			} else if (b.role.equals("quick")) {
				setBounds(b, w - 14 - sideW - 40, h - 14 - 30 - 22, sideW + 40, 18);
				drawOutlined(g, font, b, mx, my, dt, e, Math.round((1 - e) * 8));
			}
		}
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
		int y = b.y + Math.round((1 - a) * 10);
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
		var font = mc.font;
		int w = s.width;
		int h = s.height;
		float he = ease(age / 0.5f);
		int order = 0;
		// Hand-drawn heading in place of the game's logo or "Game menu" text.
		String head = title ? "Rool Client" : "Game menu";
		int hw = Ui.widthBold(font, head);
		int hy = title ? Math.max(14, (int) (h * 0.14)) : Math.max(12, (int) (h * 0.12));
		if (title) {
			float sc = 2.6f;
			int a = Ui.widthBold(font, "Rool ");
			int full = a + Ui.widthBold(font, "Client");
			g.pose().pushMatrix();
			g.pose().translate(w / 2f - full * sc / 2f, hy + (1 - he) * -8);
			g.pose().scale(sc, sc);
			Ui.text(g, font, "Rool ", 0, 0, fade(0xFFFFFFFF, he), true, true);
			Ui.text(g, font, "Client", a, 0, fade(Theme.accent(), he), true, true);
			g.pose().popMatrix();
		} else {
			Ui.text(g, font, head, w / 2 - hw / 2, hy + Math.round((1 - he) * -6), fade(TEXT, he), true, true);
		}

		int colW = Math.max(140, Math.min(200, (int) (w * 0.36)));
		int bh = 20;
		int gap = 5;
		int top = title ? (int) (h * 0.36) : (int) (h * 0.28);
		int y = top;
		for (List<Btn> row : layout) {
			int n = row.size();
			int each = (colW - (n - 1) * gap) / n;
			int x = w / 2 - colW / 2;
			for (Btn b : row) {
				b.x = x;
				b.y = y;
				b.w = each;
				b.h = bh;
				x += each + gap;
				float e = ease((age - 0.08f - 0.07f * order++) / 0.4f);
				drawButton(g, font, b, mx, my, dt, b == layout.get(0).get(0), e, Math.round((1 - e) * 10));
			}
			y += bh + gap;
		}
		if (title) {
			if (!dock.isEmpty()) {
				int total = -4;
				for (Btn b : dock) {
					total += Ui.width(font, b.label) + 20 + 4;
				}
				int dh = 20;
				int dy = h - dh - 12;
				float de = ease((age - 0.08f - 0.07f * order) / 0.4f);
					Ui.roundRect(g, w / 2 - total / 2 - 6, dy - 3 + Math.round((1 - de) * 10), total + 12, dh + 6, 6, fade(0xA00D1016, de));
				int x = w / 2 - total / 2;
				for (Btn b : dock) {
					b.x = x;
					b.y = dy;
					b.w = Ui.width(font, b.label) + 20;
					b.h = dh;
					x += b.w + 4;
					float e = ease((age - 0.08f - 0.07f * order) / 0.4f);
					drawButton(g, font, b, mx, my, dt, false, e, Math.round((1 - e) * 10));
				}
			}
		}
		if (title) {
			String user = mc.getUser().getName();
			int uw = Ui.width(font, user);
			Ui.roundRect(g, w - uw - 36, 8, uw + 28, 18, 5, fade(0xA00D1016, he));
			Ui.circle(g, w - uw - 27, 17, 6, fade(Theme.accent(), he));
			Ui.text(g, font, user, w - uw - 17, 13, fade(TEXT, he), false, true);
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
