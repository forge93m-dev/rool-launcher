package dev.rool.client;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundSource;

/** Dances from the Rool server: what there is, who is dancing right now, and the music that goes with it. */
public final class EmoteStore {
	private static final String SERVER = System.getProperty("rool.cosmetics");
	private static final HttpClient HTTP = SERVER == null || SERVER.isBlank() ? null : HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
	private static final Gson GSON = new Gson();
	private static final String ID = "[a-z0-9_-]{1,32}";
	private static final float HEAR = 24f; // blocks

	/** One dance. data: per frame, per part, x y z and a quaternion. */
	public static final class Emote {
		public final String id;
		public final String name;
		public final int fps;
		public final int frames;
		/** The frame it goes back to after the last one, to go on until stopped (sitting, lying); -1: danced once. */
		public final int loop;
		public final float headScale;
		public final float armThin;
		public final float legThin;
		/** top and bottom of the four limb halves, in model pixels from their joint: upperArm, forearm, thigh, shin */
		public final float[][] boxes;
		/** Whether what is worn on the shoulder or around the player stays to be seen. */
		public final boolean extra;
		/** Emotes with the same group are one choice in the menu: the one for what the player wears. Or null. */
		public final String group;
		/** What must be worn for it: the id of a pet or a hat, or null. */
		public final String needs;
		/** The hat the player takes in their hands, or null. */
		public final String takes;
		/** Hearts: seconds from and to, and where they rise from (x y z in model pixels), or null. */
		public final float[] hearts;
		private final float[] data;
		private final float[] hat;
		private final float[] feel;
		/** The song it is danced to, or null. The player has the song, not we: see Songs. */
		public final Songs.Wanted music;
		/** The friend's half of a dance for two, or null: it is danced on this player's left. */
		public final String partner;

		Emote(String id, JsonObject o) {
			this.id = id;
			name = o.get("name").getAsString();
			fps = o.get("fps").getAsInt();
			frames = o.get("frames").getAsInt();
			loop = o.has("loop") ? Math.max(0, Math.min(o.get("loop").getAsInt(), frames - 1)) : -1;
			headScale = o.get("headScale").getAsFloat();
			armThin = o.get("armThin").getAsFloat();
			legThin = o.get("legThin").getAsFloat();
			JsonObject b = o.getAsJsonObject("boxes");
			String[] keys = {"upperArm", "forearm", "thigh", "shin"};
			boxes = new float[4][2];
			for (int i = 0; i < 4; i++) {
				JsonArray a = b.getAsJsonArray(keys[i]);
				boxes[i][0] = a.get(0).getAsFloat();
				boxes[i][1] = a.get(1).getAsFloat();
			}
			music = o.has("music") ? Songs.Wanted.of(o.getAsJsonObject("music")) : null;
			extra = o.has("extra") && o.get("extra").getAsBoolean();
			group = o.has("group") ? o.get("group").getAsString() : null;
			needs = o.has("needs") ? o.get("needs").getAsString() : null;
			takes = o.has("takes") && o.has("hat") ? o.get("takes").getAsString() : null;
			hearts = numbers(o, "hearts", 5);
			partner = o.has("partner") && o.get("partner").getAsString().matches(ID) ? o.get("partner").getAsString() : null;
			if (fps <= 0 || frames <= 0) {
				throw new IllegalArgumentException("broken emote " + id);
			}
			data = track(o, "data", PARTS);
			hat = takes == null ? null : track(o, "hat", 1);
			feel = o.has("feel") ? feelings(o) : null;
		}

		private static float[] numbers(JsonObject o, String key, int count) {
			if (!o.has(key) || o.getAsJsonArray(key).size() != count) {
				return null;
			}
			float[] out = new float[count];
			for (int i = 0; i < count; i++) {
				out[i] = o.getAsJsonArray(key).get(i).getAsFloat();
			}
			return out;
		}

		private float[] feelings(JsonObject o) {
			ByteBuffer raw = ByteBuffer.wrap(Base64.getDecoder().decode(o.get("feel").getAsString())).order(ByteOrder.LITTLE_ENDIAN);
			float[] out = new float[raw.remaining() / 2];
			if (out.length == 0 || out.length % frames != 0) {
				throw new IllegalArgumentException("broken emote " + id);
			}
			for (int i = 0; i < out.length; i++) {
				out[i] = raw.getShort() / 4096f;
			}
			return out;
		}

