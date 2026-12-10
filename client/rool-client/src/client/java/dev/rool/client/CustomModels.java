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

	private static float[] arr(JsonArray a) {
		float[] r = new float[a.size()];
		for (int i = 0; i < r.length; i++) {
			r[i] = a.get(i).getAsFloat();
		}
		return r;
	}

	/** A fresh set of parts for the model. Every caller gets its own, since a part keeps its pose. */
	public static ModelPart build(String id) {
		JsonObject o = RAW.get(id);
		if (o == null) {
			return null;
		}
		float texW = o.get("width").getAsFloat();
		float texH = o.get("height").getAsFloat();
		Map<String, ModelPart> children = new java.util.LinkedHashMap<>();
		// cubes that move (groups named bob or spin) are put into a part of their own, which is then moved every frame
		Map<String, Map<String, ModelPart>> moving = new java.util.LinkedHashMap<>();
		int n = 0;
		for (JsonElement e : o.getAsJsonArray("cubes")) {
			JsonObject c = e.getAsJsonObject();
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
			ModelPart part = cube(c, texW, texH);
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
			movers.add(new Mover(holder, m.getKey().contains("bob"), m.getKey().contains("spin")));
		}
		ModelPart root = new ModelPart(List.of(), children);
		if (!movers.isEmpty()) {
			MOVERS.put(root, movers);
		}
		return root;
	}

	private record Mover(ModelPart part, boolean bob, boolean spin) {}

	private static final Map<ModelPart, List<Mover>> MOVERS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

	/** Moves the parts of a model that were put in groups named bob (up and down) or spin (turning), for the given time. */
	public static void animate(ModelPart root, float seconds) {
		List<Mover> list = root == null ? null : MOVERS.get(root);
		if (list == null) {
			return;
		}
		for (Mover m : list) {
			m.part().y = m.bob() ? (float) Math.sin(seconds * 2.6) * 0.7f : 0f;
			m.part().yRot = m.spin() ? seconds * 0.9f : 0f;
		}
	}

	private static ModelPart cube(JsonObject c, float texW, float texH) {
		return cube(c, texW, texH, 0f, 0f, 0f);
	}

	/** The cube as a part; (px, py, pz) is the pivot of the body part it hangs from, so it stays where it was modelled. */
	private static ModelPart cube(JsonObject c, float texW, float texH, float px, float py, float pz) {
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
		part.setInitialPose(net.minecraft.client.model.geom.PartPose.offsetAndRotation(-origin[0] - px, -origin[1] - py, origin[2] - pz, rx, ry, rz));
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
		return switch (name) {
			case "head" -> d.head;
			case "right_arm" -> d.rightArm;
			case "left_arm" -> d.leftArm;
			case "right_leg" -> d.rightLeg;
			case "left_leg" -> d.leftLeg;
			default -> d.body;
		};
	}

	private static final String[] PARTS = {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg"};

	/** An item whose cubes follow the body part named by their Blockbench group. */
	public static Rig buildRig(String id) {
		JsonObject o = RAW.get(id);
		if (o == null) {
			return null;
		}
		float texW = o.get("width").getAsFloat();
		float texH = o.get("height").getAsFloat();
		net.minecraft.client.model.player.PlayerModel d = driver();
		Map<String, ModelPart> bodyParts = new java.util.LinkedHashMap<>();
		for (String part : PARTS) {
			net.minecraft.client.model.geom.PartPose pivot = partOf(d, part).getInitialPose();
			Map<String, ModelPart> cubes = new java.util.LinkedHashMap<>();
			int n = 0;
			for (JsonElement e : o.getAsJsonArray("cubes")) {
				JsonObject c = e.getAsJsonObject();
				String own = c.has("part") ? c.get("part").getAsString() : "body";
				if (own.equals(part)) {
					cubes.put("c" + (n++), cube(c, texW, texH, pivot.x(), pivot.y(), pivot.z()));
				}
			}
			ModelPart bp = new ModelPart(List.of(), cubes);
			bp.setInitialPose(net.minecraft.client.model.geom.PartPose.offset(pivot.x(), pivot.y(), pivot.z()));
			bp.resetPose();
			bodyParts.put(part, bp);
		}
		return new Rig(new ModelPart(List.of(), bodyParts), bodyParts);
	}

	/** Cubes that move with the player's head, body, arms and legs. */
	public static final class Rig extends Model<AvatarRenderState> {
		private final Map<String, ModelPart> bodyParts;

		public Rig(ModelPart root, Map<String, ModelPart> bodyParts) {
			super(root, RenderTypes::entityCutout);
			this.bodyParts = bodyParts;
		}

		@Override
		public void setupAnim(AvatarRenderState state) {
			super.setupAnim(state);
			net.minecraft.client.model.player.PlayerModel d = driver();
			d.setupAnim(state);
			for (String part : PARTS) {
				bodyParts.get(part).loadPose(partOf(d, part).storePose());
			}
		}
	}

	/** The model as it hangs on a player in the world: a hat follows the head, a back item follows the body. */
	public static final class Worn extends Model<AvatarRenderState> {
		private final boolean head;

		public Worn(ModelPart root, boolean head) {
			super(root, RenderTypes::entityCutout);
			this.head = head;
		}

		@Override
		public void setupAnim(AvatarRenderState state) {
			super.setupAnim(state);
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
