package dev.rool.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Arrange the HUD: drag an element to move it, drag a corner to resize it, and it snaps to the screen
 * edges, the middle lines and other elements. Right-click opens that element's settings; R resets the
 * one under the mouse. Everything saves as you go.
 */
public class RoolHudEditorScreen extends Screen {
	private static final float SNAP = 4f; // how close counts as "on the line"
	private static final float HANDLE = 5f;
	private static final float REACH = 5f; // how near a corner counts as grabbing its handle
	private static final int TEXT = 0xFFEEF1F6;
	private static final int MUTED = 0xFF8B93A3;
	private static final String[] HINTS = {
		"Drag to move  ·  drag a corner to resize  ·  right-click for settings",
		"R resets the element under the mouse  ·  hold Shift to skip snapping"
	};

	private record Rect(int x, int y, int w, int h) {
		boolean contains(double px, double py, double margin) {
			return px >= x - margin && px < x + w + margin && py >= y - margin && py < y + h + margin;
		}

		int right() {
			return x + w;
		}

		int bottom() {
			return y + h;
		}
	}

	private record Button(int x, int y, int w, int h, Runnable action) {
		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	private final Screen parent;
	private final List<Button> buttons = new ArrayList<>();
	private final Map<String, Float> anims = new HashMap<>();
	private long lastFrame = System.nanoTime();
	private float openT;
	private float openE;
	private boolean closing;
	private float toolbarFade = 1f;

	private HudFeature dragging;
	private boolean resizing;
	private float grabX;
	private float grabY;
	private float anchorX; // while resizing: the corner opposite the handle stays put
	private float anchorY;
	private boolean fromLeft;
	private boolean fromTop;
	private Float guideX;
	private Float guideY;
	private double mouseX;
	private double mouseY;

	public RoolHudEditorScreen(Screen parent) {
		super(Component.literal("HUD Editor"));
		this.parent = parent;
	}

	/* ------------------------------------------------------------ helpers */

	private float anim(String key, float target, float dt, float speed) {
		float v = anims.getOrDefault(key, target);
		v += (target - v) * Math.min(1f, dt * speed);
		if (Math.abs(v - target) < 0.002f) {
			v = target;
		}
		anims.put(key, v);
		return v;
	}

	private int fade(int argb) {
		return MenuSkin.fade(argb, openE);
	}

	private HudFeature.Context ctx() {
		return new HudFeature.Context(this.minecraft, this.font, true);
	}

	private List<HudFeature> elements() {
		List<HudFeature> list = new ArrayList<>();
		for (HudFeature f : Features.hud()) {
			if (f.enabled()) {
				list.add(f);
			}
		}
		return list;
	}

	private Rect rect(HudFeature f, HudFeature.Context c) {
		int[] size = f.scaledSize(c);
		int[] p = f.place(size[0], size[1], this.width, this.height);
		return new Rect(p[0], p[1], size[0], size[1]);
	}

	/** The topmost element under a point; later elements are drawn on top. */
	private HudFeature elementAt(double x, double y) {
		HudFeature.Context c = ctx();
		List<HudFeature> list = elements();
		for (int i = list.size() - 1; i >= 0; i--) {
			if (rect(list.get(i), c).contains(x, y, REACH)) {
				return list.get(i);
			}
		}
		return null;
	}

	private void centered(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
		Ui.text(g, this.font, s, cx - Ui.width(this.font, s) / 2, y, color, false, true);
	}

	/* ------------------------------------------------------------ drawing */

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
		g.fill(0, 0, this.width, this.height, (int) (0x59 * openE) << 24); // light tint, the game stays visible
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
		long now = System.nanoTime();
		float dt = Math.min(0.05f, (now - lastFrame) / 1_000_000_000f);
		lastFrame = now;
		if (!RoolClient.config.flag("menus.anim", true)) {
			openT = closing ? 0f : 1f;
		} else if (closing) {
			openT = Math.max(0f, openT - dt / 0.16f);
		} else {
			openT = Math.min(1f, openT + dt / 0.2f);
		}
		if (closing && openT <= 0f) {
			RoolClient.config.save();
			this.minecraft.setScreenAndShow(this.parent);
			return;
		}
		openE = 1f - (float) Math.pow(1f - openT, 3);
		mouseX = mx;
		mouseY = my;

