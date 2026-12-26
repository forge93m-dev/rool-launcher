package dev.rool.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Where the ten bones of a player are (the order of EmoteStore.PARTS): x, y, z and a quaternion each. For the figure in menus. */
final class Stance {
	static final float[][] REST = {{0, 0, 0}, {0, 0, 0}, {-6, 2, 0}, {-6, 6, 0}, {6, 2, 0}, {6, 6, 0}, {-2, 12, 0}, {-2, 18, 0}, {2, 12, 0}, {2, 18, 0}};

	final float[][] bones = new float[EmoteStore.PARTS][];
	float headScale = 1f;
	/** The emote this is a moment of, or null. */
	EmoteStore.Emote emote;
	long ms;

	private Stance() {
		for (int i = 0; i < bones.length; i++) {
			bones[i] = new float[] {REST[i][0], REST[i][1], REST[i][2], 0, 0, 0, 1};
		}
	}

	private void bone(int i, float x, float y, float z, Quaternionf q) {
		bones[i] = new float[] {x, y, z, q.x, q.y, q.z, q.w};
	}

	private static Quaternionf turn(float x, float y, float z) {
		return new Quaternionf().rotationZYX(z, y, x);
	}

	/** An arm (its elbow is 4 below the shoulder) or a leg (its knee is 6 below the hip); `bend` turns the lower half further. */
	private void limb(int bone, float x, float y, float z, Quaternionf q, float bend) {
		bone(bone, x, y, z, q);
		Vector3f joint = q.transform(new Vector3f(0, bone < 6 ? 4 : 6, 0)).add(x, y, z);
		bone(bone + 1, joint.x, joint.y, joint.z, new Quaternionf(q).rotateX(bend));
	}

	/** Breathing, the arms swaying a little. */
	static Stance stand(float t) {
		Stance s = new Stance();
		float breath = (float) Math.sin(t * 1.9f);
		for (int side = -1; side <= 1; side += 2) {
			Quaternionf q = turn(0.05f * (float) Math.sin(t * 1.3f - side), 0, -side * (0.075f + 0.03f * breath));
			s.limb(side < 0 ? 2 : 4, side * 6, 2, 0, q, -0.1f - 0.03f * breath);
		}
		s.bone(1, 0, 0, 0, turn(0, 0, 0.012f * (float) Math.sin(t * 0.8f)));
		return s;
	}

	/** Walking on the spot the way the game does it, or sneaking. */
	static Stance walk(float t, boolean sneak) {
		Stance s = new Stance();
		float swing = (float) Math.cos(t * (sneak ? 4 : 7)) * (sneak ? 0.45f : 0.85f);
		float down = sneak ? 3.2f : 0f;
		if (sneak) {
			s.bone(0, 0, 4.2f, 0, new Quaternionf());
			s.bone(1, 0, down, 0, turn(0.5f, 0, 0));
		}
		for (int side = -1; side <= 1; side += 2) {
			s.limb(side < 0 ? 2 : 4, side * 6, 2 + down, 0, turn(-side * swing + (sneak ? 0.4f : 0f), 0, -side * 0.06f), 0);
			s.limb(side < 0 ? 6 : 8, side * 2, sneak ? 12.2f : 12f, sneak ? 4 : 0, turn(side * swing, 0, 0), 0);
		}
		return s;
	}

	static Stance dance(EmoteStore.Emote emote, long ms) {
		Stance s = new Stance();
		s.emote = emote;
		s.ms = ms;
		s.headScale = emote.headScale;
		for (int i = 0; i < s.bones.length; i++) {
			emote.sample(ms, i, s.bones[i]);
		}
		return s;
	}

	/** Turns the head towards something: radians to the side and down. */
	Stance look(float yaw, float pitch) {
		float[] h = bones[0];
		Quaternionf q = new Quaternionf(h[3], h[4], h[5], h[6]).mul(turn(pitch, yaw, 0));
		bone(0, h[0], h[1], h[2], q);
		return this;
	}

	/** Goes from `old` to this, `k` of the way. */
	Stance after(Stance old, float k) {
		if (old == null || k >= 1f) {
			return this;
		}
		Stance s = new Stance();
		s.emote = emote;
		s.ms = ms;
		s.headScale = old.headScale + (headScale - old.headScale) * k;
		for (int i = 0; i < bones.length; i++) {
			float[] a = old.bones[i];
			float[] b = bones[i];
			Quaternionf q = new Quaternionf(a[3], a[4], a[5], a[6]).normalize().slerp(new Quaternionf(b[3], b[4], b[5], b[6]).normalize(), k);
			s.bone(i, a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k, q);
		}
		return s;
	}
}
