package dev.rool.client;

import net.minecraft.client.model.geom.ModelPart;

/**
 * The owl: still and slow, then suddenly quick. It turns its head all the way round, weighs up a distance by moving its
 * head about without turning it, tips it over in wonder, puffs up its feathers, stretches a wing, and dozes off until it
 * wakes with a start.
 */
final class OwlPet extends Pet {
	private static final float ACT = 26f;
	private static final float ROUND = 2f;
	private static final float MEASURE = 7f;
	private static final float WONDER = 10f;
	private static final float PUFF = 12.4f;
	private static final float DOZE = 15.4f;
	private static final float START = 20.6f;
	private static final float STRETCH = 22.6f;

	@Override
	String carrier(String bone) {
		return switch (bone) {
			case "obody", "olegs" -> "";
			case "olidp", "olidm", "otuftp", "otuftm" -> "ohead";
			default -> "obody";
		};
	}

	@Override
	void pose(ModelPart whole, float seconds) {
		float t = within(seconds, ACT);
		perch(whole, 6.9f, 1.65f, 1f, 1f);
		whole.y = -rise;

		float dozing = during(t, DOZE, START + 0.12f, 0.12f) * smooth((t - DOZE) / 2.2f);
		float since = t - START;
		float shock = since > 0f ? smooth(since / 0.08f) * smooth((1.7f - since) / 0.5f) : 0f;
		float hop = since > 0f && since < 0.42f ? sin(PI * since / 0.42f) : 0f;
		float puff = during(t, PUFF, PUFF + 2.2f, 0.45f);
		float ruffle = during(t, PUFF + 0.8f, PUFF + 1.7f, 0.2f) * sin(t * 34f);
		float stretch = during(t, STRETCH, STRETCH + 2.2f, 0.7f);
		float wonder = during(t, WONDER, WONDER + 1.9f, 0.3f);
		float measure = during(t, MEASURE, MEASURE + 2.4f, 0.3f);
		float breath = sin(seconds * (dozing > 0.5f ? 1.1f : 1.7f));

		// --- body: round and calm, fluffed up while cold, sinking while asleep ---
		float fat = 0.02f * breath + 0.17f * puff * (1f - 0.7f * turned) + 0.05f * dozing - 0.09f * shock;
		size("obody", 1f + fat, 1f + 0.025f * breath + 0.05f * puff - 0.08f * dozing + 0.13f * shock, 1f + fat);
		place("obody", 0f, -1.5f * hop, 0f);
		place("olegs", 0f, -1.5f * hop, 0f);
		turn("obody", 0.1f * dozing - 0.08f * shock, 0.05f * ruffle, -0.1f * stretch + 0.03f * ruffle);

		// --- head: held quite still, then turned in one go; once it goes right round the back ---
		float yaw = held(t, 0.16f, new float[][] {{0f, 0f}, {0.7f, 0.5f}, {1.5f, 0f}, {ROUND, 2.75f, 1.9f}, {ROUND + 3.1f, 0.25f, 0.3f}, {ROUND + 4.1f, 0f},
			{MEASURE, 0f}, {WONDER - 0.3f, 0.35f}, {PUFF, 0f}, {DOZE - 0.4f, 0.2f}, {DOZE + 1f, 0f, 0.8f}, {START + 0.1f, 0.8f, 0.1f}, {START + 0.7f, -0.35f, 0.1f}, {START + 1.3f, 0f},
			{STRETCH + 0.8f, 0.6f}, {STRETCH + 2.2f, 0f}});
		// nodding off: the head sinks, jerks up a little, and sinks again
		float nod = dozing * (0.34f + 0.12f * sin((t - DOZE) * 2.6f)) - 0.25f * during(t, DOZE + 2.5f, DOZE + 2.9f, 0.14f) * dozing;
		turn("ohead", nod - 0.12f * shock + 0.05f * ruffle, yaw + 0.25f * ruffle, -1.15f * wonder - 0.06f * dozing);
		// weighing up a distance: the face keeps looking ahead while the head draws a ring
		float ring = (t - MEASURE) * 4.6f;
		place("ohead", -0.55f * measure * sin(ring), 0.22f * measure * (1f + (float) Math.cos(ring)) + 0.35f * dozing - 0.08f * shock - 0.2f * wonder, -0.25f * measure);

		// --- eyes: slow lids; the outer one winks; wide open when startled ---
		float both = Math.max(during(seconds % 5.3f, 2f, 2.36f, 0.14f), during(t, ROUND + 2.2f, ROUND + 2.7f, 0.18f));
		float drowsy = dozing * (0.75f + 0.25f * smooth((t - DOZE - 3f) / 0.6f));
		float awake = 1f - shock;
		size("olidp", 1f, Math.max(Math.max(both, drowsy), during(t, WONDER + 0.8f, WONDER + 1.25f, 0.13f)) * awake, 1f);
		size("olidm", 1f, Math.max(both, drowsy) * awake, 1f);
		float ears = 0.5f * shock + 0.25f * wonder - 0.45f * dozing - 0.2f * puff;
		turn("otuftp", 0f, 0f, 0.6f * ears);
		turn("otuftm", 0f, 0f, -0.6f * ears);

		// --- wings: one is stretched out and down; both fly up at the start; they lift off the body while it is fluffed up ---
		float alarm = shock * (0.75f + 0.35f * sin(since * 30f) * (1f - smooth(since / 0.7f)));
		turn("owingp", -0.55f * stretch, 0f, 1.35f * alarm + 0.95f * stretch + 0.22f * puff + 0.12f * Math.abs(ruffle));
		turn("owingm", 0f, 0f, -(inPlace ? 1.2f : 0.3f) * alarm - 0.15f * puff * (1f - turned) - 0.1f * Math.abs(ruffle));
	}

