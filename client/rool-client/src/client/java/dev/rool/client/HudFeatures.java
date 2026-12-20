package dev.rool.client;

import net.minecraft.resources.Identifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** The HUD elements: FPS, ping, coordinates, armor status, potion effects, target health and item counter. */
public final class HudFeatures {
	private HudFeatures() {}

	private static final int GREEN = 0xFF55FF55;

	/** Classic style: the game's own font with a shadow and green labels. Otherwise the smooth style. */
	static boolean classic() {
		return RoolClient.config.flag("hud.classic", true);
	}

	static void hText(GuiGraphicsExtractor g, Font font, String s, int x, int y, int color, boolean bold, boolean shadow) {
		if (classic()) {
			g.text(font, Component.literal(s), x, y, color, true);
		} else {
			Ui.hudText(g, font, s, x, y, color, bold, false);
		}
	}

	static int hWidth(Font font, String s) {
		return classic() ? font.width(s) : Ui.hudWidth(font, s);
	}

	static int hWidthBold(Font font, String s) {
		return classic() ? font.width(s) : Ui.hudWidthBold(font, s);
	}

	public static List<HudFeature> create() {
		List<HudFeature> l = new ArrayList<>();
		l.add(new Fps());
		l.add(new Ping());
		l.add(new Coords());
		l.add(new Armor());
		l.add(new Potions());
		l.add(new Target());
		l.add(new Biome());
		l.add(new Compass());
		l.add(new ActiveMods());
		l.add(new ItemCount());
		l.add(new Memory());
		l.add(new Day());
		l.add(new NowPlaying());
		l.add(new DeathPoint());
		return l;
	}

	/** Base for elements made of lines of text. */
	abstract static class TextHud extends HudFeature {
		TextHud(String id, String name, String description, Item icon, boolean on, Anchor anchor, int x, int y) {
			super(id, name, description, icon, on, anchor, x, y);
		}

		abstract List<String> lines(Context c);

		private long linesFrame = -1;
		private boolean linesPreview;
		private List<String> linesCache = List.of();

		/** The element's text for this frame. The size, the position and the drawing all ask for it, so it is kept. */
		private List<String> cachedLines(Context c) {
			long f = HudManager.frame();
			if (f != linesFrame || c.preview() != linesPreview) {
				linesCache = lines(c);
				linesFrame = f;
				linesPreview = c.preview();
			}
			return linesCache;
		}

		private static final float SCALE = 1.0f;
		private static final int ICON = 0;
		private ItemStack iconStack;

		/** The small picture shown beside the text; null for none. */
		ItemStack icon(Context c) {
			if (iconStack == null) {
				try {
					iconStack = new ItemStack(this.icon);
				} catch (RuntimeException e) {
					return null; // items are not ready before a world loads
				}
			}
			return iconStack;
		}

		private int pad() {
			return background() ? 6 : 1;
		}

		private int lineWidth(Context c, String line) {
			return hWidthBold(c.font(), line.startsWith("\u0001") ? line.substring(1) : line);
		}

		private static int pitch() {
			return classic() ? 10 : 11;
		}

		private List<String> widthFor;
		private int widthStyle = -1;
		private int widthCache;

		/** Measuring text is the slow part, so the width is kept until the words or the style change. */
		@Override
		public int width(Context c) {
			List<String> lines = cachedLines(c);
			int style = (classic() ? 1 : 0) | (background() ? 2 : 0);
			if (style == widthStyle && lines.equals(widthFor)) {
				return widthCache;
			}
			int w = 0;
			for (String s : lines) {
				w = Math.max(w, lineWidth(c, s));
			}
			widthCache = ICON + Math.round(w * SCALE) + pad() * 2;
			widthFor = lines;
			widthStyle = style;
			return widthCache;
		}

		@Override
		public int height(Context c) {
			return Math.round(cachedLines(c).size() * pitch() * SCALE) + (background() ? 6 : 2);
		}

		/** Text with the game's normal soft shadow so it reads on any background. */
		private static void shadowed(GuiGraphicsExtractor g, Context c, String s, int x, int y, int color, boolean bold) {
			hText(g, c.font(), s, x, y, color, bold, false);
		}

