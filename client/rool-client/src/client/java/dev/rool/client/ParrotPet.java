package dev.rool.client;

import net.minecraft.client.model.geom.ModelPart;

/**
 * The parrot: a restless clown. It dances with its crest up, preens a wing, screams with its beak wide open, then sidles
 * to the edge of the shoulder, drops over it and hangs there head down, swinging, until it flaps itself back up.
 */
final class ParrotPet extends Pet {
	private static final float ACT = 20f;
	private static final float DANCE = 0.4f;
	private static final float DANCE_END = 5.6f;
	private static final float PREEN = 6.4f;
	private static final float SCREAM = 9.4f;
	private static final float SIDLE = 11.6f;
	private static final float HANG = 12.6f;
	private static final float CLIMB = 16f;
	private static final float HOME = 17.2f;
	/** Beats a second. */
	private static final float TEMPO = 2.1f;
	/** From where it stands to the edge of the shoulder. */
	private static final float EDGE = 1.9f;

	@Override
	String carrier(String bone) {
		return switch (bone) {
			case "pbody", "plegp", "plegm" -> "";
			case "pcrest", "pjaw", "plidp", "plidm" -> "phead";
			default -> "pbody";
		};
	}

	@Override
	void pose(ModelPart whole, float seconds) {
		float t = within(seconds, ACT);
		float dance = during(t, DANCE, DANCE_END, 0.35f);
		float beat = (t - DANCE) * TEMPO;
		float bounce = Math.abs(sin(PI * beat));
		float side = sin(PI * beat * 0.5f + PI / 4f);
		side = Math.signum(side) * (float) Math.sqrt(Math.abs(side)); // stays on either side, crosses quickly
		boolean second = beat > 5.5f; // the second half of the dance is wilder
		float wild = dance * smooth((beat - 5.2f) / 0.6f);
		float preen = during(t, PREEN, PREEN + 2.4f, 0.3f);
		float nibble = preen * sin(t * 24f) * (0.5f + 0.5f * sin(t * 5f));
		float draw = during(t, SCREAM - 0.05f, SCREAM + 0.45f, 0.2f);
		float scream = during(t, SCREAM + 0.35f, SCREAM + 1.6f, 0.1f);

		// --- over the edge: tips over, swings to a stop, and flaps back up ---
		float walk = smooth((t - SIDLE) / 0.9f) * (1f - smooth((t - HOME) / 0.9f));
		float walking = during(t, SIDLE, SIDLE + 0.9f, 0.1f) + during(t, HOME, HOME + 0.9f, 0.1f);
		float sinceDrop = t - HANG;
		float hang = 0f;
		if (sinceDrop > 0f) {
			float drop = Math.min(1f, sinceDrop / 0.55f);
			hang = drop * drop;
			hang += sinceDrop > 0.55f ? 0.2f * sin((sinceDrop - 0.55f) * 5.2f) * (float) Math.exp(-(sinceDrop - 0.55f) * 0.55f) : 0f;
			hang *= 1f - smooth((t - CLIMB) / 0.7f);
		}
		float climb = during(t, CLIMB - 0.1f, CLIMB + 0.95f, 0.12f);
		float over = 2.05f * hang;
		float step = (walking + 0.6f * dance) * sin(t * (walking > 0.1f ? 22f : PI * TEMPO));

		// the whole bird turns about its feet, which hold on to the shoulder
		float feet = -6.6f;
		perch(whole, -feet, 1.4f, 1f - walk, 1f);
		whole.zRot = -over;
		whole.x += -EDGE * walk + 0.15f * hang + feet - feet * (float) Math.cos(over);
		whole.y = -rise * (1f - Math.max(0f, hang) * 0.7f) - 0.12f * dance + feet * sin(over);

		// --- body ---
		place("pbody", -0.35f * side * dance, -0.42f * bounce * dance - 0.2f * draw, 0f);
		turn("pbody", 0.28f * scream - 0.2f * draw + 0.12f * wild * bounce, 0.35f * wild * side - 0.1f * preen, (side > 0f ? 0.12f : 0.26f) * side * dance + 0.06f * step * (1f - dance));
		size("pbody", 1f - 0.03f * bounce * dance, 1f + 0.06f * bounce * dance + 0.07f * draw + 0.02f * sin(seconds * 3.1f), 1f);
		place("plegp", 0f, -0.45f * Math.max(0f, step), 0f);
		place("plegm", 0f, -0.45f * Math.max(0f, -step), 0f);

		// --- head: jerky glances; nods to the beat; buried in the wing; upright in the world while hanging ---
		float glance = held(t, 0.09f, new float[][] {{0f, 0.2f}, {DANCE_END, 0.7f}, {DANCE_END + 0.45f, 0.1f}, {PREEN + 2.5f, 0.6f}, {SCREAM - 0.2f, 0.15f},
			{SIDLE - 0.2f, 0.7f}, {HANG + 0.9f, -0.5f}, {HANG + 1.5f, 0.6f}, {HANG + 2.3f, 0f}, {HOME + 1f, 0.8f}, {HOME + 1.5f, 0.2f}, {HOME + 2.1f, 0.5f}, {ACT - 0.1f, 0.2f}});
		float cock = held(t, 0.1f, new float[][] {{0f, 0f}, {DANCE_END + 0.2f, 0.4f}, {PREEN, 0f}, {HANG + 1.1f, 0.7f}, {HANG + 1.9f, -0.5f}, {CLIMB, 0f}, {HOME + 1.2f, 0.5f}, {HOME + 1.9f, 0f}});
		float ahead = (1f - dance) * (1f - preen);
		turn("phead", 0.42f * dance * (bounce - 0.45f) + 0.5f * preen + 0.12f * nibble - 0.5f * scream + 0.06f * scream * sin(t * 40f),
			glance * ahead + 2.0f * preen + 0.15f * nibble, cock * ahead - 0.3f * side * dance + (second ? 0.25f * wild * side : 0f) + 0.2f * preen);
		place("phead", 0f, -0.35f * scream - 0.15f * bounce * dance + 0.25f * preen, -0.3f * scream);
		turn("pjaw", 0.75f * scream * (0.8f + 0.2f * sin(t * 33f)) + 0.25f * Math.max(0f, nibble) + 0.3f * during(t, HANG + 1.6f, HANG + 2f, 0.1f), 0f, 0f);
		float crest = Math.max(Math.max(0.9f * dance, scream), 0.7f * climb);
		turn("pcrest", 0.55f - 0.85f * crest, 0f, 0f);
		float blink = Math.max(during(seconds % 2.3f, 1f, 1.14f, 0.05f), 0.8f * preen);
		size("plidp", 1f, blink, 1f);
		size("plidm", 1f, blink, 1f);

		// --- wings: out on every second beat, one held up for preening, both spread for a scream, flapping on the way up ---
		float flap = climb * (0.75f + 0.65f * sin(t * 42f));
		float shrug = wild * 1.0f * bounce + 0.3f * dance * bounce * (1f - wild);
		float swing = hang * 0.35f * smooth(hang);
		turn("pwingp", -0.35f * preen, 0f, shrug + 0.6f * preen + 1.15f * scream + flap * (1f - 0.9f * Math.min(1f, hang * 1.6f)) + 0.1f * Math.abs(step) * walking);
		// next to the player's head there is room only for a little of it, and all of it out at the edge
		float room = inPlace ? 1f : (0.24f * (1f - turned) + 0.3f * walk) + 0.5f * Math.min(1f, Math.max(0f, hang));
		turn("pwingm", 0f, 0f, -room * (shrug + 1.15f * scream + flap + swing));

		// --- tail: wags with the dance, fans the air while swinging ---
		// (clear of the back of the arm)
		turn("ptail1", 0.92f + 0.1f * sin(seconds * 3.1f) + 0.1f * scream + 0.2f * climb * sin(t * 21f), 0f, -0.35f * side * dance * (1f - Math.min(1f, 1.4f * turned)) + 0.3f * hang * sin(sinceDrop * 5.2f - 1f));
	}

