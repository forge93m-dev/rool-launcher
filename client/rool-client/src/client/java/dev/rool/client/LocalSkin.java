package dev.rool.client;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The skin the player chose in the game's Wardrobe. It replaces the local player's skin everywhere (the title
 * screen preview, the game world, the player list) without touching any game file. Skins come from the launcher's
 * skin folder, the launcher's built-in skins and the "rool-skins" folder in the game directory.
 */
public final class LocalSkin {
	/** One skin the player can pick. */
	public record Entry(String name, Path file) {}

	private static final Path SETTINGS = FabricLoader.getInstance().getConfigDir().resolve("roolskin.json");
	private static final Gson GSON = new Gson();

	private static String chosen; // absolute path, or null for the game's own skin
	private static String arms = "auto"; // auto, classic or slim
	private static boolean loaded;
	/** The skin the launcher had picked the last time this class looked, so a new pick in the launcher is noticed. */
	private static String seenLauncherSkin;
	private static ClientAsset.ResourceTexture texture;
	private static boolean slim;
	private static int counter;
	private static final Map<String, ClientAsset.ResourceTexture> THUMBS = new HashMap<>();

	private LocalSkin() {}

	/* ------------------------------------------------------------- the folders */

	/** The launcher keeps its data in ~/.rool-launcher; it is only used when it exists. */
	private static Path launcherDir() {
		return Path.of(System.getProperty("user.home"), ".rool-launcher");
	}

	public static Path ownFolder() {
		Path dir = FabricLoader.getInstance().getGameDir().resolve("rool-skins");
		try {
			Files.createDirectories(dir);
		} catch (IOException e) {
			RoolClient.LOGGER.debug("Could not create the skin folder: {}", e.toString());
		}
		return dir;
	}

	/** Opens the skin folder in the system's file browser. */
	public static void openFolder() {
		String path = ownFolder().toString();
		String os = System.getProperty("os.name", "").toLowerCase();
		try {
			new ProcessBuilder(os.contains("win") ? "explorer" : os.contains("mac") ? "open" : "xdg-open", path).start();
		} catch (IOException e) {
			RoolClient.LOGGER.warn("Could not open the skin folder: {}", e.toString());
		}
	}

	/** Every skin file that can be picked, the player's own first. */
	public static List<Entry> list() {
		List<Entry> out = new ArrayList<>();
		try (Stream<Path> s = Files.list(ownFolder())) {
			s.filter(p -> p.toString().toLowerCase().endsWith(".png")).sorted().forEach(p -> out.add(new Entry(nice(p.getFileName().toString()), p)));
		} catch (IOException e) {
			RoolClient.LOGGER.debug("Could not list skins: {}", e.toString());
		}
		// the skins saved in the launcher, with the names given there
		Path skins = launcherDir().resolve("skins");
		Map<String, String> names = new HashMap<>();
		try {
			JsonObject cfg = GSON.fromJson(Files.readString(launcherDir().resolve("config.json"), StandardCharsets.UTF_8), JsonObject.class);
			JsonArray arr = cfg.getAsJsonArray("skins");
			if (arr != null) {
				for (JsonElement e : arr) {
					JsonObject o = e.getAsJsonObject();
					names.put(o.get("id").getAsString() + ".png", o.get("name").getAsString());
				}
			}
		} catch (Exception e) {
			// no launcher data: only the other folders are listed
		}
		if (Files.isDirectory(skins)) {
			try (Stream<Path> s = Files.list(skins)) {
				s.filter(p -> p.toString().toLowerCase().endsWith(".png")).sorted().forEach(p -> out.add(new Entry(names.getOrDefault(p.getFileName().toString(), nice(p.getFileName().toString())), p)));
			} catch (IOException e) {
				RoolClient.LOGGER.debug("Could not list the launcher skins: {}", e.toString());
			}
		}
		return out;
	}

	private static String nice(String file) {
		String base = file.replaceAll("(?i)\\.png$", "");
		String variant = base.startsWith("slim-") ? " (slim)" : "";
		String n = base.replaceFirst("^(slim|wide)-", "").replace('_', ' ').replace('-', ' ');
		return n.isEmpty() ? file : Character.toUpperCase(n.charAt(0)) + n.substring(1) + variant;
	}

