package dev.rool.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/**
 * The player together with everything they wear as one model with one picture, for the menus. Separate models drawn over
 * each other in a menu do not know which of them is in front, so a coat would cover the arm before it. It hangs on the bones
 * of an emote, so it can walk and dance there.
 */
final class Dressed {
	private static final int WIDTH = 256;
	private static final int KEEP = 20;
	/** The boxes of a player, each with its outer layer: {from, size, place in the skin, how much larger}. */
	private static final float[][] WIDE = boxes(4), SLIM = boxes(3);

	/** The cubes of one model that follow one bone. For a cape there is one for each frame. */
	private record Piece(String id, ModelPart part, int frame) {}

	private static final Map<String, Dressed> READY = new LinkedHashMap<>(16, 0.75f, true);
	private static Identifier skinId;
	private static CapeStore.Pixels skinPixels;

	private final List<Piece> pieces = new ArrayList<>();
	private final List<Object[]> images = new ArrayList<>(); // {Pixels, x, y, columns used, rows used}
	private int shelfX;
	private int shelfY;
	private int shelfH;
	private int height;
	private int[] atlas;
	private Identifier texture;
	private final Map<Integer, Map<String, ModelPart>> onBone = new java.util.TreeMap<>();
	private final Map<Integer, ModelPart> bones = new java.util.HashMap<>();
	private ModelPart root;
	private Model.Simple model;
	/** Bones of our own after those of an emote: a pet has its own ways, and the ground stays where it is. */
	private static final int PET = EmoteStore.PARTS, GROUND = PET + 1;

	private Dressed() {}

	/** {from, size, place in the skin, how much larger, the bone, the first row of the limb's picture}; the last only for half a limb. */
	private static float[][] boxes(int arm) {
		List<float[]> all = new ArrayList<>(List.of(
			new float[] {-4, 0, -4, 8, 8, 8, 0, 0, 0, 0}, new float[] {-4, 0, -4, 8, 8, 8, 32, 0, 0.5f, 0},
			new float[] {-4, -12, -2, 8, 12, 4, 16, 16, 0, 1}, new float[] {-4, -12, -2, 8, 12, 4, 16, 32, 0.25f, 1}));
		for (int half = 0; half < 2; half++) {
			// the lower half is a hair thinner: where the two meet at a bent joint they must not flicker
			float g = half == 0 ? 0f : -0.02f;
			int y = half == 0 ? -6 : -12;
			int row = half * 6;
			all.add(new float[] {4, y, -2, arm, 6, 4, 40, 16, g, 2 + half, row});
			all.add(new float[] {4, y, -2, arm, 6, 4, 40, 32, 0.25f + g, 2 + half, row});
			all.add(new float[] {-4 - arm, y, -2, arm, 6, 4, 32, 48, g, 4 + half, row});
			all.add(new float[] {-4 - arm, y, -2, arm, 6, 4, 48, 48, 0.25f + g, 4 + half, row});
			all.add(new float[] {0, y - 12, -2, 4, 6, 4, 0, 16, g, 6 + half, row});
			all.add(new float[] {0, y - 12, -2, 4, 6, 4, 0, 32, 0.25f + g, 6 + half, row});
			all.add(new float[] {-4, y - 12, -2, 4, 6, 4, 16, 48, g, 8 + half, row});
			all.add(new float[] {-4, y - 12, -2, 4, 6, 4, 0, 48, 0.25f + g, 8 + half, row});
		}
		return all.toArray(new float[0][]);
	}

	/** This skin with these items on, on a block or not; null when the skin's picture cannot be read. */
	static Dressed of(Identifier skin, boolean slim, List<String> ids, boolean ground) {
		CapeStore.Pixels body = null;
		if (skin != null) {
			body = skin(skin);
			if (body == null) {
				return null;
			}
		}
		StringBuilder key = new StringBuilder(skin + ":" + slim + ":" + ground);
		List<String> worn = new ArrayList<>();
		for (String id : ids) {
			if (CapeStore.pixels(id) != null) {
				worn.add(id);
				key.append(':').append(id);
			}
		}
		Dressed d = READY.get(key.toString());
		if (d == null) {
			d = new Dressed();
			d.make(body, slim, worn, ground);
			READY.put(key.toString(), d);
			if (READY.size() > KEEP) {
				var oldest = READY.entrySet().iterator();
				Dressed gone = oldest.next().getValue();
				oldest.remove();
				gone.release();
			}
		}
		return d;
	}

