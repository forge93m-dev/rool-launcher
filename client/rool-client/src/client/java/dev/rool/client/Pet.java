package dev.rool.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.model.geom.ModelPart;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * A pet on the player's right shoulder. Every kind has its own act that repeats; what they share is here: the joints, and
 * making way for the player's head and arm. A joint is a group of the Blockbench model whose name starts with the pet's
 * letter (dhead, ohead, phead) and hinges on the pivot of the group's first cube.
 *
 * Turns are the game's: a positive xRot looks down, a positive yRot looks away from the player's head, y grows downwards,
 * x grows towards the player's head. The joints ending in p are on the outer side, those in m next to the head.
 */
abstract class Pet {
	static final float PI = (float) Math.PI;
	/** The same pattern as in server/models.js. */
	private static final Pattern BONE = Pattern.compile("[dop](body|head|jaw|crest|legs|hind|front|smoke|(lid|ear|tuft|wing|tip|leg)[pm]|tail[1-4]|fire[1-6])");
	/** Half the width of the player's head with the hat layer. */
	private static final float HEAD = 4.5f;

	/** Set while a card draws the pet alone: it then stays on the spot. */
	static boolean inPlace;
	/** How the player's head is turned against the body and the arm swung, in radians, while a player is being drawn. */
	static float headTurn;
	static float armSwing;
	/**
	 * While its player pets it, else null: how far it has left its act for sitting still, how much it is stroked, where the
	 * hand is (-1 to 1), how much it is in the air, how far it crouches, how far it is from the shoulder to the hand, and
	 * three numbers for what only this kind does, see act.
	 */
	static float[] feel;

	private final Map<String, Map<String, ModelPart>> cubes = new LinkedHashMap<>();
	private final Map<String, float[]> hinges = new HashMap<>();
	private final Map<String, ModelPart> pivots = new HashMap<>();
	private ModelPart shoulder;
	/** How much the swung arm lifts the pet, set by perch. */
	float rise;
	/** How far the player's head is turned towards or away from the pet, from 0 to about 0.8, set by perch. */
	float turned;

	/** The pet's joint this cube belongs to, or null when it is not a pet's. */
	static String bone(JsonObject cube) {
		if (cube.has("anim") && cube.get("anim").isJsonArray()) {
			for (JsonElement word : cube.getAsJsonArray("anim")) {
				if (BONE.matcher(word.getAsString()).matches()) {
					return word.getAsString();
				}
			}
		}
		return null;
	}

	static Pet of(String bone) {
		return switch (bone.charAt(0)) {
			case 'd' -> new DragonPet();
			case 'o' -> new OwlPet();
			default -> new ParrotPet();
		};
	}

	void add(String bone, float[] hinge, String name, ModelPart part) {
		hinges.putIfAbsent(bone, hinge);
		cubes.computeIfAbsent(bone, k -> new LinkedHashMap<>()).put(name, part);
	}

	/** The joint that carries this one; "" is the pet as a whole. */
	abstract String carrier(String bone);

	/** Puts the joints where they are at this time. */
	abstract void pose(ModelPart whole, float seconds);

	/** A moment of its act when it just sits there. */
	abstract float quiet();

	/** Adds to the pose how it likes being stroked: `much` from 0 to 1, `rub` goes from -1 to 1 with the hand. */
	abstract void enjoy(float much, float rub, float seconds);

	/** What only this kind does while its player pets it; the numbers are the last three of feel. */
	abstract void act(float a, float b, float c, float seconds);

	/** Spreads the wings for a hop, `beat` going from -1 to 1. */
	abstract void flutter(float outer, float inner, float beat);

	private static float[] read(ModelPart p) {
		return new float[] {p.x, p.y, p.z, p.xRot, p.yRot, p.zRot, p.xScale, p.yScale, p.zScale};
	}

	private void poseCalmed(ModelPart whole, float seconds) {
		List<ModelPart> parts = new java.util.ArrayList<>(pivots.values());
		parts.add(whole);
		parts.add(shoulder);
		pose(whole, seconds);
		List<float[]> before = parts.stream().map(Pet::read).toList();
		pose(whole, quiet());
		for (int i = 0; i < parts.size(); i++) {
			ModelPart p = parts.get(i);
			float[] a = before.get(i);
			float[] b = read(p);
			for (int k = 0; k < 9; k++) {
				float d = b[k] - a[k];
				if (k > 2 && k < 6) {
					d = (float) Math.IEEEremainder(d, 2 * PI); // the short way round
				}
				b[k] = a[k] + d * feel[0];
			}
			p.x = b[0];
			p.y = b[1];
			p.z = b[2];
			p.xRot = b[3];
			p.yRot = b[4];
			p.zRot = b[5];
			p.xScale = b[6];
			p.yScale = b[7];
			p.zScale = b[8];
			p.visible = b[6] > 0.01f && b[7] > 0.01f;
		}
		enjoy(feel[1], feel[2], seconds);
		if (feel.length > 8) {
			act(feel[6], feel[7], feel[8], seconds);
		}
		if (feel[3] > 0.01f) {
			// next to the player's head there is no room for the inner wing
			flutter(feel[3], feel[3] * smooth(2f * feel[5]), sin(seconds * 34f));
		}
		// the tail is held up, clear of the arm it stands on
		more("ptail1", 0.85f * feel[5], 0f, 0f);
		more("dtail1", (0.75f + 0.9f * Math.max(0f, feel[4])) * feel[5], 0f, 0f);
		more("dtail2", 0.3f * feel[5], 0f, 0f);
		whole.yScale *= 1f - feel[4];
		whole.xScale *= 1f + 0.5f * feel[4];
		whole.zScale *= 1f + 0.5f * feel[4];
	}

