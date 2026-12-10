package dev.rool.client;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Asks the cosmetics server whether a newer Rool Client exists (the same /v1/updates file the launcher reads).
 * Runs once, in the background, and only when the launcher gave the server address. Failures are silent.
 */
public final class UpdateNotice {
	public static final String CURRENT = FabricLoader.getInstance().getModContainer("roolclient")
		.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("dev");
	private static volatile String latest;
	private static boolean started;

	private UpdateNotice() {}

	/** The newer version, or null when this one is current or nothing is known. */
	public static String newer() {
		String l = latest;
		return l != null && compare(l, CURRENT) > 0 ? l : null;
	}

	public static synchronized void check() {
		String server = System.getProperty("rool.cosmetics");
		if (started || server == null || server.isBlank()) {
			return;
		}
		started = true;
		Thread t = new Thread(() -> {
			try {
				HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
				HttpRequest req = HttpRequest.newBuilder(URI.create(server.replaceAll("/+$", "") + "/v1/updates")).timeout(Duration.ofSeconds(8)).GET().build();
				HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
				if (res.statusCode() == 200) {
					JsonObject client = new Gson().fromJson(res.body(), JsonObject.class).getAsJsonObject("client");
					if (client != null && client.has("version")) {
						latest = client.get("version").getAsString();
					}
				}
			} catch (Exception e) {
				RoolClient.LOGGER.debug("Update check failed: {}", e.toString());
			}
		}, "roolclient-update-check");
		t.setDaemon(true);
		t.start();
	}

	/** Compares dotted versions: positive when a is newer than b. */
	static int compare(String a, String b) {
		String[] pa = a.split("[.\\-+]");
		String[] pb = b.split("[.\\-+]");
		for (int i = 0; i < Math.max(pa.length, pb.length); i++) {
			int x = i < pa.length ? number(pa[i]) : 0;
			int y = i < pb.length ? number(pb[i]) : 0;
			if (x != y) {
				return Integer.compare(x, y);
			}
		}
		return 0;
	}

	private static int number(String s) {
		try {
			return Integer.parseInt(s);
		} catch (NumberFormatException e) {
			return 0;
		}
	}
}
