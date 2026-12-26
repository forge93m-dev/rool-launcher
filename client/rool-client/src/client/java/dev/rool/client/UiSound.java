package dev.rool.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** The quiet sounds of the menus: opening, clicking, switching. Their loudness is set on the Settings page. */
public final class UiSound {
	private UiSound() {}

	private static void play(Holder<SoundEvent> sound, float pitch, float loudness) {
		float volume = RoolClient.config.flag("ui.sounds", true) ? RoolClient.config.number("ui.volume", 0.7f) : 0f;
		if (volume > 0.01f) {
			Minecraft.getInstance().getSoundManager().play(Compat.uiSound(sound, pitch, loudness * volume));
		}
	}

	public static void open() {
		play(SoundEvents.NOTE_BLOCK_CHIME, 1.4f, 0.25f);
	}

	public static void click() {
		play(SoundEvents.UI_BUTTON_CLICK, 1.15f, 0.3f);
	}

	public static void toggle(boolean on) {
		play(SoundEvents.NOTE_BLOCK_HAT, on ? 1.7f : 1.2f, 0.45f);
	}
}
