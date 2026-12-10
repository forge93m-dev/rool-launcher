package dev.rool.client;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * What is playing on the computer (Spotify, YouTube in a browser, any player Windows knows about) and the play / next /
 * previous controls. On Windows a small PowerShell script talks to the system media controls and prints one line of
 * JSON twice a second; commands are handed to it through a file. Started only when something asks for the information.
 */
public final class Media {
	/** One moment of what is playing. Times are in seconds. */
	public record Info(String title, String artist, String app, boolean playing, double position, double duration) {}

	private static final Gson GSON = new Gson();
	private static volatile Info info;
	private static volatile long lastAsked;
	private static volatile long infoAt;
	private static volatile long holdUntil; // after a play/pause key, the state shown is kept for a moment until the system confirms it
	private static Process process;
	private static boolean failed;
	private static Path cmdFile;

	private Media() {}

	public static boolean supported() {
		return System.getProperty("os.name", "").toLowerCase().contains("win");
	}

	/** What is playing now, or null when nothing is (or the system does not support it). Starts the helper on first use. */
	public static synchronized Info info() {
		lastAsked = System.currentTimeMillis();
		ensureStarted();
		Info i = info;
		if (i == null) {
			return null;
		}
		// the helper reports twice a second; between reports the bar keeps moving
		if (i.playing() && i.duration() > 0) {
			double pos = Math.min(i.duration(), i.position() + (System.currentTimeMillis() - infoAt) / 1000.0);
			return new Info(i.title(), i.artist(), i.app(), true, pos, i.duration());
		}
		return i;
	}

	private static final String[] KEYS = {"nowplaying.toggle", "nowplaying.next", "nowplaying.prev"};
	private static final String[] COMMANDS = {"toggle", "next", "prev"};
	private static final boolean[] DOWN = new boolean[3];

	/** Runs the commands of the keys the player bound (only while playing, with no screen open). */
	public static void tick(net.minecraft.client.Minecraft mc) {
		if (RoolClient.config.keys.isEmpty()) {
			return;
		}
		boolean inGame = mc.player != null && Compat.screen(mc) == null;
		for (int i = 0; i < KEYS.length; i++) {
			int key = RoolClient.config.key(KEYS[i]);
			if (key < 0) {
				DOWN[i] = false;
				continue;
			}
			boolean down = inGame && Compat.keyDown(key);
			if (down && !DOWN[i]) {
				command(COMMANDS[i]);
			}
			DOWN[i] = down;
		}
	}

	/** "toggle", "next" or "prev". */
	public static synchronized void command(String name) {
		ensureStarted();
		if (cmdFile == null) {
			return;
		}
		Info now = info;
		if (name.equals("toggle") && now != null) {
			info = new Info(now.title(), now.artist(), now.app(), !now.playing(), now.position(), now.duration());
			infoAt = System.currentTimeMillis();
			holdUntil = infoAt + 1500;
		}
		try {
			Files.writeString(cmdFile, name);
		} catch (Exception e) {
			RoolClient.LOGGER.debug("Media command failed: {}", e.toString());
		}
	}

	private static void ensureStarted() {
		if (failed || !supported() || (process != null && process.isAlive())) {
			return;
		}
		try {
			Path dir = FabricLoader.getInstance().getConfigDir().resolve("roolclient");
			Files.createDirectories(dir);
			Path script = dir.resolve("media.ps1");
			try (InputStream in = Media.class.getResourceAsStream("/assets/roolclient/media.ps1")) {
				if (in == null) {
					failed = true;
					return;
				}
				Files.write(script, in.readAllBytes());
			}
			cmdFile = dir.resolve("media.cmd");
			ProcessBuilder pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-File", script.toString());
			pb.environment().put("ROOL_MEDIA_CMD", cmdFile.toString());
			pb.redirectError(ProcessBuilder.Redirect.DISCARD);
			Process p = pb.start();
			process = p;
			Thread t = new Thread(() -> read(p), "roolclient-media");
			t.setDaemon(true);
			t.start();
			Runtime.getRuntime().addShutdownHook(new Thread(p::destroyForcibly));
		} catch (Exception e) {
			failed = true;
			RoolClient.LOGGER.warn("Media controls are not available: {}", e.toString());
		}
	}

	private static void read(Process p) {
		try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
			String line;
			while ((line = r.readLine()) != null) {
				if (System.currentTimeMillis() - lastAsked > 60_000) {
					break; // nobody has looked for a minute: stop the helper (it starts again when asked)
				}
				try {
					JsonObject o = GSON.fromJson(line, JsonObject.class);
					if (o == null || o.has("none")) {
						info = null;
					} else {
						boolean playing = o.get("playing").getAsBoolean();
						Info held = info;
						if (System.currentTimeMillis() < holdUntil && held != null && held.playing() != playing) {
							continue; // the system has not caught up with the key press yet
						}
						info = new Info(str(o, "title"), str(o, "artist"), str(o, "app"), playing, o.get("pos").getAsDouble(), o.get("dur").getAsDouble());
						infoAt = System.currentTimeMillis();
					}
				} catch (RuntimeException e) {
					// a half line while starting: ignore
				}
			}
		} catch (Exception ignored) {
			// the helper ended
		} finally {
			p.destroyForcibly();
		}
	}

	private static String str(JsonObject o, String key) {
		return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
	}
}
