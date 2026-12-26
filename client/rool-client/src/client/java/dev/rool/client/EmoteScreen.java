package dev.rool.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/** The dances (key B) on a wheel: a slice for each, with your own skin already dancing it. Point at one and click. */
public final class EmoteScreen extends Screen {
	// the same glass, white pills and soft corners as the wardrobe
	private static final int GLASS = 0x940E121E;
	private static final int EDGE = 0x2EFFFFFF;
	private static final int SLICE = 0xB00E121E;
	private static final int SLICE_HOVER = 0xCC2A3354;
	private static final int TEXT = 0xFFFFFFFF;
	private static final int MUTED = 0xFFB9C0D0;
	private static final int PER_WHEEL = 8;
	private static final Map<String, Identifier> SLICES = new HashMap<>();

	private final Map<String, Float> anims = new HashMap<>();
	private final Map<String, Model.Simple> figures = new HashMap<>();
	private final long openedAt = System.nanoTime();
	private long lastFrame = System.nanoTime();
	private float openT;
	private float fade = 1f;
	private boolean closing;
	private int page;
	private int pages = 1;
	// the wheel of the last frame, in the screen's own (scale 2) units
	private float cx;
	private float cy;
	private float inner;
	private float outer;
	private static final int SONGS_W = 66;
	private int songsX = -1000;
	private int songsY;
	/** The favorites when the wheel was opened: they come first, and nothing changes places while it is looked at. */
	private final Set<String> first = new HashSet<>();
	/** The hearts of the last frame: middle x and y of each slice's. */
	private final Map<String, float[]> hearts = new HashMap<>();

	public EmoteScreen() {
		super(Component.literal("Emotes"));
		for (EmoteStore.Emote e : EmoteStore.emotes()) {
			if (RoolClient.config.isFavorite(e.favorite())) {
				first.add(e.favorite());
			}
		}
	}

	/** What the wheel offers, the favorites first. */
	private List<EmoteStore.Emote> offered() {
		List<EmoteStore.Emote> out = new ArrayList<>(EmoteStore.emotes());
		out.sort(java.util.Comparator.comparingInt(e -> first.contains(e.favorite()) ? 0 : 1)); // the rest stay as they are
		return out;
	}

	private static void favorite(EmoteStore.Emote e) {
		RoolClient.config.toggleFavorite(e.favorite());
		RoolClient.config.save();
	}

