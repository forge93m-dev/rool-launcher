package dev.rool.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * The player and the cosmetics in menus. One player is alive: it can be turned, walks and dances. Everything else is a
 * finished picture (see Painter), so a page full of outfits costs no frames.
 */
public final class CosmeticPreview {
	/** What the living player does. */
	enum Move { STAND, WALK, SNEAK, DANCE }

	private static final float BEHIND = (float) Math.PI;

	static Move move = Move.STAND;
	/** How far it is turned (radians) and how much is shown, both gliding to where they should be. */
	private static float yaw;
	private static float yawTo;
	private static float zoom = 1f;
	private static float zoomTo = 1f;
	private static float headYaw;
	private static float headPitch;
	private static Stance shown;
	private static Stance from;
	private static Move moveBefore;
	private static long changedAt;
	private static boolean groundBefore;
	private static long drawnAt;
	private static long danceAt;

	private CosmeticPreview() {}

	private static float seconds() {
		return (System.nanoTime() / 1_000_000L) / 1000f;
	}

	/** The picture of the player's own skin. */
	public static Identifier skinTexture() {
		PlayerSkin skin = LocalSkin.current();
		ClientAsset.Texture bodyTexture = skin.body();
		return bodyTexture.texturePath();
	}

	private static boolean slim() {
		PlayerSkin skin = LocalSkin.current();
		return skin.model() == PlayerModelType.SLIM;
	}

	/** What the player wears, with these items tried on (slot -> id). */
	static List<String> wearing(Map<String, String> tried) {
		String name = Minecraft.getInstance().getUser().getName();
		List<String> ids = new ArrayList<>();
		for (String slot : CapeStore.SLOTS) {
			// a cape and wings are in each other's way: while one is tried on the other is left out
			boolean hidden = slot.equals("cape") && tried.containsKey("wings") || slot.equals("wings") && tried.containsKey("cape") && !tried.containsKey("wings");
			String id = tried.containsKey(slot) ? tried.get(slot) : hidden ? null : CapeStore.wornBy(name, slot);
			if (id != null) {
				ids.add(id);
			}
		}
		return ids;
	}

	/* ------------------------------------------------------------- the living one */

	/** The dance the DANCE button shows, or null while there is none. */
	static EmoteStore.Emote dance() {
		EmoteStore.Emote any = null;
		for (EmoteStore.Emote e : EmoteStore.emotes()) {
			if (e.id.equals("california")) {
				return e;
			}
			if (any == null && e.loop >= 0 && e.partner == null && !e.id.equals("sit") && !e.id.equals("lie")) {
				any = e;
			}
		}
		return any;
	}

	/** Turns the player so that things of this kind are seen. */
	static void face(String type) {
		yawTo = "wings".equals(type) || "cape".equals(type) ? BEHIND - 0.55f : 0f;
		// the short way round
		yaw = yawTo + (float) Math.IEEEremainder(yaw - yawTo, 2 * Math.PI);
		zoomTo = 1f;
	}

	static boolean close() {
		return zoom < 0.97f;
	}

	static float turned() {
		return yawTo;
	}

	static void turn(float to) {
		yawTo = to;
	}

	static void zoom(float notches) {
		zoomTo = Math.max(0.42f, Math.min(1.15f, zoomTo * (float) Math.pow(0.88, notches)));
	}

