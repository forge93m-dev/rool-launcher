package dev.rool.client;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

/**
 * Hold the key and look around without turning your character: the camera turns, the player keeps facing
 * and walking the way it was. Let go and the camera snaps back. While you dance it is on by itself.
 */
public final class Freelook {
	private static boolean active;
	private static float yaw;
	private static float pitch;
	private static CameraType before;
	private static CameraType switched;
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
		boolean dancing = mc.player != null && EmoteStore.dancingMyself();
		boolean held = dancing || RoolClient.config.flag("freelook", true) && mc.player != null && Compat.screen(mc) == null
			&& (forced || RoolClient.freelookKey.isDown());
		if (held && !active) {
			yaw = 0;
			pitch = 0;
			before = null;
			switched = null;
			if (!dancing && RoolClient.config.flag("freelook.third", true) && mc.options.getCameraType().isFirstPerson()) {
				change(mc, CameraType.THIRD_PERSON_BACK);
			}
		} else if (!held && active) {
			// only undo our own change: the end of a dance may have put the camera back already
			if (switched != null && mc.options.getCameraType() == switched) {
				mc.options.setCameraType(before);
			}
			before = null;
			switched = null;
			yaw = 0;
			pitch = 0;
		}
		// The front view mirrors the mouse and cannot look up or down freely, so a dance watched from the front
		// becomes the back view turned half way round: the same picture, and the camera goes anywhere from it.
		if (dancing && mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT) {
			change(mc, CameraType.THIRD_PERSON_BACK);
			yaw += 180;
			pitch = -2 * mc.player.getXRot() - pitch; // the front view looks the other way up and down
		}
		active = held;
	}

	private static void change(Minecraft mc, CameraType to) {
		if (before == null) {
			before = mc.options.getCameraType();
		}
		switched = to;
		mc.options.setCameraType(to);
	}
}
