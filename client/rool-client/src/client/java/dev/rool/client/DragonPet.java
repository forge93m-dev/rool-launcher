package dev.rool.client;

import com.google.gson.JsonObject;
import net.minecraft.client.model.geom.ModelPart;

/**
 * The baby dragon. It sits with folded wings, breathes, looks about, blinks and yawns; then rears up and breathes fire;
 * then takes off, flies once round its player with a roll on the way, lands and shakes itself.
 */
final class DragonPet extends Pet {
	static final float ACT = 18f;
	private static final float YAWN = 2.4f;
	private static final float ROAR = 5.2f;
	private static final float TAKEOFF = 9f;
	private static final float FLIGHT = 5.2f;
	private static final float LANDED = TAKEOFF + FLIGHT;
	/** The middle of the model, sideways from the player's neck. */
	private static final float SHOULDER = 6.4f;
	/** How much further out it flies. */
	private static final float AWAY = 7f;

	@Override
	String carrier(String bone) {
		return switch (bone) {
			case "dbody" -> "";
			case "djaw", "dlidp", "dlidm", "dearp", "dearm", "dsmoke" -> "dhead";
			case "dtipp" -> "dwingp";
			case "dtipm" -> "dwingm";
			case "dtail2" -> "dtail1";
			case "dtail3" -> "dtail2";
			case "dtail4" -> "dtail3";
			default -> bone.startsWith("dfire") ? "dhead" : "dbody";
		};
	}

	/** Whether the cube is one of the flames, which shine by themselves. */
	static boolean flame(JsonObject cube) {
		String bone = bone(cube);
		return bone != null && bone.startsWith("dfire");
	}

	/** Whether any flame shows at this time. */
	static boolean burning(float seconds) {
		if (feel != null && !inPlace) {
			return feel.length > 8 && feel[6] > 0.01f;
		}
		float t = within(seconds, ACT);
		return t > ROAR + 0.8f && t < ROAR + 2.7f;
	}

	/** How far round the player it has flown, from 0 to 1. */
	private static float round(float flight) {
		float u = Math.max(0f, Math.min(1f, (flight - 0.06f) / 0.88f));
		return u - sin(2f * PI * u) / (2f * PI);
	}

	/** How far it is out from the shoulder while flying, from 0 to 1. */
	private static float out(float flight) {
		return smooth(flight / 0.2f) * smooth((1f - flight) / 0.2f);
	}

	/** Where it is in the air as {x, z} in Blockbench's axes, or null while it sits. */
	static float[] flownTo(float seconds) {
		float flight = (within(seconds, ACT) - TAKEOFF) / FLIGHT;
		if (flight <= 0.04f || flight >= 0.96f) {
			return null;
		}
		double angle = 2 * Math.PI * round(flight);
		float r = SHOULDER + AWAY * out(flight);
		return new float[] {(float) (r * Math.cos(angle)), (float) (-r * Math.sin(angle))};
	}

