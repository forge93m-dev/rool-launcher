package dev.rool.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cosmetic models made in Blockbench. The server hands over the cubes of a model (positions, rotations and which part of
 * the texture each face shows); this class turns them into model parts the game can draw. A hat is attached to the head,
 * a back item to the body.
 *
 * Blockbench stores positions with y up and x toward the character's left; the game's model space has y down and x
 * toward the right, which is the same as turning the model half way round the front-to-back axis. So x and y change
 * sign, z stays, and rotations around x and y change sign.
 */
public final class CustomModels {
	private static final Map<String, JsonObject> RAW = new ConcurrentHashMap<>();

	private CustomModels() {}

	public static void put(String id, JsonObject model) {
		RAW.put(id, model);
	}

	/** Whether a group of the model was named glow: the model is then drawn fullbright. */
	public static boolean glows(String id) {
		JsonObject o = id == null ? null : RAW.get(id);
		if (o == null) {
			return false;
		}
		for (JsonElement e : o.getAsJsonArray("cubes")) {
			JsonObject c = e.getAsJsonObject();
			if (c.has("anim") && c.get("anim").toString().contains("glow")) {
				return true;
			}
		}
		return false;
	}

	public static boolean has(String id) {
		return id != null && RAW.containsKey(id);
	}

	public static String attach(String id) {
		JsonObject o = RAW.get(id);
		return o == null ? "head" : o.get("attach").getAsString();
	}

	/** The cubes' bounds in model units as {minX, minY, minZ, maxX, maxY, maxZ} (game axes), for centring a preview. */
	public static float[] bounds(String id) {
		JsonObject o = RAW.get(id);
		float[] b = {1e9f, 1e9f, 1e9f, -1e9f, -1e9f, -1e9f};
		if (o == null) {
			return new float[] {0, 0, 0, 0, 0, 0};
		}
		for (JsonElement e : o.getAsJsonArray("cubes")) {
			JsonObject c = e.getAsJsonObject();
			float[] f = arr(c.getAsJsonArray("from"));
			float[] t = arr(c.getAsJsonArray("to"));
			float[] origin = arr(c.getAsJsonArray("origin"));
			// the corners of an unrotated cube, in the game's axes
			for (int i = 0; i < 8; i++) {
				float x = -((i & 1) == 0 ? f[0] : t[0]);
				float y = -((i & 2) == 0 ? f[1] : t[1]);
				float z = (i & 4) == 0 ? f[2] : t[2];
				b[0] = Math.min(b[0], x);
				b[1] = Math.min(b[1], y);
				b[2] = Math.min(b[2], z);
				b[3] = Math.max(b[3], x);
				b[4] = Math.max(b[4], y);
				b[5] = Math.max(b[5], z);
			}
		}
		return b;
	}

	static float[] arr(JsonArray a) {
		float[] r = new float[a.size()];
		for (int i = 0; i < r.length; i++) {
			r[i] = a.get(i).getAsFloat();
		}
		return r;
	}

	/** A fresh set of parts for the model. Every caller gets its own, since a part keeps its pose. */
	public static ModelPart build(String id) {
		return build(id, n -> true);
	}

	/**
	 * The model with only the chosen cubes (by their number) showing; the others are left empty, so the joints and what
	 * moves them stay the same. A menu uses this to draw what is behind the player apart from what is in front.
	 */
	public static ModelPart build(String id, java.util.function.IntPredicate shown) {
		JsonObject o = RAW.get(id);
		return o == null ? null : build(o, shown);
	}

	/** The raw description of a model, or null. */
	static JsonObject raw(String id) {
		return id == null ? null : RAW.get(id);
	}

