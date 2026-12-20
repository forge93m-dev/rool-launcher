package dev.rool.client;

import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** Every feature shown in the menu. Built the first time it is needed, once the game's items exist. */
public final class Features {
	private static List<Feature> all;

	private Features() {}

	public static synchronized List<Feature> all() {
		if (all == null) {
			all = build();
		}
		return all;
	}

	private static List<HudFeature> hudList;

	/** Every HUD element. Built once, since it is asked for every frame. */
	public static synchronized List<HudFeature> hud() {
		if (hudList == null) {
			List<HudFeature> list = new ArrayList<>();
			for (Feature f : all()) {
				if (f instanceof HudFeature h) {
					list.add(h);
				}
			}
			hudList = List.copyOf(list);
		}
		return hudList;
	}

	private static List<Feature> build() {
		List<Feature> l = new ArrayList<>();
		l.add(new Feature.Simple("zoom", "Zoom", "Hold a key to zoom in. Scroll to adjust.", Feature.Category.CAMERA, Items.SPYGLASS,
			() -> RoolClient.config.zoomEnabled, v -> RoolClient.config.zoomEnabled = v,
			List.of(
				Feature.Setting.slider("Zoom level", RoolConfig.MIN_ZOOM, RoolConfig.MAX_ZOOM, () -> RoolClient.config.zoomLevel, v -> RoolClient.config.zoomLevel = RoolConfig.clampZoom(v), "%.1fx"),
				Feature.Setting.toggle("Scroll wheel changes zoom", () -> RoolClient.config.zoomScroll, v -> RoolClient.config.zoomScroll = v),
				Feature.Setting.toggle("Smooth zoom animation", () -> RoolClient.config.zoomSmooth, v -> RoolClient.config.zoomSmooth = v))));
		l.add(new Feature.Simple("freelook", "Freelook", "Hold a key to look around without turning your character.", Feature.Category.CAMERA, Items.ENDER_EYE,
			() -> RoolClient.config.flag("freelook", true), v -> RoolClient.config.setFlag("freelook", v),
			List.of(Feature.Setting.toggle("Switch to third person while held", () -> RoolClient.config.flag("freelook.third", true), v -> RoolClient.config.setFlag("freelook.third", v)))));
		l.add(new Feature.Simple("nohurtcam", "No Hurt Camera", "The screen does not shake when you take damage.", Feature.Category.CAMERA, Items.SHIELD,
			() -> RoolClient.config.flag("nohurtcam", false), v -> RoolClient.config.setFlag("nohurtcam", v), List.of()));
		l.add(new Feature.Simple("lowfire", "Low Fire", "The fire on your screen sits lower, so you can still see.", Feature.Category.VISUALS, Items.FLINT_AND_STEEL,
			() -> RoolClient.config.flag("lowfire", false), v -> RoolClient.config.setFlag("lowfire", v),
			List.of(Feature.Setting.slider("Lower by", 0.0, 0.8, () -> RoolClient.config.number("lowfire.amount", 0.35f), v -> RoolClient.config.setNumber("lowfire.amount", (float) v), "%.2f"),
				Feature.Setting.slider("Fire opacity", 0.2, 1.0, () -> RoolClient.config.number("lowfire.alpha", 1f), v -> RoolClient.config.setNumber("lowfire.alpha", (float) v), "%.2f"))));
		l.add(new Feature.Simple("look", "Rool Look", "A colour style over the whole world: stronger colours, a cinematic mood, warm or cool light.", Feature.Category.VISUALS, Items.PRISMARINE_CRYSTALS,
			() -> RoolClient.config.flag("look", false), v -> RoolClient.config.setFlag("look", v),
			List.of(
				Feature.Setting.mode("Style", Look.LABELS, Look::preset, i -> RoolClient.config.setNumber("look.preset", (float) i)),
				Feature.Setting.mode("Strength", Look.STRENGTHS, Look::strength, i -> RoolClient.config.setNumber("look.strength", (float) i)),
				Feature.Setting.toggle("Glow around bright things", () -> RoolClient.config.flag("look.glow", false), v -> RoolClient.config.setFlag("look.glow", v)))));
		l.add(new Feature.Simple("nameplates", "Nameplates", "Choose how big the names above players and mobs are, and see your own name in third person.", Feature.Category.VISUALS, Items.NAME_TAG,
			() -> RoolClient.config.flag("nameplates", false), v -> RoolClient.config.setFlag("nameplates", v),
			List.of(
				Feature.Setting.slider("Size", 0.5, 2.0, () -> RoolClient.config.number("nameplates.size", 1f), v -> RoolClient.config.setNumber("nameplates.size", (float) v), "%.2fx"),
				Feature.Setting.toggle("Show my own name in third person", () -> RoolClient.config.flag("nameplates.own", false), v -> RoolClient.config.setFlag("nameplates.own", v)))));
		l.add(new Feature.Simple("ownname", "Own Nameplate", "Shows your own name above you when you look at yourself in third person.", Feature.Category.VISUALS, Items.PLAYER_HEAD,
			() -> RoolClient.config.flag("ownname", true), v -> RoolClient.config.setFlag("ownname", v), List.of()));
		l.add(new Feature.Simple("scenery", "Sky and Scenery", "Clouds and the blending of biome colours (grass, leaves and water) between neighbouring biomes.", Feature.Category.VISUALS, Items.LILY_PAD,
			() -> true, v -> { }, List.of(
				Feature.Setting.mode("Clouds", new String[] {"Off", "Fast", "Fancy"}, () -> net.minecraft.client.Minecraft.getInstance().options.cloudStatus().get().ordinal(), i -> net.minecraft.client.Minecraft.getInstance().options.cloudStatus().set(net.minecraft.client.CloudStatus.values()[Math.max(0, Math.min(2, i))])),
				Feature.Setting.slider("Cloud distance", 32, 128, () -> net.minecraft.client.Minecraft.getInstance().options.cloudRange().get(), v -> net.minecraft.client.Minecraft.getInstance().options.cloudRange().set((int) Math.round(v)), "%.0f"),
				Feature.Setting.slider("Biome colour blend", 0, 7, () -> net.minecraft.client.Minecraft.getInstance().options.biomeBlendRadius().get(), v -> net.minecraft.client.Minecraft.getInstance().options.biomeBlendRadius().set((int) Math.round(v)), "%.0f"))));
		l.add(new Feature.Simple("smallitems", "Small Items", "The item in your hand is smaller and can be moved.", Feature.Category.VISUALS, Items.STICK,
			() -> RoolClient.config.flag("smallitems", false), v -> RoolClient.config.setFlag("smallitems", v),
			List.of(
				Feature.Setting.slider("Size", 0.3, 1.2, () -> RoolClient.config.number("smallitems.size", 0.7f), v -> RoolClient.config.setNumber("smallitems.size", (float) v), "%.2fx"),
				Feature.Setting.slider("Move sideways", -0.4, 0.4, () -> RoolClient.config.number("smallitems.x", 0f), v -> RoolClient.config.setNumber("smallitems.x", (float) v), "%.2f"),
				Feature.Setting.slider("Move up or down", -0.4, 0.4, () -> RoolClient.config.number("smallitems.y", 0f), v -> RoolClient.config.setNumber("smallitems.y", (float) v), "%.2f"))));
		l.add(new Feature.Simple("lowshield", "Low Shield", "The shield sits lower so you can see more.", Feature.Category.VISUALS, Items.SHIELD,
			() -> RoolClient.config.flag("lowshield", false), v -> RoolClient.config.setFlag("lowshield", v),
			List.of(Feature.Setting.slider("Lower by", 0.0, 0.5, () -> RoolClient.config.number("lowshield.amount", 0.2f), v -> RoolClient.config.setNumber("lowshield.amount", (float) v), "%.2f"))));
		l.add(new Feature.Simple("blockoutline", "Block Outline", "Choose the colour and thickness of the line around the block you look at.", Feature.Category.VISUALS, Items.GLASS_PANE,
			() -> RoolClient.config.flag("blockoutline", false), v -> RoolClient.config.setFlag("blockoutline", v),
			List.of(
				Feature.Setting.color("Colour", () -> RoolClient.config.color("blockoutline.color", 0xFFFFFFFF), v -> RoolClient.config.setColor("blockoutline.color", v)),
				Feature.Setting.toggle("Rainbow", () -> RoolClient.config.flag("blockoutline.rainbow", false), v -> RoolClient.config.setFlag("blockoutline.rainbow", v)),
				Feature.Setting.slider("Thickness", 0.5, 4.0, () -> RoolClient.config.number("blockoutline.width", 1f), v -> RoolClient.config.setNumber("blockoutline.width", (float) v), "%.1fx"))));
		l.add(new Feature.Simple("chattweaks", "Chat Tweaks", "Times in front of messages, a longer history, a clearer background and a size you choose.", Feature.Category.UTILITY, Items.WRITABLE_BOOK,
			() -> RoolClient.config.flag("chattweaks", false), v -> RoolClient.config.setFlag("chattweaks", v),
			List.of(
				Feature.Setting.toggle("Show the time", () -> RoolClient.config.flag("chat.time", true), v -> RoolClient.config.setFlag("chat.time", v)),
				Feature.Setting.toggle("12-hour clock", () -> RoolClient.config.flag("chat.12h", false), v -> RoolClient.config.setFlag("chat.12h", v)),
				Feature.Setting.slider("Lines remembered", 100, 1000, () -> RoolClient.config.number("chat.history", 300f), v -> RoolClient.config.setNumber("chat.history", Math.round(v / 50.0) * 50f), "%.0f"),
				Feature.Setting.slider("Background opacity", 0.0, 1.0, () -> net.minecraft.client.Minecraft.getInstance().options.textBackgroundOpacity().get(), v -> net.minecraft.client.Minecraft.getInstance().options.textBackgroundOpacity().set(v), "%.2f"),
				Feature.Setting.slider("Text size", 0.4, 1.0, () -> net.minecraft.client.Minecraft.getInstance().options.chatScale().get(), v -> net.minecraft.client.Minecraft.getInstance().options.chatScale().set(v), "%.2f"))));
		l.add(new Feature.Simple("clearwater", "Clear Water", "No blue picture over the screen when you are under water.", Feature.Category.VISUALS, Items.WATER_BUCKET,
			() -> RoolClient.config.flag("clearwater", false), v -> RoolClient.config.setFlag("clearwater", v), List.of()));
		l.add(new Feature.Simple("cleanscreen", "Clean Screen", "Hides the pictures the game lays over your view. Choose which ones.", Feature.Category.VISUALS, Items.CARVED_PUMPKIN,
			() -> RoolClient.config.flag("cleanscreen", false), v -> RoolClient.config.setFlag("cleanscreen", v),
			List.of(
				Feature.Setting.toggle("Pumpkin and powder snow", () -> RoolClient.config.flag("clean.pumpkin", true), v -> RoolClient.config.setFlag("clean.pumpkin", v)),
				Feature.Setting.toggle("Dark edges (vignette)", () -> RoolClient.config.flag("clean.vignette", true), v -> RoolClient.config.setFlag("clean.vignette", v)),
				Feature.Setting.toggle("Portal swirl", () -> RoolClient.config.flag("clean.portal", true), v -> RoolClient.config.setFlag("clean.portal", v)),
				Feature.Setting.toggle("Spyglass scope", () -> RoolClient.config.flag("clean.spyglass", false), v -> RoolClient.config.setFlag("clean.spyglass", v)))));
		l.add(new Feature.Simple("sprint", "Always Sprint", "Sprint automatically while you move forward.", Feature.Category.MOVEMENT, Items.DIAMOND_BOOTS,
			() -> RoolClient.config.alwaysSprint, v -> RoolClient.config.alwaysSprint = v, List.of()));
		l.add(new Feature.Simple("sneak", "Toggle Sneak", "Tap a key to sneak until you tap it again.", Feature.Category.MOVEMENT, Items.LEATHER_BOOTS,
			() -> RoolClient.config.toggleSneak, v -> RoolClient.config.toggleSneak = v, List.of()));
		l.add(new Feature.Simple("menus", "Custom Menus", "Rounded title screen and pause menu.", Feature.Category.HUD, Items.BOOK,
			() -> RoolClient.config.flag("menus", true), v -> RoolClient.config.setFlag("menus", v),
			List.of(Feature.Setting.toggle("Rounded buttons in other menus", () -> RoolClient.config.flag("menus.buttons", false), v -> RoolClient.config.setFlag("menus.buttons", v)))));
		l.addAll(HudFeatures.create());
		l.add(new Feature.Installed("sodium", "Sodium", "Faster, smoother rendering. Its settings are in Video Settings.", Items.GLOWSTONE_DUST, "sodium"));
		l.add(new Feature.Installed("lithium", "Lithium", "Makes the game logic run faster.", Items.REDSTONE, "lithium"));
		l.add(new Feature.Installed("ferritecore", "FerriteCore", "Uses less memory.", Items.IRON_INGOT, "ferritecore"));
		l.add(new Feature.Installed("immediatelyfast", "ImmediatelyFast", "Faster drawing of menus and text.", Items.CLOCK, "immediatelyfast"));
		l.add(new Feature.Installed("entityculling", "Entity Culling", "Skips drawing mobs you cannot see.", Items.ENDER_EYE, "entityculling"));
		l.add(new Feature.Installed("moreculling", "More Culling", "Skips drawing more things you cannot see.", Items.SPYGLASS, "moreculling"));
		l.add(new Feature.Installed("badoptimizations", "BadOptimizations", "Many small speed-ups all over the game.", Items.GOLDEN_PICKAXE, "badoptimizations"));
		l.add(new Feature.Installed("krypton", "Krypton", "Faster network handling on servers.", Items.LEAD, "krypton"));
		l.add(new Feature.Installed("dynamic_fps", "Dynamic FPS", "Uses less power when the game is in the background.", Items.CLOCK, "dynamic_fps"));
		l.add(new Feature.Installed("lambdynlights", "LambDynamicLights", "Torches and other lights you hold light up the world around you.", Items.TORCH, "lambdynlights"));
		l.add(new Feature.Installed("fastserverpings", "Fast Server Pings", "Checks the server list much faster.", Items.CLOCK, "fastserverpings"));
		l.add(new Feature.Installed("ixeris", "Ixeris", "Smoother input and frame pacing.", Items.COMPARATOR, "ixeris"));
		l.add(new Feature.Installed("slipstream", "Slipstream", "Faster game startup and loading.", Items.FEATHER, "slipstream"));
		l.add(new Feature.Installed("waveycapes", "Wavey Capes", "Capes that move like cloth.", Items.LEATHER_CHESTPLATE, "waveycapes", Feature.Category.VISUALS, null));
		l.add(new Feature.Installed("skinlayers3d", "3D Skin Layers", "Skin overlays with real depth.", Items.PLAYER_HEAD, "skinlayers3d", Feature.Category.VISUALS, null));
		l.add(new Feature.Installed("itemphysiclite", "Item Physics", "Dropped items lie on the ground.", Items.DIAMOND, "itemphysiclite", Feature.Category.VISUALS, null));
		l.add(new Feature.Installed("lambdabettergrass", "BetterGrass", "Smoother edges on grass and snow.", Items.GRASS_BLOCK, "lambdabettergrass", Feature.Category.VISUALS, null));
		l.add(new Feature.Installed("iris", "Iris Shaders", "Runs shader packs. Put them in the shaderpacks folder and pick one in Video Settings.", Items.BEACON, "iris", Feature.Category.VISUALS, null));
		l.add(new Feature.Installed("gammautils", "Gamma Utils", "Brightness beyond the normal limit (fullbright).", Items.LANTERN, "gammautils", Feature.Category.UTILITY, null));
		l.add(new Feature.Installed("scrolltweaks", "Scroll Tweaks", "Fine control of scrolling in menus and the hotbar.", Items.LEAD, "scrolltweaks", Feature.Category.UTILITY, null));
		l.add(new Feature.Installed("effecttimerplus", "Effect Timer", "Shows how long your potion effects last.", Items.POTION, "effecttimerplus", Feature.Category.UTILITY, null));
		l.add(new Feature.Installed("status-effect-bars", "Status Effect Bars", "Bars that show your effects running out.", Items.GLASS_BOTTLE, "status-effect-bars", Feature.Category.UTILITY, null));
		l.add(new Feature.Installed("controlling", "Controlling", "Search and sort your key bindings.", Items.COMPARATOR, "controlling", Feature.Category.UTILITY, null));
		l.add(new Feature.Installed("nochatreports", "No Chat Reports", "Stops your chat from being signed.", Items.WRITABLE_BOOK, "nochatreports", Feature.Category.UTILITY, null));
		l.add(new Feature.Installed("notenoughcrashes", "Not Enough Crashes", "The game recovers from crashes instead of closing.", Items.TNT, "notenoughcrashes", Feature.Category.UTILITY, null));
		l.add(new Feature.Installed("debugify", "Debugify", "Fixes many small Minecraft bugs.", Items.BRUSH, "debugify", Feature.Category.UTILITY, null));
		l.add(new Feature.Installed("spark", "spark", "Find out what slows your game down.", Items.CLOCK, "spark", Feature.Category.UTILITY, null));
		l.add(new Feature.Installed("appleskin", "AppleSkin", "Shows food and saturation on the hunger bar.", Items.APPLE, "appleskin", Feature.Category.QUALITY, null));
		l.add(new Feature.Installed("jade", "Jade", "Shows what you are looking at, and the best tool for a block.", Items.SPYGLASS, "jade", Feature.Category.QUALITY, "key.jade.config"));
		l.add(new Feature.Installed("mousetweaks", "Mouse Tweaks", "Faster dragging and clicking in inventories.", Items.LEAD, "mousetweaks", Feature.Category.QUALITY, null));
		l.add(new Feature.Installed("inventoryprofilesnext", "Inventory Profiles Next", "Sort your inventory and chests with one click.", Items.CHEST, "inventoryprofilesnext", Feature.Category.QUALITY, null));
		l.add(new Feature.Installed("chat_heads", "Chat Heads", "Shows a player head next to their chat messages.", Items.PLAYER_HEAD, "chat_heads", Feature.Category.QUALITY, null));
		l.add(new Feature.Installed("chatanimation", "Chat Animation", "Chat messages slide in smoothly.", Items.WRITABLE_BOOK, "chatanimation", Feature.Category.QUALITY, null));
		l.add(new Feature.Installed("held-item-info", "Held Item Info", "Shows details of the item in your hand.", Items.NAME_TAG, "held-item-info", Feature.Category.QUALITY, null));
		l.add(new Feature.Installed("xaerominimap", "Xaero's Minimap", "A minimap in the corner of the screen.", Items.COMPASS, "xaerominimap", Feature.Category.QUALITY, "gui.xaero_minimap_settings"));
		l.add(new Feature.Installed("xaeroworldmap", "Xaero's World Map", "A full map of everywhere you have been.", Items.FILLED_MAP, "xaeroworldmap", Feature.Category.QUALITY, "gui.xaero_open_settings"));
		l.add(new Feature.Installed("enchdesc", "Enchantment Descriptions", "Explains what each enchantment does.", Items.ENCHANTED_BOOK, "enchdesc", Feature.Category.QUALITY, null));
		l.add(new Feature.Installed("resourcify", "Resourcify", "Browse and install resource packs in game.", Items.PAINTING, "resourcify", Feature.Category.QUALITY, null));
		return l;
	}
}