		@Override
		public void draw(GuiGraphicsExtractor g, int x, int y, Context c) {
			List<String> lines = cachedLines(c);
			if (lines.isEmpty()) {
				return;
			}
			box(g, x, y, width(c), height(c));
			g.pose().pushMatrix();
			g.pose().translate(x + pad() + ICON, y + (background() ? 3 : 1));
			g.pose().scale(SCALE, SCALE);
			int ty = 0;
			for (String line : lines) {
				boolean green = line.startsWith("\u0001");
				String t = green ? line.substring(1) : line;
				int i = t.indexOf(": ");
				if (classic() && i > 0) {
					String label = t.substring(0, i + 2);
					shadowed(g, c, label, 0, ty, GREEN, true);
					shadowed(g, c, t.substring(i + 2), hWidth(c.font(), label), ty, 0xFFFFFFFF, true);
				} else {
					shadowed(g, c, t, 0, ty, green && classic() ? GREEN : 0xFFFFFFFF, true);
				}
				ty += pitch();
			}
			g.pose().popMatrix();
		}
	}

	static final class Fps extends TextHud {
		Fps() {
			super("fps", "FPS", "Shows your frames per second.", Items.CLOCK, true, Anchor.TOP_LEFT, 4, 4);
		}

		@Override
		List<String> lines(Context c) {
			return List.of((c.preview() ? 144 : c.mc().getFps()) + (classic() ? " FPS" : " fps"));
		}
	}

	static final class Ping extends TextHud {
		Ping() {
			super("ping", "Ping", "Your latency to the server.", Items.COMPASS, false, Anchor.TOP_LEFT, 4, 24);
		}

		@Override
		List<String> lines(Context c) {
			int ms = 42;
			if (!c.preview() && c.mc().player != null && c.mc().getConnection() != null) {
				PlayerInfo info = c.mc().getConnection().getPlayerInfo(c.mc().player.getUUID());
				ms = info == null ? 0 : info.getLatency();
			}
			return List.of(classic() ? "Ping: " + ms + " ms" : ms + " ms");
		}
	}

	static final class Coords extends TextHud {
		Coords() {
			super("coords", "Coordinates", "Your position and the direction you face.", Items.MAP, false, Anchor.TOP_LEFT, 4, 44);
		}

		@Override
		List<String> lines(Context c) {
			if (c.preview() || c.mc().player == null) {
				return classic() ? List.of("X: 128", "Y: 64", "Z: -302", "", "\u0001North") : List.of("128, 64, -302", "North");
			}
			var p = c.mc().player;
			String facing = p.getDirection().toString();
			String dir = Character.toUpperCase(facing.charAt(0)) + facing.substring(1);
			if (classic()) {
				return List.of("X: " + Math.round(p.getX()), "Y: " + Math.round(p.getY()), "Z: " + Math.round(p.getZ()), "", "\u0001" + dir);
			}
			return List.of(Math.round(p.getX()) + ", " + Math.round(p.getY()) + ", " + Math.round(p.getZ()),
				Character.toUpperCase(facing.charAt(0)) + facing.substring(1));
		}
	}

	static final class Armor extends HudFeature {
		private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		private static final Item[] SAMPLE = {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS};

		Armor() {
			super("armor", "Armor Status", "Shows your armor and how much durability is left.", Items.DIAMOND_CHESTPLATE, false, Anchor.MID_RIGHT, 4, 0);
		}

		/** The armor to show: the real pieces, or sample pieces in the editor. */
		private List<ItemStack> pieces(Context c) {
			List<ItemStack> list = new ArrayList<>();
			if (!c.preview() && c.mc().player != null) {
				for (EquipmentSlot s : SLOTS) {
					ItemStack st = c.mc().player.getItemBySlot(s);
					if (!st.isEmpty()) {
						list.add(st);
					}
				}
				return list;
			}
			try {
				for (Item i : SAMPLE) {
					list.add(new ItemStack(i));
				}
			} catch (RuntimeException e) {
				// Items are not available before a world loads; the editor shows plain placeholders.
			}
			return list;
		}

		private boolean numbers() {
			return RoolClient.config.flag("armor.numbers", true);
		}

		private boolean horizontal() {
			return RoolClient.config.flag("armor.horizontal", true);
		}

