package dev.rool.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The arms and legs of a dancing player. A box cannot bend, so two of them leave a notch at an elbow or a knee. Here the two
 * halves end in the same four corners, which makes one bent limb with nothing open and nothing sticking out. The faces are
 * built by us rather than by moving the game's own boxes, because Sodium draws those from a copy of its own.
 */
public final class LimbMesh {
	/** How far along the limb a shared corner may sit from the joint, in pixels: a limb folded right up stays blunt. */
	private static final float REACH = 2.2f;

	/** One face: its corners (top left, bottom left, bottom right, top right of the picture) and where the picture is. */
	private record Face(Vector3f[] at, float u0, float v0, float u1, float v1, Vector3f normal) {}

	private final List<Face> faces = new ArrayList<>(96);

	private LimbMesh() {}

	public static LimbMesh of(EmoteStore.Emote e, long ms, boolean slim) {
		LimbMesh mesh = new LimbMesh();
		float[] at = new float[7];
		for (int side = 0; side < 2; side++) {
			boolean right = side == 0;
			int w = slim ? 3 : 4;
			float x = !slim ? -2 : right ? -1 : -2;
			mesh.limb(e, ms, at, 2 + side * 2, 0, x, w, e.armThin, right ? 40 : 32, right ? 16 : 48, right ? 40 : 48, right ? 32 : 48);
			mesh.limb(e, ms, at, 6 + side * 2, 2, -2, 4, e.legThin, right ? 0 : 16, right ? 16 : 48, 0, right ? 32 : 48);
		}
		return mesh;
	}

	/** An upper half (bone) with its lower half (bone + 1): `part` is where their sizes are in the emote's boxes. */
	private void limb(EmoteStore.Emote e, long ms, float[] at, int bone, int part, float x, int w, float lowerThin, int u, int v, int ou, int ov) {
		e.sample(ms, bone, at);
		Vector3f a = new Vector3f(at[0], at[1], at[2]);
		Quaternionf qa = new Quaternionf(at[3], at[4], at[5], at[6]).normalize();
		e.sample(ms, bone + 1, at);
		Vector3f b = new Vector3f(at[0], at[1], at[2]);
		Quaternionf qb = new Quaternionf(at[3], at[4], at[5], at[6]).normalize();
		Vector3f da = qa.transform(new Vector3f(0, 1, 0));
		Vector3f db = qb.transform(new Vector3f(0, 1, 0));
		// the lower half is the upper one swung at the joint: any twist between them would pinch the limb
		qb = new Quaternionf().rotationTo(da, db).mul(qa);

		for (int layer = 0; layer < 2; layer++) {
			float grow = layer == 0 ? 0 : 0.2f;
			int lu = layer == 0 ? u : ou, lv = layer == 0 ? v : ov;
			Vector3f[][][] upper = box(a, qa, x, w, 1f, e.boxes[part], grow);
			Vector3f[][][] lower = box(b, qb, x, w, lowerThin, e.boxes[part + 1], grow);
			Vector3f n = new Vector3f(da).add(db);
			if (n.length() < 0.2f) {
				n.set(da);
			}
			n.normalize();
			for (int i = 0; i < 2; i++) {
				for (int k = 0; k < 2; k++) {
					Vector3f mine = corner(a, qa, da, x, w, 1f, grow, i, k, b, n);
					Vector3f theirs = corner(b, qb, db, x, w, lowerThin, grow, i, k, b, n);
					Vector3f shared = mine.add(theirs).mul(0.5f);
					upper[i][1][k] = shared;
					lower[i][0][k] = shared;
				}
			}
			faces(upper, lu, lv, w, 0, false);
			faces(lower, lu, lv, w, 6, true);
		}
	}