	static ModelPart build(JsonObject o, java.util.function.IntPredicate shown) {
		float texW = o.get("width").getAsFloat();
		float texH = o.get("height").getAsFloat();
		Map<String, ModelPart> children = new java.util.LinkedHashMap<>();
		// cubes that move (groups named bob or spin) are put into a part of their own, which is then moved every frame
		Map<String, Map<String, ModelPart>> moving = new java.util.LinkedHashMap<>();
		// wings (groups named flap, and flaptip inside them) by side; the first cube of such a group is pivoted on its hinge
		Map<Boolean, Wing> wings = new java.util.LinkedHashMap<>();
		// the joints of an animal (see LivingParts)
		LivingParts living = new LivingParts();
		Pet pet = null;
		int n = 0;
		for (JsonElement e : o.getAsJsonArray("cubes")) {
			JsonObject c = e.getAsJsonObject();
			String bone = Pet.bone(c);
			if (bone != null) {
				float[] origin = arr(c.getAsJsonArray("origin"));
				if (pet == null) {
					pet = Pet.of(bone);
				}
				pet.add(bone, new float[] {-origin[0], -origin[1], origin[2]}, "c" + n, shown.test(n) ? cube(c, texW, texH) : empty());
				n++;
				continue;
			}
			String joint = LivingParts.joint(c);
			if (joint != null) {
				float[] origin = arr(c.getAsJsonArray("origin"));
				living.add(joint, new float[] {-origin[0], -origin[1], origin[2]}, "c" + n, shown.test(n) ? cube(c, texW, texH) : empty());
				n++;
				continue;
			}
			if (c.has("anim") && c.get("anim").toString().contains("\"flap")) {
				float[] origin = arr(c.getAsJsonArray("origin"));
				float[] hinge = {-origin[0], -origin[1], origin[2]};
				float middle = -(arr(c.getAsJsonArray("from"))[0] + arr(c.getAsJsonArray("to"))[0]) / 2f;
				Wing wing = wings.computeIfAbsent(middle > 0f, k -> new Wing());
				boolean tip = c.get("anim").toString().contains("\"flaptip\"");
				if (tip && wing.tipHinge == null) {
					wing.tipHinge = hinge;
				} else if (!tip && wing.hinge == null) {
					wing.hinge = hinge;
				}
				(tip ? wing.tip : wing.inner).put("c" + n, shown.test(n) ? cube(c, texW, texH) : empty());
				n++;
				continue;
			}
			String key = "";
			if (c.has("anim") && c.get("anim").isJsonArray()) {
				StringBuilder sb = new StringBuilder();
				for (JsonElement a : c.getAsJsonArray("anim")) {
					if (!a.getAsString().equals("glow")) {
						sb.append(a.getAsString()).append('_');
					}
				}
				key = sb.toString();
			}
			ModelPart part = shown.test(n) ? cube(c, texW, texH) : empty();
			if (key.isEmpty()) {
				children.put("c" + n, part);
			} else {
				moving.computeIfAbsent(key, k -> new java.util.LinkedHashMap<>()).put("c" + n, part);
			}
			n++;
		}
		List<Mover> movers = new ArrayList<>();
		for (Map.Entry<String, Map<String, ModelPart>> m : moving.entrySet()) {
			ModelPart holder = new ModelPart(List.of(), m.getValue());
			children.put("move_" + m.getKey(), holder);
			movers.add(new Mover(holder, m.getKey()));
		}
		for (Map.Entry<Boolean, Wing> w : wings.entrySet()) {
			Wing wing = w.getValue();
			float side = w.getKey() ? 1f : -1f;
			float[] hinge = wing.hinge != null ? wing.hinge : new float[] {0f, 0f, 0f};
			Map<String, ModelPart> inner = new java.util.LinkedHashMap<>(wing.inner);
			ModelPart tip = null;
			if (wing.tipHinge != null) {
				tip = hinged(wing.tipHinge, wing.tip);
				inner.put("tip", tip);
			}
			ModelPart whole = hinged(hinge, inner);
			children.put("wing" + (w.getKey() ? "A" : "B"), whole);
			movers.add(new Mover(pivotOf(whole), tip == null ? null : pivotOf(tip), side));
		}
		List<java.util.function.Consumer<Float>> alive = living.build(children);
		if (pet != null) {
			pet.build(children, alive);
		}
		ModelPart root = new ModelPart(List.of(), children);
		if (!alive.isEmpty()) {
			ALIVE.put(root, alive);
		}
		if (!movers.isEmpty()) {
			MOVERS.put(root, movers);
		}
		return root;
	}

	private static final class Wing {
		float[] hinge;
		float[] tipHinge;
		final Map<String, ModelPart> inner = new java.util.LinkedHashMap<>();
		final Map<String, ModelPart> tip = new java.util.LinkedHashMap<>();
	}

	/** Parts that turn around a point other than the model's origin: moved to the point, turned there, moved back. */
	static ModelPart hinged(float[] at, Map<String, ModelPart> parts) {
		ModelPart back = new ModelPart(List.of(), parts);
		back.setInitialPose(net.minecraft.client.model.geom.PartPose.offset(-at[0], -at[1], -at[2]));
		back.resetPose();
		ModelPart pivot = new ModelPart(List.of(), Map.of("back", back));
		pivot.setInitialPose(net.minecraft.client.model.geom.PartPose.offset(at[0], at[1], at[2]));
		pivot.resetPose();
		ModelPart outer = new ModelPart(List.of(), Map.of("pivot", pivot));
		return outer;
	}

	static ModelPart pivotOf(ModelPart hinged) {
		return hinged.getChild("pivot");
	}

	private record Mover(ModelPart part, String words, ModelPart tip, float side) {
		Mover(ModelPart part, String words) {
			this(part, words, null, 0f);
		}

		Mover(ModelPart wing, ModelPart tip, float side) {
			this(wing, "", tip, side);
		}
	}

	/** How fast a group named spin turns, in radians a second. */
	public static final float SPIN = 0.9f;

	/** Seconds a whole wingbeat takes, and the part of it spent pushing down (quicker than lifting back up). */
	private static final float BEAT = 1.5f;
	private static final float DOWN = 0.4f;

	/** 1 with the wing at the top of its beat, -1 at the bottom. */
	private static float stroke(float phase) {
		float p = phase - (float) Math.floor(phase);
		return p < DOWN ? (float) Math.cos(Math.PI * p / DOWN) : (float) -Math.cos(Math.PI * (p - DOWN) / (1f - DOWN));
	}

	private static float radians(float degrees) {
		return degrees * ((float) Math.PI / 180f);
	}

	private static final Map<ModelPart, List<Mover>> MOVERS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

	/**
	 * While a cat is drawn that its player has taken off the head, else null: how far the front legs, the hind legs, the head
	 * and the tail are from lying, how much it purrs and paddles, the swing along its belly and sideways, how far it is
	 * pressed together, and how far the tail is held to the side.
	 */
	static float[] feel;

	private static final Map<ModelPart, List<java.util.function.Consumer<Float>>> ALIVE = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

