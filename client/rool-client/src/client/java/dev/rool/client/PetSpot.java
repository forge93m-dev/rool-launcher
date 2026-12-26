package dev.rool.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where a pet is while its player does an emote that was not made for it: upright on the right shoulder, its feet on whatever is
 * the shoulder just then. Only when an arm or a somersault comes right through there it flutters up out of the way. When its player
 * lies down it sits on the chest.
 */
final class PetSpot {
	private static final Map<EmoteStore.Emote, PetSpot> CACHE = new ConcurrentHashMap<>();
	/** The feet of a pet on the shoulder, as it was modelled, sideways from the neck. */
	private static final float SHOULDER = -6.6f;
	private static final float HALF = 1.5f;
	private static final float TALL = 6f;
	/** Half of what it stands on. */
	private static final float FEET = 0.9f;
	/** How far back on the shoulder it sits, where fewer arms come by. */
	private static final float BACK = 1.2f;
	/** What comes this much higher than its feet is let pass; for more it flies. */
	private static final float STEP = 2.5f;
	private static final float FLOOR = 24f;
	private static final float[] HEAD = {-4.5f, -8.5f, -4.5f, 4.5f, 0f, 4.5f};
	private static final float[] BODY = {-4f, 0f, -2f, 4f, 12f, 2f};

	private final EmoteStore.Emote emote;
	private final int frames;
	private final float[] x;
	private final float[] y;
	private final float[] z;
	private final float[] yaw;
	/** How much it is in the air, from 0 to 1. */
	private final float[] air;

	private PetSpot(EmoteStore.Emote e) {
		emote = e;
		frames = e.frames;
		x = new float[frames];
		y = new float[frames];
		z = new float[frames];
		yaw = new float[frames];
		air = new float[frames];
		float[][] pose = new float[frames * EmoteStore.PARTS][7];
		float[] lying = new float[frames];
		for (int f = 0; f < frames; f++) {
			for (int part = 0; part < EmoteStore.PARTS; part++) {
				e.sampleFrame(f, part, pose[f * EmoteStore.PARTS + part]);
			}
			lying[f] = turn(pose[f * EmoteStore.PARTS + 1]).transform(new Vector3f(0, 1, 0)).y < 0.45f ? 1f : 0f;
		}
		lying = blur(lying, 7);
		float[] lift = new float[frames];
		float[] stand = new float[frames];
		float[] aside = new float[frames];
		for (int f = 0; f < frames; f++) {
			float[] body = pose[f * EmoteStore.PARTS + 1];
			Quaternionf q = turn(body);
			Vector3f side = q.transform(new Vector3f(-1, 0, 0));
			yaw[f] = (float) Math.atan2(side.z, -side.x);
			if (f > 0) { // goes on turning the same way, so that frames can be mixed
				yaw[f] = yaw[f - 1] + (float) Math.IEEEremainder(yaw[f] - yaw[f - 1], 2 * Math.PI);
			}
			Vector3f spot = q.transform(new Vector3f(SHOULDER, 0, BACK * settled(f))).lerp(q.transform(new Vector3f(0, 7, -2)), Pet.smooth(lying[f]));
			x[f] = body[0] + spot.x;
			y[f] = Math.min(FLOOR, body[1] + spot.y);
			z[f] = body[2] + spot.z;
			stand[f] = stand(pose, f) - y[f];
			lift[f] = y[f] - free(pose, f);
			aside[f] = beside(pose[f * EmoteStore.PARTS], f, y[f] + stand[f]);
		}
		float[] high = new float[frames];
		float[] most = new float[frames];
		float[] out = new float[frames];
		for (int f = 0; f < frames; f++) {
			high[f] = y[f] - lift[f];
			for (int d = -5; d <= 5; d++) {
				int at = clip(f + d);
				high[f] = Math.min(high[f], y[at] - lift[at]);
				most[f] = Math.max(most[f], lift[at] + stand[at]); // from where its feet are
				out[f] = Math.max(out[f], aside[at]);
			}
		}
		high = blur(high, 5);
		most = blur(most, 5);
		stand = blur(stand, 2);
		out = blur(out, 5);
		float[] softX = blur(x, 5);
		float[] softZ = blur(z, 5);
		for (int f = 0; f < frames; f++) {
			float k = Pet.smooth((most[f] - STEP) / 1.5f);
			air[f] = k;
			y[f] = Math.min(FLOOR, y[f] + stand[f]) * (1f - k) + high[f] * k;
			x[f] += (softX[f] - x[f]) * k - out[f] * (float) Math.cos(yaw[f]);
			z[f] += (softZ[f] - z[f]) * k + out[f] * (float) Math.sin(yaw[f]);
		}
	}

	private static Quaternionf turn(float[] p) {
		return new Quaternionf(p[3], p[4], p[5], p[6]);
	}

	/** The frame itself, or in an emote that goes round the one that comes instead. */
	private int clip(int f) {
		if (f >= frames && emote.loop >= 0) {
			return emote.loop + (f - emote.loop) % (frames - emote.loop);
		}
		return Math.max(0, Math.min(frames - 1, f));
	}