		@Override
		public List<Setting> settings() {
			List<Setting> s = new ArrayList<>(super.settings());
			s.add(Setting.mode("Durability numbers", new String[] {"Off", "On"}, () -> numbers() ? 1 : 0, v -> RoolClient.config.setFlag("armor.numbers", v == 1)));
			s.add(Setting.mode("Layout", new String[] {"Vertical", "Horizontal"}, () -> horizontal() ? 1 : 0, v -> RoolClient.config.setFlag("armor.horizontal", v == 1)));
			return s;
		}

		@Override
		public int width(Context c) {
			if (horizontal()) {
				return 82; // four slots cut from the vanilla hotbar picture
			}
			return 16 + 4 + hWidth(c.font(), "0000") + 10;
		}

		@Override
		public int height(Context c) {
			if (horizontal()) {
				return numbers() ? 32 : 22; // room for the numbers above the slots
			}
			int rows = Math.max(1, pieces(c).size());
			return rows * 18 + 3;
		}

		private static final Identifier HOTBAR = Identifier.fromNamespaceAndPath("minecraft", "textures/gui/sprites/hud/hotbar.png");

		/** The four armor stacks in slot order (empty ones stay empty), or sample pieces in the editor. */
		private List<ItemStack> slots(Context c) {
			List<ItemStack> list = new ArrayList<>();
			if (!c.preview() && c.mc().player != null) {
				for (EquipmentSlot s : SLOTS) {
					list.add(c.mc().player.getItemBySlot(s));
				}
				return list;
			}
			try {
				for (Item i : SAMPLE) {
					list.add(new ItemStack(i));
				}
			} catch (RuntimeException e) {
				// Items are not available before a world loads; the editor shows plain placeholders.
			}
			return list;
		}

		/** The armor slots, like uku's Armor HUD: the vanilla hotbar picture cut to four slots, each piece with its durability bar like an item in the hotbar. */
		private void drawRow(GuiGraphicsExtractor g, int x, int y, Context c) {
			List<ItemStack> list = slots(c);
			if (!c.preview() && list.stream().allMatch(ItemStack::isEmpty)) {
				return;
			}
			int top = y; // the top of the numbers
			if (numbers()) {
				y += 10;
			}
			Compat.blit(g, HOTBAR, x, y, 0f, 0f, 79, 22, 182, 22, 0xFFFFFFFF);
			Compat.blit(g, HOTBAR, x + 79, y, 179f, 0f, 3, 22, 182, 22, 0xFFFFFFFF); // the right end of the bar
			boolean low = false;
			for (int i = 0; i < 4; i++) {
				int ix = x + 3 + i * 20;
				int iy = y + 3;
				ItemStack st = list.isEmpty() ? ItemStack.EMPTY : list.get(i);
				if (list.isEmpty()) {
					g.fill(ix + 1, iy + 2, ix + 15, iy + 14, 0x602CDD85);
					continue;
				}
				if (st.isEmpty()) {
					continue;
				}
				try {
					g.item(st, ix, iy);
				} catch (RuntimeException e) {
					g.fill(ix + 1, iy + 2, ix + 15, iy + 14, 0x602CDD85);
				}
				if (st.isDamageableItem()) {
					float frac = (st.getMaxDamage() - st.getDamageValue()) / (float) st.getMaxDamage();
					int col = frac > 0.6f ? 0xFF7CFC00 : frac > 0.25f ? 0xFFF1C40F : 0xFFFF2B2B;
					if (st.getDamageValue() > 0) {
						int bw = Math.max(1, Math.round(frac * 13));
						g.fill(ix + 2, iy + 13, ix + 15, iy + 15, 0xFF000000);
						g.fill(ix + 2, iy + 13, ix + 2 + bw, iy + 14, col);
					}
					low |= frac <= 0.15f;
					if (numbers()) {
						String num = String.valueOf(st.getMaxDamage() - st.getDamageValue());
						hText(g, c.font(), num, ix + 8 - hWidth(c.font(), num) / 2, top + 1, col, false, false);
					}
				}
			}
			if (low) {
				g.fill(x + 74, y - 3, x + 83, y + 5, 0xFFD62E2E); // a red mark when a piece is about to break
				hText(g, c.font(), "!", x + 77, y - 2, 0xFFFFFFFF, false, false);
			}
		}

