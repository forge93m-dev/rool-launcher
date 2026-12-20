package dev.rool.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Settings saved to config/roolclient.json. */
public final class RoolConfig {
	public static final double MIN_ZOOM = 1.5;
	public static final double MAX_ZOOM = 12.0;

	public boolean zoomEnabled = true;
	public double zoomLevel = 4.0;
	public boolean zoomScroll = true;
	public boolean zoomSmooth = true;
	public boolean zoomCinematic = true;
	public boolean alwaysSprint = false;
	public boolean toggleSneak = true;

	/** On/off state of HUD mods, by feature id (a missing id uses the mod's default). */
	public Map<String, Boolean> enabled = new HashMap<>();
	/** Per-mod options such as "fps.bg". */
	public Map<String, Boolean> flags = new HashMap<>();
	/** File name of the picture or GIF behind the menus, from the roolclient/backgrounds folder (empty for the panorama). */
	public String menuBackground = "";
	/** Feature ids the player marked as favorites. */
	public Set<String> favorites = new LinkedHashSet<>();
	/** HUD positions as fractions of the free screen space, by feature id: [x, y]. */
	public Map<String, double[]> hudPos = new HashMap<>();
	/** HUD sizes (1 is normal), by feature id. */
	public Map<String, Float> hudScale = new HashMap<>();
	/** Key that switches a mod on and off, by feature id (a key code; missing means no key). */
	public Map<String, Integer> keys = new HashMap<>();
	/** Numbers chosen with sliders, by setting name (for example "lowfire.amount"). */
	public Map<String, Float> numbers = new HashMap<>();
	/** Colours as ARGB numbers, by setting name. */
	public Map<String, Integer> colors = new HashMap<>();

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("roolclient.json");
	}

	public static RoolConfig load() {
		try {
			Path f = file();
			if (Files.exists(f)) {
				RoolConfig c = GSON.fromJson(Files.readString(f), RoolConfig.class);
				if (c != null) {
					c.zoomLevel = clampZoom(c.zoomLevel);
					if (c.enabled == null) c.enabled = new HashMap<>();
					if (c.flags == null) c.flags = new HashMap<>();
					if (c.favorites == null) c.favorites = new LinkedHashSet<>();
					if (c.hudPos == null) c.hudPos = new HashMap<>();
					if (c.hudScale == null) c.hudScale = new HashMap<>();
					if (c.keys == null) c.keys = new HashMap<>();
					if (c.numbers == null) c.numbers = new HashMap<>();
					if (c.colors == null) c.colors = new HashMap<>();
					return c;
				}
			}
		} catch (Exception e) {
			RoolClient.LOGGER.warn("Could not read the Rool Client config, using defaults", e);
		}
		return new RoolConfig();
	}

	private static final java.util.concurrent.ScheduledExecutorService WRITER = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "roolclient-config");
		t.setDaemon(true);
		return t;
	});
	private static final java.util.concurrent.atomic.AtomicReference<String> PENDING = new java.util.concurrent.atomic.AtomicReference<>();

	/**
	 * Saves soon, in the background. The text is made here (on the game thread, where the settings live)
	 * and written a moment later to a temporary file that then replaces the real one, so a crash can never
	 * leave a half-written config. Many quick changes become a single write.
	 */
	public void save() {
		String json = GSON.toJson(this);
		if (PENDING.getAndSet(json) == null) {
			WRITER.schedule(RoolConfig::writePending, 400, java.util.concurrent.TimeUnit.MILLISECONDS);
		}
	}

	/** Writes anything still waiting. Called when the game closes. */
	public static void flush() {
		writePending();
	}

	private static synchronized void writePending() {
		String json = PENDING.getAndSet(null);
		if (json == null) {
			return;
		}
		try {
			Path f = file();
			Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
			Files.writeString(tmp, json);
			try {
				Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
			} catch (java.nio.file.AtomicMoveNotSupportedException e) {
				Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (Exception e) {
			RoolClient.LOGGER.warn("Could not save the Rool Client config", e);
		}
	}

	public static double clampZoom(double v) {
		return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, v));
	}

	public boolean isEnabled(String id, boolean fallback) {
		return enabled.getOrDefault(id, fallback);
	}

	public void setEnabled(String id, boolean on) {
		enabled.put(id, on);
	}

	public boolean flag(String key, boolean fallback) {
		return flags.getOrDefault(key, fallback);
	}

	public void setFlag(String key, boolean value) {
		flags.put(key, value);
	}

	public boolean isFavorite(String id) {
		return favorites.contains(id);
	}

	public void toggleFavorite(String id) {
		if (!favorites.remove(id)) {
			favorites.add(id);
		}
	}

	public float scale(String id) {
		return hudScale.getOrDefault(id, 1f);
	}

	public void setScale(String id, float s) {
		hudScale.put(id, s);
	}

	/** The key that toggles a mod, or -1. */
	public int key(String id) {
		return keys.getOrDefault(id, -1);
	}

	public void setKey(String id, int code) {
		if (code < 0) {
			keys.remove(id);
		} else {
			keys.put(id, code);
		}
	}

	public float number(String name, float fallback) {
		if (numbers == null) {
			numbers = new HashMap<>();
		}
		return numbers.getOrDefault(name, fallback);
	}

	public void setNumber(String name, float value) {
		if (numbers == null) {
			numbers = new HashMap<>();
		}
		numbers.put(name, value);
	}

	public int color(String name, int fallback) {
		return colors.getOrDefault(name, fallback);
	}

	public void setColor(String name, int argb) {
		colors.put(name, argb);
	}

	public double[] pos(String id, double defaultX, double defaultY) {
		double[] p = hudPos.get(id);
		return p != null && p.length == 2 ? p : new double[] {defaultX, defaultY};
	}

	public void setPos(String id, double x, double y) {
		hudPos.put(id, new double[] {Math.max(0, Math.min(1, x)), Math.max(0, Math.min(1, y))});
	}
}