	/**
	 * What makes an animal model look alive: the body breathes (group breathe), the head glances about (look) while
	 * its ears twitch (ear) and its eyes blink (blink), and the tail (tail1..tail4) sways, each piece a little late.
	 */
	private static final class LivingParts {
		private final Map<String, Map<String, ModelPart>> cubes = new java.util.LinkedHashMap<>();
		private final Map<String, float[]> hinges = new java.util.HashMap<>();

		static String joint(JsonObject c) {
			if (!c.has("anim")) {
				return null;
			}
			String anim = c.get("anim").toString();
			for (int i = 1; i <= 4; i++) {
				if (anim.contains("tail" + i)) {
					return "tail" + i;
				}
			}
			if (anim.contains("\"ear\"")) {
				float middle = arr(c.getAsJsonArray("from"))[0] + arr(c.getAsJsonArray("to"))[0];
				return middle < 0f ? "earA" : "earB";
			}
			for (String leg : new String[] {"paw", "haunch"}) {
				if (anim.contains("\"" + leg + "\"")) {
					float middle = arr(c.getAsJsonArray("from"))[0] + arr(c.getAsJsonArray("to"))[0];
					return leg + (middle < 0f ? "A" : "B");
				}
			}
			if (anim.contains("\"blink\"")) {
				return "lid";
			}
			if (anim.contains("\"look\"")) {
				return "look";
			}
			for (String own : new String[] {"hop", "flutterp", "flutterm"}) {
				if (anim.contains("\"" + own + "\"")) {
					return own;
				}
			}
			return anim.contains("\"breathe\"") ? "breathe" : null;
		}

		void add(String joint, float[] hinge, String name, ModelPart part) {
			hinges.putIfAbsent(joint, hinge);
			cubes.computeIfAbsent(joint, k -> new java.util.LinkedHashMap<>()).put(name, part);
		}

		private final Map<String, ModelPart> joints = new java.util.HashMap<>();
		private ModelPart lids;

		/** Goes from the pose on the head to `x y z`, `off` of the way. */
		private void held(String joint, float off, float x, float y, float z) {
			ModelPart p = joints.get(joint);
			if (p != null) {
				p.xRot += (x - p.xRot) * off;
				p.yRot += (y - p.yRot) * off;
				p.zRot += (z - p.zRot) * off;
			}
		}

		/**
		 * The cat while its player holds it under the front legs: it hangs upright, paddles at first, looks into the player's
		 * face, then shuts its eyes, purrs, kneads the air and rubs its head about. Legs and tail swing after its movements.
		 */
		private void inHands(float t) {
			if (feel == null) {
				return;
			}
			float paws = feel[0];
			float hind = feel[1];
			float face = feel[2];
			float tail = feel[3];
			float purr = feel[4];
			float kick = feel[5];
			float fore = feel[6];
			float aside = feel[7];
			float flat = feel[8];
			for (int side = -1; side <= 1; side += 2) {
				String s = side < 0 ? "B" : "A"; // A is the cat's side at a positive x
				float knead = purr * (0.5f + 0.5f * (float) Math.sin(t * 4.2f + (side > 0 ? 0f : Math.PI)));
				held("paw" + s, paws, 1.25f - 0.6f * knead + 0.45f * kick * (float) Math.sin(t * 11f + side * 1.5f) + 0.4f * fore, -side * (0.4f - 0.25f * purr) + 0.3f * aside, 0f);
				held("haunch" + s, hind, 1.75f + 0.1f * (float) Math.sin(t * 1.7f + side * 0.5f) + 0.5f * kick * (float) Math.sin(t * 11f - side * 1.5f) + fore, -side * 0.12f + aside, 0f);
				held("ear" + s, face, 0f, 0f, side * (0.5f * kick - 0.14f * purr));
			}
			float rub = purr * (float) Math.sin(t * 2.1f);
			held("look", face, 1.3f - 0.2f * kick + 0.1f * purr + 0.08f * purr * (float) Math.sin(t * 4.2f) + 0.35f * fore, 0.3f * rub - 0.4f * aside,
				0.24f * purr * (float) Math.sin(t * 2.1f - 0.5f) + 0.3f * kick * (float) Math.sin(t * 5f));
			held("tail1", tail, -0.25f + 0.8f * fore, 0.2f * (float) Math.sin(t * 2.1f) + 0.8f * aside, 0f);
			held("tail2", tail, -1.05f + 0.6f * fore, 0f, 0.2f * (float) Math.sin(t * 2.1f - 0.6f) - 0.5f * aside);
			held("tail3", tail, 0.2f + 0.6f * fore, 0f, 0.3f * (float) Math.sin(t * 2.1f - 1.3f) - 0.5f * aside);
			held("tail4", tail, 0.5f + 0.5f * fore, 0f, 0.45f * (float) Math.sin(t * 2.1f - 2f));
			ModelPart root = joints.get("tail1");
			if (root != null) {
				root.zRot += feel[9]; // to the side, past the player's head
			}
			ModelPart body = joints.get("breathe");
			if (body != null) {
				// slow deep breaths; it sinks together when it is set down
				body.yScale = (body.yScale - 1f) * (1f - 0.5f * purr) + 1f - 0.45f * flat;
				body.xScale = 1f + 0.05f * purr * (float) Math.sin(t * 2.1f) + 0.3f * flat;
			}
			ModelPart head = joints.get("look");
			if (head != null) {
				head.y = head.getInitialPose().y() + 1.8f * flat;
			}
			if (lids != null) {
				lids.z = purr > 0.5f && t % 4.1f > 0.4f ? -0.12f : kick > 0.3f ? 0f : lids.z;
			}
		}

