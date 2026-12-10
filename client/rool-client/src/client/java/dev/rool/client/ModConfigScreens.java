package dev.rool.client;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.minecraft.client.gui.screens.Screen;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds the settings screen another mod offers. Mods that have settings announce them through Mod Menu's
 * "modmenu" entrypoint; the launcher installs Mod Menu quietly (with its own buttons hidden) so those
 * screens can be opened straight from the Rool menu. Everything is looked up by name, so nothing here breaks
 * when Mod Menu or a mod is missing.
 */
public final class ModConfigScreens {
	private static final Map<String, Object> FACTORIES = new HashMap<>();
	private static boolean scanned;

	private ModConfigScreens() {}

	private static synchronized void scan() {
		if (scanned) {
			return;
		}
		scanned = true;
		try {
			Class.forName("com.terraformersmc.modmenu.api.ModMenuApi");
			List<EntrypointContainer<Object>> found = FabricLoader.getInstance().getEntrypointContainers("modmenu", Object.class);
			for (EntrypointContainer<Object> c : found) {
				try {
					Object api = c.getEntrypoint();
					Method m = api.getClass().getMethod("getModConfigScreenFactory");
					Object factory = m.invoke(api);
					if (factory != null) {
						FACTORIES.put(c.getProvider().getMetadata().getId(), factory);
					}
				} catch (Exception | LinkageError e) {
					RoolClient.LOGGER.debug("No settings screen from {}: {}", c.getProvider().getMetadata().getId(), e.toString());
				}
			}
		} catch (Exception | LinkageError e) {
			RoolClient.LOGGER.debug("Mod Menu is not available, so other mods' settings cannot be opened: {}", e.toString());
		}
	}

	public static boolean has(String modId) {
		scan();
		return FACTORIES.containsKey(modId);
	}

	/** The mod's own settings screen with the given screen as its parent, or null. */
	public static Screen create(String modId, Screen parent) {
		scan();
		Object factory = FACTORIES.get(modId);
		if (factory == null) {
			return null;
		}
		try {
			Method create = Class.forName("com.terraformersmc.modmenu.api.ConfigScreenFactory").getMethod("create", Screen.class);
			return (Screen) create.invoke(factory, parent);
		} catch (Exception | LinkageError e) {
			RoolClient.LOGGER.warn("Could not open the settings of {}: {}", modId, e.toString());
			return null;
		}
	}
}
