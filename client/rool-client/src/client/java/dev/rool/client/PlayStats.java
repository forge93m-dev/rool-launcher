package dev.rool.client;

import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/** The player's time with the client, kept on this computer in config/roolstats.json and shown on the Profile page. */
public final class PlayStats {
	/** What is written to the file. */
	private static final class Data {
		Map<String, Long> days = new HashMap<>(); // yyyy-mm-dd -> seconds with the game open
		int sessions;
		long longest; // seconds
		long clicks;
		Map<String, Integer> used = new HashMap<>(); // feature name -> times used
	}

	private static final Gson GSON = new Gson();
	private static Data data;
	private static long session; // seconds of this run
	private static long last = System.nanoTime();
	private static long carry;
	private static int unsaved;
	private static boolean zoomDown;
	private static boolean freelookDown;

	private PlayStats() {}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("roolstats.json");
	}

	private static Data data() {
		if (data == null) {
			try {
				data = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), Data.class);
			} catch (Exception e) {
				RoolClient.LOGGER.debug("No play statistics yet: {}", e.toString());
			}
			if (data == null || data.days == null || data.used == null) {
				data = new Data();
			}
			data.sessions++;
		}
		return data;
	}

	private static void save() {
		try {
			Files.writeString(file(), GSON.toJson(data()), StandardCharsets.UTF_8);
		} catch (Exception e) {
			RoolClient.LOGGER.debug("Could not save the play statistics: {}", e.toString());
		}
	}

	/** Every client tick. */
	public static void tick(Minecraft mc) {
		Data d = data();
		long now = System.nanoTime();
		carry += Math.min(now - last, 5_000_000_000L); // a computer that slept is not playing
		last = now;
		while (carry >= 1_000_000_000L) {
			carry -= 1_000_000_000L;
			session++;
			d.days.merge(LocalDate.now().toString(), 1L, Long::sum);
			d.longest = Math.max(d.longest, session);
			if (++unsaved >= 15) {
				unsaved = 0;
				save();
			}
		}
		boolean playing = mc.player != null && Compat.screen(mc) == null;
		boolean zoom = playing && RoolClient.config.zoomEnabled && RoolClient.zoomKey.isDown();
		if (zoom && !zoomDown) {
			used("Zoom");
		}
		zoomDown = zoom;
		boolean look = playing && RoolClient.freelookKey.isDown();
		if (look && !freelookDown) {
			used("Freelook");
		}
		freelookDown = look;
	}

	public static void used(String name) {
		data().used.merge(name, 1, Integer::sum);
	}

	public static void clicked() {
		data().clicks++;
	}

	public static long on(LocalDate day) {
		return data().days.getOrDefault(day.toString(), 0L);
	}

	public static long total() {
		long sum = 0;
		for (long s : data().days.values()) {
			sum += s;
		}
		return sum;
	}

	public static int activeDays() {
		return data().days.size();
	}

	public static int sessions() {
		return data().sessions;
	}

	public static long longest() {
		return data().longest;
	}

	public static long clicks() {
		return data().clicks;
	}

	/** The most used features, the most used first. */
	public static List<Map.Entry<String, Integer>> top(int count) {
		List<Map.Entry<String, Integer>> all = new ArrayList<>(data().used.entrySet());
		all.sort((a, b) -> b.getValue() - a.getValue());
		return all.subList(0, Math.min(count, all.size()));
	}

	public static String time(long seconds) {
		long m = seconds / 60;
		return m >= 60 ? (m / 60) + "h " + (m % 60) + "m" : m + "m";
	}
}
