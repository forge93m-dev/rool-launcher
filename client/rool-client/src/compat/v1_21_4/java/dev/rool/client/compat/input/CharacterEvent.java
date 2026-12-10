package dev.rool.client.compat.input;

/** Stand-in for the newer game's typed character event. */
public record CharacterEvent(int codepoint, int modifiers) {
	public String codepointAsString() {
		return new String(Character.toChars(codepoint));
	}
}
