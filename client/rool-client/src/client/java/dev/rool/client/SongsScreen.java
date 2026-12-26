package dev.rool.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.model.Model;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;

/** The songs of the dances: which song each one wants, and the player's own files for them. */
public final class SongsScreen extends Screen {
	private static final int GLASS = 0x940E121E;
	private static final int CARD = 0x26FFFFFF;
	private static final int EDGE = 0x2EFFFFFF;
	private static final int PILL = 0x33FFFFFF;
	private static final int PILL_HOVER = 0x59FFFFFF;
	private static final int TEXT = 0xFFFFFFFF;
	private static final int MUTED = 0xFFB9C0D0;
	private static final int INK = 0xFF191536;

	private final Map<String, Float> anims = new HashMap<>();
	private final Map<String, Model.Simple> figures = new HashMap<>();
	private final List<int[]> hits = new ArrayList<>();
	private final List<Runnable> actions = new ArrayList<>();
	private long lastFrame = System.nanoTime();
	private float openT;
	private float fade = 1f;
	private boolean closing;
	private String chosen;
	private long since = System.currentTimeMillis();
	private Song playing;
	/** What is playing: another song or another shift starts it anew. */
	private Songs.Mine heard;
	private String heardFor;

	/** chosen: the dance to begin with, or null for the first one. */
	public SongsScreen(String chosen) {
		super(Component.literal("Songs"));
		this.chosen = chosen;
	}

	private float norm() {
		return 2f / Math.max(1, this.minecraft.getWindow().getGuiScale());
	}