		/** How the animal in this emote feels `ms` after the start (see Pet.feel and CustomModels.feel), or null. */
		public float[] feel(long ms) {
			if (feel == null) {
				return null;
			}
			int each = feel.length / frames;
			float at = Math.max(0f, Math.min(frames - 1f, ms * fps / 1000f));
			int a = (int) at;
			int b = Math.min(frames - 1, a + 1);
			float[] out = new float[each];
			for (int i = 0; i < each; i++) {
				out[i] = feel[a * each + i] + (feel[b * each + i] - feel[a * each + i]) * (at - a);
			}
			return out;
		}

		private float[] track(JsonObject o, String key, int parts) {
			ByteBuffer raw = ByteBuffer.wrap(Base64.getDecoder().decode(o.get(key).getAsString())).order(ByteOrder.LITTLE_ENDIAN);
			if (raw.remaining() != frames * parts * 14) {
				throw new IllegalArgumentException("broken emote " + id);
			}
			float[] out = new float[frames * parts * 7];
			for (int i = 0; i < out.length; i++) {
				out[i] = raw.getShort() / (i % 7 < 3 ? 256f : 32767f);
			}
			return out;
		}

		/** Where something worn is `ms` after the start: on the head or the body, or in the hands if this is what they take. */
		public void sampleWorn(long ms, String item, boolean head, float[] out) {
			if (takes(item)) {
				sample(hat, 1, ms, 0, out);
			} else {
				sample(ms, head ? 0 : 1, out);
			}
		}

		/** Whether this player wears what it needs. */
		public boolean possible(String name) {
			if (needs == null) {
				return true;
			}
			return needs.equals(CapeStore.wornBy(name, "extra")) || needs.equals(CapeStore.wornBy(name, "hat"));
		}

		/** Its name among the favorites; emotes with the same group are one. */
		String favorite() {
			return "emote:" + (group != null ? group : id);
		}

		/** Seconds one round of it takes. */
		double round() {
			return (frames - Math.max(0, loop)) / (double) fps;
		}

		public long length() {
			return frames * 1000L / fps;
		}

		/** Where part `part` is `ms` after the start: writes x y z qx qy qz qw into out. */
		public void sample(long ms, int part, float[] out) {
			sample(data, PARTS, ms, part, out);
		}

		/** Part `part` exactly as it was recorded in this frame. */
		void sampleFrame(int frame, int part, float[] out) {
			System.arraycopy(data, (frame * PARTS + part) * 7, out, 0, 7);
		}

		/** Whether this worn thing is what the player takes in the hands here. */
		public boolean takes(String item) {
			return hat != null && (takes.equals(item) || takes.equals("pet") && CustomModels.isPet(item));
		}

		private void sample(float[] data, int parts, long ms, int part, float[] out) {
			double f = ms * fps / 1000.0;
			if (loop >= 0 && f >= frames) {
				f = loop + (f - loop) % (frames - loop);
			}
			f = Math.min(f, frames - 1);
			int a = (int) f;
			int b = Math.min(a + 1, frames - 1);
			float k = (float) (f - a);
			int pa = (a * parts + part) * 7;
			int pb = (b * parts + part) * 7;
			float dot = 0;
			for (int i = 3; i < 7; i++) {
				dot += data[pa + i] * data[pb + i];
			}
			float sign = dot < 0 ? -1 : 1;
			float len = 0;
			for (int i = 0; i < 7; i++) {
				out[i] = data[pa + i] + (data[pb + i] * (i < 3 ? 1 : sign) - data[pa + i]) * k;
				if (i >= 3) {
					len += out[i] * out[i];
				}
			}
			len = (float) Math.sqrt(len);
			for (int i = 3; i < 7; i++) {
				out[i] /= len;
			}
		}
	}

	public static final int PARTS = 10;

	/** Who is dancing: what, since when (this computer's clock) and, in a dance for two, whose dance was joined (lower case, or null). */
	private record Dance(String id, long since, String with) {}

	/** From one dancer of a pair to the other, in blocks. */
	private static final double APART = 22.2 * 0.9375 / 16;