	@Override
	void pose(ModelPart orbit, float seconds) {
		float t = within(seconds, ACT);
		boolean flying = t > TAKEOFF && t < LANDED;
		float flight = flying ? (t - TAKEOFF) / FLIGHT : 0f;
		float air = flying ? smooth(flight / 0.08f) * smooth((1f - flight) / 0.06f) : 0f;
		float outwards = flying ? out(flight) : 0f;
		float perched = 1f - air;

		// --- what it is up to ---
		float yawn = during(t, YAWN, YAWN + 1.5f, 0.45f);
		float inhale = during(t, ROAR, ROAR + 0.95f, 0.4f);
		float fire = during(t, ROAR + 0.85f, ROAR + 2.35f, 0.18f);
		float spread = during(t, ROAR + 0.1f, ROAR + 2.7f, 0.4f); // wings up while it breathes fire
		float crouch = during(t, TAKEOFF - 0.45f, TAKEOFF + 0.12f, 0.24f);
		float sinceLanding = t - LANDED;
		float landing = sinceLanding > 0f ? sin(sinceLanding * 13f) * (float) Math.exp(-sinceLanding * 5.5f) : 0f;
		float shake = during(t, LANDED + 0.9f, LANDED + 1.9f, 0.25f) * sin(t * 30f);
		// one full roll while passing in front of the player
		float roll = smooth((flight - 0.32f) / 0.17f);
		float rolling = flying ? sin(PI * Math.max(0f, Math.min(1f, (flight - 0.32f) / 0.17f))) : 0f;
		float flare = flying ? during(flight, 0.8f, 1.02f, 0.1f) : 0f; // rears up to brake before touching down

		// --- the beat of the wings: 1 at the top, -1 at the bottom, down quicker than up ---
		float cycle = t * 2.9f;
		float beat = (float) Math.cos(2f * PI * cycle + 0.45f * sin(2f * PI * cycle));
		float late = (float) Math.cos(2f * PI * (cycle - 0.17f) + 0.45f * sin(2f * PI * (cycle - 0.17f)));

		// --- the whole animal ---
		boolean stay = inPlace;
		perch(orbit, SHOULDER, 1.75f, 1f - outwards, perched);
		orbit.yRot -= stay || !flying ? 0f : 2f * PI * round(flight);
		float swing = flying ? 1f - (float) Math.cos(2f * PI * Math.max(0f, Math.min(1f, (flight - 0.06f) / 0.88f))) : 0f; // how fast it goes round, 0..2
		float breath = sin(seconds * 2.3f);
		float height = 5.5f * outwards + 1.2f * sin(flight * 4f * PI) * outwards - 0.55f * late * air;
		if (stay) {
			height *= 0.3f;
		}
		float aside = AWAY * outwards;
		float climb = flying ? during(flight, -0.05f, 0.24f, 0.12f) : 0f;
		float rolled = flying ? 2f * PI * roll : 0f;
		float lean = -0.42f * climb - 0.6f * flare + 0.13f * swing * air - 0.3f * inhale - 0.16f * spread + 0.12f * crouch;
		turn("dbody", lean, 0f, (stay ? 0.1f : 0.27f) * swing * air + rolled + 0.12f * shake);
		// the roll goes round the middle of the body, not round its feet
		place("dbody", (stay ? 0f : -aside) - 2.6f * sin(rolled), -height - (rise + 1.1f * sin(Math.max(0f, -lean))) * perched - 2.6f * (1f - (float) Math.cos(rolled)), 0f);
		float squash = 0.24f * crouch + 0.3f * landing;
		size("dbody", 1f + 0.015f * breath * perched + 0.4f * squash, 1f + 0.035f * breath * perched - squash + 0.09f * climb + 0.06f * inhale, 1f + 0.4f * squash);

		// --- head ---
		float[] yaws = {0f, 0.5f, 0.5f, 0f, 0f, 0.45f, 0f};
		float[] tilts = {0f, 0f, 0.18f, 0.08f, 0f, 0f, 0.15f};
		float glance = ACT / (2 * yaws.length); // so that the act ends on the glance it starts from
		int step = (int) (t / glance);
		float f = smooth((t / glance - step) * glance / 0.32f);
		int now = step % yaws.length;
		int before = (step + yaws.length - 1) % yaws.length;
		float calm = perched * (1f - spread) * (1f - yawn) * (1f - crouch);
		float yaw = (yaws[before] + (yaws[now] - yaws[before]) * f) * calm;
		float tilt = (tilts[before] + (tilts[now] - tilts[before]) * f) * calm;
		float recoil = fire * 0.04f * sin(t * 47f);
		turn("dhead", -0.42f * yawn - 0.55f * inhale + 0.3f * fire + recoil + 0.05f * breath * perched + 0.3f * climb + 0.4f * flare + 0.2f * landing
				- 0.08f * late * air, yaw + (0.4f + 0.2f * sin((t - ROAR) * 5f)) * fire + 0.3f * shake - 0.18f * swing * air, tilt - 0.35f * shake);
		place("dhead", 0f, 0f, 0.35f * inhale - 0.3f * fire);
		turn("djaw", 0.62f * yawn + 0.18f * inhale + (0.5f + 0.06f * sin(t * 41f)) * fire + 0.22f * rolling, 0f, 0f);
		float blink = Math.max(during(seconds % 2.9f, 1.1f, 1.27f, 0.06f), Math.max(yawn, Math.abs(shake) > 0.02f ? 1f : 0f));
		float lids = blink * (1f - fire) + 0.3f * fire;
		size("dlidp", 1f, lids, 1f);
		size("dlidm", 1f, lids, 1f);
		// ears: up when it listens, flat when it is fast, spits fire or shakes
		float flat = Math.max(0.55f * air, Math.max(0.6f * fire, 0.5f * yawn));
		float twitch = during(seconds % 3.7f, 2f, 2.3f, 0.12f);
		turn("dearp", 0f, 0.45f * flat, 0.3f * twitch - 0.4f * flat + 0.3f * shake);
		turn("dearm", 0f, -0.55f - 0.15f * flat, 0.4f * flat + 0.3f * shake);

		// --- wings: folded in three along the body, held up, or beating. Each opens only where the player leaves room ---
		float shuffle = perched * during(t, 1.2f, 1.9f, 0.2f) * 0.14f * sin(t * 26f) + 0.1f * shake;
		float balance = sinceLanding > 0f && sinceLanding < 0.9f ? smooth(1f - sinceLanding / 0.9f) : 0f;
		float beating = air * (1f - rolling);
		for (int side = -1; side <= 1; side += 2) {
			boolean inner = side < 0;
			// next to the head there is room only once it has flown clear
			float room = inner && !stay ? smooth((outwards - 0.35f) / 0.4f) : 1f;
			float open = Math.max(Math.max(spread, balance) * (inner && !stay ? 0f : 1f), air * (1f - 0.7f * rolling) * room);
			float lift = open * (0.95f * spread * perched + 0.06f * sin(t * 19f) * fire + 0.8f * balance * perched + beating * (0.2f + 0.8f * beat))
				+ (1f - open) * (0.1f + 0.05f * breath) + shuffle;
			float fold = 1.4f * (1f - open);
			float bend = beating * open * (0.6f * (late - beat) - 0.1f) - 0.35f * spread * perched * open;
			turn(inner ? "dwingm" : "dwingp", 0f, side * (fold + open * (0.12f + air * 0.2f * beat)), side * lift);
			turn(inner ? "dtipm" : "dtipp", 0f, side * (-2.85f * (1f - open) + 0.15f * open), side * bend);
		}

		// --- tail: hangs behind the shoulder and swishes; streams out in the air ---
		float flick = perched * during(t, 4.2f, 5f, 0.2f) * sin(t * 15f);
		for (int i = 1; i <= 4; i++) {
			float lag = i * 0.8f;
			float sway = perched * 0.24f * sin(seconds * 1.9f - lag) + air * 0.2f * sin(t * 7f - lag) + 0.13f * i * flick + 0.2f * shake;
			sway = Math.min(sway, 0.06f + air); // not into the back of the player's head
			float droop = -0.16f * perched + air * (0.14f * sin(2f * PI * cycle - lag) + 0.05f) + 0.3f * spread * perched - 0.25f * landing - 0.25f * flare;
			turn("dtail" + i, i == 1 ? droop * 0.5f : droop, sway - 0.12f * swing * air, 0f);
		}
		// the feet stay flat on the shoulder when the body leans; in the air the legs trail
		float steady = -lean * perched;
		turn("dhind", steady + 0.9f * air * (1f - flare) - 0.4f * flare, 0f, 0f);
		turn("dfront", steady + 0.7f * air * (1f - flare) - 0.7f * flare - 0.5f * inhale, 0f, 0f);
		place("dfront", 0f, -1.4f * sin(lean) * perched * (1f - inhale), 0f);

		// --- fire: puffs leave the mouth one after another; the yellow ones burn close to it, then orange, red at the end ---
		for (int i = 0; i < 6; i++) {
			int kind = i % 3;
			float rate = 1.9f;
			float p = t * rate + i / 6f;
			p -= (float) Math.floor(p);
			float born = t - p / rate;
			boolean lit = born > ROAR + 0.9f && born < ROAR + 2.05f;
			float hottest = 0.16f + 0.3f * kind; // how far along its way this colour burns brightest
			float s = lit ? smooth(1f - Math.abs(p - hottest) / 0.34f) * (0.6f + 0.55f * p) * (1f + 0.12f * sin(t * 37f + i * 2f)) : 0f;
			place("dfire" + (i + 1), 0.5f * p * sin(t * 9f + i * 2.1f), -0.9f * p * p, 0.3f - 6.2f * p);
			turn("dfire" + (i + 1), 0.4f * i, 0f, t * (i % 2 == 0 ? 6f : -7f) + i);
			size("dfire" + (i + 1), s, s, s * 1.2f);
		}
		float smoke = (t - ROAR - 2.35f) / 1.3f;
		float puff = smoke > 0f && smoke < 1f ? sin(PI * (float) Math.sqrt(smoke)) : 0f;
		place("dsmoke", 0.4f * sin(smoke * 6f), -3.2f * Math.max(0f, smoke), -0.5f);
		size("dsmoke", puff * (0.6f + 0.6f * smoke), puff * (0.6f + 0.6f * smoke), puff * (0.6f + 0.6f * smoke));
	}

