package dev.rool.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Change your name and your skin without leaving the game. A rotating model shows the skin as it will look; the
 * catalogue works like the launcher's Skins page: a card with the whole figure for every skin, click one to wear it.
 * A PNG dropped on this screen is added. Everything fades and slides in.
 */
public final class WardrobeScreen extends Screen {
	private static final int CARD = 0xB0141720;
	private static final int CARD_HOVER = 0xC01B2029;
	private static final int BORDER = 0x33FFFFFF;
	private static final int TEXT = 0xFFEEF1F6;
	private static final int MUTED = 0xFF8B93A3;

	private final Screen parent;
	private final List<float[]> hits = new ArrayList<>();
	private final List<Runnable> actions = new ArrayList<>();
	private final Map<String, Float> anims = new HashMap<>();
	private EditBox nameBox;
	private PlayerSkinWidget preview;
	private List<LocalSkin.Entry> skins = List.of();
	private int scrollRows;
	private float scrollShown;
	private String note = "";
	private long noteUntil;
	private long lastFrame = System.nanoTime();
	private long openedAt = System.nanoTime();
	private float openT;
	private boolean closing;
	private float fade = 1f; // multiplies every colour drawn by hand
	// the layout of the last frame, in the screen's own (scale 2) units
	private int gridX;
	private int gridY;
	private int gridW;
	private int gridH;
	private int cols = 3;
	private boolean previewDrag;

