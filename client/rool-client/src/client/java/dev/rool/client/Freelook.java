package dev.rool.client;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

/**
 * Hold the key and look around without turning your character: the camera turns, the player keeps facing
 * and walking the way it was. Let go and the camera snaps back.
 */
public final class Freelook {
	private static boolean active;
	private static float yaw;
	private static float pitch;
	private static CameraType before;
	/** Developer self-test: acts as if the key were held. */
	static boolean forced;

	private Freelook() {}

	public static boolean active() {
		return active;
	}

	/** How far the camera is turned away from the player, in degrees. */
	public static float yaw() {
		return yaw;
	}

	public static float pitch() {
		return pitch;
	}

	/** Mouse movement while active: the same 0.15 degrees per unit the game uses to turn the player. */
	public static void turn(double dx, double dy, float playerPitch) {
		yaw += (float) dx * 0.15f;
		float want = pitch + (float) dy * 0.15f;
		pitch = Math.max(-90f - playerPitch, Math.min(90f - playerPitch, want)); // the view never flips over
	}

	public static void tick(Minecraft mc) {
		boolean held = RoolClient.config.flag("freelook", true) && mc.player != null && Compat.screen(mc) == null && (forced || RoolClient.freelookKey.isDown());
		if (held && !active) {
			yaw = 0;
			pitch = 0;
			before = mc.options.getCameraType();
			if (RoolClient.config.flag("freelook.third", true) && before.isFirstPerson()) {
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			}
		} else if (!held && active) {
			if (before != null && mc.options.getCameraType() != before) {
				mc.options.setCameraType(before);
			}
			yaw = 0;
			pitch = 0;
		}
		active = held;
	}
}
