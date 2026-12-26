package dev.rool.client;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shows cosmetics (capes, wings, hats) from the Rool cosmetics server. The launcher passes the server
 * address in -Drool.cosmetics; without it the mod never touches the network.
 * Every network call runs off the game thread and every failure is silent, so a server that is down
 * only means no cosmetics.
 */
public final class CapeStore {
	private static final String SERVER = trim(System.getProperty("rool.cosmetics"));
	private static final HttpClient HTTP = SERVER == null ? null : HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
	private static final Gson GSON = new Gson();
	private static final Gson NULLS = new com.google.gson.GsonBuilder().serializeNulls().create();
	private static final String ID = "[a-z0-9_-]{1,32}";

	/** One thing the server offers. A moving cape has several frames. */
	public record Item(String id, String name, String type, int frames, int frameMs, boolean model, String set) {}

	/** Everything that can be worn at the same time. */
	static final List<String> SLOTS = List.of("cape", "wings", "hat", "face", "body", "hands", "feet", "extra");

	/** lower-case player name -> slot -> cosmetic id */
	private static final Map<String, Map<String, String>> WORN = new ConcurrentHashMap<>();
	/** cosmetic id -> ready textures, one per frame */
	private static final Map<String, ClientAsset.Texture[]> TEXTURES = new ConcurrentHashMap<>();
	private static final Map<String, Item> ITEMS = new ConcurrentHashMap<>();
	/** The player's own recent choices, slot -> {id or "", valid until}. A lookup that was already on its way must not undo them. */
	private static final Map<String, Object[]> OWN = new ConcurrentHashMap<>();
	private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();

	/** What the server offers. Filled once, in the background, when the Cosmetics page opens. */
	private static volatile List<Item> catalog = List.of();
	private static volatile boolean catalogRequested;

	/** Proves to the server that this nickname is the player's own. The launcher gives it to the game; there is none in other launchers. */
	private static final String TICKET = System.getenv("ROOL_TICKET");
	/** The nickname the server refused to change, because it belongs to somebody else. */
	private static volatile String refused;

	/** Adds the proof, if there is one, to a request that changes something. */
	static HttpRequest.Builder signed(HttpRequest.Builder request) {
		return TICKET == null || !TICKET.matches("[A-Za-z0-9_.-]{100,200}") ? request : request.header("X-Rool-Ticket", TICKET);
	}

	/** True when the nickname the player has now turned out to be somebody else's. */
	public static boolean refused() {
		String r = refused;
		return r != null && r.equals(Minecraft.getInstance().getUser().getName());
	}

	private static volatile boolean busy;
	private static String lastNames = "";
	private static int cooldown;

	private CapeStore() {}

	public static List<Item> catalog() {
		return catalog;
	}

	public static boolean enabled() {
		return HTTP != null;
	}

	/** True when the in-game menu may change cosmetics (the game was started with a cosmetics server). */
	public static boolean canChoose() {
		return HTTP != null;
	}

	/** The id this player wears in one of the SLOTS, or null. */
	public static String wornBy(String name, String slot) {
		if (name == null) {
			return null;
		}
		Map<String, String> w = WORN.get(name.toLowerCase(Locale.ROOT));
		return w == null ? null : w.get(slot);
	}

	/** The picture to draw for a cosmetic right now. Moving capes pick the frame from the clock. */
	public static ClientAsset.Texture textureFor(String id) {
		if (id == null) {
			return null;
		}
		ClientAsset.Texture[] frames = TEXTURES.get(id);
		if (frames == null || frames.length == 0) {
			return null;
		}
		if (frames.length == 1) {
			return frames[0];
		}
		Item item = ITEMS.get(id);
		int ms = item == null || item.frameMs() < 20 ? 100 : item.frameMs();
		return frames[(int) ((System.currentTimeMillis() / ms) % frames.length)];
	}

	/** The cape texture to draw for this player, or null for none. */
	public static ClientAsset.Texture capeFor(String name) {
		return HTTP == null ? null : textureFor(wornBy(name, "cape"));
	}

