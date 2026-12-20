package dev.rool.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The real logo of an installed mod: the icon file its jar declares in fabric.mod.json. The jar is opened and the
 * picture decoded on a background thread, and only the upload happens on the game's thread, a couple per frame,
 * so scrolling through a list of hundreds of mods never stalls to read files.
 */
public final class ModIcons {
	private record Icon(Identifier texture, int width, int height) {}

	private record Loaded(String id, NativeImage image) {}

	/** An empty value means there is no icon (or it is not ready yet). */
	private static final Map<String, Optional<Icon>> CACHE = new HashMap<>();
	private static final java.util.Set<String> REQUESTED = new java.util.HashSet<>();
	private static final ConcurrentLinkedQueue<Loaded> READY = new ConcurrentLinkedQueue<>();
	private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "rool-mod-icons");
		t.setDaemon(true);
		return t;
	});

	private ModIcons() {}

	private static void request(String modId) {
		if (!REQUESTED.add(modId)) {
			return;
		}
		WORKER.execute(() -> {
			try {
				var container = FabricLoader.getInstance().getModContainer(modId);
				if (container.isEmpty()) {
					return;
				}
				Optional<String> declared = container.get().getMetadata().getIconPath(64);
				if (declared.isEmpty()) {
					return;
				}
				Optional<java.nio.file.Path> path = container.get().findPath(declared.get());
				if (path.isEmpty()) {
					return;
				}
				NativeImage image = NativeImage.read(Files.readAllBytes(path.get()));
				READY.add(new Loaded(modId, image));
			} catch (Exception | LinkageError e) {
				RoolClient.LOGGER.debug("No icon for {}: {}", modId, e.toString());
			}
		});
	}

	/** Uploads at most a couple of finished pictures per frame. */
	private static void upload() {
		for (int i = 0; i < 2; i++) {
			Loaded l = READY.poll();
			if (l == null) {
				return;
			}
			CACHE.put(l.id(), Optional.of(new Icon(Ui.register("modicon/" + l.id(), l.image()), l.image().getWidth(), l.image().getHeight())));
		}
	}

	/** Draws the mod's own icon scaled to size x size. Returns false when the mod has no icon (or it is still being read). */
	public static boolean draw(GuiGraphicsExtractor g, String modId, int x, int y, int size, int argb) {
		upload();
		Optional<Icon> icon = CACHE.get(modId);
		if (icon == null) {
			request(modId);
			return false;
		}
		Icon i = icon.get();
		Compat.blit(g, i.texture(), x, y, 0f, 0f, size, size, i.width(), i.height(), i.width(), i.height(), argb);
		return true;
	}
}
