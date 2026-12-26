package dev.rool.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RoolClient implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("roolclient");

	public static RoolConfig config;
	public static KeyMapping menuKey;
	public static KeyMapping zoomKey;
	public static KeyMapping sneakKey;
	public static KeyMapping freelookKey;
	public static KeyMapping emoteKey;
	private static int wardrobeTicks;

	@Override
	public void onInitializeClient() {
		config = RoolConfig.load();

		KeyMapping.Category category = new KeyMapping.Category(Identifier.fromNamespaceAndPath("roolclient", "main"));
		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.roolclient.menu", InputConstants.KEY_RSHIFT, category));
		zoomKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.roolclient.zoom", InputConstants.KEY_C, category));
		freelookKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.roolclient.freelook", InputConstants.KEY_LALT, category));
		emoteKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.roolclient.emotes", InputConstants.KEY_B, category));
		// Unbound by default: the player chooses a key in Options > Controls.
		sneakKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.roolclient.toggle_sneak", InputConstants.UNKNOWN.getType(), InputConstants.UNKNOWN.getValue(), category));

		HudManager.init();
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(client -> RoolConfig.flush());
		MenuSkin.init();
		ClientTickEvents.START_CLIENT_TICK.register(RoolClient::tick);
		LOGGER.info("Rool Client loaded");
	}

	private static void tick(Minecraft mc) {
		while (menuKey.consumeClick()) {
			if (Compat.screen(mc) == null) {
				PlayStats.used("Rool Menu");
				mc.setScreenAndShow(new RoolMenuScreen(null));
			}
		}
		long t = Prof.start();
		Zoom.tick(mc);
		Media.tick(mc);
		Deaths.tick(mc);
		Freelook.tick(mc);
		PlayStats.tick(mc);
		SettingsOpener.tick(mc);
		Prof.stop("tick:zoom", t);
		t = Prof.start();
		Movement.tick(mc);
		Prof.stop("tick:movement", t);
		t = Prof.start();
		CapeStore.tick(mc);
		EmoteStore.tick(mc);
		while (emoteKey.consumeClick()) {
			if (EmoteStore.enabled() && mc.player != null && Compat.screen(mc) == null && !EmoteStore.join(mc)) {
				mc.setScreenAndShow(new EmoteScreen());
			}
		}
		UpdateNotice.check();
		Prof.stop("tick:capes", t);
		t = Prof.start();
		FeatureKeys.tick(mc);
		Prof.stop("tick:featurekeys", t);
		if (SELF_TEST) {
			selfTest(mc);
		}
		openWorldTick(mc);
		if (EMOTE_TEST != null) {
			emoteTest(mc);
		}
		if (Boolean.getBoolean("roolclient.searchtest") && Compat.overlay(mc) == null) {
			// Developer check: type into the search box of the Rool menu and look at the list.
			wardrobeTicks++;
			if (wardrobeTicks == 200) {
				RoolMenuScreen menu = new RoolMenuScreen(Compat.screen(mc));
				mc.setScreenAndShow(menu);
				menu.debugShow(0, null, "All");
			}
			if (wardrobeTicks == 230 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
				menu.debugSearch("thick");
			}
			if (wardrobeTicks == 250) {
				Compat.shot(mc);
			}
			if (wardrobeTicks == 290) {
				mc.stop();
			}
		}
		if (Boolean.getBoolean("roolclient.cosmenutest") && Compat.overlay(mc) == null) {
			// Developer check: the Cosmetics page from the title screen, trying items on.
			wardrobeTicks++;
			if (wardrobeTicks == 140) {
				CapeStore.loadCatalog();
			}
			if (wardrobeTicks == 220) {
				RoolMenuScreen menu = new RoolMenuScreen(Compat.screen(mc));
				mc.setScreenAndShow(menu);
				menu.debugShow(1, null, null);
			}
			if (wardrobeTicks == 235 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
				menu.debugShow(0, null, "All");
			}
			if (wardrobeTicks == 250) {
				Compat.shot(mc);
			}
			if (wardrobeTicks == 258 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
				menu.debugShow(1, null, "All");
			}
			if (wardrobeTicks == 260 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
				menu.debugHover("prism");
			}
			if (wardrobeTicks == 275) {
				Compat.shot(mc);
			}
			if (wardrobeTicks == 280 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
				menu.debugCosmeticSlot("wings");
				menu.debugHover("inferno");
			}
			if (wardrobeTicks == 300) {
				Compat.shot(mc);
			}
			if (wardrobeTicks == 305 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
				menu.debugCosmeticSlot(System.getProperty("roolclient.testslot", "hat"));
				menu.debugHover(null);
			}
			if (wardrobeTicks == 315) {
				LOGGER.info("custom hat: has={} texture={} bounds={}", CustomModels.has("m-myhat"), CapeStore.textureFor("m-myhat"), java.util.Arrays.toString(CustomModels.bounds("m-myhat")));
				Compat.shot(mc);
				if (Compat.screen(mc) instanceof RoolMenuScreen menu2) {
					menu2.debugScroll(Integer.getInteger("roolclient.testscroll", 1));
					menu2.debugHover(System.getProperty("roolclient.testhat", "m-myhat"));
				}
			}
			if (wardrobeTicks == 335) {
				Compat.shot(mc);
				// the picture is written a moment later
			}
			if (wardrobeTicks == 360) {
				mc.stop();
			}
		}
		if (Boolean.getBoolean("roolclient.menutest") && Compat.overlay(mc) == null) {
			// Developer check: each page of the Rool menu, one picture each.
			wardrobeTicks++;
			int[] pages = {7, 0, 5, 3, 4};
			int at = (wardrobeTicks - 100) / 50;
			if (wardrobeTicks >= 100 && at < pages.length) {
				if ((wardrobeTicks - 100) % 50 == 0) {
					if (!(Compat.screen(mc) instanceof RoolMenuScreen)) {
						mc.setScreenAndShow(new RoolMenuScreen(Compat.screen(mc)));
					}
					((RoolMenuScreen) Compat.screen(mc)).debugShow(pages[at], null, "All");
				}
				if ((wardrobeTicks - 100) % 50 == 40) {
					Compat.shot(mc);
				}
			}
			if (wardrobeTicks == 370) {
				mc.stop();
			}
		}
		if (Boolean.getBoolean("roolclient.wardrobetest") && Compat.overlay(mc) == null) {
			// Developer check: the title screen with the model, the Wardrobe, a skin, a new name.
			wardrobeTicks++;
			if (wardrobeTicks == 160) {
				LOGGER.info("Rool Client wardrobe test: skin at start = {}", LocalSkin.chosenFile());
				Compat.shot(mc);
			}
			if (wardrobeTicks == 170) {
				mc.setScreenAndShow(new WardrobeScreen(Compat.screen(mc)));
			}
			if (wardrobeTicks == 200) {
				Compat.shot(mc);
			}
			if (wardrobeTicks == 205) {
				LOGGER.info("Rool Client wardrobe test: random classic skin = {}", LocalSkin.chooseRandomClassic());
				LOGGER.info("Rool Client wardrobe test: renamed = {}, name now {}", Identity.rename("Kirotest"), mc.getUser().getName());
			}
			if (wardrobeTicks == 240) {
				Compat.shot(mc);
			}
			if (wardrobeTicks == 250) {
				mc.setScreenAndShow(new net.minecraft.client.gui.screens.TitleScreen());
			}
			if (wardrobeTicks == 290) {
				Compat.shot(mc);
				mc.stop();
			}
		}
		if (CAPE_TEST != null) {
			capeTest(mc);
		}
	}

	// Developer check: -Droolclient.capetest=<world folder> opens that world, looks at the player from
	// behind, takes a screenshot and quits.
	private static final String CAPE_TEST = System.getProperty("roolclient.capetest");
	// -Droolclient.emotetest=<new world folder>: makes that world, dances every emote, takes screenshots and quits.
	private static final String EMOTE_TEST = System.getProperty("roolclient.emotetest");
	private static int emoteTicks;
	private static int capeTicks = -1;
	private static boolean capeOpened;
	private static int titleTicks;

	/** Developer check: the test world is missing or broken, so a new one is made through the normal create screen. */
	private static void freshTestWorld(Minecraft mc) {
		try {
			java.nio.file.Path save = mc.gameDirectory.toPath().resolve("saves").resolve(testWorld());
			if (java.nio.file.Files.exists(save)) {
				try (var walk = java.nio.file.Files.walk(save)) {
					walk.sorted(java.util.Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
				}
			}
			Class<?> c = Class.forName("net.minecraft.client.gui.screens.worldselection.CreateWorldScreen");
			for (var m : c.getMethods()) {
				if (m.getName().equals("openFresh") && java.lang.reflect.Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 2) {
					m.invoke(null, mc, null);
					break;
				}
			}
			freshPending = 40;
		} catch (Throwable e) {
			LOGGER.warn("Cape test: could not make a new world", e);
		}
	}

	private static int freshPending;

	private static String testWorld() {
		return CAPE_TEST != null ? CAPE_TEST : EMOTE_TEST;
	}

	private static void emoteTest(Minecraft mc) {
		mc.options.pauseOnLostFocus = false; // the test must run while the window is in the background
		freshTick(mc);
		if (mc.player == null || mc.level == null) {
			if (!capeOpened && Compat.overlay(mc) == null && Compat.screen(mc) != null && ++titleTicks > 60) {
				capeOpened = true;
				freshTestWorld(mc);
			}
			return;
		}
		if (Compat.screen(mc) != null && !(Compat.screen(mc) instanceof EmoteScreen)) {
			mc.setScreenAndShow(null);
			return;
		}
		int t = ++emoteTicks;
		String skin = System.getProperty("roolclient.testskin");
		if (t == 1) {
			// a flat floor high above the land, so nothing hides the dancer
			var server = mc.getSingleplayerServer();
			var uuid = mc.player.getUUID();
			server.execute(() -> {
				var level = server.overworld();
				for (int x = -8; x <= 8; x++) {
					for (int z = -8; z <= 8; z++) {
						level.setBlockAndUpdate(new net.minecraft.core.BlockPos(x, 200, z), net.minecraft.world.level.block.Blocks.SMOOTH_STONE.defaultBlockState());
					}
				}
				server.getPlayerList().getPlayer(uuid).teleportTo(0.5, 201, 0.5);
			});
			if (skin != null) {
				LocalSkin.choose(java.nio.file.Path.of(skin));
			}
		}
		java.util.List<EmoteStore.Emote> emotes = EmoteStore.emotes();
		if (t < 200 || emotes.isEmpty()) {
			return;
		}
		int at = (t - 200) % 160;
		int n = (t - 200) / 160;
		if (n >= emotes.size()) {
			// last: the list of emotes, as the B key shows it
			int after = (t - 200) - emotes.size() * 160;
			if (after == 0) {
				EmoteStore.stop();
				mc.setScreenAndShow(new EmoteScreen());
			} else if (after == 30) {
				Compat.shot(mc);
			} else if (after == 50) {
				mc.stop();
			}
			return;
		}
		if (at == 0) {
			mc.player.setXRot(-18); // the front camera then looks down at the dancer
			mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
			EmoteStore.play(emotes.get(n).id);
		}
		if (at == 45) {
			Freelook.turn(500, 0, mc.player.getXRot()); // the second picture is taken from the side
		}
		if (at == 30 || at == 75) {
			Compat.shot(mc);
		}
		if (at == 110) {
			mc.player.setXRot(18);
			mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
		}
		if (at == 130) {
			Compat.shot(mc);
		}
		if (at == 40 || at == 159) {
			LOGGER.info("Emote test: {} tick {} dancing {}", emotes.get(n).id, at, EmoteStore.emoteOf(mc.getUser().getName()) != null);
		}
	}

	private static void freshTick(Minecraft mc) {
		if (freshPending <= 0 || --freshPending > 0) {
			return;
		}
		try {
			var screen = Compat.screen(mc);
			Class<?> c = Class.forName("net.minecraft.client.gui.screens.worldselection.CreateWorldScreen");
			if (!c.isInstance(screen)) {
				return;
			}
			Object ui = c.getMethod("getUiState").invoke(screen);
			ui.getClass().getMethod("setName", String.class).invoke(ui, testWorld());
			var create = c.getDeclaredMethod("onCreate");
			create.setAccessible(true);
			create.invoke(screen);
		} catch (Throwable e) {
			LOGGER.warn("Cape test: could not press Create", e);
		}
	}

	// Developer help: -Droolclient.openworld=<folder> opens that world as soon as the title screen is up.
	private static final String OPEN_WORLD = System.getProperty("roolclient.openworld");
	private static boolean openedWorld;
	private static int openWait;

	private static int probeTicks;

	private static void openWorldTick(Minecraft mc) {
		if (OPEN_WORLD != null && Boolean.getBoolean("roolclient.fpsprobe") && mc.player != null && mc.level != null && Compat.screen(mc) == null) {
			probeTicks++;
			if (probeTicks >= 200 && probeTicks % 100 == 0) {
				LOGGER.info("FPS probe: {} fps", mc.getFps());
			}
			if (probeTicks == 1200) {
				mc.stop();
			}
		}
		if (OPEN_WORLD == null || openedWorld || Compat.overlay(mc) != null || Compat.screen(mc) == null) {
			return;
		}
		if (++openWait == 60) {
			openedWorld = true;
			mc.createWorldOpenFlows().openWorld(OPEN_WORLD, () -> LOGGER.info("World open cancelled"));
		}
	}

	// Developer check (-Droolclient.settest=true with -Droolclient.capetest=<world>): wears every outfit of the server, one
	// after another; takes a picture walking, sneaking and dancing in each, then one of every tab of the Cosmetics page.
	private static void setTest(Minecraft mc) {
		int each = 100;
		String[] tabs = {"set", "cape", "wings", "hat", "face", "body", "hands", "feet", "extra"};
		if (capeTicks == 1) {
			CapeStore.loadCatalog();
			mc.options.pauseOnLostFocus = false;
		}
		var sets = new java.util.ArrayList<>(CapeStore.sets().entrySet());
		int at = capeTicks - 100;
		if (at >= 0 && "menu".equals(System.getProperty("roolclient.settest"))) { // only the menu, wearing the first outfit
			at += sets.size() * each - 1;
			if (at == sets.size() * each - 1) {
				java.util.Map<String, String> wear = new java.util.HashMap<>();
				(sets.size() > 4 ? sets.get(4).getValue() : CapeStore.catalog()).forEach(item -> wear.put(item.type(), item.id()));
				CapeStore.choose(wear);
				return;
			}
		}
		if (at < 0) {
			return;
		}
		int n = at / each;
		int t = at % each;
		if (n < sets.size()) {
			if (t == 0) {
				EmoteStore.stop();
				java.util.Map<String, String> wear = new java.util.HashMap<>();
				sets.get(n).getValue().forEach(item -> wear.put(item.type(), item.id()));
				CapeStore.choose(wear);
				LOGGER.info("Cosmetic test: outfit {} of {} things, {} fps", sets.get(n).getKey(), wear.size(), mc.getFps());
				mc.options.setCameraType(n % 2 == 0 ? net.minecraft.client.CameraType.THIRD_PERSON_FRONT : net.minecraft.client.CameraType.THIRD_PERSON_BACK);
			}
			if (t == 20 && mc.player.onGround()) {
				mc.player.setYRot(mc.player.getYRot() + 180); // back and forth
			}
			mc.options.keyUp.setDown(t >= 22 && t < 40);
			mc.options.keyShift.setDown(t >= 42 && t < 60);
			if (t == 62) {
				var dances = EmoteStore.emotes();
				if (!dances.isEmpty()) {
					EmoteStore.play(dances.get(n % dances.size()).id);
				}
			}
			if (t == 35 || t == 56 || t == 95) {
				Compat.shot(mc);
			}
			return;
		}
		at -= sets.size() * each;
		if (at == 0) {
			EmoteStore.stop();
			LOGGER.info("Cosmetic test: menu after {} fps", mc.getFps());
			mc.getWindow().setWindowed(1280, 720);
			RoolMenuScreen menu = new RoolMenuScreen(null);
			mc.setScreenAndShow(menu);
			menu.debugShow(1, null, null);
		}
		int page = at / 40;
		if (page < tabs.length + 5) {
			if (at % 40 == 1 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
				if (page < tabs.length) {
					menu.debugCosmeticSlot(tabs[page]);
				} else if (page < tabs.length + 3) {
					menu.debugCosmeticSlot(page == tabs.length + 2 ? "wings" : "set");
					menu.debugScroll(2);
					CosmeticPreview.move = CosmeticPreview.Move.values()[page - tabs.length + 1];
				} else if (page == tabs.length + 3) {
					menu.debugTurn(70, 5);
				} else {
					menu.debugShow(8, null, null);
				}
			}
			if (at % 40 == 38) {
				Compat.shot(mc);
				LOGGER.info("Cosmetic test: page {} at {} fps", page, mc.getFps());
			}
		} else if (at == (tabs.length + 5) * 40 + 20) {
			mc.stop();
		}
	}

	private static void capeTest(Minecraft mc) {
		freshTick(mc);
		if (!capeOpened) {
			if (Compat.overlay(mc) == null && Compat.screen(mc) != null) {
				titleTicks++;
				if (titleTicks == 80) {
					Compat.shot(mc);
				}
				if (titleTicks == 100) {
					mc.setScreenAndShow(Compat.optionsScreen(Compat.screen(mc), mc.options));
				}
				if (titleTicks == 130) {
					Compat.shot(mc);
					mc.setScreenAndShow(new net.minecraft.client.gui.screens.worldselection.SelectWorldScreen(new net.minecraft.client.gui.screens.TitleScreen()));
				}
				if (titleTicks == 170) {
					Compat.shot(mc);
				}
				if (titleTicks < 200) {
					return;
				}
				capeOpened = true;
				java.nio.file.Path save = mc.gameDirectory.toPath().resolve("saves").resolve(CAPE_TEST);
				if (java.nio.file.Files.exists(save.resolve("level.dat"))) {
					mc.createWorldOpenFlows().openWorld(CAPE_TEST, () -> LOGGER.info("Cape test: world open cancelled"));
				} else {
					freshTestWorld(mc);
				}
			}
			return;
		}
		if (mc.player == null || mc.level == null) {
			return;
		}
		capeTicks++;
		if (System.getProperty("roolclient.settest") != null) {
			setTest(mc);
			return;
		}
		if (Boolean.getBoolean("roolclient.nametest")) {
			// Developer check: your own name above you in third person, at normal and at bigger size.
			if (capeTicks == 1) {
				mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
			}
			if (capeTicks == 50) {
				Compat.shot(mc);
				config.setFlag("nameplates", true);
				config.setFlag("nameplates.own", true);
				config.setNumber("nameplates.size", 1f);
			}
			if (capeTicks == 70) {
				Compat.shot(mc);
				config.setNumber("nameplates.size", 2f);
			}
			if (capeTicks == 90) {
				Compat.shot(mc);
				mc.stop();
			}
			return;
		}
		if (Boolean.getBoolean("roolclient.looktest")) {
			// Developer check: the same view with Rool Look off, then each style on Strong.
			if (capeTicks == 1) {
				mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
				mc.player.setXRot(8f);
			}
			if (capeTicks == 40) {
				Compat.shot(mc);
			}
			int[] at = {45, 100, 155, 210, 265};
			for (int i = 0; i < at.length; i++) {
				if (capeTicks == at[i]) {
					config.setFlag("look", true);
					config.setNumber("look.preset", (float) i);
					config.setNumber("look.strength", 2f);
				}
				if (capeTicks == at[i] + 40) {
					Compat.shot(mc);
				}
			}
			if (capeTicks == 310) {
				mc.stop();
			}
			return;
		}
		if (Boolean.getBoolean("roolclient.qoltest")) {
			// Developer check: fire and held items in first person, first as the game draws them, then with Low Fire,
			// Small Items and Low Shield switched on.
			if (capeTicks == 1) {
				mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
				mc.player.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
				mc.player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
				mc.player.setXRot(10f);
				Compat.chat(mc).addClientSystemMessage(net.minecraft.network.chat.Component.literal("Message before Chat Tweaks"));
			}
			mc.player.setSharedFlagOnFire(true);
			if (capeTicks % 5 == 0 && capeTicks < 80) {
				// a block of light stone in front of the player, to look at
				var at = net.minecraft.core.BlockPos.containing(mc.player.getEyePosition().add(mc.player.getLookAngle().scale(2.5)));
				mc.level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.SMOOTH_STONE.defaultBlockState());
			}
			if (capeTicks == 40) {
				Compat.shot(mc);
			}
			if (capeTicks == 45) {
				config.setFlag("lowfire", true);
				config.setFlag("smallitems", true);
				config.setFlag("lowshield", true);
				config.setFlag("blockoutline", true);
				config.setColor("blockoutline.color", 0xFFFF2040);
				config.setNumber("blockoutline.width", 3f);
				config.setFlag("chattweaks", true);
				Compat.chat(mc).addClientSystemMessage(net.minecraft.network.chat.Component.literal("Message after Chat Tweaks"));
			}
			if (capeTicks == 80) {
				Compat.shot(mc);
			}
			if (capeTicks == 82) {
				mc.player.setHealth(0f);
			}
			if (capeTicks == 88) {
				LOGGER.info("Death test: has={} at {}, {}, {} in {}", Deaths.has(), Deaths.x(), Deaths.y(), Deaths.z(), Deaths.world());
			}
			if (capeTicks == 90) {
				mc.stop();
			}
			return;
		}
		if (Prof.ON) {
			if (capeTicks == 1) {
				mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
				mc.player.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENDER_PEARL, 12));
				for (HudFeature f : Features.hud()) {
					config.setEnabled(f.id, true);
				}
			}
			if (capeTicks == 700) {
				LOGGER.info("Rool Client profile ({} fps):{}", mc.getFps(), Prof.report());
				mc.stop();
			}
			return;
		}
		if (Boolean.getBoolean("roolclient.cosmetictest")) {
			cosmeticTest(mc);
			return;
		}
		if (capeTicks == 1) {
			mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
			mc.player.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENDER_PEARL, 12)); // client side only, for the screenshot
			for (HudFeature f : Features.hud()) {
				config.setEnabled(f.id, true); // in memory only
			}
		}
		if (capeTicks == 30) {
			mc.setScreenAndShow(new RoolHudEditorScreen(null));
		}
		if (capeTicks == 40 && Compat.screen(mc) instanceof RoolHudEditorScreen editor) {
			HudFeature fps = null;
			for (HudFeature f : Features.hud()) {
				if (f.id.equals("itemcount")) {
					fps = f;
				}
			}
			HudFeature.Context ctx = new HudFeature.Context(mc, mc.font, true);
			int[] size = fps.scaledSize(ctx);
			int[] pos = fps.placeScaled(ctx, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
			double cx = pos[0];
			double cy = pos[1];
			var left = new net.minecraft.client.input.MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
			boolean grabbed = editor.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(cx, cy, left), false);
			editor.mouseDragged(new net.minecraft.client.input.MouseButtonEvent(cx - 40, cy - 16, left), -40, -16);
			editor.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(cx - 40, cy - 16, left));
			LOGGER.info("Rool Client test: editor grabbed the corner = {}, Item Counter scale is now {}", grabbed, fps.scale());
		}
		if (capeTicks == 52) {
			Compat.shot(mc);
		}
		if (capeTicks == 60) {
			RoolConfig.flush();
			try {
				String saved = java.nio.file.Files.readString(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("roolclient.json"));
				LOGGER.info("Rool Client test: saved config has the size = {}, temp file left behind = {}", saved.contains("hudScale"), java.nio.file.Files.exists(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("roolclient.json.tmp")));
			} catch (Exception e) {
				LOGGER.info("Rool Client test: could not read the config: {}", e.toString());
			}
		}
		if (capeTicks == 70) {
			mc.setScreenAndShow(null);
		}
		if (capeTicks == 90) {
			Compat.shot(mc);
		}
		if (Boolean.getBoolean("roolclient.freelooktest")) {
			// Freelook: turn the camera 120 degrees away while the player keeps facing the same way
			if (capeTicks == 72) {
				Freelook.forced = true;
			}
			if (capeTicks == 76) {
				float before = mc.player.getYRot();
				Freelook.turn(800, 0, mc.player.getXRot());
				LOGGER.info("Rool Client freelook test: camera turned {} degrees, player turned {} degrees", Freelook.yaw(), mc.player.getYRot() - before);
			}
			if (capeTicks == 82) {
				Compat.shot(mc);
			}
			if (capeTicks == 84) {
				Freelook.forced = false;
			}
			if (capeTicks == 90) {
				Compat.shot(mc);
			}
		}
		if (Boolean.getBoolean("roolclient.settingstest")) {
			// Opens Jade's settings through the same call the Open settings button uses
			if (capeTicks == 72) {
				RoolMenuScreen menu = new RoolMenuScreen(null);
				mc.setScreenAndShow(menu);
			}
			if (capeTicks == 78 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
				LOGGER.info("Rool Client settings test: embedded appleskin = {}", menu.debugEmbed("appleskin"));
			}
			if (capeTicks == 90) {
				Compat.shot(mc);
			}
			if (capeTicks == 92 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
				LOGGER.info("Rool Client settings test: embedded jade = {}", menu.debugEmbed("jade"));
			}
			if (capeTicks == 99) {
				Compat.shot(mc);
			}
		}
		if (capeTicks == 100) {
			mc.setScreenAndShow(new net.minecraft.client.gui.screens.PauseScreen(true));
		}
		if (capeTicks == 118) { // the buttons have come in by now
			Compat.shot(mc);
		}
		if (capeTicks == 120) {
			mc.setScreenAndShow(new RoolMenuScreen(null));
		}
		if (capeTicks == 132) {
			Compat.shot(mc); // the card grid
		}
		if (capeTicks == 140 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
			for (Feature f : Features.hud()) {
				if (f.id.equals("fps")) {
					menu.showFeature(f);
					menu.debugExpand("fpsBackground color");
				}
			}
		}
		if (capeTicks == 160) {
			Compat.shot(mc);
			if (Compat.screen(mc) instanceof RoolMenuScreen closing) {
				closing.onClose(); // fades out, then leaves
			} else {
				mc.setScreenAndShow(null);
			}
		}
		if (capeTicks == 162) {
			Compat.shot(mc); // a frame or two into the fade-out
		}
		if (capeTicks == 190) {
			LOGGER.info("Cape test: screen after closing the menu = {}", Compat.screen(mc));
		}
		if (capeTicks == 200) {
			LOGGER.info("Cape test: cape texture = {}, skin cape = {}", CapeStore.capeFor(mc.getUser().getName()), mc.player.getSkin().cape());
			Compat.shot(mc);
		}
		if (capeTicks == 260) {
			mc.stop();
		}
	}

	// Developer check (-Droolclient.cosmetictest=true with -Droolclient.capetest=<world>): picks a cape, wings and a
	// hat through the same call the menu uses, then takes pictures from behind, the front and the menu page.
	private static void cosmeticTest(Minecraft mc) {
		String me = mc.getUser().getName();
		if (capeTicks == 1) {
			CapeStore.loadCatalog();
			mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
		}
		if (capeTicks == 60) {
			LOGGER.info("Cosmetic test: can choose = {}, catalog size = {}", CapeStore.canChoose(), CapeStore.catalog().size());
			if (System.getProperty("roolclient.testslot") == null) {
				CapeStore.choose("cape", "prism");
				CapeStore.choose("wings", "angel");
			}
			CapeStore.choose(System.getProperty("roolclient.testslot", "hat"), System.getProperty("roolclient.testhat", "tophat"));
		}
		if (capeTicks == 120) {
			LOGGER.info("Cosmetic test: wearing cape={} wings={} hat={}", CapeStore.wornBy(me, "cape"), CapeStore.wornBy(me, "wings"), CapeStore.wornBy(me, "hat"));
			Compat.shot(mc); // from behind
		}
		if (capeTicks == 135) {
			Compat.shot(mc); // a moment later: the cape has moved on
			mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
		}
		if (capeTicks == 180) {
			Compat.shot(mc); // from the front: the hat
			RoolMenuScreen menu = new RoolMenuScreen(null);
			mc.setScreenAndShow(menu);
			menu.debugShow(1, null, null);
		}
		if (capeTicks == 205 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
			menu.debugHover("tide");
		}
		if (capeTicks == 230) {
			Compat.shot(mc); // the Cosmetics page, trying a cape on
		}
		if (capeTicks == 240 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
			menu.debugCosmeticSlot("wings");
			menu.debugHover("void");
		}
		if (capeTicks == 280) {
			Compat.shot(mc);
		}
		if (capeTicks == 282 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
			menu.debugCosmeticSlot(System.getProperty("roolclient.testslot", "hat"));
			menu.debugHover("emerald");
		}
		if (capeTicks == 284) {
			Compat.shot(mc);
		}
		if (capeTicks == 290 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
			menu.debugHover(null);
			menu.debugShow(2, null, null);
		}
		if (capeTicks == 295) {
			Compat.shot(mc); // About page with the update notice
		}
		if (capeTicks == 305) {
			mc.stop();
		}
	}

	// Developer check: start the game with -Droolclient.selftest=true to open the menu on the title
	// screen, let it render for a moment, log the result and quit.
	private static final boolean SELF_TEST = Boolean.getBoolean("roolclient.selftest");
	private static int selfTestTicks = -1;
	private static int selfTestWait;

	private static void selfTest(Minecraft mc) {
		if (selfTestTicks < 0) {
			selfTestWait++;
			if (selfTestWait % 100 == 0) {
				LOGGER.info("Rool Client self-test waiting: screen={} overlay={}", Compat.screen(mc), Compat.overlay(mc));
			}
			// Start once loading has finished and some screen (title, onboarding...) is showing.
			if (Compat.overlay(mc) == null && Compat.screen(mc) != null) {
				selfTestTicks = 0;
				if (System.getProperty("roolclient.accent") != null) {
					Theme.set(Integer.parseInt(System.getProperty("roolclient.accent"))); // test instance only, for screenshots
				}
			}
			return;
		}
		selfTestTicks++;
		if (selfTestTicks == 20) {
			mc.setScreenAndShow(new RoolMenuScreen(Compat.screen(mc)));
		}
		if (selfTestTicks == 60) {
			// Minecraft runs this over every key binding when a world finishes loading.
			KeyMapping.setAll();
			LOGGER.info("Rool Client self-test: KeyMapping.setAll() over all key bindings succeeded");
		}
		// Take screenshots of three menu states so the design can be reviewed.
		if (selfTestTicks == 90 || selfTestTicks == 176 || selfTestTicks == 150 || selfTestTicks == 210 || selfTestTicks == 290) {
			Compat.shot(mc);
		}
		if ((selfTestTicks == 30 || selfTestTicks == 60 || selfTestTicks == 90) && Compat.screen(mc) instanceof RoolMenuScreen menu) {
			LOGGER.info("Rool Client self-test: {} at tick {}", menu.debugScroll(), selfTestTicks);
		}
		if (selfTestTicks == 100 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
			LOGGER.info("Rool Client self-test: clicking a menu control returned {}", menu.debugClick());
		}
		if (selfTestTicks == 110 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
			menu.debugShow(Integer.getInteger("roolclient.selftesttab", 3), null, "All");
		}
		if (selfTestTicks == 170 && Compat.screen(mc) instanceof RoolMenuScreen menu) {
			for (HudFeature f : Features.hud()) {
				config.setEnabled(f.id, true); // in memory only; the self-test never saves
			}
			menu.debugShow(5, null, "All");
		}
		if (selfTestTicks == 230) {
			mc.setScreenAndShow(new RoolHudEditorScreen(Compat.screen(mc)));
		}
		if (selfTestTicks == 320) {
			LOGGER.info("Rool Client self-test: cosmetics enabled={}, cape texture for {} = {}", CapeStore.enabled(), mc.getUser().getName(), CapeStore.capeFor(mc.getUser().getName()));
		}
		if (selfTestTicks == 330) {
			LOGGER.info("Rool Client self-test: screens drew without errors; steady-state menu frame: avg {} ms, recent max {} ms, {} rounded shapes and {} texts per frame", String.format("%.2f", RoolMenuScreen.averageFrameMillis), String.format("%.2f", RoolMenuScreen.maxFrameMillis), RoolMenuScreen.lastRects, RoolMenuScreen.lastTexts);
			mc.stop();
		}
	}
}