	@Override
	float quiet() {
		return 0f;
	}

	@Override
	void enjoy(float much, float rub, float seconds) {
		// crest up, bobbing, a foot tapping along as it cannot keep still
		more("phead", 0.14f * rub * much, -0.3f * much, (0.32f + 0.12f * rub) * much);
		more("pbody", 0f, 0f, (0.13f + 0.03f * rub) * much); // it is narrow, so it leans over to the hand
		more("pcrest", (-0.8f + 0.12f * rub) * much, 0f, 0f);
		place("plegp", 0f, -0.45f * Math.max(0f, sin(seconds * 18f)) * much, 0f);
		more("pwingp", 0f, 0f, 0.12f * (1f + rub) * much);
		more("ptail1", 0f, 0f, 0.25f * sin(seconds * 9f) * much);
		shut("plidp", much);
		shut("plidm", much);
	}

	/** Dances from side to side, and lifts the wing next to its player for a high five. */
	@Override
	void act(float side, float dance, float five, float seconds) {
		float bounce = (1f - side * side) * dance;
		place("pbody", 0.5f * side * dance, -0.6f * bounce, 0f);
		more("pbody", 0.1f * bounce, 0.3f * side * dance, -0.2f * side * dance + 0.1f * five);
		swell("pbody", 1f - 0.04f * bounce, 1f + 0.08f * bounce, 1f);
		more("phead", 0.4f * (0.5f - bounce) * dance - 0.2f * five, -0.25f * five, 0.34f * side * dance);
		more("pcrest", -0.85f * Math.max(dance, five), 0f, 0f);
		place("plegp", 0f, -0.6f * Math.max(0f, side) * dance, 0f);
		place("plegm", 0f, -0.6f * Math.max(0f, -side) * dance, 0f);
		more("pjaw", 0.35f * Math.max(bounce, five), 0f, 0f);
		more("pwingp", 0f, 0f, 0.95f * bounce + 0.4f * five);
		more("pwingm", 0f, 0f, -0.75f * bounce - 1.95f * five);
		more("ptail1", 0f, 0f, 0.4f * side * dance);
	}

	@Override
	void flutter(float outer, float inner, float beat) {
		more("pwingp", 0f, 0f, (1.1f + 0.6f * beat) * outer);
		more("pwingm", 0f, 0f, -(1.1f + 0.6f * beat) * inner);
	}
}