	@Override
	float quiet() {
		return 1f;
	}

	@Override
	void enjoy(float much, float rub, float seconds) {
		// like a dog: pushes its cheek into the hand, wags
		more("dhead", -0.12f * much, -0.3f * much, (0.3f + 0.12f * rub) * much);
		more("dbody", 0f, 0f, 0.04f * rub * much);
		more("dearp", 0f, 0.3f * much, -0.25f * much);
		more("dearm", 0f, -0.1f * much, 0.25f * much);
		for (int i = 1; i <= 4; i++) {
			more("dtail" + i, 0f, (0.16f * sin(seconds * 11f - i * 0.7f) - 0.05f) * much, 0f);
		}
		shut("dlidp", much);
		shut("dlidm", much);
	}

	/** Flies with its legs trailing, breathes a small flame, and kicks with a hind leg while it is scratched. */
	@Override
	void act(float fire, float flying, float kick, float seconds) {
		more("dhead", -0.2f * fire + 0.03f * sin(seconds * 47f) * fire - 0.15f * flying, 0.12f * sin(seconds * 26f) * kick, 0.12f * kick);
		more("djaw", 0.55f * fire + 0.2f * kick, 0f, 0f);
		// the foot leaves the arm to kick, and never goes down into it
		float lifted = Math.max(0f, sin(seconds * 26f)) * kick;
		more("dhind", 0.85f * flying - 0.3f * lifted, 0f, 0f);
		place("dhind", 0f, -0.6f * lifted, 0f);
		more("dfront", 0.7f * flying, 0f, 0f);
		more("dearp", 0f, 0.3f * flying, -0.25f * flying);
		more("dearm", 0f, -0.1f * flying, 0.25f * flying);
		for (int i = 1; i <= 4; i++) {
			more("dtail" + i, (i == 1 ? -0.7f : 0.1f * sin(seconds * 9f - i)) * flying, 0.12f * sin(seconds * 15f - i * 0.8f) * kick + 0.14f * sin(seconds * 6f - i) * flying, 0f);
		}
		for (int i = 0; i < 6; i++) {
			int kind = i % 3;
			float p = seconds * 1.9f + i / 6f;
			p -= (float) Math.floor(p);
			float s = fire * smooth(1f - Math.abs(p - 0.16f - 0.3f * kind) / 0.34f) * (0.55f + 0.45f * p);
			place("dfire" + (i + 1), 0.5f * p * sin(seconds * 9f + i * 2.1f), -0.6f * p * p, 0.3f - 5f * p);
			turn("dfire" + (i + 1), 0.4f * i, 0f, seconds * (i % 2 == 0 ? 6f : -7f) + i);
			size("dfire" + (i + 1), s, s, s * 1.2f);
		}
	}

	@Override
	void flutter(float outer, float inner, float beat) {
		for (int side = -1; side <= 1; side += 2) {
			float much = side < 0 ? inner : outer;
			more(side < 0 ? "dwingm" : "dwingp", 0f, -side * 1.3f * much, side * (0.4f + 0.7f * beat) * much);
			more(side < 0 ? "dtipm" : "dtipp", 0f, side * 2.9f * much, 0f);
		}
	}
}
