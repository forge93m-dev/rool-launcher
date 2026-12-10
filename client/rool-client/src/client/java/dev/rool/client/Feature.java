package dev.rool.client;

import net.minecraft.world.item.Item;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** Something the player can switch on or off in the menu. */
public abstract class Feature {
	public enum Category {
		HUD("HUD"),
		MOVEMENT("Movement"),
		CAMERA("Camera"),
		PERFORMANCE("Performance"),
		QUALITY("Quality"),
		VISUALS("Visuals"),
		UTILITY("Utility");

		public final String label;

		Category(String label) {
			this.label = label;
		}
	}

	public final String id;
	public final String name;
	public final String description;
	public final Category category;
	public final Item icon;

	protected Feature(String id, String name, String description, Category category, Item icon) {
		this.id = id;
		this.name = name;
		this.description = description;
		this.category = category;
		this.icon = icon;
	}

	public abstract boolean enabled();

	public abstract void setEnabled(boolean on);

	public List<Setting> settings() {
		return List.of();
	}

	/** One option on a feature's settings page. */
	public static final class Setting {
		public enum Kind { TOGGLE, SLIDER, KEYBIND, MODE, COLOR }

		public final Kind kind;
		public final String label;
		public final BooleanSupplier getBool;
		public final Consumer<Boolean> setBool;
		public final double min;
		public final double max;
		public final DoubleSupplier getNum;
		public final DoubleConsumer setNum;
		public final String format;
		public final String[] options;
		public final IntSupplier getInt;
		public final IntConsumer setInt;

		private Setting(Kind kind, String label, BooleanSupplier getBool, Consumer<Boolean> setBool, double min, double max, DoubleSupplier getNum, DoubleConsumer setNum, String format, String[] options, IntSupplier getInt, IntConsumer setInt) {
			this.kind = kind;
			this.label = label;
			this.getBool = getBool;
			this.setBool = setBool;
			this.min = min;
			this.max = max;
			this.getNum = getNum;
			this.setNum = setNum;
			this.format = format;
			this.options = options;
			this.getInt = getInt;
			this.setInt = setInt;
		}

		public static Setting toggle(String label, BooleanSupplier get, Consumer<Boolean> set) {
			return new Setting(Kind.TOGGLE, label, get, set, 0, 0, null, null, null, null, null, null);
		}

		public static Setting slider(String label, double min, double max, DoubleSupplier get, DoubleConsumer set, String format) {
			return new Setting(Kind.SLIDER, label, null, null, min, max, get, set, format, null, null, null);
		}

		/** A key the player chooses by pressing it. The value is a key code, or -1 for none. */
		public static Setting keybind(String label, IntSupplier get, IntConsumer set) {
			return new Setting(Kind.KEYBIND, label, null, null, 0, 0, null, null, null, null, get, set);
		}

		/** A choice between a few named options; the value is the index of the chosen one. */
		public static Setting mode(String label, String[] options, IntSupplier get, IntConsumer set) {
			return new Setting(Kind.MODE, label, null, null, 0, 0, null, null, null, options, get, set);
		}

		/** A colour with red, green, blue and opacity; the value is an ARGB number. */
		public static Setting color(String label, IntSupplier get, IntConsumer set) {
			return new Setting(Kind.COLOR, label, null, null, 0, 0, null, null, null, null, get, set);
		}

		public boolean isSlider() {
			return kind == Kind.SLIDER;
		}
	}

	/** A mod that ships next to Rool Client (a speed-up mod). It is on when it is loaded; the launcher installs it. */
	public static final class Installed extends Feature {
		public final String modId;
		/** Name of the mod's own key that opens its settings screen, or null. */
		public final String settingsKey;

		public Installed(String id, String name, String description, Item icon, String modId) {
			this(id, name, description, icon, modId, Category.PERFORMANCE, null);
		}

		public Installed(String id, String name, String description, Item icon, String modId, Category category, String settingsKey) {
			super(id, name, description, category, icon);
			this.modId = modId;
			this.settingsKey = settingsKey;
		}

		@Override
		public boolean enabled() {
			return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded(modId);
		}

		@Override
		public void setEnabled(boolean on) {
			// Installed or removed by the launcher, not switched in the game.
		}
	}

	/** A feature whose on/off state lives in a plain config field. */
	public static final class Simple extends Feature {
		private final BooleanSupplier get;
		private final Consumer<Boolean> set;
		private final List<Setting> settings;

		public Simple(String id, String name, String description, Category category, Item icon, BooleanSupplier get, Consumer<Boolean> set, List<Setting> settings) {
			super(id, name, description, category, icon);
			this.get = get;
			this.set = set;
			this.settings = settings;
		}

		@Override
		public boolean enabled() {
			return get.getAsBoolean();
		}

		@Override
		public void setEnabled(boolean on) {
			set.accept(on);
		}

		@Override
		public List<Setting> settings() {
			return settings;
		}
	}
}