		private ModelPart joined(String joint, Map<String, ModelPart> more) {
			Map<String, ModelPart> parts = new java.util.LinkedHashMap<>(cubes.getOrDefault(joint, Map.of()));
			parts.putAll(more);
			return hinged(hinges.getOrDefault(joint, new float[3]), parts);
		}

		/** Puts the joints into the model and returns what moves them. */
		List<java.util.function.Consumer<Float>> build(Map<String, ModelPart> into) {
			List<java.util.function.Consumer<Float>> moves = new ArrayList<>();
			if (cubes.containsKey("breathe")) {
				ModelPart whole = joined("breathe", Map.of());
				into.put("breathe", whole);
				ModelPart p = pivotOf(whole);
				joints.put("breathe", p);
				moves.add(t -> {
					float breath = (float) Math.sin(t * 2.1f);
					p.yScale = 1f + 0.05f * breath;
					p.xScale = 1f + 0.02f * breath;
				});
			}
			if (cubes.containsKey("hop")) {
				ModelPart whole = joined("hop", Map.of());
				into.put("hop", whole);
				ModelPart p = pivotOf(whole);
				moves.add(t -> {
					// crouches, jumps, lands flat and settles; then sits still for a while
					float at = t % 2.2f;
					float up = at > 0.25f && at < 0.75f ? (float) Math.sin((at - 0.25f) / 0.5f * Math.PI) : 0f;
					float flat = at <= 0.25f ? (float) Math.sin(at / 0.25f * Math.PI)
						: at >= 0.75f && at < 1.05f ? (float) Math.sin((at - 0.75f) / 0.3f * Math.PI) : 0f;
					p.y = p.getInitialPose().y() - 3f * up;
					p.yScale = 1f - 0.25f * flat + 0.12f * up;
					p.xScale = 1f + 0.18f * flat - 0.08f * up;
					p.zScale = p.xScale;
				});
			}
			for (String wing : new String[] {"flutterp", "flutterm"}) {
				if (cubes.containsKey(wing)) {
					ModelPart whole = joined(wing, Map.of());
					into.put(wing, whole);
					ModelPart p = pivotOf(whole);
					float side = wing.equals("flutterp") ? 1f : -1f; // which way is outwards
					// now and then a quick burst of flaps
					moves.add(t -> p.zRot = t % 3.5f < 0.9f ? side * 1.1f * Math.abs((float) Math.sin(t * 14f)) : 0f);
				}
			}
			Map<String, ModelPart> face = new java.util.LinkedHashMap<>();
			for (String ear : new String[] {"earA", "earB"}) {
				if (cubes.containsKey(ear)) {
					ModelPart whole = joined(ear, Map.of());
					face.put(ear, whole);
					ModelPart p = pivotOf(whole);
					joints.put(ear, p);
					float side = ear.equals("earA") ? -1f : 1f;
					float every = ear.equals("earA") ? 4.3f : 6.7f;
					moves.add(t -> {
						float at = (t + side) % every;
						p.zRot = at >= 0f && at < 0.3f ? side * 0.4f * (float) Math.sin(Math.PI * at / 0.3f) : 0f;
					});
				}
			}
			if (cubes.containsKey("lid")) {
				ModelPart lids = new ModelPart(List.of(), cubes.get("lid"));
				this.lids = lids;
				face.put("lids", lids);
				moves.add(t -> {
					float at = t % 3.7f;
					lids.z = at < 0.16f ? -0.12f : 0f; // forward, over the eyes
				});
			}
			if (cubes.containsKey("look") || !face.isEmpty()) {
				ModelPart whole = joined("look", face);
				into.put("look", whole);
				ModelPart p = pivotOf(whole);
				joints.put("look", p);
				// where the head is turned during each stretch of a few seconds: mostly ahead, sometimes to a side
				float[] yaws = {0f, 0.45f, 0f, 0f, -0.4f, -0.4f, 0f};
				float[] tilts = {0f, 0f, 0f, 0.18f, 0f, -0.1f, 0f};
				moves.add(t -> {
					int step = (int) (t / 2.4f);
					float f = Math.min(1f, (t / 2.4f - step) * 2.4f / 0.45f);
					f = f * f * (3f - 2f * f);
					int now = Math.floorMod(step, yaws.length);
					int before = Math.floorMod(step - 1, yaws.length);
					p.yRot = yaws[before] + (yaws[now] - yaws[before]) * f;
					p.zRot = tilts[before] + (tilts[now] - tilts[before]) * f;
				});
			}
			ModelPart next = null;
			for (int i = 4; i >= 1; i--) {
				String name = "tail" + i;
				if (!cubes.containsKey(name)) {
					continue;
				}
				ModelPart whole = joined(name, next == null ? Map.of() : Map.of("next", next));
				next = whole;
				ModelPart p = pivotOf(whole);
				joints.put(name, p);
				int piece = i;
				moves.add(t -> {
					// a slow swish that travels down to the tip, and now and then a quick flick of the end
					float at = t % 7f;
					float flick = piece >= 3 && at < 0.7f ? 0.45f * (float) Math.sin(at / 0.7f * Math.PI * 3) : 0f;
					float swing = (float) Math.sin(t * 1.7f - piece * 0.75f);
					if (piece == 1) {
						p.yRot = 0.3f * (float) Math.sin(t * 1.7f);
					} else {
						p.zRot = 0.28f * swing + flick;
					}
				});
			}
			if (next != null) {
				into.put("tail", next);
			}
			for (String leg : new String[] {"pawA", "pawB", "haunchA", "haunchB"}) {
				if (cubes.containsKey(leg)) {
					ModelPart whole = joined(leg, Map.of());
					into.put(leg, whole);
					joints.put(leg, pivotOf(whole));
				}
			}
			if (joints.containsKey("pawA")) {
				moves.add(this::inHands);
			}
			return moves;
		}
	}

