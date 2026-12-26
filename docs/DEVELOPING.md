# Developing

## What you need

- Node.js 20 or newer
- JDK 25 on the PATH (only for the game mod)
- Git is not required; this folder is not a repository yet

## Build and run

| Command | What it does |
| --- | --- |
| `npm install` | Installs the launcher's packages |
| `npm start` | Compiles the launcher (TypeScript to `dist/`) and opens it |
| `npm run build:client` | Builds the mod for every supported Minecraft version (26.4, 26.3, 26.2, 26.1, 1.21.11) into `client/rool-client-mc<version>.jar`; `npm run build:client -- 26.2` builds one. The launcher ships these and installs the matching one into a profile |
| `npm run dist` | Makes the installer with electron-builder |

The launcher copies `client/rool-client.jar` into a profile every time you press Play, so after changing the mod
run `npm run build:client` and start the game again.

## Tests

| Command | What it checks |
| --- | --- |
| `npm test` | Compiles, then runs `test/`: the cosmetics server's API (slots, one-request updates, pictures, updates) and the launcher's logic (version comparing, update check, share codes, server addresses, crash analyser) |
| `npm run check:game` | Starts the real game with Rool Client, opens the menus and a test world, takes pictures into the instance's `screenshots` folder and prints what the mod logged |
| `npm run check:game -- --cosmetics` | The same, plus a private cosmetics server: picks a cape, wings and a hat and takes pictures from behind, the front and of the Cosmetics page |

`check:game` needs an instance whose `mods` folder already has Fabric API (start a Rool Client profile from the
launcher once). Give it another instance with `--dir <folder>`. The game must not be running, because the game's
files are locked while it is open.

The game test is a look-and-see test: open the pictures and check them. The mod's test hooks live in
`RoolClient.java` (`cosmeticTest`, the cape-test block) and only run with their `-Droolclient.*` flags.

## Moving to a new Minecraft version

```
npm run bump:minecraft -- 26.4 --dry     shows the Fabric versions it found
npm run bump:minecraft -- 26.4           changes gradle.properties and the supported-version check in src/roolclient.ts
npm run build:client                     the compiler lists what Mojang renamed
npm test
npm run check:game -- --cosmetics
```

Expect to fix some mixins: Minecraft 26.x has no obfuscation, but classes and methods still move. The mixins are in
`client/rool-client/src/client/java/dev/rool/client/mixin/`. `javap -p -cp <minecraft jar> <class>` shows a class's
members when you need to look something up.

## Supporting another Minecraft version

Rool Client has one jar per Minecraft version. The code in `src/client` is shared; what differs between versions lives in `src/compat/<variant>` (a `Compat` class plus the mixins that target moved classes, with their own `roolclient.compat.mixins.json`).

1. Add the version to `targets` in `client/rool-client/build.gradle` (Fabric API version, compat folder name).
2. Copy the nearest `src/compat/` folder and fix what the compiler reports. `javap -p` on the game jar shows members.
3. Add the version to `CLIENT_VERSIONS` in `src/roolclient.ts` and to `ALL` in `scripts/build-client.js`.
4. `npm run build:client -- <ver>`, then `node scripts/game-check.js --mc <ver> --cosmetics --cosmenu --dir <folder>` and look at the screenshots.

Known limits: on 26.1 the 3D previews in the menus are a flat picture and Low Fire has no opacity. Minecraft 1.21.x and older are obfuscated, use Java 21/17 and a different render API, so they need a separate port, not just a compat folder.

## Announcing a new version

The launcher and the game read `data/updates.json` on the cosmetics server (see `server/README.md`). Change the
version there when a new build is ready and both show an "update available" notice. The server must be restarted
only when its own code changes, not for this file.

## The cosmetics, in one picture

```
server  <--PUT /v1/me--  game
                    (Rool menu, Cosmetics)
```

The launcher has no cosmetics page: everything is chosen in the game. Nicknames are owned: `src/account.ts` keeps the player's key (locked by Windows) and signs the tickets the game sends. Details are in `server/README.md`.

## Where things are

- `src/main.ts` the launcher's main process: profiles, starting the game, play time, update check
- `renderer/app.js` every launcher page
- `client/rool-client/src/client/java/dev/rool/client/` the mod: `RoolMenuScreen` (menu), `HudFeatures` (HUD elements),
  `CapeStore` (what players wear), `CosmeticModels` and `CosmeticLayer` (wings and hats), `UpdateNotice`
- `server/index.js` the whole cosmetics server

## Rool Look

The colour styles are post-effect files made by `node scripts/gen-look.js` (one per style, level and glow setting) with the shaders in `client/rool-client/src/client/resources/assets/roolclient/shaders/post/`. Change the numbers in the script, run it, and rebuild the client.