		@Override
		public void draw(GuiGraphicsExtractor g, int x, int y, Context c) {
			if (horizontal()) {
				drawRow(g, x, y, c);
				return;
			}
			List<ItemStack> list = pieces(c);
			if (list.isEmpty() && !c.preview()) {
				return;
			}
			boolean row = horizontal();
			if (!row) {
				box(g, x, y, width(c), height(c));
			}
			int count = list.isEmpty() ? 4 : list.size();
			for (int i = 0; i < count; i++) {
				int ix = row ? x + 4 + i * 24 : x + 5;
				int iy = row ? y + 12 : y + 3 + i * 18;
				int tx = row ? ix : x + 26;
				int ty = row ? y + 1 : iy + 5;
				String text;
				int color;
				if (list.isEmpty()) {
					g.fill(ix + 1, iy + 2, ix + 15, iy + 16, 0x602CDD85);
					text = "100";
					color = 0xFF2CDD85;
				} else {
					ItemStack st = list.get(i);
					try {
						g.item(st, ix, iy);
					} catch (RuntimeException e) {
						g.fill(ix + 1, iy + 2, ix + 15, iy + 16, 0x602CDD85);
					}
					int left = st.isDamageableItem() ? st.getMaxDamage() - st.getDamageValue() : st.getCount();
					float frac = st.isDamageableItem() ? left / (float) st.getMaxDamage() : 1f;
					color = frac > 0.6f ? 0xFF2CDD85 : frac > 0.25f ? 0xFFF1C40F : 0xFFFF5D6C;
					text = String.valueOf(left);
				}
				if (row) {
					tx = ix + 8 - hWidth(c.font(), text) / 2; // the number sits centred above its piece
				}
				hText(g, c.font(), text, tx, ty, color, false, false);
			}
		}
	}

	/** Lists the mods that are on. Entries slide in when a mod is switched on and out when it is switched off. */
	static final class ActiveMods extends HudFeature {
		private final java.util.Map<String, Float> shown = new java.util.LinkedHashMap<>();
		private final java.util.Map<String, String> names = new java.util.HashMap<>();
		private long last = System.nanoTime();

		ActiveMods() {
			super("activemods", "Active Mods", "Lists the mods that are on. Entries slide in and out as you switch them.", Items.NETHER_STAR, false, Anchor.TOP_RIGHT, 4, 4);
		}

		/** Moves each entry toward visible (mod on) or hidden (mod off). */
		private void step(Context c) {
			long now = System.nanoTime();
			float dt = Math.min(0.05f, (now - last) / 1_000_000_000f);
			last = now;
			for (Feature f : Features.all()) {
				if (f == this || f instanceof Feature.Installed || f.id.equals("menus")) {
					continue;
				}
				boolean on = f.enabled();
				if (on || shown.containsKey(f.id)) {
					float v = shown.getOrDefault(f.id, 0f);
					v += ((on ? 1f : 0f) - v) * Math.min(1f, dt * 12f);
					names.put(f.id, f.name);
					shown.put(f.id, v);
				}
			}
			shown.entrySet().removeIf(e -> e.getValue() < 0.02f && !isOn(e.getKey()));
		}

		private static boolean isOn(String id) {
			for (Feature f : Features.all()) {
				if (f.id.equals(id)) {
					return f.enabled();
				}
			}
			return false;
		}

		private long entriesFrame = -1;
		private boolean entriesPreview;
		private List<Object[]> entriesCache = List.of();

		/** The entries, longest name first, as {name, visibility}. Worked out once per frame. */
		private List<Object[]> entries(Context c) {
			long frameNow = HudManager.frame();
			if (frameNow == entriesFrame && c.preview() == entriesPreview) {
				return entriesCache;
			}
			List<Object[]> fresh = buildEntries(c);
			entriesCache = fresh;
			entriesFrame = frameNow;
			entriesPreview = c.preview();
			return fresh;
		}