	/** Whether the model is a pet that sits on the shoulder. */
	public static boolean isPet(String id) {
		JsonObject o = id == null ? null : RAW.get(id);
		return o != null && Pet.bone(o.getAsJsonArray("cubes").get(0).getAsJsonObject()) != null;
	}

	/** Whether the model is the baby dragon, which now and then flies round its player. */
	public static boolean isDragon(String id) {
		JsonObject o = id == null ? null : RAW.get(id);
		return o != null && "dbody".equals(Pet.bone(o.getAsJsonArray("cubes").get(0).getAsJsonObject()));
	}

	/** Like animate, but nothing leaves its place: for a card that shows the item alone. */
	public static void animateInPlace(ModelPart root, float seconds) {
		Pet.inPlace = true;
		try {
			animate(root, seconds);
		} finally {
			Pet.inPlace = false;
		}
	}

	/** Moves the parts of a model that were put in groups named bob (up and down) or spin (turning), for the given time. */
	public static void animate(ModelPart root, float seconds) {
		List<java.util.function.Consumer<Float>> alive = root == null ? null : ALIVE.get(root);
		if (alive != null) {
			for (java.util.function.Consumer<Float> a : alive) {
				a.accept(seconds);
			}
		}
		List<Mover> list = root == null ? null : MOVERS.get(root);
		if (list == null) {
			return;
		}
		for (Mover m : list) {
			if (m.side() != 0f) {
				float phase = seconds / BEAT;
				float p = phase - (float) Math.floor(phase);
				// forward while pushing down, folded back while coming up
				float sweep = p < DOWN ? -9f * (float) Math.sin(Math.PI * p / DOWN) : 20f * (float) Math.sin(Math.PI * (p - DOWN) / (1f - DOWN));
				m.part().zRot = -m.side() * radians(8f + 30f * stroke(phase));
				m.part().yRot = -m.side() * radians(sweep);
				if (m.tip() != null) {
					// the outer half follows late: it trails behind while the wing lifts and whips forward on the way down. It turns
					// around the upright seam between the two halves, so they never come apart
					float late = phase - 0.14f - (float) Math.floor(phase - 0.14f);
					float bend = late < DOWN ? -14f * (float) Math.sin(Math.PI * late / DOWN) : 38f * (float) Math.sin(Math.PI * (late - DOWN) / (1f - DOWN));
					m.tip().yRot = -m.side() * radians(bend);
				}
				continue;
			}
			// bob2 floats the other way round from bob; rain1..rain3 fall one after another; buzz trembles quickly
			float y = m.words().contains("bob") ? (float) Math.sin(seconds * 2.6 + (m.words().contains("bob2") ? Math.PI : 0)) * 0.7f : 0f;
			for (int drop = 1; drop <= 3; drop++) {
				if (m.words().contains("rain" + drop)) {
					float fallen = seconds * 1.1f + drop / 3f;
					y += 8f * (fallen - (float) Math.floor(fallen));
				}
			}
			if (m.words().contains("buzz")) {
				y += (float) Math.sin(seconds * 38f) * 0.45f;
			}
			m.part().y = y;
			m.part().yRot = m.words().contains("spin") ? seconds * SPIN : 0f;
		}
	}

	private static ModelPart empty() {
		return new ModelPart(List.of(), Map.of());
	}

	/** Each cube's corners as {from x, y, z, to x, y, z, 1 if it is turning round} in Blockbench's axes. */
	public static List<float[]> places(String id) {
		List<float[]> out = new ArrayList<>();
		JsonObject o = RAW.get(id);
		if (o != null) {
			for (JsonElement e : o.getAsJsonArray("cubes")) {
				float[] f = arr(e.getAsJsonObject().getAsJsonArray("from"));
				float[] t = arr(e.getAsJsonObject().getAsJsonArray("to"));
				boolean turns = e.getAsJsonObject().has("anim") && e.getAsJsonObject().get("anim").toString().contains("\"spin\"");
				out.add(new float[] {f[0], f[1], f[2], t[0], t[1], t[2], turns ? 1f : 0f});
			}
		}
		return out;
	}