	@Override
	float quiet() {
		return 0.3f;
	}

	@Override
	void enjoy(float much, float rub, float seconds) {
		// melts: round and fluffy, eyes shut, the head tipped into the hand
		more("ohead", 0.1f * much, -0.3f * much, (0.3f + 0.09f * rub) * much);
		more("obody", 0f, 0f, (0.07f + 0.03f * rub) * much);
		size("obody", 1f + 0.1f * much, 1f + (0.02f * sin(seconds * 3f) - 0.03f) * much, 1f + 0.1f * much);
		shut("olidp", much);
		shut("olidm", much);
		more("otuftp", 0f, 0f, -0.25f * much);
		more("otuftm", 0f, 0f, 0.25f * much);
	}

	/** Turns its head right round, falls asleep as a round ball, and wakes with a start. */
	@Override
	void act(float yaw, float asleep, float shock, float seconds) {
		float breath = sin(seconds * 2.4f);
		more("ohead", 0.42f * asleep - 0.2f * shock, yaw, -0.12f * asleep);
		place("ohead", 0f, 0.55f * asleep + 0.1f * breath * asleep - 0.25f * shock, -0.2f * asleep);
		float fat = (0.24f + 0.05f * breath) * asleep - 0.12f * shock;
		swell("obody", 1f + fat, 1f - 0.08f * asleep + 0.03f * breath * asleep + 0.17f * shock, 1f + fat);
		shut("olidp", asleep);
		shut("olidm", asleep);
		swell("olidp", 1f, 1f - shock, 1f);
		swell("olidm", 1f, 1f - shock, 1f);
		float ears = 0.45f * shock - 0.35f * asleep;
		more("otuftp", 0f, 0f, ears);
		more("otuftm", 0f, 0f, -ears);
		more("owingp", 0f, 0f, 0.22f * asleep + (1.1f + 0.35f * sin(seconds * 31f)) * shock);
		more("owingm", 0f, 0f, -0.14f * asleep - (0.8f + 0.35f * sin(seconds * 31f)) * shock);
	}

	/** Glides: wide wings that hardly beat. */
	@Override
	void flutter(float outer, float inner, float beat) {
		float slow = 1.35f + 0.22f * beat;
		more("owingp", 0f, 0f, slow * outer);
		more("owingm", 0f, 0f, -slow * inner);
	}
}