		super.extractRenderState(g, mx, my, partialTick);
		HudManager.nextFrame();
		buttons.clear();

		HudFeature.Context c = ctx();
		List<HudFeature> list = elements();
		// The elements themselves always draw at full strength; only the editor's own chrome fades.
		for (HudFeature f : list) {
			f.drawScaled(g, c, this.width, this.height);
		}
		HudFeature hovered = dragging != null ? dragging : elementAt(mx, my);
		drawGuides(g);
		for (HudFeature f : list) {
			drawOutline(g, f, c, f == hovered, mx, my, dt);
		}
		if (list.isEmpty()) {
			centered(g, "No HUD elements are turned on yet.", this.width / 2, this.height / 2 - 8, fade(TEXT));
			centered(g, "Open the Rool menu and switch some on.", this.width / 2, this.height / 2 + 5, fade(MUTED));
		}
		drawToolbar(g, mx, my, dt);
	}

	private void drawOutline(GuiGraphicsExtractor g, HudFeature f, HudFeature.Context c, boolean hovered, int mx, int my, float dt) {
		Rect r = rect(f, c);
		float t = anim("el:" + f.id, hovered ? 1f : 0f, dt, 14f);
		int line = fade(MenuSkin.mix(0x59FFFFFF, Theme.accent(), t));
		if (t > 0.01f) {
			Ui.roundRect(g, r.x - 2, r.y - 2, r.w + 4, r.h + 4, 3, MenuSkin.fade(Theme.accent(), 0.1f * t * openE));
		}
		outline(g, r.x - 2, r.y - 2, r.w + 4, r.h + 4, line);
		if (t <= 0.01f) {
			return;
		}
		// Corner handles; the one under the mouse grows a little.
		for (int corner = 0; corner < 4; corner++) {
			float cx = (corner % 2 == 0) ? r.x - 2 : r.right() + 2;
			float cy = (corner < 2) ? r.y - 2 : r.bottom() + 2;
			boolean over = Math.abs(mx - cx) <= REACH && Math.abs(my - cy) <= REACH;
			float size = over || (resizing && dragging == f) ? HANDLE + 2 : HANDLE;
			Ui.roundRect(g, cx - size / 2, cy - size / 2, size, size, 1.5f, MenuSkin.fade(Theme.accent(), t * openE));
			Ui.roundRect(g, cx - size / 2 + 1, cy - size / 2 + 1, size - 2, size - 2, 1f, MenuSkin.fade(0xFFFFFFFF, t * openE));
		}
		// Name tag above the element, or below when there is no room.
		float s = f.scale();
		String label = f.name + (Math.abs(s - 1f) > 0.001f ? String.format("  %.2fx", s) : "");
		int tw = Ui.width(this.font, label) + 12;
		int tx = Math.max(2, Math.min(this.width - tw - 2, r.x + r.w / 2 - tw / 2));
		int ty = r.y - 24 >= 2 ? r.y - 24 : r.bottom() + 8;
		Ui.roundRect(g, tx, ty, tw, 14, 4, MenuSkin.fade(0xF20D1016, t * openE));
		Ui.text(g, this.font, label, tx + 6, ty + 3, MenuSkin.fade(TEXT, t * openE), false, false);
	}