		private List<Object[]> buildEntries(Context c) {
			step(c);
			List<Object[]> list = new ArrayList<>();
			for (var e : shown.entrySet()) {
				list.add(new Object[] {names.get(e.getKey()), e.getValue()});
			}
			if (list.isEmpty() && c.preview()) {
				list.add(new Object[] {"Zoom", 1f});
				list.add(new Object[] {"Always Sprint", 1f});
				list.add(new Object[] {"FPS", 1f});
			}
			list.sort((a, b) -> Integer.compare(hWidth(c.font(), (String) b[0]), hWidth(c.font(), (String) a[0])));
			return list;
		}

		@Override
		public int width(Context c) {
			int w = 0;
			for (Object[] e : entries(c)) {
				w = Math.max(w, hWidth(c.font(), (String) e[0]));
			}
			return w + 12;
		}

		@Override
		public int height(Context c) {
			float h = 0;
			for (Object[] e : entries(c)) {
				h += 11 * (float) e[1];
			}
			return Math.round(h) + 6;
		}

		@Override
		public void draw(GuiGraphicsExtractor g, int x, int y, Context c) {
			List<Object[]> list = entries(c);
			if (list.isEmpty()) {
				return;
			}
			box(g, x, y, width(c), height(c));
			int w = width(c);
			float ty = y + 3;
			for (Object[] e : list) {
				String name = (String) e[0];
				float a = (float) e[1];
				int tw = hWidth(c.font(), name);
				int alpha = Math.round(255 * Math.max(0f, Math.min(1f, a)));
				// slides in from the right while it fades in, and back out the same way
				hText(g, c.font(), name, x + w - 6 - tw + Math.round((1 - a) * 12), Math.round(ty), (alpha << 24) | 0xFFFFFF, true, false);
				ty += 11 * a;
			}
		}
	}

	static final class Potions extends HudFeature {
		Potions() {
			super("potions", "Potion Effects", "Lists your active potion effects and their time left.", Items.POTION, false, Anchor.TOP_LEFT, 4, 128);
		}

		private record Line(String text, int color) {}

		private static String roman(int n) {
			String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
			return n >= 0 && n < r.length ? r[n] : String.valueOf(n);
		}

		private static String time(int ticks) {
			if (ticks < 0 || ticks > 20 * 60 * 60 * 24) {
				return "**:**";
			}
			int s = ticks / 20;
			return (s / 60) + ":" + String.format("%02d", s % 60);
		}

		private List<Line> lines(Context c) {
			List<Line> list = new ArrayList<>();
			if (c.preview() || c.mc().player == null) {
				list.add(new Line("Speed II  0:50", 0xFF7CAFC6));
				list.add(new Line("Strength I  1:20", 0xFF932423));
				return list;
			}
			for (MobEffectInstance inst : c.mc().player.getActiveEffects()) {
				Holder<MobEffect> holder = inst.getEffect();
				String name = holder.value().getDisplayName().getString();
				String level = inst.getAmplifier() > 0 ? " " + roman(inst.getAmplifier() + 1) : "";
				list.add(new Line(name + level + "  " + time(inst.getDuration()), 0xFF000000 | holder.value().getColor()));
			}
			return list;
		}

		@Override
		public int width(Context c) {
			int w = 60;
			for (Line l : lines(c)) {
				w = Math.max(w, hWidth(c.font(), l.text()));
			}
			return w + 10;
		}

		@Override
		public int height(Context c) {
			return Math.max(1, lines(c).size()) * 10 + 3;
		}

		@Override
		public void draw(GuiGraphicsExtractor g, int x, int y, Context c) {
			List<Line> list = lines(c);
			if (list.isEmpty()) {
				return;
			}
			box(g, x, y, width(c), height(c));
			int ty = y + 3;
			for (Line l : list) {
				// Dark effect colors would be unreadable, so they are lightened.
				int r = Math.min(255, ((l.color() >> 16) & 0xFF) + 90);
				int gr = Math.min(255, ((l.color() >> 8) & 0xFF) + 90);
				int b = Math.min(255, (l.color() & 0xFF) + 90);
				hText(g, c.font(), l.text(), x + 6, ty, 0xFF000000 | (r << 16) | (gr << 8) | b, false, false);
				ty += 10;
			}
		}
	}

	/** Health of the mob or player you are looking at, handy in fights. */
	static final class Target extends HudFeature {
		Target() {
			super("target", "Target Health", "Shows the name and health of what you are looking at.", Items.GOLDEN_APPLE, false, Anchor.TOP_CENTER, 0, 30);
		}