	/** Where one long edge of a half crosses the plane that halves the bend. */
	private static Vector3f corner(Vector3f origin, Quaternionf q, Vector3f along, float x, int w, float thin, float grow, int i, int k, Vector3f joint, Vector3f n) {
		float tx = x + (w - w * thin) / 2;
		Vector3f start = q.transform(new Vector3f(i == 0 ? tx - grow : tx + w * thin + grow, 0, k == 0 ? -2 * thin - grow : 2 * thin + grow)).add(origin);
		float t = new Vector3f(joint).sub(start).dot(n) / Math.max(along.dot(n), 0.25f);
		float middle = new Vector3f(joint).sub(origin).dot(along);
		t = Math.max(middle - REACH, Math.min(middle + REACH, t));
		return start.add(along.x * t, along.y * t, along.z * t);
	}

	/** The eight corners of a half, as [x][y][z] with 0 for the low side and 1 for the high one. */
	private static Vector3f[][][] box(Vector3f origin, Quaternionf q, float x, int w, float thin, float[] y, float grow) {
		float tx = x + (w - w * thin) / 2;
		Vector3f[][][] p = new Vector3f[2][2][2];
		for (int i = 0; i < 2; i++) {
			for (int j = 0; j < 2; j++) {
				for (int k = 0; k < 2; k++) {
					p[i][j][k] = q.transform(new Vector3f(i == 0 ? tx - grow : tx + w * thin + grow, j == 0 ? y[0] - grow : y[1] + grow,
						k == 0 ? -2 * thin - grow : 2 * thin + grow)).add(origin);
				}
			}
		}
		return p;
	}

	/** The four sides, with skin rows from `from`, and the free end. The end at the joint is inside the limb. */
	private void faces(Vector3f[][][] p, int u, int v, int w, int from, boolean lower) {
		Vector3f middle = new Vector3f();
		for (Vector3f[][] i : p) {
			for (Vector3f[] j : i) {
				for (Vector3f k : j) {
					middle.add(k);
				}
			}
		}
		middle.div(8);
		int d = 4, top = v + d + from;
		face(middle, u + d, top, w, 6, p[0][0][0], p[0][1][0], p[1][1][0], p[1][0][0]); // front
		face(middle, u + d + w + d, top, w, 6, p[1][0][1], p[1][1][1], p[0][1][1], p[0][0][1]); // back
		face(middle, u, top, d, 6, p[0][0][1], p[0][1][1], p[0][1][0], p[0][0][0]); // right
		face(middle, u + d + w, top, d, 6, p[1][0][0], p[1][1][0], p[1][1][1], p[1][0][1]); // left
		if (lower) {
			face(middle, u + d + w, v, w, d, p[0][1][0], p[0][1][1], p[1][1][1], p[1][1][0]); // hand or sole
		} else {
			face(middle, u + d, v, w, d, p[0][0][1], p[0][0][0], p[1][0][0], p[1][0][1]); // shoulder or hip
		}
	}

	private void face(Vector3f middle, int u, int v, int w, int h, Vector3f... at) {
		Vector3f centre = new Vector3f(at[0]).add(at[1]).add(at[2]).add(at[3]).div(4);
		Vector3f normal = new Vector3f(at[2]).sub(at[0]).cross(new Vector3f(at[3]).sub(at[1])).normalize();
		if (normal.dot(centre.sub(middle)) < 0) {
			normal.negate();
		}
		faces.add(new Face(at, u / 64f, v / 64f, (u + w) / 64f, (v + h) / 64f, normal));
	}

	/** Writes the faces where the model would be: the pose is the one the body is drawn with. */
	public void draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay) {
		for (Face f : faces) {
			vertex(pose, out, f, 0, f.u0, f.v0, light, overlay);
			vertex(pose, out, f, 1, f.u0, f.v1, light, overlay);
			vertex(pose, out, f, 2, f.u1, f.v1, light, overlay);
			vertex(pose, out, f, 3, f.u1, f.v0, light, overlay);
		}
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer out, Face f, int i, float u, float v, int light, int overlay) {
		Vector3f p = f.at[i];
		out.addVertex(pose, p.x / 16, p.y / 16, p.z / 16).setColor(-1).setUv(u, v).setOverlay(overlay).setLight(light)
			.setNormal(pose, f.normal.x, f.normal.y, f.normal.z);
	}
}