	/** The cube as a part. */
	private static ModelPart cube(JsonObject c, float texW, float texH) {
		float[] f = arr(c.getAsJsonArray("from"));
		float[] t = arr(c.getAsJsonArray("to"));
		float[] origin = arr(c.getAsJsonArray("origin"));
		JsonObject faces = c.getAsJsonObject("faces");
		// the cube's corners relative to its pivot, in Blockbench axes
		float[] mn = {f[0] - origin[0], f[1] - origin[1], f[2] - origin[2]};
		float[] mx = {t[0] - origin[0], t[1] - origin[1], t[2] - origin[2]};

		// Every face is a flat box of its own (no thickness along the face's normal) whose picture offset is chosen so
		// that the face shows the picture area Blockbench gave it. Mods that draw boxes themselves (Sodium) read only
		// the numbers a box was made with, so edited polygons would be ignored; made this way it works with and without them.
		String[] names = {"north", "south", "east", "west", "up", "down"};
		float[][] normals = {{0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};
		// the box in game axes: x from -mx[0] to -mn[0], y from -mx[1] to -mn[1], z from mn[2] to mx[2]
		float[] lo = {-mx[0], -mx[1], mn[2]};
		float[] hi = {-mn[0], -mn[1], mx[2]};
		// Picture areas are measured in sixteenths of a Blockbench picture unit, so that fractions such as 1.25 are exact.
		final float F = 16f;
		float texWf = texW * F;
		float texHf = texH * F;
		Map<String, ModelPart> faceParts = new java.util.LinkedHashMap<>();
		for (int i = 0; i < 6; i++) {
			if (!faces.has(names[i])) {
				continue;
			}
			float[] uv = arr(faces.getAsJsonArray(names[i]));
			// the face's outward normal in game axes
			float[] gn = {-normals[i][0], -normals[i][1], normals[i][2]};
			int axis = gn[0] != 0 ? 0 : gn[1] != 0 ? 1 : 2;
			float[] org = {lo[0], lo[1], lo[2]};
			float[] dim = {hi[0] - lo[0], hi[1] - lo[1], hi[2] - lo[2]};
			org[axis] = gn[axis] < 0 ? lo[axis] : hi[axis];
			if (Math.abs(hi[axis] - lo[axis]) < 0.02f) {
				// the two sides of something flat, like the skin of a wing, are kept a hair apart, or they flicker through each other
				org[axis] += 0.015f * gn[axis];
			}
			dim[axis] = 0f;
			// which of the game's six directions is this face? Ask a probe box.
			Direction dir = null;
			for (Direction d : Direction.values()) {
				ModelPart.Cube probe = new ModelPart.Cube(0, 0, 0f, 0f, 0f, dim[0], dim[1], dim[2], 0f, 0f, 0f, false, texW, texH, EnumSet.of(d));
				if (probe.polygons.length == 1) {
					org.joml.Vector3fc n = probe.polygons[0].normal();
					if (n.x() * gn[0] + n.y() * gn[1] + n.z() * gn[2] > 0.9f) {
						dir = d;
					}
				}
			}
			// The picture area of the face and how the game lays it out: north and south faces are width x height,
			// east and west faces depth x height, top and bottom faces width x depth.
			float uw = Math.abs(uv[2] - uv[0]) * F;
			float uh = Math.abs(uv[3] - uv[1]) * F;
			if (dir == null || uw <= 0f || uh <= 0f) {
				continue;
			}
			boolean mirror = uv[2] < uv[0]; // a flipped picture area
			float[] fd = axis == 2 ? new float[] {uw, uh, 0f} : axis == 0 ? new float[] {0f, uh, uw} : new float[] {uw, 0f, uh};
			// The box is made as large as its picture area (so the picture is cut out exactly) and then stretched to the
			// real size of the face by the part's scale.
			ModelPart.Cube probe = new ModelPart.Cube(0, 0, 0f, 0f, 0f, fd[0], fd[1], fd[2], 0f, 0f, 0f, mirror, texWf, texHf, EnumSet.of(dir));
			float ru = 1e9f;
			float rv = 1e9f;
			for (var v : probe.polygons[0].vertices()) {
				ru = Math.min(ru, v.u() * texWf);
				rv = Math.min(rv, v.v() * texHf);
			}
			int offU = Math.round(Math.min(uv[0], uv[2]) * F - ru);
			int offV = Math.round(Math.min(uv[1], uv[3]) * F - rv);
			ModelPart.Cube face = new ModelPart.Cube(offU, offV, 0f, 0f, 0f, fd[0], fd[1], fd[2], 0f, 0f, 0f, mirror, texWf, texHf, EnumSet.of(dir));
			ModelPart fp = new ModelPart(List.of(face), Map.of());
			// (a scaled() pose would stretch the position as well, so the pose is written out in full)
			fp.setInitialPose(new net.minecraft.client.model.geom.PartPose(org[0], org[1], org[2], 0f, 0f, 0f,
				fd[0] > 0f ? dim[0] / fd[0] : 1f, fd[1] > 0f ? dim[1] / fd[1] : 1f, fd[2] > 0f ? dim[2] / fd[2] : 1f));
			fp.resetPose();
			faceParts.put(names[i], fp);
		}
		ModelPart part = new ModelPart(List.of(), faceParts);
		float rx = 0;
		float ry = 0;
		float rz = 0;
		if (c.has("rotation") && !c.get("rotation").isJsonNull()) {
			float[] r = arr(c.getAsJsonArray("rotation"));
			rx = (float) Math.toRadians(-r[0]);
			ry = (float) Math.toRadians(-r[1]);
			rz = (float) Math.toRadians(r[2]);
		}
		// The position is the part's starting pose, not just its fields: the game puts a part back to its starting pose
		// before every frame of a model that is animated (as in the world), which would drop the cube by its origin.
		part.setInitialPose(net.minecraft.client.model.geom.PartPose.offsetAndRotation(-origin[0], -origin[1], origin[2], rx, ry, rz));
		part.resetPose();
		return part;
	}

	private static net.minecraft.client.model.player.PlayerModel driver;

	/** A real player model, used only to find out how the body parts move (walking, sneaking, swinging). */
	private static synchronized net.minecraft.client.model.player.PlayerModel driver() {
		if (driver == null) {
			ModelPart root = net.minecraft.client.model.geom.builders.LayerDefinition
				.create(net.minecraft.client.model.player.PlayerModel.createMesh(net.minecraft.client.model.geom.builders.CubeDeformation.NONE, false), 64, 64).bakeRoot();
			driver = new net.minecraft.client.model.player.PlayerModel(root, false);
		}
		return driver;
	}

	private static ModelPart partOf(net.minecraft.client.model.player.PlayerModel d, String name) {
		return switch (name.endsWith("2") ? name.substring(0, name.length() - 1) : name) {
			case "head" -> d.head;
			case "right_arm" -> d.rightArm;
			case "left_arm" -> d.leftArm;
			case "right_leg" -> d.rightLeg;
			case "left_leg" -> d.leftLeg;
			default -> d.body;
		};
	}

	private static final String[] PARTS = {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg", "right_arm2", "left_arm2", "right_leg2", "left_leg2"};
	/** Where the bones of an emote (see BONES in Rig) turn while the player just stands. */
	private static final float[][] REST = {{0, 0, 0}, {0, 0, 0}, {-6, 2, 0}, {6, 2, 0}, {-2, 12, 0}, {2, 12, 0}, {-6, 6, 0}, {6, 6, 0}, {-2, 18, 0}, {2, 18, 0}};

	/** The body part a cube follows. What is below the elbow or the knee (a glove, a boot) has a part of its own: emotes bend there. */
	private static String partOf(JsonObject cube) {
		String part = cube.has("part") ? cube.get("part").getAsString() : "body";
		if (part.endsWith("_arm") || part.endsWith("_leg")) {
			float middle = (arr(cube.getAsJsonArray("from"))[1] + arr(cube.getAsJsonArray("to"))[1]) / 2f;
			return middle < (part.endsWith("_arm") ? -6f : -18f) ? part + "2" : part;
		}
		return part;
	}

	/** The bone of an emote (see Rig.BONES) a cube follows. */
	static int boneOf(JsonObject cube) {
		return Rig.BONES[java.util.Arrays.asList(PARTS).indexOf(partOf(cube))];
	}

	/** An item whose cubes follow the body part named by their Blockbench group. */
	public static Rig buildRig(String id) {
		return buildRig(id, false);
	}

	/** The dragon's flames are a rig of their own (flames = true), so that they can be drawn at full brightness. */
	public static Rig buildRig(String id, boolean flames) {
		JsonObject o = RAW.get(id);
		if (o == null) {
			return null;
		}
		net.minecraft.client.model.player.PlayerModel d = driver();
		Map<String, ModelPart> bodyParts = new java.util.LinkedHashMap<>();
		List<ModelPart> own = new ArrayList<>();
		JsonArray all = o.getAsJsonArray("cubes");
		for (String part : PARTS) {
			net.minecraft.client.model.geom.PartPose pivot = partOf(d, part).getInitialPose();
			java.util.function.IntPredicate here = n -> {
				JsonObject c = all.get(n).getAsJsonObject();
				return DragonPet.flame(c) == flames && part.equals(partOf(c));
			};
			Map<String, ModelPart> inside = new java.util.LinkedHashMap<>();
			if (java.util.stream.IntStream.range(0, all.size()).anyMatch(here)) {
				// the same parts as anywhere else (so they move), shifted so the body part's pivot is their origin
				ModelPart model = build(id, here);
				own.add(model);
				ModelPart shift = new ModelPart(List.of(), Map.of("model", model));
				shift.setInitialPose(net.minecraft.client.model.geom.PartPose.offset(-pivot.x(), -pivot.y(), -pivot.z()));
				shift.resetPose();
				inside.put("shift", shift);
			}
			ModelPart bp = new ModelPart(List.of(), inside);
			bp.setInitialPose(net.minecraft.client.model.geom.PartPose.offset(pivot.x(), pivot.y(), pivot.z()));
			bp.resetPose();
			bodyParts.put(part, bp);
		}
		return new Rig(id, new ModelPart(List.of(), bodyParts), bodyParts, own);
	}

	/** Cubes that move with the player's head, body, arms and legs. */
	public static final class Rig extends Model<AvatarRenderState> {
		private final Map<String, ModelPart> bodyParts;

		private final List<ModelPart> own;
		private final String id;

		public Rig(String id, ModelPart root, Map<String, ModelPart> bodyParts, List<ModelPart> own) {
			super(root, RenderTypes::entityCutout);
			this.id = id;
			this.bodyParts = bodyParts;
			this.own = own;
		}

		@Override
		public void setupAnim(AvatarRenderState state) {
			super.setupAnim(state);
			String name = state instanceof CosmeticNamed named ? named.roolclient$name() : null;
			EmoteStore.Emote emote = EmoteStore.emoteOf(name);
			if (emote != null) {
				dance(emote, EmoteStore.elapsed(name), state.ageInTicks / 20f);
				return;
			}
			net.minecraft.client.model.player.PlayerModel d = driver();
			d.setupAnim(state);
			for (String part : PARTS) {
				ModelPart p = bodyParts.get(part);
				p.xScale = p.yScale = p.zScale = 1f; // an emote may have left the head larger
				p.loadPose(partOf(d, part).storePose());
			}
			// a pet on the shoulder makes way for a turning head and a swinging arm
			Pet.headTurn = d.head.yRot;
			Pet.armSwing = d.rightArm.xRot;
			for (ModelPart model : own) {
				CustomModels.animate(model, state.ageInTicks / 20f);
			}
			Pet.headTurn = 0f;
			Pet.armSwing = 0f;
		}

		/** The bones of an emote that carry PARTS. */
		private static final int[] BONES = {0, 1, 2, 4, 6, 8, 3, 5, 7, 9};

		/** During an emote: a pet does its own part in it, anything else goes along with the dancing body. */
		private void dance(EmoteStore.Emote emote, long ms, float seconds) {
			float[] at = new float[7];
			for (int i = 0; i < PARTS.length; i++) {
				emote.sample(ms, BONES[i], at);
				ModelPart part = bodyParts.get(PARTS[i]);
				if (i > 1) { // the cubes are placed around the game's own pivot, which is not where the emote's bone turns
					var pivot = part.getInitialPose();
					org.joml.Vector3f off = new org.joml.Quaternionf(at[3], at[4], at[5], at[6]).normalize()
						.transform(new org.joml.Vector3f(pivot.x() - REST[i][0], pivot.y() - REST[i][1], pivot.z() - REST[i][2]));
					at[0] += off.x;
					at[1] += off.y;
					at[2] += off.z;
				}
				put(part, at);
				if (i == 0 && !isPet(id)) {
					part.xScale = part.yScale = part.zScale = emote.headScale;
				}
			}
			if (isPet(id)) {
				Pet.feel = petFeels(emote, ms, at);
				Pet.headTurn = emote.extra ? headTurn(emote, ms) * (1f - (Pet.feel == null ? 0f : Pet.feel[0])) : 0f;
				put(bodyParts.get("body"), at);
			}
			try {
				for (ModelPart model : own) {
					CustomModels.animate(model, seconds);
				}
			} finally {
				Pet.feel = null;
				Pet.headTurn = 0f;
			}
		}

		private static void put(ModelPart part, float[] at) {
			part.x = at[0];
			part.y = at[1];
			part.z = at[2];
			EmoteModel.turn(part, new org.joml.Quaternionf(at[3], at[4], at[5], at[6]));
		}

		/** How far the head is turned against the body. */
		private static float headTurn(EmoteStore.Emote emote, long ms) {
			float[] body = new float[7];
			float[] head = new float[7];
			emote.sample(ms, 1, body);
			emote.sample(ms, 0, head);
			org.joml.Vector3f look = new org.joml.Quaternionf(body[3], body[4], body[5], body[6]).conjugate()
				.mul(new org.joml.Quaternionf(head[3], head[4], head[5], head[6])).transform(new org.joml.Vector3f(0, 0, -1));
			return (float) Math.atan2(-look.x, -look.z);
		}
	}

	/** Writes where a pet is during an emote, and returns what Pet.feel is then. */
	static float[] petFeels(EmoteStore.Emote emote, long ms, float[] at) {
		if (emote.extra) { // made with room for a pet, or for this very pet
			emote.sampleWorn(ms, emote.takes, false, at);
			return "pet".equals(emote.takes) ? emote.feel(ms) : null;
		}
		float air = PetSpot.at(emote, ms, at);
		return air < 0.01f ? null : new float[] {air, 0f, 0f, air, 0f, air, 0f, 0f, 0f};
	}

	/** Whether the dragon of this player breathes fire at this time. */
	public static boolean burning(String name, float seconds) {
		EmoteStore.Emote emote = EmoteStore.emoteOf(name);
		Pet.feel = emote == null ? null : petFeels(emote, EmoteStore.elapsed(name), new float[7]);
		try {
			return DragonPet.burning(seconds);
		} finally {
			Pet.feel = null;
		}
	}

	/** The model as it hangs on a player in the world: a hat follows the head, a back item follows the body. */
	public static final class Worn extends Model<AvatarRenderState> {
		private final boolean head;

		private final String id;

		public Worn(String id, ModelPart root, boolean head) {
			super(root, RenderTypes::entityCutout);
			this.id = id;
			this.head = head;
		}

		@Override
		public void setupAnim(AvatarRenderState state) {
			super.setupAnim(state);
			String name = state instanceof CosmeticNamed named ? named.roolclient$name() : null;
			EmoteStore.Emote emote = EmoteStore.emoteOf(name);
			if (emote != null) {
				// while dancing the layer has already placed it; the cat also knows that it is being held
				feel = emote.takes(id) ? emote.feel(EmoteStore.elapsed(name)) : null;
				try {
					animate(root, state.ageInTicks / 20f);
				} finally {
					feel = null;
				}
				return;
			}
			if (head) {
				root.yRot = state.yRot * ((float) Math.PI / 180f);
				root.xRot = state.xRot * ((float) Math.PI / 180f);
				root.y = state.isCrouching ? 4.2f : 0f;
				root.z = state.isCrouching ? -1f : 0f;
			} else {
				root.xRot = state.isCrouching ? 0.5f : 0f;
				root.y = state.isCrouching ? 3.2f : 0f;
				root.z = state.isCrouching ? 4f : 0f;
			}
			animate(root, state.ageInTicks / 20f);
		}
	}
}