	private void release() {
		var textures = Minecraft.getInstance().getTextureManager();
		if (texture != null) {
			textures.release(texture);
		}
	}

	/** What a picture of this shows. A plain grey dummy wears the items when there is no skin. */
	static Painter.Shape shape(Identifier skin, boolean slim, List<String> ids) {
		CapeStore.Pixels body = skin == null ? DUMMY : skin(skin);
		if (body == null) {
			return null;
		}
		Dressed d = new Dressed();
		d.make(body, slim, ids.stream().filter(id -> CapeStore.pixels(id) != null).toList(), false);
		d.pose(Stance.stand(0.6f), 0.6f, 0f);
		return d.shape();
	}

	Painter.Shape shape() {
		return new Painter.Shape(Painter.corners(root), atlas, WIDTH, height);
	}

	private static final CapeStore.Pixels DUMMY = dummy();
	private static final CapeStore.Pixels STONE = stone();

	private static CapeStore.Pixels dummy() {
		int[] c = new int[64 * 64];
		for (int y = 0; y < 64; y++) {
			for (int x = 0; x < 64; x++) {
				boolean outer = y < 16 ? x >= 32 : y < 48 ? y >= 32 : x < 16 || x >= 48;
				c[y * 64 + x] = outer ? 0 : 0xFF4B5672;
			}
		}
		return new CapeStore.Pixels(64, 64, c);
	}

	/** The block under the player: 32 x 32 for its top with the player's shadow on it, and 8 rows for its sides. */
	private static CapeStore.Pixels stone() {
		int[] c = new int[32 * 40];
		var random = new java.util.Random(7);
		for (int y = 0; y < 40; y++) {
			for (int x = 0; x < 32; x++) {
				int edge = Math.min(Math.min(x, y), Math.min(31 - x, 31 - y));
				float l = y >= 32 ? 34 + random.nextInt(3) * 5 : edge == 0 ? 92 : edge == 2 ? 38 : 50 + random.nextInt(4) * 5;
				if (y < 32) {
					l *= Math.min(1f, 0.35f + (float) Math.hypot(x - 15.5, y - 15.5) / 16f);
				}
				int g = (int) l;
				c[y * 32 + x] = y == 33 ? 0xFF6F8CFF : 0xFF000000 | g << 16 | (g + 6) << 8 | (g + 22);
			}
		}
		return new CapeStore.Pixels(32, 40, c);
	}

	private static CapeStore.Pixels skin(Identifier id) {
		if (!id.equals(skinId)) {
			CapeStore.Pixels p = LocalSkin.pixels(id);
			if (p == null) {
				return null;
			}
			skinId = id;
			skinPixels = p;
		}
		return skinPixels;
	}

	/* ------------------------------------------------------------- putting it together */