	public WardrobeScreen(Screen parent) {
		super(Component.literal("Wardrobe"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		skins = LocalSkin.list();
		nameBox = new EditBox(this.font, 0, 0, 150, 18, Component.literal("Name"));
		nameBox.setMaxLength(16);
		nameBox.setValue(this.minecraft.getUser().getName());
		nameBox.setFocused(false);
		preview = new PlayerSkinWidget(110, 170, this.minecraft.getEntityModels(), LocalSkin::current);
	}

	private float norm() {
		return 2f / Math.max(1, this.minecraft.getWindow().getGuiScale());
	}

	private static boolean in(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	private static int mix(int from, int to, float t) {
		int a = (int) (((from >>> 24) & 0xFF) * (1 - t) + ((to >>> 24) & 0xFF) * t);
		int r = (int) (((from >> 16) & 0xFF) * (1 - t) + ((to >> 16) & 0xFF) * t);
		int g = (int) (((from >> 8) & 0xFF) * (1 - t) + ((to >> 8) & 0xFF) * t);
		int b = (int) ((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
		return (a << 24) | (r << 16) | (g << 8) | b;
	}

	/** A colour with the current fade applied. */
	private int c(int argb) {
		int a = (int) (((argb >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, fade)));
		return (a << 24) | (argb & 0xFFFFFF);
	}

	private static float easeOut(float t) {
		t = Math.max(0f, Math.min(1f, t));
		return 1f - (1f - t) * (1f - t) * (1f - t);
	}

	private float anim(String key, float target, float dt) {
		float v = anims.getOrDefault(key, target);
		v += (target - v) * Math.min(1f, dt * 14f);
		if (Math.abs(v - target) < 0.002f) {
			v = target;
		}
		anims.put(key, v);
		return v;
	}

	private void hit(int x, int y, int w, int h, Runnable action) {
		hits.add(new float[] {x, y, w, h, actions.size()});
		actions.add(action);
	}

	private void say(String text) {
		note = text;
		noteUntil = System.currentTimeMillis() + 3500;
	}

	private void txt(GuiGraphicsExtractor g, String s, int x, int y, int color, boolean bold) {
		Ui.text(g, this.font, s, x, y, c(color), bold, false);
	}

	private void box(GuiGraphicsExtractor g, float x, float y, float w, float h, float r, int color) {
		Ui.roundRect(g, x, y, w, h, r, c(color));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int rawMx, int rawMy, float partialTick) {
		super.extractRenderState(g, rawMx, rawMy, partialTick);
		long now = System.nanoTime();
		float dt = Math.min(0.05f, (now - lastFrame) / 1_000_000_000f);
		lastFrame = now;
		// the whole window fades and grows in, and fades out faster when it closes
		openT = closing ? Math.max(0f, openT - dt / 0.14f) : Math.min(1f, openT + dt / 0.22f);
		if (closing && openT <= 0f) {
			this.minecraft.setScreenAndShow(parent);
			return;
		}
		float e = easeOut(openT);
		fade = e;
		float age = (now - openedAt) / 1_000_000_000f;
		scrollShown += (scrollRows - scrollShown) * Math.min(1f, dt * 14f);

		hits.clear();
		actions.clear();
		float n = norm();
		int vw = Math.round(this.width / n);
		int vh = Math.round(this.height / n);
		int mx = Math.round(rawMx / n);
		int my = Math.round(rawMy / n);
		int pw = Math.min(520, vw - 16);
		int ph = Math.min(330, vh - 16);
		int px = (vw - pw) / 2;
		int py = (vh - ph) / 2;

		g.pose().pushMatrix();
		g.pose().scale(n, n);
		g.pose().translate(vw / 2f, vh / 2f);
		float k = 0.94f + 0.06f * e;
		g.pose().scale(k, k);
		g.pose().translate(-vw / 2f, -vh / 2f);
		Ui.scaleOverride = 2;
		try {
			Ui.shadow(g, px, py, pw, ph, 8, 8, (int) (70 * e));
			box(g, px, py, pw, ph, 8, 0x40FFFFFF);
			box(g, px + 1, py + 1, pw - 2, ph - 2, 7, 0xF2101319);
			txt(g, "Wardrobe", px + 16, py + 14, TEXT, true);
			txt(g, "Your name and your skin", px + 16, py + 26, MUTED, false);
			txt(g, "x", px + pw - 18, py + 12, MUTED, false);
			hit(px + pw - 24, py + 8, 18, 18, this::onClose);

			// left: the model
			int mxL = px + 16;
			int myT = py + 46;
			box(g, mxL, myT, 130, ph - 92, 6, BORDER);
			box(g, mxL + 1, myT + 1, 128, ph - 94, 5, 0x66090B10);
			if (e > 0.85f) {
				preview.setPosition(mxL + 10, myT + 6);
				preview.setSize(110, ph - 106);
				preview.extractRenderState(g, mx, my, partialTick);
			}
			String turn = "Drag to turn";
			txt(g, turn, mxL + 65 - Ui.width(this.font, turn) / 2, myT + ph - 90, MUTED, false);

			// right: name
			int rx = px + 164;
			int rw = pw - 164 - 16;
			txt(g, "Name", rx, py + 46, MUTED, false);
			nameBox.setPosition(rx, py + 58);
			nameBox.setWidth(rw - 70);
			if (e > 0.85f) {
				nameBox.extractRenderState(g, mx, my, partialTick);
			}
			boolean valid = Identity.valid(nameBox.getValue());
			boolean changed = !nameBox.getValue().equals(this.minecraft.getUser().getName());
			drawButton(g, rx + rw - 62, py + 58, 62, 18, "Save", valid && changed, valid && changed, mx, my, dt, () -> {
				if (Identity.rename(nameBox.getValue())) {
					say("Name changed to " + nameBox.getValue() + ".");
				}
			});
			if (!valid) {
				txt(g, "3-16 letters, numbers or underscores", rx, py + 80, 0xFFE0707A, false);
			}

			// right: the skins, as in the launcher's Skins page
			txt(g, "Skins", rx, py + 94, MUTED, false);
			gridX = rx;
			gridY = py + 106;
			gridW = rw;
			gridH = ph - 106 - 48;
			int gap = 8;
			cols = 4;
			int cw = (gridW - gap * (cols - 1)) / cols;
			int ch = 98;
			int count = skins.size() + 1; // the first card is Default
			int rows = (count + cols - 1) / cols;
			int visibleRows = Math.max(1, (gridH + gap) / (ch + gap));
			scrollRows = Math.max(0, Math.min(scrollRows, Math.max(0, rows - visibleRows)));
			g.enableScissor(gridX - 2, gridY - 4, gridX + gridW + 2, gridY + gridH);
			String current = LocalSkin.chosenFile();
			for (int i = 0; i < count; i++) {
				float rowPos = i / cols - scrollShown;
				if (rowPos < -1 || rowPos > visibleRows + 0.2f) {
					continue;
				}
				boolean none = i == 0;
				LocalSkin.Entry entry = none ? null : skins.get(i - 1);
				float appear = easeOut((age - 0.05f - 0.035f * i) / 0.32f);
				int x = gridX + (i % cols) * (cw + gap);
				int y = gridY + Math.round(rowPos * (ch + gap)) + Math.round((1 - appear) * 10);
				boolean on = none ? current == null || LocalSkin.isBuiltIn(current) : entry.file().toAbsolutePath().toString().equals(current);
				boolean hover = !closing && in(mx, my, x, y, cw, ch) && in(mx, my, gridX, gridY, gridW, gridH);
				float t = anim("c" + i, on ? 1f : (hover ? 0.5f : 0f), dt);
				float lift = anim("l" + i, hover ? 1f : 0f, dt);
				int yy = y - Math.round(lift * 2);
				float saved = fade;
				fade = saved * appear;
				if (on) {
					box(g, x - 1, yy - 1, cw + 2, ch + 2, 7, (Theme.accent() & 0xFFFFFF) | 0x40000000);
				}
				box(g, x, yy, cw, ch, 6, mix(BORDER, Theme.accent(), t));
				box(g, x + 1, yy + 1, cw - 2, ch - 2, 5, mix(CARD, CARD_HOVER, t));
				Identifier tex = none ? defaultTexture() : skinTexture(entry);
				if (tex != null) {
					figure(g, tex, x + cw / 2 - 16, yy + 8, 2);
				}
				String label = none ? "Default" : entry.name();
				while (label.length() > 2 && Ui.widthBold(this.font, label) > cw - 10) {
					label = label.substring(0, label.length() - 1);
				}
				txt(g, label, x + cw / 2 - Ui.widthBold(this.font, label) / 2, yy + ch - 24, on ? TEXT : 0xFFC9CFDA, true);
				String sub = on ? "Wearing" : none ? "Random" : "Wear";
				txt(g, sub, x + cw / 2 - Ui.width(this.font, sub) / 2, yy + ch - 12, on ? Theme.accent() : MUTED, false);
				fade = saved;
				final boolean isNone = none;
				final LocalSkin.Entry pick = entry;
				hit(x, yy, cw, ch, () -> {
					if (isNone) {
						// "Default" puts on one of the plain classic skins, picked at random
						String name = LocalSkin.chooseRandomClassic();
						if (name == null) {
							LocalSkin.choose(null);
							say("The game's own skin is back.");
						} else {
							say("Wearing the default skin " + name + ".");
						}
					} else if (!LocalSkin.choose(pick.file())) {
						say("That skin must be a 64x64 PNG.");
					}
				});
			}
			g.disableScissor();
			if (rows > visibleRows) {
				int trackH = gridH;
				int barH = Math.max(14, trackH * visibleRows / rows);
				int barY = gridY + (int) ((trackH - barH) * scrollShown / Math.max(1, rows - visibleRows));
				box(g, gridX + gridW + 4, barY, 3, barH, 1.5f, 0xFF3A404C);
			}

			// bottom row
			int by = py + ph - 34;
			txt(g, "Arms", rx, by + 5, MUTED, false);
			int ax = rx + 30;
			for (String[] a : new String[][] {{"auto", "Auto"}, {"classic", "Classic"}, {"slim", "Slim"}}) {
				boolean on = LocalSkin.arms().equals(a[0]);
				int w = Ui.width(this.font, a[1]) + 14;
				float t = anim("arm" + a[0], on ? 1f : 0f, dt);
				box(g, ax, by + 1, w, 16, 8, mix(0xFF14171D, Theme.accent(), t));
				txt(g, a[1], ax + 7, by + 5, mix(MUTED, 0xFF06140C, t), false);
				final String value = a[0];
				hit(ax, by + 1, w, 16, () -> LocalSkin.setArms(value));
				ax += w + 4;
			}
			drawButton(g, rx + rw - 120, by, 52, 18, "Folder", true, false, mx, my, dt, LocalSkin::openFolder);
			drawButton(g, rx + rw - 62, by, 62, 18, "Done", true, true, mx, my, dt, this::onClose);
			boolean noting = System.currentTimeMillis() < noteUntil;
			txt(g, noting ? note : "Drop a skin PNG on this window to add it.", px + 16, py + ph - 14, noting ? Theme.accent() : MUTED, false);
		} finally {
			fade = 1f;
			Ui.scaleOverride = 0;
			g.pose().popMatrix();
		}
	}

	/** The texture used for the Default card: the game's own skin, before any choice. */
	private Identifier defaultTexture() {
		var skin = net.minecraft.client.resources.DefaultPlayerSkin.get(this.minecraft.getUser().getProfileId());
		return skin.body().texturePath();
	}

	private Identifier skinTexture(LocalSkin.Entry entry) {
		var t = LocalSkin.thumb(entry);
		return t == null ? null : t.texturePath();
	}

	/** The whole figure seen from the front, drawn from the skin picture: head, body, arms and legs with their second layers. */
	private void figure(GuiGraphicsExtractor g, Identifier tex, int x, int y, int s) {
		int white = c(0xFFFFFFFF);
		part(g, tex, x + 4 * s, y, 8, 8, 8, 8, s, white);
		part(g, tex, x + 4 * s, y, 40, 8, 8, 8, s, white);
		part(g, tex, x + 4 * s, y + 8 * s, 20, 20, 8, 12, s, white);
		part(g, tex, x + 4 * s, y + 8 * s, 20, 36, 8, 12, s, white);
		part(g, tex, x, y + 8 * s, 44, 20, 4, 12, s, white);
		part(g, tex, x, y + 8 * s, 44, 36, 4, 12, s, white);
		part(g, tex, x + 12 * s, y + 8 * s, 36, 52, 4, 12, s, white);
		part(g, tex, x + 12 * s, y + 8 * s, 52, 52, 4, 12, s, white);
		part(g, tex, x + 4 * s, y + 20 * s, 4, 20, 4, 12, s, white);
		part(g, tex, x + 4 * s, y + 20 * s, 4, 36, 4, 12, s, white);
		part(g, tex, x + 8 * s, y + 20 * s, 20, 52, 4, 12, s, white);
		part(g, tex, x + 8 * s, y + 20 * s, 4, 52, 4, 12, s, white);
	}

	private void part(GuiGraphicsExtractor g, Identifier tex, int x, int y, int u, int v, int w, int h, int s, int color) {
		Compat.blit(g, tex, x, y, (float) u, (float) v, w * s, h * s, w, h, 64, 64, color);
	}

	private void drawButton(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean enabled, boolean primary, int mx, int my, float dt, Runnable action) {
		float t = anim("b:" + label, enabled && !closing && in(mx, my, x, y, w, h) ? 1f : 0f, dt);
		if (primary && enabled) {
			box(g, x, y, w, h, 5, mix(Theme.dim(0.78f), Theme.accent(), t));
			txt(g, label, x + w / 2 - Ui.widthBold(this.font, label) / 2, y + 5, 0xFFFFFFFF, true);
		} else {
			box(g, x, y, w, h, 5, mix(BORDER, Theme.accent(), t * 0.7f));
			box(g, x + 1, y + 1, w - 2, h - 2, 4, mix(CARD, CARD_HOVER, t));
			txt(g, label, x + w / 2 - Ui.width(this.font, label) / 2, y + 5, enabled ? mix(MUTED, TEXT, t) : 0xFF4B5160, false);
		}
		if (enabled) {
			hit(x, y, w, h, action);
		}
	}

	/* -------------------------------------------------------------------- input */

	private MouseButtonEvent virt(MouseButtonEvent e) {
		float n = norm();
		return new MouseButtonEvent(e.x() / n, e.y() / n, new MouseButtonInfo(e.button(), e.modifiers()));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (closing) {
			return true;
		}
		MouseButtonEvent v = virt(event);
		if (v.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (int i = hits.size() - 1; i >= 0; i--) {
				float[] h = hits.get(i);
				if (in(v.x(), v.y(), (int) h[0], (int) h[1], (int) h[2], (int) h[3])) {
					nameBox.setFocused(false);
					actions.get((int) h[4]).run();
					return true;
				}
			}
			if (nameBox.isMouseOver(v.x(), v.y())) {
				nameBox.setFocused(true);
				return nameBox.mouseClicked(v, doubleClick);
			}
			if (preview != null && preview.isMouseOver(v.x(), v.y())) {
				previewDrag = true;
				return preview.mouseClicked(v, doubleClick);
			}
			nameBox.setFocused(false);
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (previewDrag) {
			float n = norm();
			return preview.mouseDragged(virt(event), dragX / n, dragY / n);
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (previewDrag) {
			previewDrag = false;
			return preview.mouseReleased(virt(event));
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		float n = norm();
		if (in(mouseX / n, mouseY / n, gridX, gridY, gridW, gridH)) {
			scrollRows = Math.max(0, scrollRows - (int) Math.signum(scrollY));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (nameBox != null && nameBox.isFocused()) {
			if (event.key() == InputConstants.KEY_RETURN && Identity.valid(nameBox.getValue()) && Identity.rename(nameBox.getValue())) {
				say("Name changed to " + nameBox.getValue() + ".");
				return true;
			}
			if (event.key() != InputConstants.KEY_ESCAPE && nameBox.keyPressed(event)) {
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (nameBox != null && nameBox.isFocused() && nameBox.charTyped(event)) {
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public void onFilesDrop(List<Path> files) {
		for (Path p : files) {
			if (p.toString().toLowerCase().endsWith(".png")) {
				if (LocalSkin.add(p)) {
					skins = LocalSkin.list();
					say("Skin added and worn.");
				} else {
					say("That skin must be a 64x64 PNG.");
				}
				return;
			}
		}
	}

	@Override
	public void onClose() {
		closing = true; // the window fades out, then hands back
	}
}