	/** The emote whose heart is under the mouse, or null. */
	private EmoteStore.Emote heartAt(double mx, double my, List<EmoteStore.Emote> emotes, int count) {
		for (int i = 0; i < count; i++) {
			EmoteStore.Emote e = emotes.get(page * PER_WHEEL + i);
			float[] h = hearts.get(e.id);
			if (h != null && Math.hypot(mx - h[0], my - h[1]) < 9) {
				return e;
			}
		}
		return null;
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

	private static float easeOut(float t) {
		t = Math.max(0f, Math.min(1f, t));
		return 1f - (1f - t) * (1f - t) * (1f - t);
	}

	private float anim(String key, boolean on, float dt) {
		float v = anims.getOrDefault(key, on ? 1f : 0f);
		v += ((on ? 1f : 0f) - v) * Math.min(1f, dt * 14f);
		anims.put(key, v);
		return v;
	}

	private void txt(GuiGraphicsExtractor g, String s, int x, int y, int color, boolean bold) {
		Ui.text(g, this.font, s, x, y, c(color), bold, false);
	}

	private void middle(GuiGraphicsExtractor g, String s, int x, int y, int color, boolean bold) {
		txt(g, s, x - (bold ? Ui.widthBold(this.font, s) : Ui.width(this.font, s)) / 2, y, color, bold);
	}

	private void box(GuiGraphicsExtractor g, float x, float y, float w, float h, float r, int color) {
		Ui.roundRect(g, x, y, w, h, r, c(color));
	}

	/** The slice under the mouse, -1 for the middle of the wheel, -2 for neither. */
	private int pointed(double mx, double my, int count) {
		double r = Math.hypot(mx - cx, my - cy);
		if (r < inner) {
			return -1;
		}
		if (count == 0 || r > outer + 24) {
			return -2;
		}
		double turn = Math.atan2(mx - cx, cy - my) / (Math.PI * 2); // 0 at the top, growing clockwise
		return Math.floorMod((int) Math.floor(turn * count + 0.5), count);
	}

	/** A white picture of slice `i` of `count` (or only its outline), `size` pixels wide, made once. */
	private static Identifier slice(int count, int i, int size, double innerPart, boolean outline) {
		String key = count + "_" + i + "_" + size + (outline ? "_line" : "");
		return SLICES.computeIfAbsent(key, k -> {
			NativeImage image = new NativeImage(NativeImage.Format.RGBA, size, size, false);
			double c = size / 2.0;
			double out = c - 1;
			double in = out * innerPart;
			double gap = size / 80.0;
			double half = Math.PI / count;
			for (int y = 0; y < size; y++) {
				for (int x = 0; x < size; x++) {
					double dx = x + 0.5 - c;
					double dy = y + 0.5 - c;
					double r = Math.hypot(dx, dy);
					// distance to the slice's edge, negative inside
					double d = Math.max(r - out, in - r);
					if (count > 1) {
						double off = Math.atan2(dx, -dy) - i * half * 2;
						off = Math.abs(Math.atan2(Math.sin(off), Math.cos(off)));
						double edge = Math.max(-Math.PI / 2, Math.min(Math.PI / 2, half - off));
						d = Math.max(d, gap / 2 - r * Math.sin(edge));
					}
					double cover = Math.max(0, Math.min(1, 0.5 - d));
					if (outline) {
						cover = Math.min(cover, Math.max(0, Math.min(1, d + size / 170.0 + 0.5)));
					}
					image.setPixelABGR(x, y, ((int) Math.round(cover * 255)) << 24 | 0x00FFFFFF);
				}
			}
			return Ui.register("wheel/" + k, image);
		});
	}

	private void picture(GuiGraphicsExtractor g, Identifier tex, float x, float y, int size, int color) {
		int s = Ui.scale();
		g.pose().pushMatrix();
		g.pose().scale(1f / s, 1f / s);
		Compat.blit(g, tex, Math.round(x * s), Math.round(y * s), 0f, 0f, size, size, size, size, c(color));
		g.pose().popMatrix();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int rawMx, int rawMy, float partialTick) {
		super.extractRenderState(g, rawMx, rawMy, partialTick);
		long now = System.nanoTime();
		float dt = Math.min(0.05f, (now - lastFrame) / 1_000_000_000f);
		lastFrame = now;
		openT = closing ? Math.max(0f, openT - dt / 0.12f) : Math.min(1f, openT + dt / 0.22f);
		if (closing && openT <= 0f) {
			this.minecraft.setScreenAndShow(null);
			return;
		}
		float e = easeOut(openT);
		fade = e;
		float age = (now - openedAt) / 1_000_000_000f;

		float n = norm();
		int vw = Math.round(this.width / n);
		int vh = Math.round(this.height / n);

		List<EmoteStore.Emote> emotes = offered();
		pages = Math.max(1, (emotes.size() + PER_WHEEL - 1) / PER_WHEEL);
		page = Math.max(0, Math.min(page, pages - 1));
		int count = Math.min(PER_WHEEL, emotes.size() - page * PER_WHEEL);
		cx = vw / 2f;
		cy = vh / 2f;
		outer = Math.max(90f, Math.min(156f, Math.min(vw, vh) / 2f - 14));
		inner = outer * 0.36f;
		int at = closing ? -2 : pointed(rawMx / n, rawMy / n, count);
		EmoteStore.Emote dancing = EmoteStore.emoteOf(this.minecraft.getUser().getName());
		String friend = EmoteStore.leader(this.minecraft);
		EmoteStore.Emote loved = closing ? null : heartAt(rawMx / n, rawMy / n, emotes, count);
		hearts.clear();

		g.pose().pushMatrix();
		g.pose().scale(n, n);
		g.pose().translate(cx, cy);
		float k = 0.9f + 0.1f * e;
		g.pose().scale(k, k);
		g.pose().translate(-cx, -cy);
		Ui.scaleOverride = 2;
		try {
			int size = Math.round(outer * 2 * Ui.scale());
			for (int i = 0; i < Math.max(1, count); i++) {
				EmoteStore.Emote emote = count == 0 ? null : emotes.get(page * PER_WHEEL + i);
				boolean on = emote != null && dancing != null && dancing.id.equals(emote.id);
				double angle = Math.PI * 2 * i / Math.max(1, count);
				float lift = emote == null ? 0f : anim("s" + emote.id, at == i, dt);
				// the slice under the mouse slides out a little
				float x = cx - outer + (float) Math.sin(angle) * lift * 6;
				float y = cy - outer - (float) Math.cos(angle) * lift * 6;
				float appear = easeOut((age - 0.03f * i) / 0.25f);
				float saved = fade;
				fade = saved * appear;
				int shape = Math.max(1, count);
				picture(g, slice(shape, i, size, inner / outer, false), x, y, size, at == i && emote != null || on ? SLICE_HOVER : SLICE);
				picture(g, slice(shape, i, size, inner / outer, true), x, y, size, on ? Theme.accent() : at == i && emote != null ? 0xCCFFFFFF : EDGE);
				if (emote != null) {
					float mid = (inner + outer) / 2f + 5;
					float mxs = x + outer + (float) Math.sin(angle) * mid;
					float mys = y + outer - (float) Math.cos(angle) * mid - 4;
					float h = Math.min(74f, (outer - inner) * 0.66f);
					if (saved * appear > 0.85f) {
						dancer(g, figures, emote, (long) (age * 1000) % emote.length(), Math.round(mxs - h * 0.45f), Math.round(mys - h / 2 - 6), Math.round(h * 0.9f), Math.round(h));
					}
					String[] words = emote.name.length() > 10 ? emote.name.split(" (?=\\S+$)") : new String[] {emote.name}; // a long name would run over the edge
					for (int w = 0; w < words.length; w++) {
						middle(g, words[w], Math.round(mxs), Math.round(mys + h / 2 - 5 + (w - (words.length - 1) / 2f) * 9), TEXT, true);
					}
					boolean favorite = RoolClient.config.isFavorite(emote.favorite());
					if (favorite || at == i) {
						float hx = x + outer + (float) Math.sin(angle + 0.24) * (outer - 15);
						float hy = y + outer - (float) Math.cos(angle + 0.24) * (outer - 15);
						float s = emote == loved ? 10 : 8;
						hearts.put(emote.id, new float[] {hx, hy});
						Ui.heart(g, hx - s / 2, hy - s / 2, s, c(favorite ? 0xFFFF5D6C : emote == loved ? 0xE6FFFFFF : 0x66FFFFFF));
					}
				}
				fade = saved;
			}

			if (!EmoteStore.withMusic().isEmpty()) {
				songsX = vw - 78;
				songsY = vh - 32;
				float over = anim("songs", !closing && in(rawMx / n, rawMy / n, songsX, songsY, SONGS_W, 20), dt);
				box(g, songsX, songsY, SONGS_W, 20, 10, over > 0.5f ? 0xFFFFFFFF : SLICE);
				Ui.fixedRing(g, songsX, songsY, SONGS_W, 20, 10, 1f, c(EDGE));
				middle(g, "Songs", songsX + SONGS_W / 2, songsY + 6, over > 0.5f ? 0xFF191536 : TEXT, true);
			}

			// the middle: what is pointed at, or the way to stop
			float r = inner - 7;
			float hoverStop = anim("stop", at == -1 && (dancing != null || friend != null), dt);
			box(g, cx - r, cy - r, r * 2, r * 2, r, hoverStop > 0.5f ? 0xFFFFFFFF : SLICE);
			Ui.fixedRing(g, cx - r, cy - r, r * 2, r * 2, r, 1f, c(EDGE));
			EmoteStore.Emote shown = at >= 0 && count > 0 ? emotes.get(page * PER_WHEEL + at) : null;
			String top = shown != null ? shown.name : dancing != null ? "Stop" : friend != null ? "Dance along" : "Emotes";
			if (shown != null) {
				Songs.want(shown); // its song is here by the time it is picked
			}
			String bottom = loved != null ? RoolClient.config.isFavorite(loved.favorite()) ? "Remove favorite" : "Add favorite" : shown != null ? shown.music != null && Songs.of(shown) == null ? "No song yet" : shown.partner != null ? "For two" : shown.loop >= 0 ? "Until you move" : Math.round(shown.length() / 1000f) + " s"
				: dancing != null ? dancing.name : friend != null ? "with " + friend : count == 0 ? "None yet" : pages > 1 ? "Scroll for more" : "Pick a dance";
			boolean white = shown == null && hoverStop > 0.5f;
			while (Ui.width(this.font, bottom) > r * 2 - 10 && bottom.length() > 4) { // a long name
				bottom = bottom.substring(0, bottom.length() - (bottom.endsWith("...") ? 4 : 1)) + "...";
			}
			middle(g, top, Math.round(cx), Math.round(cy) - 10, white ? 0xFF191536 : TEXT, true);
			middle(g, bottom, Math.round(cx), Math.round(cy) + 3, white ? 0xFF4A4670 : MUTED, false);
		} finally {
			fade = 1f;
			Ui.scaleOverride = 0;
			g.pose().popMatrix();
		}
	}

	/** Your skin doing the dance over and over, or standing still where this version cannot draw it. */
	static void dancer(GuiGraphicsExtractor g, Map<String, Model.Simple> figures, EmoteStore.Emote emote, long ms, int x, int y, int w, int h) {
		PlayerSkin skin = LocalSkin.current();
		Identifier texture = skin.body().texturePath();
		if (!Compat.MODELS_IN_MENUS) {
			figure(g, texture, x + w / 2 - 16, y + h / 2 - 32, 2);
			return;
		}
		boolean slim = skin.model() == PlayerModelType.SLIM;
		EmoteModel pose = EmoteModel.preview(emote, slim);
		pose.pose(emote, ms);
		Model.Simple model = figures.computeIfAbsent(emote.id + slim, key -> new Model.Simple(pose.root, RenderTypes::entityTranslucent));
		// the 3D picture is placed in the game's own coordinates: it does not follow the menu's scaling
		org.joml.Vector2f a = g.pose().transformPosition(x, y, new org.joml.Vector2f());
		org.joml.Vector2f b = g.pose().transformPosition(x + w, y + h, new org.joml.Vector2f());
		g.pose().pushMatrix();
		g.pose().identity();
		Compat.skin(g, model, texture, (b.y - a.y) / 2.3f, -5f, 0f, -1.0f, Math.round(a.x), Math.round(a.y), Math.round(b.x), Math.round(b.y));
		g.pose().popMatrix();
	}

	/** The figure seen from the front, from the skin picture: 16 x 32 of its pixels, each `s` wide. */
	private static void figure(GuiGraphicsExtractor g, Identifier tex, int x, int y, int s) {
		part(g, tex, x + 4 * s, y, 8, 8, 8, 8, s);
		part(g, tex, x + 4 * s, y, 40, 8, 8, 8, s);
		part(g, tex, x + 4 * s, y + 8 * s, 20, 20, 8, 12, s);
		part(g, tex, x + 4 * s, y + 8 * s, 20, 36, 8, 12, s);
		part(g, tex, x, y + 8 * s, 44, 20, 4, 12, s);
		part(g, tex, x + 12 * s, y + 8 * s, 36, 52, 4, 12, s);
		part(g, tex, x + 4 * s, y + 20 * s, 4, 20, 4, 12, s);
		part(g, tex, x + 8 * s, y + 20 * s, 20, 52, 4, 12, s);
	}

	private static void part(GuiGraphicsExtractor g, Identifier tex, int x, int y, int u, int v, int w, int h, int s) {
		Compat.blit(g, tex, x, y, (float) u, (float) v, w * s, h * s, w, h, 64, 64, 0xFFFFFFFF);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (!closing && (event.button() == InputConstants.MOUSE_BUTTON_LEFT || event.button() == InputConstants.MOUSE_BUTTON_RIGHT)) {
			float n = norm();
			List<EmoteStore.Emote> emotes = offered();
			int count = Math.max(0, Math.min(PER_WHEEL, emotes.size() - page * PER_WHEEL));
			if (in(event.x() / n, event.y() / n, songsX, songsY, SONGS_W, 20)) {
				this.minecraft.setScreenAndShow(new SongsScreen(null));
				return true;
			}
			int at = pointed(event.x() / n, event.y() / n, count);
			EmoteStore.Emote loved = heartAt(event.x() / n, event.y() / n, emotes, count);
			if (loved != null || event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
				if (loved != null || at >= 0) {
					favorite(loved != null ? loved : emotes.get(page * PER_WHEEL + at));
				}
				return true;
			}
			if (at >= 0) {
				EmoteStore.play(emotes.get(page * PER_WHEEL + at).id);
			} else if (at == -1 && !EmoteStore.along(this.minecraft)) {
				EmoteStore.stop();
			}
			onClose();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		// the key that opened the wheel, once more: dance with whoever dances close by, or just leave
		if (!closing && event.key() == InputConstants.getKey(RoolClient.emoteKey.saveString()).getValue()) {
			EmoteStore.along(this.minecraft);
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		page = Math.max(0, Math.min(pages - 1, page - (int) Math.signum(scrollY)));
		return true;
	}

	@Override
	public void onClose() {
		closing = true; // fades out, then leaves
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