	private static boolean in(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	private int c(int argb) {
		int a = (int) (((argb >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, fade)));
		return (a << 24) | (argb & 0xFFFFFF);
	}

	private float anim(String key, boolean on, float dt) {
		float v = anims.getOrDefault(key, 0f);
		v += ((on ? 1f : 0f) - v) * Math.min(1f, dt * 14f);
		anims.put(key, v);
		return v;
	}

	private void txt(GuiGraphicsExtractor g, String s, int x, int y, int color, boolean bold) {
		Ui.text(g, this.font, s, x, y, c(color), bold, false);
	}

	/** The text, cut off with dots where it would run over `w`. */
	private void fit(GuiGraphicsExtractor g, String s, int x, int y, int w, int color, boolean bold) {
		String t = s;
		while (t.length() > 1 && (bold ? Ui.widthBold(this.font, t) : Ui.width(this.font, t)) > w) {
			t = t.substring(0, t.length() - (t.endsWith("...") ? 4 : 1)).stripTrailing() + "...";
		}
		txt(g, t, x, y, color, bold);
	}

	private void box(GuiGraphicsExtractor g, float x, float y, float w, float h, float r, int color) {
		Ui.roundRect(g, x, y, w, h, r, c(color));
	}

	private void hit(int x, int y, int w, int h, Runnable action) {
		hits.add(new int[] {x, y, w, h});
		actions.add(action);
	}

	private void button(GuiGraphicsExtractor g, int x, int y, int w, String label, boolean white, int mx, int my, float dt, Runnable action) {
		float t = anim("b" + label, !closing && in(mx, my, x, y, w, 20), dt);
		box(g, x, y, w, 20, 10, white ? t > 0.5f ? 0xFFDDE2F0 : 0xFFFFFFFF : t > 0.5f ? PILL_HOVER : PILL);
		if (!white) {
			Ui.fixedRing(g, x, y, w, 20, 10, 1f, c(EDGE));
		}
		txt(g, label, x + (w - Ui.widthBold(this.font, label)) / 2, y + 6, white ? INK : TEXT, true);
		hit(x, y, w, 20, action);
	}

	private static EmoteStore.Emote find(List<EmoteStore.Emote> all, String id) {
		for (EmoteStore.Emote e : all) {
			if (e.id.equals(id)) {
				return e;
			}
		}
		return all.isEmpty() ? null : all.get(0);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int rawMx, int rawMy, float partialTick) {
		super.extractRenderState(g, rawMx, rawMy, partialTick);
		long now = System.nanoTime();
		float dt = Math.min(0.05f, (now - lastFrame) / 1_000_000_000f);
		lastFrame = now;
		openT = closing ? Math.max(0f, openT - dt / 0.12f) : Math.min(1f, openT + dt / 0.2f);
		if (closing && openT <= 0f) {
			this.minecraft.setScreenAndShow(null);
			return;
		}
		fade = 1f - (1f - openT) * (1f - openT);
		hits.clear();
		actions.clear();
		Songs.watch();

		List<EmoteStore.Emote> all = EmoteStore.withMusic();
		EmoteStore.Emote e = find(all, chosen);
		if (e != null && e.loop < 0 && System.currentTimeMillis() - since >= e.length()) {
			since = System.currentTimeMillis(); // danced once: again from the start, and the song with it
		}
		listen(e);

		float n = norm();
		int vw = Math.round(this.width / n);
		int vh = Math.round(this.height / n);
		int mx = Math.round(rawMx / n);
		int my = Math.round(rawMy / n);
		int pw = Math.min(520, vw - 24);
		int ph = Math.min(290, vh - 16);
		int px = (vw - pw) / 2;
		int py = (vh - ph) / 2;
		g.fill(0, 0, this.width, this.height, c(0x59060812));
		g.pose().pushMatrix();
		g.pose().scale(n, n);
		Ui.scaleOverride = 2;
		try {
			txt(g, "Songs", px + 4, py + 2, TEXT, true);
			txt(g, "Your own files, only you hear them", px + 4, py + 15, MUTED, false);
			button(g, px + pw - 52, py + 4, 52, "Done", false, mx, my, dt, this::onClose);
			barX = px + pw - 52 - 12 - 96;
			barY = py + 4;
			float loud = Songs.volume();
			String much = loud <= 0 ? "Off" : Math.round(loud * 100) + "%";
			txt(g, much, barX - 8 - Ui.width(this.font, much), barY + 6, MUTED, false);
			txt(g, "Volume", barX - 38 - Ui.width(this.font, "Volume"), barY + 6, TEXT, false);
			float knob = anim("volume", sliding || in(mx, my, barX, barY, BAR_W, 20), dt);
			box(g, barX, barY + 8, BAR_W, 4, 2, PILL);
			if (loud > 0) {
				box(g, barX, barY + 8, Math.max(4, BAR_W * loud), 4, 2, 0xFFFFFFFF);
			}
			Ui.circle(g, barX + BAR_W * loud, barY + 10, 4.5f + knob, c(0xFFFFFFFF));
			int top = py + 32;
			int bottom = py + ph - 24;
			int lw = Math.min(190, pw * 2 / 5);
			glass(g, px, top, lw, bottom - top);
			int y = top + 7;
			int row = Math.max(14, Math.min(30, (bottom - top - 12) / Math.max(1, all.size()) - 2));
			boolean two = row >= 23; // room for a second line
			for (EmoteStore.Emote one : all) {
				Songs.Mine m = Songs.of(one);
				boolean on = one == e;
				float t = anim("r" + one.id, in(mx, my, px + 6, y, lw - 12, row), dt);
				box(g, px + 6, y, lw - 12, row, 10, on ? 0x40FFFFFF : t > 0.5f ? CARD : 0x00FFFFFF);
				fit(g, one.name, px + 16, two ? y + (row - 20) / 2 : y + (row - 9) / 2 + 1, lw - 46, TEXT, true);
				if (two) {
					fit(g, m == null ? "No song yet" : m.fit().known() ? "Ready" : "Your own song", px + 16, y + (row - 20) / 2 + 11, lw - 46, MUTED, false);
				}
				Ui.circle(g, px + lw - 20, y + row / 2f, 3.5f, c(m == null ? 0x40FFFFFF : m.fit().known() ? 0xFF5BD68A : 0xFFF0C05A));
				hit(px + 6, y, lw - 12, row, () -> choose(one.id));
				y += row + 2;
			}
			int rx = px + lw + 8;
			int rw = pw - lw - 8;
			glass(g, rx, top, rw, bottom - top);
			if (e != null) {
				card(g, e, rx + 12, top + 10, rw - 24, bottom - top - 20, mx, my, dt);
			}
			String note = Songs.note();
			fit(g, note.isEmpty() ? "Drop song files here, all at once if you like: each finds its own dance" : note, px + 4, bottom + 9, pw - 8, note.isEmpty() ? MUTED : TEXT, false);
		} finally {
			fade = 1f;
			Ui.scaleOverride = 0;
			g.pose().popMatrix();
		}
	}

	private void glass(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		box(g, x, y, w, h, 14, GLASS);
		Ui.fixedRing(g, x, y, w, h, 14, 1f, c(EDGE));
	}

	private void card(GuiGraphicsExtractor g, EmoteStore.Emote e, int x, int y, int w, int h, int mx, int my, float dt) {
		int fw = Math.min(86, w / 3);
		int fh = h - 76;
		if (openT > 0.9f && !closing) {
			EmoteScreen.dancer(g, figures, e, System.currentTimeMillis() - since, x + w - fw, y, fw, fh);
		}
		int tw = w - fw - 6;
		Songs.Wanted song = e.music;
		boolean named = !song.artist().isEmpty();
		txt(g, "Danced to", x, y, MUTED, false);
		fit(g, song.title(), x, y + 12, tw, TEXT, true);
		fit(g, named ? song.artist() : "Nobody knows its name yet", x, y + 25, tw, TEXT, false);
		String more = (song.version().isEmpty() ? "" : "The " + song.version() + " version. ") + (song.from().isEmpty() ? "" : "The dance begins at " + song.from());
		fit(g, more, x, y + 38, tw, MUTED, false);

		Songs.Mine m = Songs.of(e);
		int line = y + 58;
		if (m != null) {
			txt(g, m.fit().known() ? "Your file, in time with the dance" : "Your file, fitted by its beat", x, line, MUTED, false);
			fit(g, m.name(), x, line + 12, tw, TEXT, true);
			// by hand, if it is a little early or late
			button(g, x, line + 27, 20, "-", false, mx, my, dt, () -> Songs.shift(e, -25));
			button(g, x + 24, line + 27, 20, "+", false, mx, my, dt, () -> Songs.shift(e, 25));
			txt(g, m.shift() == 0 ? "Earlier or later" : String.format(Locale.ROOT, "%.3f s %s", Math.abs(m.shift()) / 1000f, m.shift() < 0 ? "earlier" : "later"), x + 50, line + 33, MUTED, false);
		} else {
			txt(g, "Any mp3, ogg or wav of it will do.", x, line, MUTED, false);
			txt(g, "Take the whole song, do not cut it:", x, line + 12, MUTED, false);
			txt(g, "the game finds the right place itself.", x, line + 24, MUTED, false);
		}
		int by = y + h - 44;
		int bw = (w - 6) / 2;
		if (named) {
			button(g, x, by, bw, "Search the web", m == null, mx, my, dt, () -> Songs.search(e));
		} else {
			button(g, x, by, bw, "Open song folder", false, mx, my, dt, Songs::openFolder);
		}
		button(g, x + bw + 6, by, bw, "Look in Downloads", false, mx, my, dt, Songs::downloads);
		button(g, x, by + 24, bw, "Paste a link", false, mx, my, dt, () -> Songs.link(this.minecraft.keyboardHandler.getClipboard(), e));
		if (m != null) {
			button(g, x + bw + 6, by + 24, bw, "Remove", false, mx, my, dt, () -> Songs.remove(e));
		} else if (named) {
			button(g, x + bw + 6, by + 24, bw, "Open song folder", false, mx, my, dt, Songs::openFolder);
		}
	}

	private void choose(String id) {
		chosen = id;
		since = System.currentTimeMillis();
	}

	/** Plays the song of the chosen dance, in time with the figure that dances it. */
	private void listen(EmoteStore.Emote e) {
		Songs.Mine m = closing || e == null ? null : Songs.of(e);
		boolean same = m != null && m.equals(heard) && e.id.equals(heardFor) && playedSince == since;
		if (!same && playing != null) {
			playing.close();
			playing = null;
		}
		float volume = this.minecraft.options.getSoundSourceVolume(SoundSource.MASTER) * 0.8f * Songs.volume();
		if (m != null && playing == null) {
			playing = Songs.play(e, since, volume);
			heard = m;
			heardFor = e.id;
			playedSince = since;
		} else if (playing != null) {
			playing.volume(volume);
		}
	}

	private long playedSince;
	private static final int BAR_W = 96;
	private int barX = -1000;
	private int barY;
	private boolean sliding;

	private void slide(double mx) {
		float v = (float) Math.max(0, Math.min(1, (mx / norm() - barX) / BAR_W));
		RoolClient.config.numbers.put("dances.volume", Math.round(v * 20) / 20f);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (sliding) {
			slide(event.x());
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (sliding) {
			sliding = false;
			RoolClient.config.save();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (!closing && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			float n = norm();
			if (in(event.x() / n, event.y() / n, barX - 6, barY, BAR_W + 12, 20)) {
				sliding = true;
				slide(event.x());
				return true;
			}
			for (int i = hits.size() - 1; i >= 0; i--) {
				int[] h = hits.get(i);
				if (in(event.x() / n, event.y() / n, h[0], h[1], h[2], h[3])) {
					actions.get(i).run();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void onFilesDrop(List<Path> files) {
		Songs.add(files, find(EmoteStore.withMusic(), chosen));
	}

	@Override
	public void onClose() {
		closing = true; // fades out, then leaves
	}

	@Override
	public void removed() {
		if (playing != null) {
			playing.close();
			playing = null;
		}
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