	private void make(CapeStore.Pixels body, boolean slim, List<String> worn, boolean ground) {
		List<Object[]> raw = new ArrayList<>(); // {id, json, frame, u offset, v offset, picture's columns and rows}
		if (body != null) {
			int[] at = place(body, 0, 0, 64, 64);
			raw.add(new Object[] {null, player(slim ? SLIM : WIDE), -1, at, body.width(), body.height()});
		}
		if (ground) {
			JsonObject block = cube(new float[] {-12.5f, -27.5f, -12.5f, 25, 3.4f, 25, 0, 0, 0, GROUND});
			for (String side : new String[] {"north", "south", "east", "west"}) {
				block.getAsJsonObject("faces").add(side, numbers(0, 32, 32, 40));
			}
			block.getAsJsonObject("faces").add("up", numbers(0, 0, 32, 32));
			block.getAsJsonObject("faces").remove("down");
			raw.add(new Object[] {null, model(32, 40, block), -1, place(STONE, 0, 0, 32, 40), 32, 40});
		}
		for (String id : worn) {
			CapeStore.Pixels p = CapeStore.pixels(id);
			JsonObject json = CustomModels.raw(id);
			if (json != null) {
				raw.add(new Object[] {id, json, -1, place(p, 0, 0, p.width(), p.height()), p.width(), p.height()});
			} else if (p.width() == 64) { // a cape: only the part of each frame that shows
				for (int f = 0; f < p.height() / 32; f++) {
					raw.add(new Object[] {id, cape(), f, place(p, 0, f * 32, 22, 17), 64, 32});
				}
			}
		}
		height = Math.max(16, shelfY + shelfH);
		atlas = new int[WIDTH * height];
		for (Object[] i : images) {
			CapeStore.Pixels p = (CapeStore.Pixels) i[0];
			int[] r = (int[]) i[1];
			for (int y = 0; y < r[5]; y++) {
				System.arraycopy(p.colors(), (r[3] + y) * p.width() + r[2], atlas, (r[1] + y) * WIDTH + r[0], r[4]);
			}
		}
		for (Object[] r : raw) {
			JsonObject json = moved((JsonObject) r[1], (int[]) r[3], (int) r[4], (int) r[5]);
			String id = (String) r[0];
			Map<Integer, JsonArray> split = new java.util.TreeMap<>();
			for (var c : json.getAsJsonArray("cubes")) {
				split.computeIfAbsent(bone(id, c.getAsJsonObject()), k -> new JsonArray()).add(c);
			}
			split.forEach((bone, cubes) -> {
				JsonObject some = new JsonObject();
				some.add("width", json.get("width"));
				some.add("height", json.get("height"));
				some.add("cubes", cubes);
				Piece p = new Piece(id, CustomModels.build(some, n -> true), (int) r[2]);
				onBone.computeIfAbsent(bone, k -> new LinkedHashMap<>()).put("p" + pieces.size(), p.part());
				pieces.add(p);
			});
		}
		Map<String, ModelPart> parts = new LinkedHashMap<>();
		onBone.forEach((bone, on) -> {
			// what hangs on a bone is placed around the point where it turns
			ModelPart shift = new ModelPart(List.of(), on);
			if (bone < Stance.REST.length) {
				float[] rest = Stance.REST[bone];
				shift.setInitialPose(net.minecraft.client.model.geom.PartPose.offset(-rest[0], -rest[1], -rest[2]));
				shift.resetPose();
			}
			ModelPart turning = new ModelPart(List.of(), Map.of("shift", shift));
			bones.put(bone, turning);
			parts.put("b" + bone, turning);
		});
		root = new ModelPart(List.of(), parts);
	}

	private static int bone(String id, JsonObject cube) {
		if (cube.has("bone")) {
			return cube.get("bone").getAsInt();
		}
		if (CustomModels.isPet(id)) {
			return PET;
		}
		String attach = CustomModels.raw(id) == null ? "back" : CustomModels.attach(id);
		return attach.equals("head") ? 0 : attach.equals("back") ? 1 : CustomModels.boneOf(cube);
	}

	/** Puts it into this pose, `down` pixels lower than it would be. */
	void pose(Stance s, float seconds, float down) {
		float[] at = new float[7];
		for (var e : bones.entrySet()) {
			int bone = e.getKey();
			ModelPart p = e.getValue();
			if (bone == GROUND) {
				continue;
			}
			if (bone == PET && s.emote != null) {
				Pet.feel = CustomModels.petFeels(s.emote, s.ms, at);
			} else {
				at = s.bones[bone == PET ? 1 : bone].clone();
			}
			p.x = at[0];
			p.y = at[1];
			p.z = at[2];
			EmoteModel.turn(p, new org.joml.Quaternionf(at[3], at[4], at[5], at[6]));
			if (bone == 0) {
				p.xScale = p.yScale = p.zScale = s.headScale;
			}
		}
		root.y = down;
		try {
			for (Piece p : pieces) {
				if (p.frame() >= 0) {
					p.part().visible = p.frame() == CapeStore.frame(p.id());
				} else {
					CustomModels.animate(p.part(), seconds);
				}
			}
		} finally {
			Pet.feel = null;
		}
	}