	/* ------------------------------------------------------------------ choice */

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		try {
			if (Files.exists(SETTINGS)) {
				JsonObject o = GSON.fromJson(Files.readString(SETTINGS, StandardCharsets.UTF_8), JsonObject.class);
				if (o.has("file") && !o.get("file").isJsonNull() && Files.exists(Path.of(o.get("file").getAsString()))) {
					chosen = o.get("file").getAsString();
				}
				if (o.has("arms")) {
					arms = o.get("arms").getAsString();
				}
				if (o.has("launcher") && !o.get("launcher").isJsonNull()) {
					seenLauncherSkin = o.get("launcher").getAsString();
				}
			}
			adoptLauncherChoice();
		} catch (Exception e) {
			RoolClient.LOGGER.debug("Could not read the skin settings: {}", e.toString());
		}
		if (chosen != null) {
			apply();
		}
	}

	/** The id of the skin picked in the launcher ("" for none) and its arm setting, read from the launcher's settings. */
	private static String[] launcherChoice() {
		try {
			JsonObject cfg = GSON.fromJson(Files.readString(launcherDir().resolve("config.json"), StandardCharsets.UTF_8), JsonObject.class);
			String id = cfg.has("activeSkin") ? cfg.get("activeSkin").getAsString() : "";
			String arm = cfg.has("armModel") ? cfg.get("armModel").getAsString() : "auto";
			return new String[] {id, arm};
		} catch (Exception e) {
			return null; // no launcher data
		}
	}

	/**
	 * A skin picked in the launcher is worn in the game without picking it again. This only happens when the launcher's
	 * choice changed since the last time; a choice made in the Wardrobe stays until the launcher's changes.
	 */
	private static void adoptLauncherChoice() {
		String[] now = launcherChoice();
		if (now == null || now[0].equals(seenLauncherSkin)) {
			return;
		}
		if (seenLauncherSkin == null && now[0].isEmpty()) {
			seenLauncherSkin = ""; // the launcher has no pick: keep what was chosen in the game
			save();
			return;
		}
		seenLauncherSkin = now[0];
		if (now[0].isEmpty()) {
			chosen = null;
		} else {
			Path file = launcherDir().resolve("skins").resolve(now[0] + ".png");
			if (Files.exists(file)) {
				chosen = file.toAbsolutePath().toString();
				arms = switch (now[1]) {
					case "wide" -> "classic";
					case "slim" -> "slim";
					default -> "auto";
				};
			}
		}
		save();
	}

	private static void save() {
		try {
			JsonObject o = new JsonObject();
			o.addProperty("file", chosen);
			o.addProperty("arms", arms);
			o.addProperty("launcher", seenLauncherSkin);
			Files.writeString(SETTINGS, GSON.toJson(o), StandardCharsets.UTF_8);
		} catch (IOException e) {
			RoolClient.LOGGER.warn("Could not save the skin choice: {}", e.toString());
		}
	}

	public static boolean active() {
		load();
		return texture != null;
	}

	public static String chosenFile() {
		load();
		return chosen;
	}

	public static String arms() {
		load();
		return arms;
	}

	public static void setArms(String value) {
		load();
		arms = value;
		save();
		if (chosen != null) {
			apply();
		}
	}

	/** True for a skin file from the launcher's built-in set. */
	public static boolean isBuiltIn(String file) {
		return file != null && file.replace('\\', '/').contains("/default-skins/");
	}

	/** Picks one of the game's plain classic (wide-armed) skins at random, from the launcher's built-in set. Returns its name, or null. */
	public static String chooseRandomClassic() {
		Path defaults = launcherDir().resolve("default-skins");
		List<Path> options = new ArrayList<>();
		if (Files.isDirectory(defaults)) {
			try (Stream<Path> s = Files.list(defaults)) {
				s.filter(p -> p.toString().toLowerCase().endsWith(".png") && !p.getFileName().toString().startsWith("slim-")).forEach(options::add);
			} catch (IOException e) {
				RoolClient.LOGGER.debug("Could not list the default skins: {}", e.toString());
			}
		}
		if (options.isEmpty()) {
			return null;
		}
		Path pick = options.get(new java.util.Random().nextInt(options.size()));
		load();
		arms = "classic";
		return choose(pick) ? nice(pick.getFileName().toString()) : null;
	}

	/** Picks a skin file (null returns to the game's own skin). */
	public static boolean choose(Path file) {
		load();
		chosen = file == null ? null : file.toAbsolutePath().toString();
		if (chosen == null) {
			texture = null;
			save();
			return true;
		}
		boolean ok = apply();
		if (!ok) {
			chosen = null;
			texture = null;
		}
		save();
		return ok;
	}

	/** Copies a dropped PNG into the player's own skin folder and picks it. */
	public static boolean add(Path source) {
		try {
			Path target = ownFolder().resolve(source.getFileName().toString());
			Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
			return choose(target);
		} catch (IOException e) {
			RoolClient.LOGGER.warn("Could not add the skin: {}", e.toString());
			return false;
		}
	}

	/** Loads the chosen file as a texture. A skin that is not 64x64 is refused (old 64x32 skins are not supported). */
	private static boolean apply() {
		try (java.io.InputStream in = Files.newInputStream(Path.of(chosen))) {
			NativeImage image = NativeImage.read(in);
			if (image.getWidth() != 64 || image.getHeight() != 64) {
				image.close();
				RoolClient.LOGGER.warn("A skin must be 64x64 pixels: {}", chosen);
				return false;
			}
			slim = switch (arms) {
				case "slim" -> true;
				case "classic" -> false;
				default -> (image.getPixel(50, 16) >>> 24) == 0; // slim arms leave this column empty
			};
			Identifier id = Identifier.fromNamespaceAndPath("roolclient", "localskin/" + (counter++));
			Minecraft mc = Minecraft.getInstance();
			NativeImage img = image;
			Compat.texture(id, () -> "roolclient local skin", img, false);
			texture = new ClientAsset.ResourceTexture(id, id);
			return true;
		} catch (Exception e) {
			RoolClient.LOGGER.warn("Could not load the skin {}: {}", chosen, e.toString());
			return false;
		}
	}

	/** The skin to show for the local player: the chosen one on top of the game's own skin pieces (cape, elytra). */
	public static PlayerSkin skin(PlayerSkin base) {
		load();
		if (texture == null) {
			return base;
		}
		return new PlayerSkin(texture, base.cape(), base.elytra(), slim ? PlayerModelType.SLIM : PlayerModelType.WIDE, true);
	}

	/** The game's own skin for this player, or the chosen one. Used by the preview. */
	public static PlayerSkin current() {
		var user = Minecraft.getInstance().getUser();
		return skin(DefaultPlayerSkin.get(user.getProfileId()));
	}

	/** The picture of the player's own skin: the chosen file, or one of the game's own skins. Null when it cannot be read. */
	static CapeStore.Pixels pixels(Identifier id) {
		boolean own = texture != null && texture.texturePath().equals(id);
		try (java.io.InputStream in = own ? Files.newInputStream(Path.of(chosen)) : Minecraft.getInstance().getResourceManager().open(id);
			NativeImage image = NativeImage.read(in)) {
			return image.getWidth() == 64 && image.getHeight() == 64 ? CapeStore.Pixels.of(image) : null;
		} catch (Exception e) {
			RoolClient.LOGGER.debug("Could not read the skin {}: {}", id, e.toString());
			return null;
		}
	}

	/** A small texture of a skin file for the picker. Loaded once. */
	public static ClientAsset.ResourceTexture thumb(Entry e) {
		String key = e.file().toAbsolutePath().toString();
		if (THUMBS.containsKey(key)) {
			return THUMBS.get(key);
		}
		ClientAsset.ResourceTexture t = null;
		try (java.io.InputStream in = Files.newInputStream(e.file())) {
			NativeImage image = NativeImage.read(in);
			if (image.getWidth() == 64 && image.getHeight() == 64) {
				Identifier id = Identifier.fromNamespaceAndPath("roolclient", "skinthumb/" + THUMBS.size());
				NativeImage img = image;
				Compat.texture(id, () -> "roolclient skin thumbnail", img, false);
				t = new ClientAsset.ResourceTexture(id, id);
			} else {
				image.close();
			}
		} catch (Exception ex) {
			RoolClient.LOGGER.debug("Could not read {}: {}", e.file(), ex.toString());
		}
		THUMBS.put(key, t);
		return t;
	}
}