	private void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		Ui.roundRect(g, x, y, w, 1, 0, color);
		Ui.roundRect(g, x, y + h - 1, w, 1, 0, color);
		Ui.roundRect(g, x, y + 1, 1, h - 2, 0, color);
		Ui.roundRect(g, x + w - 1, y + 1, 1, h - 2, 0, color);
	}

	private void drawGuides(GuiGraphicsExtractor g) {
		if (dragging == null) {
			return;
		}
		int color = MenuSkin.fade(Theme.accent(), 0.9f);
		if (guideX != null) {
			Ui.roundRect(g, Math.max(0, Math.min(this.width - 1, guideX - 0.5f)), 0, 1, this.height, 0, color);
		}
		if (guideY != null) {
			Ui.roundRect(g, 0, Math.max(0, Math.min(this.height - 1, guideY - 0.5f)), this.width, 1, 0, color);
		}
	}

	private void drawToolbar(GuiGraphicsExtractor g, int mx, int my, float dt) {
		// The toolbar steps aside while dragging so it never gets in the way.
		toolbarFade += ((dragging != null ? 0.2f : 1f) - toolbarFade) * Math.min(1f, dt * 10f);
		float a = toolbarFade * openE;
		int bh = 18;
		int resetW = Ui.width(this.font, "Reset all") + 22;
		int doneW = Ui.width(this.font, "Done") + 26;
		int gap = 6;
		int barW = resetW + doneW + gap + 10;
		int barX = (this.width - barW) / 2;
		int barY = 8;
		Ui.roundRect(g, barX, barY, barW, bh + 10, 8, MenuSkin.fade(0xE60D1016, a));
		drawButton(g, "reset", "Reset all", barX + 5, barY + 5, resetW, bh, false, mx, my, dt, a, this::resetAll);
		drawButton(g, "done", "Done", barX + 5 + resetW + gap, barY + 5, doneW, bh, true, mx, my, dt, a, this::onClose);
		int hy = this.height - 58; // above the hotbar, away from the elements at the top
		for (String line : HINTS) {
			if (Ui.width(this.font, line) < this.width - 16) {
				centered(g, line, this.width / 2, hy, MenuSkin.fade(MUTED, a));
			}
			hy += 11;
		}
	}

	private void drawButton(GuiGraphicsExtractor g, String key, String label, int x, int y, int w, int h, boolean primary, int mx, int my, float dt, float a, Runnable action) {
		boolean over = dragging == null && mx >= x && mx < x + w && my >= y && my < y + h;
		float t = anim("btn:" + key, over ? 1f : 0f, dt, 14f);
		int fill = primary ? MenuSkin.mix(Theme.dim(0.78f), Theme.accent(), t) : MenuSkin.mix(0xFF1B2029, 0xFF262C37, t);
		Ui.roundRect(g, x, y, w, h, 4, MenuSkin.fade(fill, a));
		centered(g, label, x + w / 2, y + (h - 9) / 2 + 1, MenuSkin.fade(primary ? 0xFFFFFFFF : MenuSkin.mix(MUTED, TEXT, t), a));
		buttons.add(new Button(x, y, w, h, action));
	}

	/* -------------------------------------------------------------- input */

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (closing) {
			return true;
		}
		double mx = event.x();
		double my = event.y();
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (Button b : buttons) {
				if (b.contains(mx, my)) {
					this.minecraft.getSoundManager().play(Compat.click());
					b.action.run();
					return true;
				}
			}
		}
		HudFeature f = elementAt(mx, my);
		if (f == null) {
			return super.mouseClicked(event, doubleClick);
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			// Straight to this element's settings; closing that menu comes back here.
			RoolMenuScreen menu = new RoolMenuScreen(this);
			menu.showFeature(f);
			this.minecraft.setScreenAndShow(menu);
			return true;
		}
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return false;
		}
		Rect r = rect(f, ctx());
		dragging = f;
		resizing = false;
		int[][] corners = {{r.x, r.y}, {r.right(), r.y}, {r.x, r.bottom()}, {r.right(), r.bottom()}};
		for (int[] corner : corners) {
			if (Math.abs(mx - corner[0]) <= REACH + 2 && Math.abs(my - corner[1]) <= REACH + 2) {
				resizing = true;
				fromLeft = corner[0] == r.x;
				fromTop = corner[1] == r.y;
				anchorX = fromLeft ? r.right() : r.x;
				anchorY = fromTop ? r.bottom() : r.y;
				break;
			}
		}
		grabX = (float) mx - r.x;
		grabY = (float) my - r.y;
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (dragging == null) {
			return super.mouseDragged(event, dragX, dragY);
		}
		if (resizing) {
			resize((float) event.x(), (float) event.y());
		} else {
			move((float) event.x(), (float) event.y());
		}
		return true;
	}

	private void savePosition(HudFeature f, float left, float top, int w, int h) {
		double fx = this.width - w > 0 ? left / (double) (this.width - w) : 0;
		double fy = this.height - h > 0 ? top / (double) (this.height - h) : 0;
		RoolClient.config.setPos(f.id, fx, fy);
	}

	private void move(float mx, float my) {
		int[] size = dragging.scaledSize(ctx());
		float left = Math.max(0, Math.min(Math.max(0, this.width - size[0]), mx - grabX));
		float top = Math.max(0, Math.min(Math.max(0, this.height - size[1]), my - grabY));
		guideX = null;
		guideY = null;
		if (!this.minecraft.hasShiftDown()) {
			left = snap(left, size[0], true);
			top = snap(top, size[1], false);
		}
		savePosition(dragging, left, top, size[0], size[1]);
	}

	/** Scales around the opposite corner, keeping the proportions. */
	private void resize(float mx, float my) {
		HudFeature.Context c = ctx();
		float bw = Math.max(1, dragging.width(c));
		float bh = Math.max(1, dragging.height(c));
		dragging.setScale(Math.max(Math.abs(mx - anchorX) / bw, Math.abs(my - anchorY) / bh) / HudFeature.norm());
		int[] size = dragging.scaledSize(c);
		float left = fromLeft ? anchorX - size[0] : anchorX;
		float top = fromTop ? anchorY - size[1] : anchorY;
		savePosition(dragging, left, top, size[0], size[1]);
	}

	/**
	 * Snaps a box's start, middle or end to the screen edges, the screen's middle line, or any other
	 * element's edges and middle, whichever is nearest within SNAP. The line it snapped to is remembered
	 * so it can be drawn as a guide.
	 */
	private float snap(float start, float size, boolean horizontal) {
		float screen = horizontal ? this.width : this.height;
		List<Float> targets = new ArrayList<>(List.of(0f, screen / 2, screen));
		HudFeature.Context c = ctx();
		for (HudFeature other : elements()) {
			if (other == dragging) {
				continue;
			}
			Rect r = rect(other, c);
			if (horizontal) {
				targets.addAll(List.of((float) r.x, r.x + r.w / 2f, (float) r.right()));
			} else {
				targets.addAll(List.of((float) r.y, r.y + r.h / 2f, (float) r.bottom()));
			}
		}
		float[] offsets = {0, size / 2, size};
		float best = SNAP;
		Float snapped = null;
		Float guide = null;
		for (float offset : offsets) {
			for (float target : targets) {
				float d = Math.abs(start + offset - target);
				if (d < best) {
					best = d;
					snapped = target - offset;
					guide = target;
				}
			}
		}
		if (horizontal) {
			guideX = guide;
		} else {
			guideY = guide;
		}
		return snapped != null ? snapped : start;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging != null) {
			dragging = null;
			resizing = false;
			guideX = null;
			guideY = null;
			RoolClient.config.save();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (closing) {
			return true;
		}
		if (event.key() == InputConstants.KEY_R && dragging == null) {
			HudFeature f = elementAt(mouseX, mouseY);
			if (f != null) {
				f.resetPosition();
				RoolClient.config.save();
				return true;
			}
		}
		return super.keyPressed(event);
	}

	private void resetAll() {
		for (HudFeature f : Features.hud()) {
			f.resetPosition();
		}
		RoolClient.config.save();
	}

	@Override
	public void added() {
		// Back from an element's settings: fade in again.
		closing = false;
		openT = 0f;
	}

	@Override
	public void onClose() {
		if (!closing) {
			closing = true;
			dragging = null;
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
