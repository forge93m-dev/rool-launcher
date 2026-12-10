package dev.rool.client;

/** Added to the player render state so the cosmetic layer knows whose outfit to draw. */
public interface CosmeticNamed {
	String roolclient$name();

	void roolclient$setName(String name);
}