	/** Reads the catalogue from the server (not the pictures). Returns false when the server did not answer. */
	private static boolean fetchCatalog() {
		try {
			HttpRequest req = HttpRequest.newBuilder(URI.create(SERVER + "/v1/catalog")).timeout(Duration.ofSeconds(8)).GET().build();
			HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
			if (res.statusCode() != 200) {
				return false;
			}
			List<Item> list = new java.util.ArrayList<>();
			for (var e : GSON.fromJson(res.body(), com.google.gson.JsonArray.class)) {
				JsonObject o = e.getAsJsonObject();
				String id = o.get("id").getAsString();
				String type = o.get("type").getAsString();
				if (id.matches(ID) && SLOTS.contains(type)) {
					int frames = o.has("frames") ? Math.max(1, Math.min(32, o.get("frames").getAsInt())) : 1;
					int ms = o.has("frameMs") ? o.get("frameMs").getAsInt() : 100;
					boolean model = o.has("model") && o.get("model").getAsBoolean();
					Item item = new Item(id, o.get("name").getAsString(), type, frames, ms, model, o.has("set") ? o.get("set").getAsString() : null);
					ITEMS.put(id, item);
					list.add(item);
				}
			}
			catalog = list;
			return true;
		} catch (Exception e) {
			RoolClient.LOGGER.debug("Cosmetics list failed: {}", e.toString());
			return false;
		}
	}

	/** Loads the list and every picture once. */
	public static void loadCatalog() {
		if (HTTP == null || catalogRequested) {
			return;
		}
		catalogRequested = true;
		Thread t = new Thread(() -> {
			if (!fetchCatalog()) {
				catalogRequested = false; // try again next time the page opens
				return;
			}
			for (Item item : catalog) {
				try {
					download(item.id());
				} catch (Exception e) {
					RoolClient.LOGGER.debug("Could not load {}: {}", item.id(), e.toString());
				}
			}
		}, "roolclient-cosmetics-list");
		t.setDaemon(true);
		t.start();
	}

	/** Puts something on (or takes it off with a null id) for the local player. */
	public static void choose(String slot, String id) {
		Map<String, String> one = new java.util.HashMap<>();
		one.put(slot, id);
		choose(one);
	}

