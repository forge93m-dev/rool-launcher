package dev.rool.client;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The songs the player gave to the dances. They come from the player's own files, stay on this computer and are never sent anywhere.
 * One folder for all profiles of the launcher.
 */
public final class Songs {
	/** What a dance wants to be danced to: the song is not part of it, only its name and its rhythm. Without an artist nobody knows whose it is. */
	public record Wanted(String title, String artist, String version, String from, double beats, float[][] print) {
		static Wanted of(JsonObject o) {
			return new Wanted(o.get("title").getAsString(), text(o, "artist"), text(o, "version"), text(o, "from"), o.get("beats").getAsDouble(), Tune.print(o.get("print").getAsString()));
		}

		private static String text(JsonObject o, String key) {
			return o.has(key) ? o.get(key).getAsString() : "";
		}

		String search() {
			return (artist + " " + title + (version.isEmpty() ? "" : " " + version)).strip();
		}
	}

	/** A song of the player. shift: milliseconds it was moved by hand, more is later. */
	public record Mine(String file, String name, Tune.Fit fit, int shift) {
		Tune.Fit fitted() {
			return new Tune.Fit(fit.start() - shift / 1000.0 * fit.step(), fit.step(), fit.gain(), fit.score(), fit.known());
		}
	}

	private static final Gson GSON = new Gson();
	private static final long MAX_BYTES = 150L << 20;
	private static final Map<String, Mine> MINE = new ConcurrentHashMap<>();
	private static final Map<String, Tune.Pcm> OPEN = new LinkedHashMap<>(); // the last two, a song is some 40 MB in memory
	private static final Map<String, Long> ASKED = new ConcurrentHashMap<>();
	private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "roolclient-songs");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		return t;
	});
	private static volatile String note = "";
	private static volatile long noteUntil;
	private static volatile boolean busy;
	/** Downloads newer than this are looked at, 0 when nothing is waited for. */
	private static volatile long watching;
	private static volatile long looked;
	private static final Map<String, Long> SEEN = new ConcurrentHashMap<>();

	static {
		try {
			Path f = folder().resolve("songs.json");
			if (Files.isRegularFile(f)) {
				for (Map.Entry<String, JsonElement> e : GSON.fromJson(Files.readString(f), JsonObject.class).entrySet()) {
					Mine m = GSON.fromJson(e.getValue(), Mine.class);
					if (m.file() != null && m.fit() != null && Files.isRegularFile(folder().resolve(m.file()))) {
						MINE.put(e.getKey(), m);
					}
				}
			}
		} catch (Exception e) {
			RoolClient.LOGGER.warn("Could not read the list of songs: {}", e.toString());
		}
	}

	private Songs() {}

	public static Path folder() {
		Path shared = Path.of(System.getProperty("user.home"), ".rool-launcher");
		Path dir = Boolean.getBoolean("roolclient.ownsongs") || !Files.isDirectory(shared) ? FabricLoader.getInstance().getGameDir().resolve("rool").resolve("my-songs") : shared.resolve("songs");
		try {
			Files.createDirectories(dir);
		} catch (IOException e) {
			RoolClient.LOGGER.warn("Could not create the song folder: {}", e.toString());
		}
		return dir;
	}

	public static Mine of(EmoteStore.Emote e) {
		return MINE.get(e.id);
	}

	/** How loud the songs of the dances are, 0 to 1. */
	static float volume() {
		return Math.max(0f, Math.min(1f, RoolClient.config.numbers.getOrDefault("dances.volume", 1f)));
	}

	/** The last thing that happened, or an empty text. */
	public static String note() {
		return busy || System.currentTimeMillis() < noteUntil ? note : "";
	}

	public static boolean busy() {
		return busy;
	}

	private static void say(String text) {
		note = text;
		noteUntil = System.currentTimeMillis() + 9000;
	}

	/* ------------------------------------------------------------- playing */

	/** Opens the song of this dance, if there is one, so it is there when it is wanted. */
	static void want(EmoteStore.Emote e) {
		Mine m = e == null || e.music == null ? null : MINE.get(e.id);
		if (m == null) {
			return;
		}
		synchronized (OPEN) {
			if (OPEN.containsKey(m.file())) {
				return;
			}
		}
		long now = System.currentTimeMillis();
		if (now - ASKED.getOrDefault(m.file(), 0L) < 15_000) {
			return;
		}
		ASKED.put(m.file(), now);
		Thread t = new Thread(() -> {
			try {
				keep(m.file(), Tune.open(Files.readAllBytes(folder().resolve(m.file()))));
			} catch (Exception | OutOfMemoryError ex) {
				RoolClient.LOGGER.warn("Could not open the song {}: {}", m.name(), ex.toString());
			}
		}, "roolclient-open-song");
		t.setDaemon(true);
		t.start();
	}

	private static void keep(String file, Tune.Pcm song) {
		synchronized (OPEN) {
			OPEN.remove(file);
			OPEN.put(file, song);
			while (OPEN.size() > 2) {
				OPEN.remove(OPEN.keySet().iterator().next());
			}
		}
	}

	/** Plays the song of this dance as danced since `since`, or null while it is not there (yet). */
	static Song play(EmoteStore.Emote e, long since, float volume) {
		Mine m = MINE.get(e.id);
		if (m == null) {
			return null;
		}
		Tune.Pcm song;
		synchronized (OPEN) {
			song = OPEN.remove(m.file());
			if (song != null) {
				OPEN.put(m.file(), song); // the most recent one is kept longest
			}
		}
		if (song == null) {
			want(e);
			return null;
		}
		return new Song(song, m.fitted(), e.round() * 4 / e.music.beats(), since, volume);
	}

	/* ------------------------------------------------------------- giving a song to a dance */

	/** Takes these files: each goes to the dance it is the song of, an unknown one to `chosen` (or nowhere if that is null). */
	public static void add(List<Path> files, EmoteStore.Emote chosen) {
		List<Path> songs = new ArrayList<>(files);
		WORK.execute(() -> {
			busy = true;
			try {
				int known = 0;
				for (Path p : songs) {
					if (songs.size() > 1) {
						note = "Listening to " + (songs.indexOf(p) + 1) + " of " + songs.size() + "...";
					}
					if (take(p, p.getFileName().toString(), songs.size() > 1 ? null : chosen, songs.size() == 1)) {
						known++;
					}
				}
				if (songs.size() > 1) {
					say(known + " of " + songs.size() + " songs found their dance.");
				}
			} finally {
				busy = false;
			}
		});
	}

	private static boolean take(Path p, String name, EmoteStore.Emote chosen, boolean aloud) {
		try {
			if (Files.isDirectory(p) || Files.size(p) > MAX_BYTES) {
				say("That file is too big for a song.");
				return false;
			}
			return take(Files.readAllBytes(p), name, chosen, aloud);
		} catch (IOException e) {
			say("Could not read " + name + ".");
			return false;
		}
	}

	private static boolean take(byte[] data, String name, EmoteStore.Emote chosen, boolean aloud) {
		String kind = Tune.kind(data);
		if (kind == null) {
			say("Only mp3, ogg and wav songs work.");
			return false;
		}
		if (aloud) {
			note = "Listening to " + name + "...";
		}
		try {
			Tune.Pcm song = Tune.open(data);
			float[][] rhythm = Tune.rhythm(song);
			EmoteStore.Emote best = null;
			Tune.Fit fit = null;
			for (EmoteStore.Emote e : EmoteStore.withMusic()) {
				double[] f = Tune.find(rhythm, e.music.print());
				if (f[0] >= Tune.SURE && (fit == null || f[0] > fit.score())) {
					best = e;
					fit = Tune.fit(song, f);
				}
			}
			boolean known = best != null;
			if (known && chosen != null && chosen != best && MINE.containsKey(best.id) && MINE.get(best.id).fit().known()) {
				known = false; // that dance has it already: it is meant for this one
			}
			if (!known) {
				if (chosen == null) {
					if (aloud) {
						say("This is not the song of any dance. Pick a dance to use it anyway.");
					}
					return false;
				}
				best = chosen;
				fit = Tune.guess(song, rhythm, chosen.round(), chosen.music.beats());
			}
			String file = best.id + "-" + Long.toString(System.currentTimeMillis(), 36) + "." + kind;
			Path dir = folder();
			Files.write(dir.resolve(file + ".part"), data);
			Files.move(dir.resolve(file + ".part"), dir.resolve(file), StandardCopyOption.REPLACE_EXISTING);
			String shown = name.replaceFirst("\\.[A-Za-z0-9]{2,4}$", "");
			Mine old = MINE.put(best.id, new Mine(file, shown.length() > 80 ? shown.substring(0, 80) : shown, fit, 0));
			keep(file, song);
			save();
			forget(old);
			RoolClient.LOGGER.info("Rool songs: {} is for {}, {}", name, best.id, fit);
			if (aloud) {
				say(known ? "The song of " + best.name + ", ready to dance." : "Not the original, fitted to the beat of " + best.name + ". Move it if it is off.");
			}
			return true;
		} catch (Exception | OutOfMemoryError e) {
			RoolClient.LOGGER.warn("Could not use the song {}: {}", name, e.toString());
			say("Could not open " + name + ".");
			return false;
		}
	}

	public static void shift(EmoteStore.Emote e, int ms) {
		Mine m = MINE.get(e.id);
		if (m != null) {
			MINE.put(e.id, new Mine(m.file(), m.name(), m.fit(), Math.max(-5000, Math.min(5000, m.shift() + ms))));
			WORK.execute(Songs::save);
		}
	}

	public static void remove(EmoteStore.Emote e) {
		Mine m = MINE.remove(e.id);
		if (m != null) {
			WORK.execute(() -> {
				save();
				forget(m);
			});
		}
	}

	/** Deletes the copy in our own folder; the player's file is where it was. */
	private static void forget(Mine m) {
		if (m == null) {
			return;
		}
		synchronized (OPEN) {
			OPEN.remove(m.file());
		}
		try {
			if (m.file().matches("[a-z0-9_-]+\\.(mp3|ogg|wav)")) {
				Files.deleteIfExists(folder().resolve(m.file()));
			}
		} catch (IOException e) {
			RoolClient.LOGGER.debug("Could not delete an old song: {}", e.toString());
		}
	}

	private static void save() {
		try {
			Path f = folder().resolve("songs.json");
			Path part = folder().resolve("songs.json.part");
			Files.writeString(part, GSON.toJson(MINE), StandardCharsets.UTF_8);
			Files.move(part, f, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			RoolClient.LOGGER.warn("Could not save the list of songs: {}", e.toString());
		}
	}

	/* ------------------------------------------------------------- finding one */

	private static void browse(String what) {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		try {
			new ProcessBuilder(os.contains("win") ? "explorer" : os.contains("mac") ? "open" : "xdg-open", what).start();
		} catch (IOException e) {
			say("Could not open it.");
		}
	}

	public static void openFolder() {
		browse(folder().toString());
	}

	/** Looks the song up in the browser. When it is downloaded, the game notices. */
	public static void search(EmoteStore.Emote e) {
		browse("https://www.google.com/search?q=" + java.net.URLEncoder.encode(e.music.search(), StandardCharsets.UTF_8));
		watching = System.currentTimeMillis();
		say("Download the song, then come back here: it is picked up from Downloads.");
	}

	/** Called while the song screen is open. */
	static void watch() {
		long now = System.currentTimeMillis();
		if (watching != 0 && now - watching < 30 * 60_000 && now - looked > 2000 && !busy) {
			looked = now;
			downloads(watching - 5000, false);
		}
	}

	/** Goes through the songs in Downloads and takes the ones that belong to a dance. */
	public static void downloads() {
		downloads(System.currentTimeMillis() - 14L * 24 * 3600_000, true);
	}

	private static void downloads(long after, boolean asked) {
		WORK.execute(() -> {
			Path dir = Path.of(System.getProperty("user.home"), "Downloads");
			List<Path> found = new ArrayList<>();
			try (Stream<Path> all = Files.list(dir)) {
				for (Path p : (Iterable<Path>) all::iterator) {
					if (!p.toString().toLowerCase(Locale.ROOT).matches("(?s).*\\.(mp3|ogg|wav)") || !Files.isRegularFile(p)) {
						continue;
					}
					long time = Math.max(Files.getLastModifiedTime(p).toMillis(), ((java.nio.file.attribute.FileTime) Files.getAttribute(p, "creationTime")).toMillis());
					Long seen = SEEN.get(p.toString());
					long size = Files.size(p);
					if (time < after || size > MAX_BYTES || size < 20_000 || !asked && seen != null && seen == size) {
						continue;
					}
					SEEN.put(p.toString(), size);
					if (asked || seen == null || seen == size) {
						found.add(p);
					}
				}
			} catch (Exception e) {
				if (asked) {
					say("Could not look into Downloads.");
				}
				return;
			}
			if (found.isEmpty()) {
				if (asked) {
					say("No mp3, ogg or wav in Downloads from the last two weeks.");
				}
				return;
			}
			found.sort((a, b) -> Long.compare(b.toFile().lastModified(), a.toFile().lastModified()));
			busy = true;
			try {
				List<Path> some = found.subList(0, Math.min(25, found.size()));
				int taken = 0;
				for (int i = 0; i < some.size(); i++) {
					note = "Listening to " + (some.size() == 1 ? some.get(0).getFileName() : i + 1 + " of " + some.size()) + "...";
					if (take(some.get(i), some.get(i).getFileName().toString(), null, some.size() == 1)) {
						taken++;
					}
				}
				if (some.size() > 1) {
					say(taken == 0 ? "None of the " + some.size() + " songs in Downloads belongs to a dance." : taken + " songs found their dance.");
				}
			} finally {
				busy = false;
			}
		});
	}

	/** Takes a song from the address of a sound file. */
	public static void link(String text, EmoteStore.Emote chosen) {
		String url = text == null ? "" : text.strip();
		if (!url.matches("(?i)https?://\\S{3,2000}")) {
			say("Copy the link to a song file first, then press this.");
			return;
		}
		if (url.matches("(?i)https?://([a-z0-9-]+\\.)*(youtube\\.com|youtu\\.be|spotify\\.com|tiktok\\.com|soundcloud\\.com|music\\.apple\\.com)([/?#:].*)?")) {
			say("That site does not hand out files. Use a link that ends in a song file.");
			return;
		}
		WORK.execute(() -> {
			busy = true;
			note = "Downloading...";
			try (HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build()) {
				URI uri = URI.create(url);
				HttpResponse<java.io.InputStream> res = http.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(60)).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
				byte[] data;
				try (java.io.InputStream in = res.body()) {
					data = res.statusCode() == 200 ? in.readNBytes((int) MAX_BYTES) : new byte[0];
				}
				if (Tune.kind(data) == null) {
					say(res.statusCode() == 200 ? "That is a page, not a song file." : "The site answered " + res.statusCode() + ".");
					return;
				}
				String path = uri.getPath() == null ? "" : uri.getPath();
				String name = path.substring(path.lastIndexOf('/') + 1);
				take(data, name.isBlank() ? "Song from " + uri.getHost() : name, chosen, true);
			} catch (Exception | OutOfMemoryError e) {
				RoolClient.LOGGER.debug("Could not download a song: {}", e.toString());
				say("Could not download it.");
			} finally {
				busy = false;
			}
		});
	}
}
