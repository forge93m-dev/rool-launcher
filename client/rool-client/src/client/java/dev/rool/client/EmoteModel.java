package dev.rool.client;

import java.util.EnumSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The player as drawn while dancing: the same skin, but arms and legs in two halves so elbows and knees bend. */
public final class EmoteModel extends Model<AvatarRenderState> {
	private static final String[] NAMES = {"head", "body", "rightArm", "rightForearm", "leftArm", "leftForearm", "rightLeg", "rightShin", "leftLeg", "leftShin"};
	private static final Map<String, EmoteModel> CACHE = new ConcurrentHashMap<>();

	private final ModelPart[] bones = new ModelPart[NAMES.length];
	private final float[] at = new float[7];
	/** All the bones, for drawing the figure in a menu. */
	final ModelPart root;

	/** Where each box sits and how it is stretched: written on the part after baking. */
	private record Fit(int bone, String name, float x, float y, float z, float sx, float sy, float sz) {}

	private EmoteModel(ModelPart root) {
		super(root, RenderTypes::entityTranslucent);
		this.root = root;
		for (int i = 0; i < NAMES.length; i++) {
			bones[i] = root.getChild(NAMES[i]);
		}
	}

	public static EmoteModel of(EmoteStore.Emote e, boolean slim) {
		return CACHE.computeIfAbsent(e.id + (slim ? "/slim" : "/wide"), k -> {
			EmoteModel model = build(e, slim);
			for (int i = 2; i < NAMES.length; i++) {
				model.bones[i].visible = false;
			}
			return model;
		});
	}

	/** A figure of its own for the menu, so posing it there does not disturb the dancers in the world. */
	public static EmoteModel preview(EmoteStore.Emote e, boolean slim) {
		return CACHE.computeIfAbsent("menu/" + e.id + (slim ? "/slim" : "/wide"), k -> build(e, slim));
	}

	private static EmoteModel build(EmoteStore.Emote e, boolean slim) {
		MeshDefinition mesh = new MeshDefinition();
		java.util.List<Fit> fits = new java.util.ArrayList<>();
		PartDefinition root = mesh.getRoot();
		PartDefinition[] b = new PartDefinition[NAMES.length];
		for (int i = 0; i < NAMES.length; i++) {
			b[i] = root.addOrReplaceChild(NAMES[i], CubeListBuilder.create(), PartPose.ZERO);
		}
		box(fits, b, 0, "skin", 0, 0, 8, 8, 8, 0, false, -4, -8, -4, 8, 8, 8, 0);
		box(fits, b, 0, "outer", 32, 0, 8, 8, 8, 0, false, -4, -8, -4, 8, 8, 8, .4f);
		box(fits, b, 1, "skin", 16, 16, 8, 12, 4, 0, false, -4, 0, -2, 8, 12, 4, 0);
		box(fits, b, 1, "outer", 16, 32, 8, 12, 4, 0, false, -4, 0, -2, 8, 12, 4, .25f);
		int w = slim ? 3 : 4;
		for (int side = 0; side < 2; side++) {
			boolean right = side == 0;
			// a slim arm keeps the edge next to the body
			float x = !slim ? -2 : right ? -1 : -2;
			int au = right ? 40 : 32, av = right ? 16 : 48, aou = right ? 40 : 48, aov = right ? 32 : 48;
			int lu = right ? 0 : 16, lv = right ? 16 : 48, lou = 0, lov = right ? 32 : 48;
			limb(fits, b, 2 + side * 2, au, av, aou, aov, w, 0, x, e.boxes[0], 1f, .2f);
			limb(fits, b, 3 + side * 2, au, av, aou, aov, w, 6, x, e.boxes[1], e.armThin, .2f);
			limb(fits, b, 6 + side * 2, lu, lv, lou, lov, 4, 0, -2, e.boxes[2], 1f, .2f);
			limb(fits, b, 7 + side * 2, lu, lv, lou, lov, 4, 6, -2, e.boxes[3], e.legThin, .2f);
		}
		ModelPart baked = LayerDefinition.create(mesh, 64, 64).bakeRoot();
		for (Fit f : fits) {
			ModelPart part = baked.getChild(NAMES[f.bone]).getChild(f.name);
			part.x = f.x;
			part.y = f.y;
			part.z = f.z;
			part.xScale = f.sx;
			part.yScale = f.sy;
			part.zScale = f.sz;
		}
		return new EmoteModel(baked);
	}

	/** One half of an arm or leg: rows `from`..`from`+6 of the skin's limb, drawn between y[0] and y[1]. */
	private static void limb(java.util.List<Fit> fits, PartDefinition[] bones, int bone, int u, int v, int ou, int ov, int w, int from, float x, float[] y, float thin, float grow) {
		float tw = w * thin;
		float td = 4 * thin;
		float tx = x + (w - tw) / 2;
		box(fits, bones, bone, "skin", u, v, w, 6, 4, from, true, tx, y[0], -td / 2, tw, y[1] - y[0], td, 0);
		box(fits, bones, bone, "outer", ou, ov, w, 6, 4, from, true, tx, y[0], -td / 2, tw, y[1] - y[0], td, grow);
	}

	/**
	 * A box w h d with its picture at u v, stretched to sit at x y z with size tw th td (plus `grow` all round). For half a limb the
	 * side faces take the rows starting at `from`, while the ends use the limb's own end pictures.
	 */
	private static void box(java.util.List<Fit> fits, PartDefinition[] bones, int bone, String name, int u, int v, int w, int h, int d, int from, boolean half,
			float x, float y, float z, float tw, float th, float td, float grow) {
		float sx = (tw + 2 * grow) / w, sy = (th + 2 * grow) / h, sz = (td + 2 * grow) / d;
		fits.add(new Fit(bone, name, x - grow, y - grow, z - grow, sx, sy, sz));
		if (!half) {
			bones[bone].addOrReplaceChild(name, CubeListBuilder.create().texOffs(u, v).addBox(0, 0, 0, w, h, d), PartPose.ZERO);
			return;
		}
		bones[bone].addOrReplaceChild(name, CubeListBuilder.create()
			.texOffs(u, v + from).addBox(0, 0, 0, w, h, d, EnumSet.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST))
			.texOffs(u, v).addBox(0, 0, 0, w, h, d, EnumSet.of(Direction.UP, Direction.DOWN)), PartPose.ZERO);
	}

	@Override
	public void setupAnim(AvatarRenderState state) {
		// every bone is posed here in full, and the boxes on them keep their fit, so nothing is reset first
		String name = state instanceof CosmeticNamed n ? n.roolclient$name() : null;
		EmoteStore.Emote e = EmoteStore.emoteOf(name);
		if (e == null) {
			return;
		}
		pose(e, EmoteStore.elapsed(name));
	}

	static void turn(ModelPart p, Quaternionf q) {
		Vector3f angles = q.getEulerAnglesZYX(new Vector3f());
		p.xRot = angles.x;
		p.yRot = angles.y;
		p.zRot = angles.z;
	}

	/** Puts the bones where they are `ms` after the start of the dance. */
	public void pose(EmoteStore.Emote e, long ms) {
		for (int i = 0; i < NAMES.length; i++) {
			e.sample(ms, i, at);
			ModelPart p = bones[i];
			p.x = at[0];
			p.y = at[1];
			p.z = at[2];
			turn(p, new Quaternionf(at[3], at[4], at[5], at[6]));
		}
		bones[0].xScale = bones[0].yScale = bones[0].zScale = e.headScale;
	}
}