		private LivingEntity target(Context c) {
			return !c.preview() && c.mc().crosshairPickEntity instanceof LivingEntity e && e.isAlive() ? e : null;
		}

		private String name(Context c) {
			LivingEntity e = target(c);
			return e == null ? "Steve" : e.getName().getString();
		}

		@Override
		public int width(Context c) {
			return Math.max(90, hWidth(c.font(), name(c)) + 12);
		}

		@Override
		public int height(Context c) {
			return 24;
		}

		@Override
		public void draw(GuiGraphicsExtractor g, int x, int y, Context c) {
			LivingEntity e = target(c);
			if (e == null && !c.preview()) {
				return;
			}
			float hp = e == null ? 14f : e.getHealth();
			float max = e == null ? 20f : Math.max(1f, e.getMaxHealth());
			float frac = Math.max(0f, Math.min(1f, hp / max));
			int w = width(c);
			box(g, x, y, w, height(c));
			hText(g, c.font(), name(c), x + 6, y + 3, 0xFFFFFFFF, false, false);
			int bx = x + 6;
			int bw = w - 12;
			Ui.roundRect(g, bx, y + 15, bw, 5, 2.5f, 0xFF232833);
			int fill = Math.max(5, Math.round(bw * frac));
			int color = frac > 0.6f ? 0xFF2CDD85 : frac > 0.3f ? 0xFFF1C40F : 0xFFFF5D6C;
			if (frac > 0f) {
				Ui.roundRect(g, bx, y + 15, fill, 5, 2.5f, color);
			}
			String num = String.format("%.1f", hp / 2f);
			hText(g, c.font(), num, x + w - 6 - hWidth(c.font(), num), y + 3, color, false, false);
		}
	}

	/** How many of the item in your hand you carry in total, for arrows, pearls, food and blocks. */
	static final class ItemCount extends TextHud {
		ItemCount() {
			super("itemcount", "Item Counter", "Total of the item in your hand that you carry.", Items.ENDER_PEARL, false, Anchor.BOTTOM_RIGHT, 4, 34);
		}

		@Override
		ItemStack icon(Context c) {
			if (c.preview() || c.mc().player == null) {
				return super.icon(c);
			}
			return c.mc().player.getInventory().getSelectedItem();
		}

		@Override
		List<String> lines(Context c) {
			if (c.preview() || c.mc().player == null) {
				return List.of(classic() ? "Ender Pearl: 12" : "12x Ender Pearl");
			}
			ItemStack held = c.mc().player.getInventory().getSelectedItem();
			if (held.isEmpty()) {
				return List.of();
			}
			int total = 0;
			for (ItemStack st : c.mc().player.getInventory().getNonEquipmentItems()) {
				if (st.getItem() == held.getItem()) {
					total += st.getCount();
				}
			}
			return List.of(classic() ? held.getHoverName().getString() + ": " + total : total + "x " + held.getHoverName().getString());
		}
	}


	/** The biome you are standing in. */
	static final class Memory extends TextHud {
		Memory() {
			super("memory", "Memory", "How much of the game's memory is used.", Items.REDSTONE, false, Anchor.TOP_LEFT, 4, 184);
		}

		@Override
		List<String> lines(Context c) {
			Runtime rt = Runtime.getRuntime();
			long used = c.preview() ? 1800 : (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
			long max = c.preview() ? 4096 : rt.maxMemory() / (1024 * 1024);
			return List.of(classic() ? "Mem: " + used + "/" + max + " MB" : used + " / " + max + " MB");
		}
	}

	static final class Day extends TextHud {
		Day() {
			super("day", "Day", "Which day it is in the world.", Items.SUNFLOWER, false, Anchor.TOP_LEFT, 4, 204);
		}

		@Override
		List<String> lines(Context c) {
			long day = c.preview() || c.mc().level == null ? 12 : c.mc().level.getDefaultClockTime() / 24000L + 1;
			return List.of(classic() ? "Day: " + day : "Day " + day);
		}
	}

	static final class Biome extends TextHud {
		private net.minecraft.resources.Identifier lastBiome;
		private String lastBiomeName = "";