	private static final Map<String, Dance> DANCING = new ConcurrentHashMap<>();
	private static final Map<String, Emote> EMOTES = new ConcurrentHashMap<>();
	private static volatile List<String> order = List.of();
	private static final Map<String, Object[]> SOUNDS = new HashMap<>(); // name -> {Song, Dance}; only the sound thread touches it
	private static final ExecutorService NET = Executors.newSingleThreadExecutor(r -> daemon(r, "roolclient-emotes"));
	private static final ExecutorService SOUND = Executors.newSingleThreadExecutor(r -> daemon(r, "roolclient-emote-sound"));
	private static final Set<String> HINTED = new java.util.HashSet<>();
	private static volatile boolean loading;
	private static volatile boolean polling;
	private static int ticks;
	private static long nextLoad;
	private static CameraType cameraBefore;
	// whose dance the player was last told of, and until when to go on telling
	private static String toldOf = "";
	private static long toldSince;
	private static long toldUntil;

	private EmoteStore() {}

	private static Thread daemon(Runnable r, String name) {
		Thread t = new Thread(r, name);
		t.setDaemon(true);
		return t;
	}

	public static boolean enabled() {
		return HTTP != null;
	}

	/** The dances that have a song. */
	public static List<Emote> withMusic() {
		List<Emote> out = new ArrayList<>();
		for (String id : order) {
			Emote e = EMOTES.get(id);
			if (e != null && e.music != null) {
				out.add(e);
			}
		}
		return out;
	}

	/** What the menu offers. */
	public static List<Emote> emotes() {
		List<Emote> out = new ArrayList<>();
		for (String id : order) {
			Emote e = EMOTES.get(id);
			if (e == null) {
				continue;
			}
			int same = -1;
			for (int i = 0; e.group != null && i < out.size(); i++) {
				if (e.group.equals(out.get(i).group)) {
					same = i;
				}
			}
			if (same < 0) {
				out.add(e);
			} else if (e.possible(me()) && !out.get(same).possible(me())) {
				out.set(same, e);
			}
		}
		return out;
	}

	/** The dance this player is doing, or null. A dance is danced once, from start to end, unless it loops. */
	public static Emote emoteOf(String name) {
		if (name == null) {
			return null;
		}
		Dance d = DANCING.get(name.toLowerCase(Locale.ROOT));
		Emote e = d == null ? null : EMOTES.get(d.id());
		return e != null && (e.loop >= 0 || System.currentTimeMillis() - d.since() < e.length()) ? e : null;
	}

	/** Whether the player at this computer is dancing right now. */
	public static boolean dancingMyself() {
		return HTTP != null && !DANCING.isEmpty() && emoteOf(me()) != null;
	}

	public static long elapsed(String name) {
		Dance d = DANCING.get(name.toLowerCase(Locale.ROOT));
		return d == null ? 0 : Math.max(0, System.currentTimeMillis() - d.since());
	}

	private static String me() {
		return Minecraft.getInstance().getUser().getName();
	}

	public static void play(String id) {
		if (!EMOTES.containsKey(id) || !EMOTES.get(id).possible(me())) {
			return;
		}
		start(id, System.currentTimeMillis(), null);
	}

