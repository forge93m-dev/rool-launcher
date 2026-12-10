package dev.rool.client.compat.input;

/** Stand-in for the newer game's mouse event, so the shared screens can be written once. */
public record MouseButtonEvent(double x, double y, MouseButtonInfo info) {
	public int button() {
		return info.button();
	}

	public int modifiers() {
		return info.modifiers();
	}
}