	/**
	 * Changes several slots at once (a null id takes off what is there). The change shows at once and is sent to the
	 * server in the background; if the server refuses it, the old look comes back.
	 */
	public static void choose(Map<String, String> changes) {
		if (!canChoose()) {
			return;
		}
		String me = Minecraft.getInstance().getUser().getName();
		Map<String, String> mine = WORN.computeIfAbsent(me.toLowerCase(Locale.ROOT), k -> new ConcurrentHashMap<>());
		Map<String, String> before = new java.util.HashMap<>();
		JsonObject worn = new JsonObject();
		for (var e : changes.entrySet()) {
			String slot = e.getKey();
			String id = e.getValue();
			before.put(slot, mine.get(slot));
			OWN.put(slot, new Object[] {id == null ? "" : id, System.currentTimeMillis() + 20_000});
			if (id == null) {
				mine.remove(slot);
				worn.add(slot, com.google.gson.JsonNull.INSTANCE);
			} else {
				mine.put(slot, id);
				worn.addProperty(slot, id);
			}
		}
		Thread t = new Thread(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("name", me);
				body.add("worn", worn);
				HttpRequest req = signed(HttpRequest.newBuilder(URI.create(SERVER + "/v1/me"))).timeout(Duration.ofSeconds(8))
					.header("Content-Type", "application/json")
					.PUT(HttpRequest.BodyPublishers.ofString(NULLS.toJson(body))).build();
				HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
				if (res.statusCode() == 403) {
					refused = me;
				}
				if (res.statusCode() != 200) {
					throw new IllegalStateException("server answered " + res.statusCode());
				}
			} catch (Exception e) {
				RoolClient.LOGGER.warn("Could not save the {} choice: {}", changes.keySet(), e.toString());
				for (var b : before.entrySet()) {
					OWN.remove(b.getKey());
					if (b.getValue() == null) {
						mine.remove(b.getKey());
					} else {
						mine.put(b.getKey(), b.getValue());
					}
				}
			}
		}, "roolclient-cosmetics-save");
		t.setDaemon(true);
		t.start();
	}

	/** The outfits the server offers: name -> its items, in the server's order. */
	public static Map<String, List<Item>> sets() {
		Map<String, List<Item>> out = new java.util.LinkedHashMap<>();
		for (Item item : catalog) {
			if (item.set() != null) {
				out.computeIfAbsent(item.set(), k -> new java.util.ArrayList<>()).add(item);
			}
		}
		return out;
	}

	/** A picture of an item as numbers, to be put together with others into one (see Dressed). */
	record Pixels(int width, int height, int[] colors) {
		static Pixels of(NativeImage image) {
			int[] c = new int[image.getWidth() * image.getHeight()];
			for (int y = 0; y < image.getHeight(); y++) {
				for (int x = 0; x < image.getWidth(); x++) {
					c[y * image.getWidth() + x] = image.getPixel(x, y);
				}
			}
			return new Pixels(image.getWidth(), image.getHeight(), c);
		}
	}

	private static final Map<String, Pixels> PIXELS = new ConcurrentHashMap<>();

	/** The picture of a loaded item (all frames below each other), or null. */
	static Pixels pixels(String id) {
		return id == null || !TEXTURES.containsKey(id) ? null : PIXELS.get(id);
	}

	/** Which frame of a moving cape is showing. */
	static int frame(String id) {
		Item item = ITEMS.get(id);
		return item == null || item.frames() < 2 ? 0 : (int) ((System.currentTimeMillis() / Math.max(20, item.frameMs())) % item.frames());
	}

	/** Called every client tick: refreshes who wears what when the player list changes, and now and then. */
	public static void tick(Minecraft mc) {
		if (HTTP == null || busy) {
			return;
		}
		if (cooldown > 0) {
			cooldown--;
		}
		Set<String> names = new TreeSet<>();
		names.add(mc.getUser().getName());
		ClientPacketListener connection = mc.getConnection();
		if (connection != null) {
			for (PlayerInfo info : connection.getOnlinePlayers()) {
				names.add(info.getProfile().name());
			}
		}
		String joined = String.join(",", names);
		boolean changed = !joined.equals(lastNames);
		if (!changed && cooldown > 0) {
			return;
		}
		if (changed && cooldown > 100) {
			return; // a player list that keeps changing must not hammer the server
		}
		lastNames = joined;
		cooldown = changed ? 160 : 600;
		busy = true;
		Thread t = new Thread(() -> refresh(names), "roolclient-capes");
		t.setDaemon(true);
		t.start();
	}

	private static void refresh(Set<String> names) {
		try {
			if (ITEMS.isEmpty()) {
				fetchCatalog(); // so models and moving capes of other players are known
			}
			// The server answers for at most 60 names per request.
			Set<String> batch = new HashSet<>();
			Map<String, Map<String, String>> found = new ConcurrentHashMap<>();
			for (String n : names) {
				batch.add(n);
				if (batch.size() == 60) {
					lookup(batch, found);
					batch.clear();
				}
			}
			if (!batch.isEmpty()) {
				lookup(batch, found);
			}
			WORN.keySet().retainAll(found.keySet());
			WORN.putAll(found);
			applyOwn();
			Set<String> needed = new HashSet<>();
			for (Map<String, String> w : found.values()) {
				needed.addAll(w.values());
			}
			for (String id : needed) {
				download(id);
			}
		} catch (Exception e) {
			RoolClient.LOGGER.debug("Cosmetics lookup failed: {}", e.toString());
		} finally {
			busy = false;
		}
	}

	private static void applyOwn() {
		String me = Minecraft.getInstance().getUser().getName().toLowerCase(Locale.ROOT);
		long now = System.currentTimeMillis();
		for (var e : OWN.entrySet()) {
			if ((long) e.getValue()[1] < now) {
				OWN.remove(e.getKey());
				continue;
			}
			Map<String, String> mine = WORN.computeIfAbsent(me, k -> new ConcurrentHashMap<>());
			String id = (String) e.getValue()[0];
			if (id.isEmpty()) {
				mine.remove(e.getKey());
			} else {
				mine.put(e.getKey(), id);
			}
		}
	}

	private static void lookup(Set<String> names, Map<String, Map<String, String>> into) throws Exception {
		HttpRequest req = HttpRequest.newBuilder(URI.create(SERVER + "/v1/players?names=" + String.join(",", names)))
			.timeout(Duration.ofSeconds(8)).GET().build();
		HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
		if (res.statusCode() != 200) {
			return;
		}
		JsonObject obj = GSON.fromJson(res.body(), JsonObject.class);
		for (String key : obj.keySet()) {
			Map<String, String> w = new ConcurrentHashMap<>();
			JsonObject slots = obj.getAsJsonObject(key);
			for (String slot : SLOTS) {
				if (slots.has(slot) && slots.get(slot).isJsonPrimitive()) {
					String id = slots.get(slot).getAsString();
					if (id.matches(ID)) {
						w.put(slot, id);
					}
				}
			}
			if (!w.isEmpty()) {
				into.put(key.toLowerCase(Locale.ROOT), w);
			}
		}
	}

	private static void download(String id) throws Exception {
		if (TEXTURES.containsKey(id) || !LOADING.add(id)) {
			return;
		}
		try {
			Item item = ITEMS.get(id);
			int frames = item == null ? 1 : item.frames();
			if (item != null && item.model()) {
				downloadModel(item);
				return;
			}
			HttpRequest req = HttpRequest.newBuilder(URI.create(SERVER + "/v1/asset/" + id + ".png")).timeout(Duration.ofSeconds(10)).GET().build();
			HttpResponse<byte[]> res = HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
			if (res.statusCode() != 200 || res.body().length > 400_000) {
				return;
			}
			NativeImage strip = NativeImage.read(res.body());
			if (strip.getWidth() != 64 || strip.getHeight() != 32 * frames) {
				strip.close();
				return;
			}
			PIXELS.put(id, Pixels.of(strip));
			// Each frame becomes its own 64x32 texture, so the cape and the models can use them unchanged.
			NativeImage[] images = new NativeImage[frames];
			for (int f = 0; f < frames; f++) {
				NativeImage frame = new NativeImage(64, 32, false);
				for (int y = 0; y < 32; y++) {
					for (int x = 0; x < 64; x++) {
						frame.setPixel(x, y, strip.getPixel(x, y + 32 * f));
					}
				}
				images[f] = frame;
			}
			strip.close();
			// Textures must be created on the render thread.
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> {
				ClientAsset.Texture[] textures = new ClientAsset.Texture[images.length];
				for (int f = 0; f < images.length; f++) {
					Identifier tex = Identifier.fromNamespaceAndPath("roolclient", "cosmetic/" + id + "/" + f);
					int n = f;
					Compat.texture(tex, () -> "roolclient " + id + " " + n, images[f], false);
					textures[f] = new ClientAsset.ResourceTexture(tex, tex);
				}
				TEXTURES.put(id, textures);
			});
		} finally {
			LOADING.remove(id);
		}
	}

	/** A model made in Blockbench: its cubes as JSON, and its picture, which may be any size up to 128x128. */
	private static void downloadModel(Item item) throws Exception {
		HttpRequest modelReq = HttpRequest.newBuilder(URI.create(SERVER + "/v1/model/" + item.id() + ".json")).timeout(Duration.ofSeconds(10)).GET().build();
		HttpResponse<String> modelRes = HTTP.send(modelReq, HttpResponse.BodyHandlers.ofString());
		if (modelRes.statusCode() != 200 || modelRes.body().length() > 200_000) {
			return;
		}
		JsonObject model = GSON.fromJson(modelRes.body(), JsonObject.class);
		HttpRequest req = HttpRequest.newBuilder(URI.create(SERVER + "/v1/asset/" + item.id() + ".png")).timeout(Duration.ofSeconds(10)).GET().build();
		HttpResponse<byte[]> res = HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
		if (res.statusCode() != 200 || res.body().length > 400_000) {
			return;
		}
		NativeImage image = NativeImage.read(res.body());
		if (image.getWidth() > 128 || image.getHeight() > 128) {
			image.close();
			return;
		}
		PIXELS.put(item.id(), Pixels.of(image));
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			Identifier tex = Identifier.fromNamespaceAndPath("roolclient", "cosmetic/" + item.id() + "/0");
			Compat.texture(tex, () -> "roolclient " + item.id(), image, false);
			CustomModels.put(item.id(), model);
			RoolClient.LOGGER.info("Rool Client: loaded model {} from {} bounds {} ", item.id(), SERVER, java.util.Arrays.toString(CustomModels.bounds(item.id())));
			TEXTURES.put(item.id(), new ClientAsset.Texture[] {new ClientAsset.ResourceTexture(tex, tex)});
		});
	}

	private static String trim(String s) {
		if (s == null || s.isBlank()) {
			return null;
		}
		return s.replaceAll("/+$", "");
	}
}