		Biome() {
			super("biome", "Biome", "Shows the biome you are in.", Items.OAK_SAPLING, false, Anchor.TOP_LEFT, 4, 104);
		}

		@Override
		List<String> lines(Context c) {
			if (c.preview() || c.mc().level == null || c.mc().player == null) {
				return List.of(classic() ? "Biome: Plains" : "Plains");
			}
			var key = c.mc().level.getBiome(c.mc().player.blockPosition()).unwrapKey();
			if (key.isEmpty()) {
				return List.of();
			}
			var id = key.get().identifier();
			if (!id.equals(lastBiome)) {
				lastBiome = id;
				lastBiomeName = net.minecraft.network.chat.Component.translatable("biome." + id.getNamespace() + "." + id.getPath().replace('/', '.')).getString();
			}
			String name = lastBiomeName;
			return List.of(classic() ? "Biome: " + name : name);
		}
	}

	/** A strip across the top that shows which way you are facing: N, NE, E, and so on. */
	static final class Compass extends HudFeature {
		private static final String[] NAMES = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
		private static final int WIDTH = 120;
		private static final float RANGE = 85f; // degrees shown to each side of the middle

		Compass() {
			super("compass", "Direction Compass", "A strip that shows which way you are facing.", Items.COMPASS, false, Anchor.TOP_CENTER, 0, 4);
		}

		@Override
		public int width(Context c) {
			return WIDTH;
		}

		@Override
		public int height(Context c) {
			return 16;
		}

		@Override
		public void draw(GuiGraphicsExtractor g, int x, int y, Context c) {
			float heading = c.preview() || c.mc().player == null ? 0f : (c.mc().player.getYRot() + 180f) % 360f;
			box(g, x, y, WIDTH, 16);
			float mid = x + WIDTH / 2f;
			for (int i = 0; i < NAMES.length; i++) {
				float delta = ((i * 45f - heading + 540f) % 360f) - 180f;
				if (Math.abs(delta) > RANGE) {
					continue;
				}
				float fade = 1f - (Math.abs(delta) / RANGE) * (Math.abs(delta) / RANGE);
				int alpha = Math.round(255 * Math.max(0.15f, fade));
				boolean cardinal = i % 2 == 0;
				String name = NAMES[i];
				int w = cardinal ? hWidthBold(c.font(), name) : hWidth(c.font(), name);
				hText(g, c.font(), name, Math.round(mid + delta / RANGE * (WIDTH / 2f - 8) - w / 2f), y + 4, (alpha << 24) | 0xFFFFFF, cardinal, false);
			}
			Ui.roundRect(g, mid - 0.5f, y + 1, 1, 3, 0.5f, 0xFFFFFFFF);
		}
	}

	/** What is playing on the computer (Spotify, a video in the browser, ...) with a progress bar. Windows only. */
	static final class NowPlaying extends HudFeature {
		private static final int WIDTH = 150;

		NowPlaying() {
			super("nowplaying", "Now Playing", "The song or video playing on your computer, with a progress bar and play, next and previous keys.", Items.JUKEBOX, false, Anchor.TOP_CENTER, 0, 26);
		}

		@Override
		public List<Setting> settings() {
			List<Setting> list = new java.util.ArrayList<>(super.settings());
			list.add(Setting.toggle("Progress bar", () -> RoolClient.config.flag("nowplaying.bar", true), v -> RoolClient.config.setFlag("nowplaying.bar", v)));
			list.add(Setting.keybind("Play / pause key", () -> RoolClient.config.key("nowplaying.toggle"), v -> RoolClient.config.setKey("nowplaying.toggle", v)));
			list.add(Setting.keybind("Next key", () -> RoolClient.config.key("nowplaying.next"), v -> RoolClient.config.setKey("nowplaying.next", v)));
			list.add(Setting.keybind("Previous key", () -> RoolClient.config.key("nowplaying.prev"), v -> RoolClient.config.setKey("nowplaying.prev", v)));
			return list;
		}

		private Media.Info data(Context c) {
			if (c.preview()) {
				return new Media.Info("Song title", "Artist", "Player", true, 83, 200);
			}
			return Media.info();
		}

		private boolean bar() {
			return RoolClient.config.flag("nowplaying.bar", true);
		}

		@Override
		public int width(Context c) {
			return data(c) == null ? 0 : WIDTH;
		}

