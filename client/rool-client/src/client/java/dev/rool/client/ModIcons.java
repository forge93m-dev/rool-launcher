package dev.rool.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** The real logo of an installed mod: the icon file its jar declares in fabric.mod.json. */
public final class ModIcons {
	private record Icon(Identifier texture, int width, int height) {}

	private static final Map<String, Optional<Icon>> CACHE = new HashMap<>();

	private ModIcons() {}

	private static Optional<Icon> load(String modId) {
		return CACHE.computeIfAbsent(modId, id -> {
			try {
				var container = FabricLoader.getInstance().getModContainer(id);
				if (container.isEmpty()) {
					return Optional.empty();
				}
				Optional<String> declared = container.get().getMetadata().getIconPath(128);
				if (declared.isEmpty()) {
					return Optional.empty();
				}
				Optional<java.nio.file.Path> path = container.get().findPath(declared.get());
				if (path.isEmpty()) {
					return Optional.empty();
				}
				NativeImage image = NativeImage.read(Files.readAllBytes(path.get()));
				Icon icon = new Icon(Ui.register("modicon/" + id, image), image.getWidth(), image.getHeight());
				return Optional.of(icon);
			} catch (Exception | LinkageError e) {
				RoolClient.LOGGER.debug("No icon for {}: {}", id, e.toString());
				return Optional.empty();
			}
		});
	}

	/** Draws the mod's own icon scaled to size x size. Returns false when the mod has no icon. */
	public static boolean draw(GuiGraphicsExtractor g, String modId, int x, int y, int size, int argb) {
		Optional<Icon> icon = load(modId);
		if (icon.isEmpty()) {
			return false;
		}
		Icon i = icon.get();
		Compat.blit(g, i.texture(), x, y, 0f, 0f, size, size, i.width(), i.height(), i.width(), i.height(), argb);
		return true;
	}
}