	private float[] blur(float[] from, int wide) {
		float[] out = new float[frames];
		for (int f = 0; f < frames; f++) {
			float sum = 0f;
			float all = 0f;
			for (int d = -wide; d <= wide; d++) {
				float w = wide + 1 - Math.abs(d);
				sum += from[clip(f + d)] * w;
				all += w;
			}
			out[f] = sum / all;
		}
		return out;
	}

	/** The body, or a half of an arm or leg as this emote draws it, around its joint: x, y, z from and to. */
	private float[] box(int part) {
		if (part == 1) {
			return BODY;
		}
		float[] y = emote.boxes[(part < 6 ? 0 : 2) + part % 2];
		return new float[] {-2f, y[0], -2f, 2f, y[1], 2f};
	}

	private interface Point {
		void at(float side, float up, float ahead);
	}

	/** Every point of a grid on this box, seen from the pet's feet. */
	private void each(float[] at, float[] b, int f, Point p) {
		Quaternionf q = turn(at);
		float cos = (float) Math.cos(yaw[f]);
		float sin = (float) Math.sin(yaw[f]);
		Vector3f v = new Vector3f();
		for (int i = 0; i <= 5; i++) {
			for (int j = 0; j <= 7; j++) {
				for (int k = 0; k <= 5; k++) {
					q.transform(v.set(b[0] + (b[3] - b[0]) * i / 5f, b[1] + (b[4] - b[1]) * j / 7f, b[2] + (b[5] - b[2]) * k / 5f));
					float dx = v.x + at[0] - x[f];
					float dz = v.z + at[2] - z[f];
					p.at(dx * cos - dz * sin, v.y + at[1], dx * sin + dz * cos);
				}
			}
		}
	}

	/** From 0 to 1 while the emote begins, and back at the end of one that ends: there it sits as it always does. */
	private float settled(int f) {
		return Pet.smooth(f / 10f) * (emote.loop >= 0 ? 1f : Pet.smooth((frames - 1 - f) / 10f));
	}

	/** The height of the upper arm or the body under its feet. */
	private float stand(float[][] pose, int f) {
		float[] top = {Float.MAX_VALUE};
		for (int part = 1; part <= 2; part++) {
			each(pose[f * EmoteStore.PARTS + part], box(part), f, (side, up, ahead) -> {
				if (Math.abs(side) < FEET && Math.abs(ahead) < FEET) {
					top[0] = Math.min(top[0], up);
				}
			});
		}
		return top[0] == Float.MAX_VALUE ? y[f] : Math.max(y[f] - 2 * STEP, Math.min(y[f] + STEP, top[0]));
	}

	/** The height at which its feet are clear of the player's arms, legs and body. */
	private float free(float[][] pose, int f) {
		java.util.List<Float> above = new java.util.ArrayList<>();
		for (int part = 1; part < EmoteStore.PARTS; part++) {
			each(pose[f * EmoteStore.PARTS + part], box(part), f, (side, up, ahead) -> {
				if (Math.abs(side) < HALF && Math.abs(ahead) < HALF && up < y[f] - 0.05f) {
					above.add(up);
				}
			});
		}
		above.sort(java.util.Comparator.reverseOrder());
		float feet = y[f];
		for (float up : above) {
			if (up > feet - TALL) {
				feet = Math.min(feet, up);
			}
		}
		return feet;
	}

	/** How far it has to move away from the head. */
	private float beside(float[] head, int f, float feet) {
		float[] most = {0f};
		each(head, HEAD, f, (side, up, ahead) -> {
			if (up < feet && up > feet - TALL && Math.abs(ahead) < HALF && side > -HALF && side < HALF) {
				most[0] = Math.max(most[0], HALF - side);
			}
		});
		return Math.min(3f, most[0]);
	}

	/** Writes where the pet's model goes (x y z qx qy qz qw) and returns how much it is in the air. */
	static float at(EmoteStore.Emote e, long ms, float[] out) {
		PetSpot s = CACHE.computeIfAbsent(e, PetSpot::new);
		double f = ms * e.fps / 1000.0;
		if (e.loop >= 0 && f >= e.frames) {
			f = e.loop + (f - e.loop) % (e.frames - e.loop);
		}
		f = Math.min(f, e.frames - 1);
		int a = (int) f;
		int b = Math.min(a + 1, e.frames - 1);
		float k = (float) (f - a);
		float turned = s.yaw[a] + (s.yaw[b] - s.yaw[a]) * k;
		Quaternionf q = new Quaternionf().rotationY(turned);
		Vector3f feet = q.transform(new Vector3f(SHOULDER, 0, 0));
		out[0] = s.x[a] + (s.x[b] - s.x[a]) * k - feet.x;
		out[1] = s.y[a] + (s.y[b] - s.y[a]) * k;
		out[2] = s.z[a] + (s.z[b] - s.z[a]) * k - feet.z;
		out[3] = q.x;
		out[4] = q.y;
		out[5] = q.z;
		out[6] = q.w;
		return s.air[a] + (s.air[b] - s.air[a]) * k;
	}
}
