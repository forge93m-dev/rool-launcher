# Rool Launcher and Rool Client

A Minecraft launcher for Windows and macOS (offline accounts), a Fabric mod that goes with it, and a tiny
server that shares cosmetics between players.

| Part | Folder | What it is |
| --- | --- | --- |
| Launcher | `src/` (Electron, TypeScript), `renderer/` (plain HTML, CSS and JavaScript) | Profiles, mods, skins, servers, play time, crash help |
| Rool Client | `client/rool-client/` (Fabric mod, Java 25 (Java 21 for 1.21.x), Minecraft 26.4, 26.3, 26.2, 26.1, 1.21.11) | HUD, menu, zoom, performance, capes, wings and hats |
| Cosmetics server | `server/` (Node.js, no dependencies) | Who wears what, the pictures, the update announcement |

## Use it

```
npm install
npm run build:client     once, and after changing the mod (needs JDK 25)
npm start                builds the launcher and opens it
```

In the launcher, make a profile for Minecraft 26.3 with Rool Client switched on. Rool Client appears in
the game's menus; press the menu key (right shift by default) in a world to open it.

## Everything else

- How to build, test, change versions and publish: [docs/DEVELOPING.md](docs/DEVELOPING.md)
- Running the cosmetics server: [server/README.md](server/README.md)

## What you can do in the launcher

- Several profiles, each with its own mods, Java memory and play time ("12 h 05 m played")
- Install mods and modpacks from Modrinth, update them, share a profile with one code
- Skins, with a preview
- The launcher's background can be a landscape, your newest screenshot, your own picture or video, or a video wallpaper you have in Wallpaper Engine (Settings > Background)
- **Your nickname is yours**: nobody else can change how it looks in Rool. Nothing to sign up for; a recovery code brings it back on a new computer
- **Your character on the home page**, in your skin and with what you wear from Rool: it looks at the mouse, dances while the game gets ready, waves when you click it, and its pets like to be stroked
- **Find the broken mod** (Fabric): the launcher starts the game several times with part of the mods, in a copy of the profile, and names the mod that breaks it, or the two that do not work together
- **Resources**: download resource packs and shaders from Modrinth, switch them on or off per profile and remove them. Shaders need the Iris mod; one button installs it (Fabric profiles)
- **Zip export and import**: Share > Export as .zip saves a full copy of a profile (mods, settings and servers, resource packs, shaders and, if you choose, worlds). Import > Import .zip makes a **new profile** from a zip: one made here, a Modrinth modpack (.mrpack), or an export from another launcher (Prism / MultiMC, CurseForge, Vortex, or any zip of a game folder, with or without a wrapper folder). For other launchers the window first shows the name, version and loader it found so you can correct them. A CurseForge pack lists its mods without containing them, so only its files come along. "Add a zip to this profile" puts a zip into a profile you already have.
- **Import from another launcher** (Import > From another launcher…): finds profiles of Vortex, Prism / MultiMC, CurseForge and the default .minecraft folder, or you pick any folder (one instance, or a folder with several). It reads the Minecraft version and loader, lets you correct them, and copies the mods, settings, resource packs, shaders and worlds you choose into a new profile. The original files are not changed.
- **Library**: screenshots (open, copy, delete), worlds and backups for each profile
- **Quick play**: a button on the Play page joins the server you played last
- **Memory**: chosen automatically (about half of the computer's memory, no more than what is free, 2 to 8 GB); a profile or Settings can set it by hand
- A server list that checks every server by itself (every 30 seconds) and warns when a server runs a different
  Minecraft version than the selected profile
- A banner when a newer launcher is announced

## What you can do in the game

- Move, resize and style the HUD (FPS, ping, coordinates, armor, potions, target, biome, compass, item counter, active mods, memory, day, **Now Playing**)
- **Now Playing** (Windows): shows the song or video playing on your computer (Spotify, YouTube in a browser, any player Windows lists) with a progress bar. Bind keys for play/pause, next and previous in its settings in the Rool menu. It starts a small PowerShell helper only while the element is on.
- Zoom, toggle sneak, Freelook (hold Left Alt), No Hurt Camera
- **Low Fire** (the burning picture sits lower), **Small Items** (smaller held item, with sliders for size and position) **Low Shield**, **Block Outline** (colour, rainbow and thickness of the line around the block you look at), **Chat Tweaks** (times in front of messages, up to 1000 remembered lines, background opacity and text size), **Death Point** (a HUD element and a chat message with where you died last and how far away it is), **Clear Water** (no blue picture under water) and **Clean Screen** (hides the pumpkin and powder snow pictures, the dark edges, the portal swirl and, if you choose, the spyglass frame); Low Fire also has an opacity slider. All under Visuals in the Rool menu, with their sliders in each card
- Pick a **cape** (also moving ones), **wings**, a **hat** and an **extra** in the Rool menu. Each card shows the real 3D model of the item; point at it to see yourself, in your own skin, wearing it. Other Rool Client players see them.
- **Emotes**: press B for a wheel of moves other Rool Client players see. The **Songs** button gives a dance your own music file; it stays on your computer and is never sent anywhere.
- **Wardrobe** (title screen, right column): a rotating model of you wearing your skin. Change your name, pick a skin (the ones saved in the launcher or any PNG you drop on the window), or press Default for a random plain classic skin. The name you set is kept by the launcher, and a skin picked in the launcher is worn in the game automatically.
- The search box of the Rool menu works without a click (just type), finds mods by name, description, category or the name of a setting, takes pasted text and has a clear button.
- Every mod that ships with Rool Client has a card in the Rool menu. Click a card and the mod's own settings open inside the
  Rool menu (when the mod has a settings screen).

## Mods that come with Rool Client

The launcher adds these to Rool Client profiles, in sets you can switch off one by one in Settings > Rool Client:

- **Performance:** Sodium, Lithium, FerriteCore, ImmediatelyFast, Entity Culling, More Culling, BadOptimizations, Krypton, Dynamic FPS, LambDynamicLights, Fast Server Pings, Ixeris, Slipstream
- **Quality of life:** AppleSkin, Jade (with the best tool for a block), Mouse Tweaks, Inventory Profiles Next, Chat Heads, Chat Animation, Held Item Info, Xaero minimap and world map, Enchantment Descriptions, Resourcify. Mod Menu is installed quietly with its buttons hidden: it is how other mods hand over their settings screens.
- **Visuals:** Wavey Capes, 3D Skin Layers, Item Physics, BetterGrass
- **Utility:** Gamma Utils (fullbright), Scroll Tweaks, Effect Timer, Status Effect Bars, Controlling, No Chat Reports
- **Crash tools:** Not Enough Crashes, Debugify, spark

OneConfig and the mods that need it are not used.

Rool Client also contains [JLayer](http://www.javazoom.net/javalayer/javalayer.html) 1.0.1 (LGPL), unchanged and as a jar of its own, to open the .mp3 files you choose.

## Releasing an update

The launcher checks the newest GitHub release at start and every six hours. When it is newer than the running version, the main screen shows an **Update now** button that downloads the installer, installs it and restarts the launcher (Windows and Linux; macOS builds open the release page instead).

1. Raise `version` in `package.json` (for example `0.2.1`).
2. Run `$env:GH_TOKEN = (gh auth token); npm run release` (PowerShell). It builds the client jars and the installer, then publishes a GitHub release with the installer and `latest.yml`, which the launcher needs to update itself.
3. Open the release on GitHub and make sure it is published, not a draft.
