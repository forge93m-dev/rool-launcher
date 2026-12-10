package dev.rool.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.Item;

import java.util.List;

/** A feature drawn on the in-game HUD that the player can drag around in the HUD editor. */
public abstract class HudFeature extends Feature {
	/** Where an element sits until the player moves it. */
	public enum Anchor {
		TOP_LEFT,
		TOP_RIGHT,
		BOTTOM_LEFT,
		BOTTOM_RIGHT,
		MID_LEFT,
		MID_RIGHT,
		TOP_CENTER
	}

	/** What a HUD element needs to draw itself. `preview` is true in the editor or when no world is loaded. */
	public record Context(Minecraft mc, Font font, boolean preview) {}

	private final boolean defaultOn;
	private final Anchor anchor;
	private final int offsetX;
	private final int offsetY;

	protected HudFeature(String id, String name, String description, Item icon, boolean defaultOn, Anchor anchor, int offsetX, int offsetY) {
		super(id, name, description, Category.HUD, icon);
		this.defaultOn = defaultOn;
		this.anchor = anchor;
		this.offsetX = offsetX;
		this.offsetY = offsetY;
	}

	public abstract int width(Context ctx);

	public abstract int height(Context ctx);

	/** Draws the element with its top-left corner at (x, y). */
	public abstract void draw(GuiGraphicsExtractor g, int x, int y, Context ctx);

	@Override
	public boolean enabled() {
		return RoolClient.config.isEnabled(id, defaultOn);
	}

	@Override
	public void setEnabled(boolean on) {
		RoolClient.config.setEnabled(id, on);
	}

	@Override
	public List<Setting> settings() {
		return List.of(
			Setting.toggle("Background", this::background, v -> RoolClient.config.setFlag(id + ".bg", v)),
			Setting.color("Background color", () -> RoolClient.config.color(id + ".bgcolor", 0x33000000), v -> RoolClient.config.setColor(id + ".bgcolor", v)));
	}

	protected boolean background() {
		return RoolClient.config.flag(id + ".bg", true);
	}

	public void resetPosition() {
		RoolClient.config.hudPos.remove(id);
		RoolClient.config.hudScale.remove(id);
	}

	/** The size the player chose (1 is normal). */
	public float scale() {
		return RoolClient.config.scale(id);
	}

	public void setScale(float s) {
		RoolClient.config.setScale(id, Math.max(0.5f, Math.min(3f, Math.round(s * 20) / 20f)));
	}

	/** Width and height after scaling, in whole GUI pixels. */
	/** 2 divided by the real GUI scale, so an element looks the same size at every scale. */
	public static float norm() {
		return 2f / Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
	}

	public int[] scaledSize(Context ctx) {
		float s = scale() * norm();
		return new int[] {Math.round(width(ctx) * s), Math.round(height(ctx) * s)};
	}

	/** Where the scaled element sits on screen: {x, y}. */
	public int[] placeScaled(Context ctx, int guiWidth, int guiHeight) {
		int[] size = scaledSize(ctx);
		return place(size[0], size[1], guiWidth, guiHeight);
	}

	/** Draws the element at its saved position and size. */
	public void drawScaled(GuiGraphicsExtractor g, Context ctx, int guiWidth, int guiHeight) {
		int[] p = placeScaled(ctx, guiWidth, guiHeight);
		float s = scale() * norm();
		g.pose().pushMatrix();
		Ui.scaleOverride = 2;
		try {
			g.pose().translate(p[0], p[1]);
			g.pose().scale(s, s);
			draw(g, 0, 0, ctx);
		} finally {
			Ui.scaleOverride = 0;
			g.pose().popMatrix();
		}
	}

	/** Pixel position of the top-left corner for the current screen size. */
	public int[] place(int width, int height, int guiWidth, int guiHeight) {
		double[] p = RoolClient.config.hudPos.get(id);
		if (p != null && p.length == 2) {
			return new int[] {(int) Math.round(p[0] * Math.max(0, guiWidth - width)), (int) Math.round(p[1] * Math.max(0, guiHeight - height))};
		}
		int x = switch (anchor) {
			case TOP_LEFT, BOTTOM_LEFT, MID_LEFT -> offsetX;
			case TOP_CENTER -> (guiWidth - width) / 2 + offsetX;
			default -> guiWidth - width - offsetX;
		};
		int y = switch (anchor) {
			case TOP_LEFT, TOP_RIGHT, TOP_CENTER -> offsetY;
			case BOTTOM_LEFT, BOTTOM_RIGHT -> guiHeight - height - offsetY;
			default -> (guiHeight - height) / 2 + offsetY;
		};
		return new int[] {Math.max(0, x), Math.max(0, y)};
	}

	protected void box(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		if (background()) {
			Ui.roundRect(g, x, y, w, h, 3, RoolClient.config.color(id + ".bgcolor", 0x33000000)); // black, 80% transparent unless changed
		}
	}
}