	/** leader: whose dance this follows, or null. */
	private static void start(String id, long since, String leader) {
		Minecraft mc = Minecraft.getInstance();
		PlayStats.used(EMOTES.get(id).name);
		DANCING.put(me().toLowerCase(Locale.ROOT), new Dance(id, since, null));
		Songs.want(EMOTES.get(id));
		if (mc.player != null && EMOTES.get(id).music != null && Songs.of(EMOTES.get(id)) == null && HINTED.add(id)) {
			mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("No song for this dance yet. Add it in the emote menu, Songs"));
		}
		if (mc.player != null) {
			mc.player.setYBodyRot(mc.player.getYHeadRot()); // the body faces where the head does, so the front camera sees the dance from the front
		}
		frontCamera(mc);
		tell(id, leader);
	}

	private static void frontCamera(Minecraft mc) {
		if (mc.options.getCameraType().isFirstPerson()) {
			cameraBefore = mc.options.getCameraType();
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
		}
	}

	/** Whoever waits for a second dancer close by, or null. */
	private static AbstractClientPlayer waiting(Minecraft mc) {
		if (mc.player == null || mc.level == null || DANCING.isEmpty() || dancingMyself()) {
			return null;
		}
		AbstractClientPlayer best = null;
		double near = 3 * 3;
		for (AbstractClientPlayer p : mc.level.players()) {
			String n = p.getGameProfile().name().toLowerCase(Locale.ROOT);
			if (p == mc.player || p.isInvisible() || !free(n)) {
				continue;
			}
			double[] spot = spot(p);
			double d = mc.player.distanceToSqr(spot[0], spot[1], spot[2]);
			if (d < near) {
				near = d;
				best = p;
			}
		}
		return best;
	}

	/** Whether this player (lower case) does a dance for two that nobody has joined yet. */
	private static boolean free(String name) {
		Emote e = emoteOf(name);
		if (e == null || e.partner == null || !EMOTES.containsKey(e.partner)) {
			return false;
		}
		for (Dance d : DANCING.values()) {
			if (name.equals(d.with())) {
				return false;
			}
		}
		return true;
	}

	/** Where the second dancer stands: at the first one's left hand. */
	private static double[] spot(AbstractClientPlayer host) {
		double yaw = Math.toRadians(host.yBodyRot);
		return new double[] {host.getX() + APART * Math.cos(yaw), host.getY(), host.getZ() + APART * Math.sin(yaw)};
	}

	/** Joins the dance for two of somebody waiting close by. False: there is nobody, so the key opens the wheel. */
	public static boolean join(Minecraft mc) {
		AbstractClientPlayer host = waiting(mc);
		if (host == null) {
			return false;
		}
		LocalPlayer me = mc.player;
		double[] at = spot(host);
		if (!me.onGround() || !mc.level.noCollision(me, me.getBoundingBox().move(at[0] - me.getX(), at[1] + 0.01 - me.getY(), at[2] - me.getZ()))) {
			me.sendOverlayMessage(net.minecraft.network.chat.Component.literal("There is no room to dance here"));
			return true;
		}
		String name = host.getGameProfile().name();
		Dance d = DANCING.get(name.toLowerCase(Locale.ROOT));
		Emote e = EMOTES.get(d.id());
		me.setDeltaMovement(0, me.getDeltaMovement().y, 0);
		me.setPos(at[0], at[1], at[2]);
		me.setYRot(host.yBodyRot);
		me.setXRot(0f);
		me.setYHeadRot(host.yBodyRot);
		me.setYBodyRot(host.yBodyRot);
		DANCING.put(me().toLowerCase(Locale.ROOT), new Dance(e.partner, d.since(), name.toLowerCase(Locale.ROOT)));
		me.sendOverlayMessage(net.minecraft.network.chat.Component.empty()); // the invitation has been taken
		PlayStats.used(e.name);
		frontCamera(mc);
		tell(e.partner, name);
		return true;
	}

	/** Whoever dances close by something this player could dance as well, or null. */
	private static AbstractClientPlayer dancer(Minecraft mc) {
		if (mc.player == null || mc.level == null || DANCING.isEmpty() || dancingMyself()) {
			return null;
		}
		AbstractClientPlayer best = null;
		double near = 10 * 10;
		for (AbstractClientPlayer p : mc.level.players()) {
			Emote e = p == mc.player || p.isInvisible() ? null : emoteOf(p.getGameProfile().name());
			if (e == null || e.partner != null || !order.contains(e.id) || !e.possible(me())) {
				continue;
			}
			double d = mc.player.distanceToSqr(p);
			if (d < near) {
				near = d;
				best = p;
			}
		}
		return best;
	}

	/** The name of whoever could be danced along with, or null. */
	static String leader(Minecraft mc) {
		AbstractClientPlayer p = dancer(mc);
		return p == null ? null : p.getGameProfile().name();
	}

	/** Dances what somebody close by dances, in time with them. False: nobody does. */
	static boolean along(Minecraft mc) {
		AbstractClientPlayer p = dancer(mc);
		if (p == null) {
			return false;
		}
		String name = p.getGameProfile().name();
		Dance d = DANCING.get(name.toLowerCase(Locale.ROOT));
		start(d.id(), d.since(), name);
		return true;
	}

	/** Every tick: two dancing together face the same way; alone one leaves; and who may join is told so. */
	private static void pairs(Minecraft mc, String mine) {
		Dance own = DANCING.get(mine);
		if (own != null && own.with() != null) {
			Dance host = DANCING.get(own.with());
			if (host == null || Math.abs(host.since() - own.since()) > 1500) {
				stop();
			}
		}
		for (AbstractClientPlayer p : mc.level.players()) {
			String n = p.getGameProfile().name().toLowerCase(Locale.ROOT);
			Dance d = DANCING.get(n);
			if (d == null) {
				continue;
			}
			if (d.with() != null) {
				for (AbstractClientPlayer h : mc.level.players()) {
					if (h.getGameProfile().name().equalsIgnoreCase(d.with())) {
						p.setYBodyRot(h.yBodyRot);
					}
				}
			} else if (ticks % 6 == 0 && !mc.isPaused() && !p.isInvisible() && free(n)) {
				double[] at = spot(p); // a ring on the ground: here is room for one more
				double turn = ticks / 6 * 0.9;
				for (int i = 0; i < 2; i++) {
					double a = turn + Math.PI * i;
					p.level().addParticle(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, at[0] + 0.45 * Math.cos(a), at[1] + 0.1, at[2] + 0.45 * Math.sin(a), 0, 0, 0);
				}
			}
		}
		if (ticks % 10 == 0 && Compat.screen(mc) == null) {
			AbstractClientPlayer host = waiting(mc);
			AbstractClientPlayer leader = host == null ? dancer(mc) : null;
			if (leader != null) { // said for a few seconds when a dance begins, not all through it
				Dance d = DANCING.get(leader.getGameProfile().name().toLowerCase(Locale.ROOT));
				if (d != null && (!leader.getGameProfile().name().equals(toldOf) || Math.abs(d.since() - toldSince) > 1500)) {
					toldOf = leader.getGameProfile().name();
					toldSince = d.since();
					toldUntil = System.currentTimeMillis() + 5000;
				}
				if (System.currentTimeMillis() < toldUntil) {
					mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("Press " + RoolClient.emoteKey.getTranslatedKeyMessage().getString() + " twice to dance along with " + toldOf));
				}
			}
			if (host != null) {
				mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("Press " + RoolClient.emoteKey.getTranslatedKeyMessage().getString() + " to dance with " + host.getGameProfile().name()));
			}
		}
	}

	public static void stop() {
		if (DANCING.remove(me().toLowerCase(Locale.ROOT)) == null) {
			return;
		}
		restoreCamera();
		tell(null, null);
	}

	private static void restoreCamera() {
		if (cameraBefore != null) {
			Minecraft.getInstance().options.setCameraType(cameraBefore);
			cameraBefore = null;
		}
	}

	private static void tell(String id, String with) {
		if (HTTP == null) {
			return;
		}
		String name = me();
		NET.execute(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("name", name);
				if (id == null) {
					body.add("id", JsonNull.INSTANCE);
				} else {
					body.addProperty("id", id);
				}
				if (with != null) {
					body.addProperty("with", with);
				}
				var answer = HTTP.send(CapeStore.signed(HttpRequest.newBuilder(URI.create(SERVER + "/v1/dance"))).timeout(Duration.ofSeconds(8))
					.header("Content-Type", "application/json").PUT(HttpRequest.BodyPublishers.ofString(GSON.toJson(body))).build(),
					HttpResponse.BodyHandlers.discarding());
				if (with != null && answer.statusCode() != 200) {
					if (order.contains(id)) {
						tell(id, null); // the one followed has just stopped: go on alone
					} else {
						Minecraft.getInstance().execute(EmoteStore::stop); // somebody else was quicker
					}
				}
			} catch (Exception e) {
				RoolClient.LOGGER.debug("Could not tell the server about the dance: {}", e.toString());
			}
		});
	}

	private static byte[] get(String path) throws Exception {
		return get(path, 15);
	}

	private static byte[] get(String path, int seconds) throws Exception {
		HttpResponse<byte[]> res = HTTP.send(HttpRequest.newBuilder(URI.create(SERVER + path)).timeout(Duration.ofSeconds(seconds)).GET().build(),
			HttpResponse.BodyHandlers.ofByteArray());
		if (res.statusCode() != 200) {
			throw new IllegalStateException("server answered " + res.statusCode() + " for " + path);
		}
		return res.body();
	}

	private static void load() {
		try {
			List<String> ids = new ArrayList<>();
			for (JsonElement el : GSON.fromJson(new String(get("/v1/emotes"), java.nio.charset.StandardCharsets.UTF_8), JsonArray.class)) {
				JsonObject o = el.getAsJsonObject();
				String id = o.get("id").getAsString();
				if (!id.matches(ID)) {
					continue;
				}
				if (!EMOTES.containsKey(id)) {
					Emote e = new Emote(id, GSON.fromJson(new String(get("/v1/emote/" + id + ".json"), java.nio.charset.StandardCharsets.UTF_8), JsonObject.class));
					if (e.partner != null && !EMOTES.containsKey(e.partner)) {
						EMOTES.put(e.partner, new Emote(e.partner, GSON.fromJson(new String(get("/v1/emote/" + e.partner + ".json"), java.nio.charset.StandardCharsets.UTF_8), JsonObject.class)));
					}
					EMOTES.put(id, e);
				}
				ids.add(id);
			}
			order = ids;
			RoolClient.LOGGER.info("Rool emotes: {}", ids);
		} catch (Exception e) {
			RoolClient.LOGGER.debug("Could not load the emotes: {}", e.toString());
		} finally {
			loading = false;
		}
	}

	private static void poll(Set<String> others) {
		try {
			JsonObject obj = GSON.fromJson(new String(get("/v1/dancing?names=" + String.join(",", others)), java.nio.charset.StandardCharsets.UTF_8), JsonObject.class);
			Set<String> found = new TreeSet<>();
			long now = System.currentTimeMillis();
			for (String key : obj.keySet()) {
				JsonObject d = obj.getAsJsonObject(key);
				String name = key.toLowerCase(Locale.ROOT);
				String id = d.get("id").getAsString();
				long since = now - d.get("ms").getAsLong();
				String with = d.has("with") ? d.get("with").getAsString().toLowerCase(Locale.ROOT) : null;
				found.add(name);
				Dance had = DANCING.get(name);
				// the same dance keeps its start, so it does not stutter with every answer
				if (had == null || !had.id().equals(id) || !java.util.Objects.equals(had.with(), with) || Math.abs(had.since() - since) > 700) {
					DANCING.put(name, new Dance(id, since, with));
				}
			}
			for (String n : others) {
				if (!found.contains(n.toLowerCase(Locale.ROOT))) {
					DANCING.remove(n.toLowerCase(Locale.ROOT));
				}
			}
		} catch (Exception e) {
			RoolClient.LOGGER.debug("Emote lookup failed: {}", e.toString());
		} finally {
			polling = false;
		}
	}

	/** Every client tick. */
	public static void tick(Minecraft mc) {
		if (HTTP == null) {
			return;
		}
		ticks++;
		long now = System.currentTimeMillis();
		if (!loading && now >= nextLoad) {
			loading = true;
			nextLoad = now + (EMOTES.isEmpty() ? 20_000 : 300_000);
			NET.execute(EmoteStore::load);
		}
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null) {
			if (!DANCING.isEmpty()) {
				stop();
				DANCING.clear();
				sound(Map.of(), Map.of());
			}
			return;
		}
		String mine = me().toLowerCase(Locale.ROOT);
		if (DANCING.containsKey(mine) && emoteOf(mine) == null) {
			stop(); // danced to the end
		}
		// walking, jumping, sneaking, hitting or being hit ends the dance
		var o = mc.options;
		if (DANCING.containsKey(mine) && (o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown()
			|| o.keyJump.isDown() || o.keyShift.isDown() || o.keyAttack.isDown() || player.hurtTime > 0 || player.isPassenger() || player.isFallFlying())) {
			stop();
		}
		pairs(mc, mine);
		if (ticks % 20 == 0 && !polling && mc.getConnection() != null) {
			Set<String> others = new TreeSet<>();
			for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
				String n = info.getProfile().name();
				if (!n.equalsIgnoreCase(mine) && n.matches("[A-Za-z0-9_]{3,16}") && others.size() < 60) {
					others.add(n);
				}
			}
			if (!others.isEmpty()) {
				polling = true;
				NET.execute(() -> poll(others));
			}
		}
		if (ticks % 9 == 0 && !mc.isPaused()) {
			for (AbstractClientPlayer p : mc.level.players()) {
				String n = p.getGameProfile().name();
				Emote e = emoteOf(n);
				if (e != null && e.hearts != null && !p.isInvisible()) {
					hearts(p, e, elapsed(n) / 1000f);
				}
			}
		}
		if (ticks % 4 == 0) {
			// how loud each dancer is from here
			Map<String, Float> volume = new HashMap<>();
			Map<String, Dance> dancing = new HashMap<>();
			float master = mc.isPaused() ? 0f : o.getSoundSourceVolume(SoundSource.MASTER) * Songs.volume();
			for (AbstractClientPlayer p : mc.level.players()) {
				String n = p.getGameProfile().name().toLowerCase(Locale.ROOT);
				Dance d = DANCING.get(n);
				if (d != null && emoteOf(n) != null) {
					float v = master * Math.max(0f, 1f - p.distanceTo(player) / HEAR);
					if (v > 0.01f) {
						volume.put(n, v);
						dancing.put(n, d);
					}
				}
			}
			// two dancing together have one song, not two
			dancing.entrySet().removeIf(e -> e.getValue().with() != null && volume.containsKey(e.getValue().with()));
			onceEach(dancing, volume, mine.toLowerCase(Locale.ROOT));
			sound(dancing, volume);
		}
	}

	/** Several dancing the same in time with each other have one song, as loud as the nearest of them. */
	private static void onceEach(Map<String, Dance> dancing, Map<String, Float> volume, String mine) {
		List<String> names = new ArrayList<>(new TreeSet<>(dancing.keySet()));
		if (names.remove(mine)) {
			names.add(0, mine);
		}
		for (int i = 0; i < names.size(); i++) {
			Dance d = dancing.get(names.get(i));
			for (int k = 0; d != null && k < i; k++) {
				Dance had = dancing.get(names.get(k));
				if (had != null && had.id().equals(d.id()) && Math.abs(had.since() - d.since()) < 700) {
					volume.merge(names.get(k), volume.get(names.get(i)), Math::max);
					dancing.remove(names.get(i));
					break;
				}
			}
		}
	}

	/** One heart over whoever is being stroked. */
	private static void hearts(AbstractClientPlayer p, Emote e, float t) {
		if (t < e.hearts[0] || t > e.hearts[1]) {
			return;
		}
		double yaw = Math.toRadians(p.yBodyRot);
		double scale = 0.9375 / 16;
		double x = (e.hearts[2] + Math.random() * 5 - 2.5) * scale;
		double z = (e.hearts[4] + Math.random() * 3 - 1.5) * scale;
		p.level().addParticle(net.minecraft.core.particles.ParticleTypes.HEART, p.getX() + x * Math.cos(yaw) + z * Math.sin(yaw),
			p.getY() + (24 - e.hearts[3]) * scale, p.getZ() + x * Math.sin(yaw) - z * Math.cos(yaw), 0, 0, 0);
	}

	private static void sound(Map<String, Dance> dancing, Map<String, Float> volume) {
		SOUND.execute(() -> {
			SOUNDS.entrySet().removeIf(e -> {
				if (e.getValue()[1].equals(dancing.get(e.getKey()))) {
					return false;
				}
				try {
					((AutoCloseable) e.getValue()[0]).close();
				} catch (Exception ex) {
					RoolClient.LOGGER.debug("Emote sound failed: {}", ex.toString());
				}
				return true;
			});
			for (var e : dancing.entrySet()) {
				Emote emote = EMOTES.get(e.getValue().id());
				if (emote != null && e.getValue().with() != null && EMOTES.get(e.getValue().id()).music == null) {
					for (Emote whole : EMOTES.values()) { // the first dancer is out of sight, the song is theirs
						emote = emote.id.equals(whole.partner) ? whole : emote;
					}
				}
				if (emote == null || emote.music == null) {
					continue;
				}
				try {
					Object[] playing = SOUNDS.get(e.getKey());
					if (playing != null) {
						((Song) playing[0]).volume(volume.get(e.getKey()));
					} else {
						Song song = Songs.play(emote, e.getValue().since(), volume.get(e.getKey())); // comes in where the dance is by then
						if (song != null) {
							SOUNDS.put(e.getKey(), new Object[] {song, e.getValue()});
						}
					}
				} catch (Exception ex) {
					RoolClient.LOGGER.debug("Emote sound failed: {}", ex.toString());
				}
			}
		});
	}
}
