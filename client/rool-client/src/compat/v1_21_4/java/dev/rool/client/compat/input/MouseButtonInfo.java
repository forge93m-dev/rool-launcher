package dev.rool.client.compat.input;

/** Stand-in for the newer game's mouse button record: which button and which modifier keys were down. */
public record MouseButtonInfo(int button, int modifiers) {}