	/** Turns a joint further from where it is. */
	void more(String bone, float x, float y, float z) {
		ModelPart p = pivots.get(bone);
		if (p != null) {
			p.xRot += x;
			p.yRot += y;
			p.zRot += z;
		}
	}

	/** Stretches a joint further than it is. */
	void swell(String bone, float x, float y, float z) {
		ModelPart p = pivots.get(bone);
		if (p != null) {
			size(bone, p.xScale * x, p.yScale * y, p.zScale * z);
		}
	}

	/** Closes an eye further. */
	void shut(String lid, float much) {
		size(lid, 1f, Math.max(much, pivots.containsKey(lid) ? pivots.get(lid).yScale : 0f), 1f);
	}

	private Map<String, ModelPart> carriedBy(String carrier) {
		Map<String, ModelPart> parts = new LinkedHashMap<>();
		for (String bone : cubes.keySet()) {
			if (carrier(bone).equals(carrier)) {
				Map<String, ModelPart> own = new LinkedHashMap<>(cubes.get(bone));
				own.putAll(carriedBy(bone));
				ModelPart joint = CustomModels.hinged(hinges.get(bone), own);
				pivots.put(bone, CustomModels.pivotOf(joint));
				parts.put(bone, joint);
			}
		}
		return parts;
	}

	void build(Map<String, ModelPart> into, List<Consumer<Float>> moves) {
		ModelPart whole = new ModelPart(List.of(), carriedBy(""));
		shoulder = new ModelPart(List.of(), Map.of("whole", whole));
		into.put("pet", shoulder);
		moves.add(t -> {
			if (feel != null && !inPlace) {
				poseCalmed(whole, t);
			} else {
				pose(whole, t);
			}
		});
	}

	// ---- moving a joint; a joint the model does not have is left out ----

	void turn(String bone, float x, float y, float z) {
		ModelPart p = pivots.get(bone);
		if (p != null) {
			p.xRot = x;
			p.yRot = y;
			p.zRot = z;
		}
	}

	/** Moves the joint from where it was modelled. */
	void place(String bone, float x, float y, float z) {
		ModelPart p = pivots.get(bone);
		if (p != null) {
			float[] h = hinges.get(bone);
			p.x = h[0] + x;
			p.y = h[1] + y;
			p.z = h[2] + z;
		}
	}

	void size(String bone, float x, float y, float z) {
		ModelPart p = pivots.get(bone);
		if (p != null) {
			p.xScale = x;
			p.yScale = y;
			p.zScale = z;
			p.visible = x > 0.01f && y > 0.01f;
		}
	}

	// ---- making way for the player ----

	/**
	 * Keeps the pet on the shoulder: it turns along with the player's head, so that the flat side of the head stays beside it
	 * and it need not step off the shoulder; and it tips with the swinging arm it stands on.
	 *
	 * @param centre the middle of the model, sideways from the player's neck
	 * @param half   half its width
	 * @param turning how far it follows the head, from 0 to 1
	 * @param riding  how far it follows the arm, from 0 to 1
	 */
	void perch(ModelPart whole, float centre, float half, float turning, float riding) {
		float yaw = Math.max(-0.9f, Math.min(0.9f, headTurn)) * turning;
		turned = Math.abs(sin(yaw));
		float scale = 1f - 0.2f * turned;
		float out = centre + 0.7f * turned;
		// along the shoulder, away from the corner of the head that comes round
		float need = Math.min(HEAD + half * scale, centre) - out * (float) Math.cos(yaw);
		float along = turned < 0.01f ? 0f : Math.max(0f, Math.min(1.4f, need / turned)) * Math.signum(yaw);
		whole.yRot = yaw;
		whole.xScale = whole.yScale = whole.zScale = scale;
		whole.x = centre * scale * (float) Math.cos(yaw) - out;
		whole.y = 0f;
		whole.z = along - centre * scale * sin(yaw);

		// the arm turns about a point 2 below its top; beside a turned head there is no room to tip
		float tip = Math.max(-0.5f, Math.min(0.5f, 0.7f * armSwing)) * riding * (1f - smooth(turned / 0.6f));
		shoulder.xRot = tip;
		shoulder.y = 2f - 2f * (float) Math.cos(tip);
		shoulder.z = -2f * sin(tip);
		// what the pet does not follow lifts it, or the arm would come up through its feet
		float rest = Math.min(PI / 4f, Math.abs(armSwing - tip));
		float cos = (float) Math.cos(rest);
		rise = Math.min(2f * cos + 2f * sin(rest), 2f / cos + 1.2f * sin(rest) / cos) - 2f;
	}

	// ---- timing ----

	static float sin(float x) {
		return (float) Math.sin(x);
	}

	static float smooth(float x) {
		float c = Math.max(0f, Math.min(1f, x));
		return c * c * (3f - 2f * c);
	}

	/** 0 before from, 1 between, 0 after to, with soft edges. */
	static float during(float t, float from, float to, float edge) {
		return smooth((t - from) / edge) * smooth((to - t) / edge);
	}

	static float within(float seconds, float length) {
		return seconds - length * (float) Math.floor(seconds / length);
	}

	/** Goes through {time, value} pairs, taking at most move seconds for each change: held, then a quick turn, as birds do. */
	static float held(float t, float move, float[][] steps) {
		float value = steps[steps.length - 1][1];
		for (float[] s : steps) {
			if (t < s[0]) {
				break;
			}
			value += (s[1] - value) * smooth((t - s[0]) / (s.length > 2 ? s[2] : move));
		}
		return value;
	}
}