	/**
	 * The player in what they wear, with some things tried on. The box is in the game's coordinates; `view` is how it looks
	 * unturned and not enlarged; lookX and lookY are where the mouse is, seen from the head (in heights of the box).
	 */
	static void live(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, Painter.View view, Map<String, String> tried, boolean ground, float lookX, float lookY, float menuScale, float pixels) {
		Dressed dressed = Dressed.of(skinTexture(), slim(), wearing(tried), ground);
		if (dressed == null) {
			return;
		}
		long now = System.nanoTime();
		float dt = Math.min(0.1f, (now - drawnAt) / 1e9f);
		if (!ground) { // the Profile page: just the player, from the front
			yawTo = 0f;
			zoomTo = 1f;
		}
		if (now - drawnAt > 500_000_000L || ground != groundBefore) { // the page has just been opened
			groundBefore = ground;
			yaw = yawTo;
			zoom = zoomTo = 1f;
			shown = null;
		}
		drawnAt = now;
		yaw += (yawTo - yaw) * (1f - (float) Math.exp(-dt * 9f));
		zoom += (zoomTo - zoom) * (1f - (float) Math.exp(-dt * 8f));

		Move move = ground ? CosmeticPreview.move : Move.STAND;
		EmoteStore.Emote emote = move == Move.DANCE ? dance() : null;
		if (move != moveBefore) {
			moveBefore = move;
			from = shown;
			changedAt = now;
			danceAt = now;
		}
		float t = seconds();
		Stance s = emote != null ? Stance.dance(emote, (now - danceAt) / 1_000_000L % Math.max(1, emote.length()))
			: move == Move.WALK || move == Move.SNEAK ? Stance.walk(t, move == Move.SNEAK) : Stance.stand(t);
		boolean front = Math.cos(yaw + view.yaw()) > 0.2;
		float ease = 1f - (float) Math.exp(-dt * 6f);
		headYaw += ((emote == null && front ? Math.max(-0.45f, Math.min(0.45f, (float) Math.atan2(lookX, 0.75))) : 0f) - headYaw) * ease;
		headPitch += ((emote == null && front ? Math.max(-0.3f, Math.min(0.25f, (float) Math.atan2(lookY, 0.9))) : 0f) - headPitch) * ease;
		s.look(-headYaw, headPitch);
		float k = Math.min(1f, (now - changedAt) / 1e9f / 0.35f);
		shown = s = s.after(from, k * k * (3 - 2 * k));

		// coming closer, the view also rises towards the chest
		float half = view.half() * zoom;
		float middle = view.middle() + (1f - Math.min(1f, zoom)) * 14f;
		if (!Compat.MODELS_IN_MENUS) {
			dressed.pose(s, t, 0f);
			// half as fine as the screen: it is painted anew all the time
			int w = Math.round((x1 - x0) * pixels / 2f);
			int h = Math.round((y1 - y0) * pixels / 2f);
			Identifier picture = Painter.moving(w, h, new Painter.View(middle, half, yaw + view.yaw()), dressed::shape);
			if (picture != null) {
				// the last picture may still be of a narrower box
				int wide = Math.round((y1 - y0) * Painter.movingShape());
				Compat.blit(g, picture, (x0 + x1 - wide) / 2, y0, 0f, 0f, wide, y1 - y0, 1, 1, 1, 1, 0xFFFFFFFF);
			}
			return;
		}
		// Where the game puts height 0 of a model in the box: on some versions it stands on the bottom, on others it is centred.
		float pivot = -1.28f;
		float centre = Compat.SKIN_FOLLOWS_POSE ? (pivot + 1.501f) * 16f : 25.6f - half;
		dressed.pose(s, t, centre - (24f - middle));
		Compat.skin(g, dressed.model(), dressed.texture(), (y1 - y0) * 8f / half * menuScale, -7.4f, (float) Math.toDegrees(yaw + view.yaw()), pivot, x0, y0, x1, y1);
	}

	/* ------------------------------------------------------------- pictures */

	private static final Painter.View WHOLE = new Painter.View(18f, 21f, 0.25f);

	private static Painter.View close(String type) {
		return switch (type) {
			case "hat" -> new Painter.View(30.5f, 8.8f, 0.35f);
			case "face" -> new Painter.View(28f, 6.8f, 0.35f);
			case "body" -> new Painter.View(16f, 12.5f, 0.35f);
			case "hands" -> new Painter.View(14.5f, 11f, 0.6f);
			case "wings" -> new Painter.View(17f, 17f, BEHIND - 0.25f);
			case "cape" -> new Painter.View(15.5f, 11.5f, BEHIND - 0.3f);
			case "feet" -> new Painter.View(4.6f, 7.6f, 0.55f);
			default -> new Painter.View(21f, 16f, 0.25f);
		};
	}

	/** One item on a plain grey dummy, seen from close by; null while it is being painted. The size is in real pixels. */
	static Identifier item(String type, String id, int w, int h) {
		return Painter.still("item:" + id, w, h, close(type), () -> CapeStore.pixels(id) == null ? null : Dressed.shape(null, false, List.of(id)));
	}

	/** The player's own figure in exactly these things; null while it is being painted. */
	static Identifier outfit(List<String> ids, int w, int h, Painter.View view) {
		Identifier skin = skinTexture();
		Painter.View v = view == null ? WHOLE : view;
		for (String id : ids) {
			if (CapeStore.pixels(id) == null) {
				return null; // still on its way from the server
			}
		}
		return Painter.still("outfit:" + skin + slim() + v.yaw() + ids, w, h, v, () -> Dressed.shape(skin, slim(), ids));
	}
}