	/** Finds room in the shared picture for a part of `p`; returns where it is. */
	private int[] place(CapeStore.Pixels p, int fromX, int fromY, int w, int h) {
		if (shelfX + w > WIDTH) {
			shelfY += shelfH;
			shelfX = 0;
			shelfH = 0;
		}
		int[] at = {shelfX, shelfY};
		images.add(new Object[] {p, new int[] {shelfX, shelfY, fromX, fromY, w, h}});
		shelfX += w;
		shelfH = Math.max(shelfH, h);
		return at;
	}

	/** The model with its picture areas counted in the shared picture. */
	private JsonObject moved(JsonObject json, int[] at, int w, int h) {
		JsonObject o = json.deepCopy();
		float kx = w / o.get("width").getAsFloat();
		float ky = h / o.get("height").getAsFloat();
		o.addProperty("width", WIDTH);
		o.addProperty("height", height);
		for (var c : o.getAsJsonArray("cubes")) {
			JsonObject faces = c.getAsJsonObject().getAsJsonObject("faces");
			for (String f : new ArrayList<>(faces.keySet())) {
				float[] uv = CustomModels.arr(faces.getAsJsonArray(f));
				faces.add(f, numbers(uv[0] * kx + at[0], uv[1] * ky + at[1], uv[2] * kx + at[0], uv[3] * ky + at[1]));
			}
		}
		return o;
	}

	private static JsonArray numbers(float... n) {
		JsonArray a = new JsonArray();
		for (float v : n) {
			a.add(v);
		}
		return a;
	}

	private static JsonObject cube(float[] b) {
		JsonObject c = new JsonObject();
		float g = b[8];
		float w = b[3];
		float h = b[4];
		float d = b[5];
		float u = b[6];
		float v = b[7];
		float row = b.length > 10 ? b[10] : 0;
		c.addProperty("bone", (int) b[9]);
		c.add("from", numbers(b[0] - g, b[1] - g, b[2] - g));
		c.add("to", numbers(b[0] + w + g, b[1] + h + g, b[2] + d + g));
		c.add("origin", numbers(0, 0, 0));
		JsonObject f = new JsonObject();
		f.add("east", numbers(u, v + d + row, u + d, v + d + row + h));
		f.add("north", numbers(u + d, v + d + row, u + d + w, v + d + row + h));
		f.add("west", numbers(u + d + w, v + d + row, u + 2 * d + w, v + d + row + h));
		f.add("south", numbers(u + 2 * d + w, v + d + row, u + 2 * d + 2 * w, v + d + row + h));
		f.add("up", numbers(u + d, v, u + d + w, v + d));
		f.add("down", numbers(u + d + w, v, u + d + 2 * w, v + d));
		c.add("faces", f);
		return c;
	}

	private static JsonObject model(int w, int h, JsonObject... cubes) {
		JsonObject o = new JsonObject();
		o.addProperty("width", w);
		o.addProperty("height", h);
		JsonArray a = new JsonArray();
		for (JsonObject c : cubes) {
			a.add(c);
		}
		o.add("cubes", a);
		return o;
	}

	private static JsonObject player(float[][] boxes) {
		JsonObject[] cubes = new JsonObject[boxes.length];
		for (int i = 0; i < cubes.length; i++) {
			cubes[i] = cube(boxes[i]);
		}
		return model(64, 64, cubes);
	}

	/** The game's cape box turned half way round, leaning back a little. */
	private static JsonObject cape() {
		JsonObject c = cube(new float[] {-5, -16, 0, 10, 16, 1, 0, 0, 0, 1});
		c.add("from", numbers(-5, -16, 2.6f));
		c.add("to", numbers(5, 0, 3.6f));
		c.add("origin", numbers(0, 0, 2.6f));
		c.add("rotation", numbers(5, 0, 0));
		JsonObject f = c.getAsJsonObject("faces");
		var outside = f.get("north");
		f.add("north", f.get("south"));
		f.add("south", outside);
		return model(64, 32, c);
	}

	/* ------------------------------------------------------------------------ drawing */

	Identifier texture() {
		if (texture == null) {
			texture = Painter.upload(atlas, WIDTH, height);
		}
		return texture;
	}

	/** The whole as a model for the game to draw, in the pose given last. */
	Model.Simple model() {
		if (model == null) {
			model = new Model.Simple(root, RenderTypes::entityTranslucent);
		}
		return model;
	}
}