		@Override
		public int height(Context c) {
			return data(c) == null ? 0 : (bar() ? 44 : 28);
		}

		private static String fit(Font font, String s, int max) {
			if (hWidthBold(font, s) <= max) {
				return s;
			}
			String cut = s;
			while (cut.length() > 1 && hWidthBold(font, cut + "\u2026") > max) {
				cut = cut.substring(0, cut.length() - 1);
			}
			return cut + "\u2026";
		}

		private static String time(double seconds) {
			int s = (int) Math.max(0, seconds);
			return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
		}

		@Override
		public void draw(GuiGraphicsExtractor g, int x, int y, Context c) {
			Media.Info m = data(c);
			if (m == null) {
				return;
			}
			int h = height(c);
			box(g, x, y, WIDTH, h);
			int accent = Theme.accent();
			// Four bars that dance while it plays and lie flat while it is paused: no icon to read the wrong way round.
			long now = System.currentTimeMillis();
			for (int i = 0; i < 4; i++) {
				int bh = m.playing() ? 3 + (int) Math.round(7 * (0.5 + 0.5 * Math.sin(now / 170.0 + i * 1.7))) : 2;
				int bx = x + 7 + i * 3;
				g.fill(bx, y + 14 - bh, bx + 2, y + 14, m.playing() ? accent : 0x90FFFFFF);
			}
			int textX = x + 24;
			int room = WIDTH - 24 - 8;
			String title = m.title().isEmpty() ? "Unknown" : m.title();
			hText(g, c.font(), fit(c.font(), title, room), textX, y + 4, 0xFFFFFFFF, true, false);
			String second = m.artist().isEmpty() ? (m.playing() ? "" : "Paused") : (m.playing() ? m.artist() : m.artist() + "  \u00b7  Paused");
			if (!second.isEmpty()) {
				hText(g, c.font(), fit(c.font(), second, room), textX, y + 15, m.playing() ? 0xB0FFFFFF : 0x90FFFFFF, false, false);
			}
			if (bar() && m.duration() > 0) {
				int bx = x + 8;
				int bw = WIDTH - 16;
				int by = y + 29;
				Ui.roundRect(g, bx, by, bw, 3, 1.5f, 0x40FFFFFF);
				float frac = (float) Math.max(0, Math.min(1, m.position() / m.duration()));
				if (frac > 0f) {
					Ui.roundRect(g, bx, by, Math.max(3f, bw * frac), 3, 1.5f, accent);
				}
				String left = time(m.position());
				String right = time(m.duration());
				hText(g, c.font(), left, bx, y + 34, 0x90FFFFFF, false, false);
				hText(g, c.font(), right, bx + bw - hWidth(c.font(), right), y + 34, 0x90FFFFFF, false, false);
			}
		}
	}

	/** Where you died last, how far away it is, and in which world. */
	static final class DeathPoint extends TextHud {
		DeathPoint() {
			super("deathpoint", "Death Point", "Where you died last, so you can find your things.", Items.SKELETON_SKULL, false, Anchor.TOP_LEFT, 4, 224);
		}

		@Override
		public List<Setting> settings() {
			List<Setting> list = new java.util.ArrayList<>(super.settings());
			list.add(Setting.toggle("Tell me in chat when I die", () -> RoolClient.config.flag("deathpoint.chat", true), v -> RoolClient.config.setFlag("deathpoint.chat", v)));
			return list;
		}

		@Override
		List<String> lines(Context c) {
			if (c.preview()) {
				return List.of("\u0001Death: 120, 64, -80 (Overworld)", "210 blocks away");
			}
			if (!Deaths.has()) {
				return List.of();
			}
			String where = Deaths.x() + ", " + Deaths.y() + ", " + Deaths.z();
			var p = c.mc().player;
			String far = "";
			if (p != null) {
				double dx = p.getX() - Deaths.x();
				double dz = p.getZ() - Deaths.z();
				far = Math.round(Math.sqrt(dx * dx + dz * dz)) + " blocks away";
			}
			return far.isEmpty() ? List.of("Death: " + where + " (" + Deaths.world() + ")") : List.of("Death: " + where + " (" + Deaths.world() + ")", far);
		}
	}
}
