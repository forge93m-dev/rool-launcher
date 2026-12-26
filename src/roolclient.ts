import crypto from 'crypto';
import fs from 'fs';
import fsp from 'fs/promises';
import path from 'path';
import { compareVersions } from './updates';
import * as modrinth from './modrinth';

/**
 * The Minecraft versions Rool Client is built for. Each has its own jar, client/rool-client-mc<version>.jar, because the
 * game's code differs from version to version. A new version is added here, in client/rool-client/build.gradle and in a
 * src/compat/<variant> folder of the mod (see docs/DEVELOPING.md).
 */
export const CLIENT_VERSIONS = ['26.4', '26.3', '26.2', '26.1', '1.21.11', '1.21.10', '1.21.9', '1.21.4', '1.21.1'];
export const CLIENT_MC = new RegExp('^(' + CLIENT_VERSIONS.map((v) => v.replace(/\./g, '\\.')).join('|') + ')(\\.\\d+)?$');
/** The name the mod has inside a profile's mods folder, whatever its version. */
export const CLIENT_JAR_NAME = 'rool-client.jar';

/** Versions that have no jar of their own but run on the one of a neighbour. */
const JAR_FOR: Record<string, string> = { '1.21.9': '1.21.10' };

/** Which of the built versions a Minecraft version uses (26.3.1 uses 26.3), or undefined. */
export const clientBase = (mc: string) => CLIENT_VERSIONS.find((v) => mc === v || mc.startsWith(v + '.'));

/** The mod jar that ships with the launcher for a Minecraft version (client/rool-client-mc<version>.jar). */
export function bundledJar(mc?: string): string {
  const base = mc ? clientBase(mc) : undefined;
  const dir = path.join(__dirname, '..', 'client');
  const own = path.join(dir, base ? 'rool-client-mc' + (JAR_FOR[base] || base) + '.jar' : CLIENT_JAR_NAME);
  // older checkouts only have client/rool-client.jar, which is the 26.3 build
  return base === '26.3' && !fs.existsSync(own) ? path.join(dir, CLIENT_JAR_NAME) : own;
}

/** Whether a jar is there for this Minecraft version (or for any version when none is given). */
export const clientAvailable = (mc?: string) => (mc ? fs.existsSync(bundledJar(mc)) : CLIENT_VERSIONS.some((v) => fs.existsSync(bundledJar(v))));
/** The oldest Fabric Loader Rool Client runs on (its fabric.mod.json asks for it). */
export const MIN_FABRIC_LOADER = '0.20.1';

/** True when a pinned Fabric Loader version is too old for Rool Client, so the pin has to go. */
export const pinTooOldForClient = (pinned?: string) => !!pinned && compareVersions(pinned, MIN_FABRIC_LOADER) < 0;

export const clientSupports = (mc: string) => CLIENT_MC.test(mc);

/** Mods that make the game faster. Installed next to Rool Client unless the player turns the bundle off. */
export const PERFORMANCE_MODS: { slug: string; file: RegExp }[] = [
  { slug: 'sodium', file: /^sodium/i },
  { slug: 'lithium', file: /^lithium/i },
  { slug: 'ferrite-core', file: /^ferritecore/i },
  { slug: 'immediatelyfast', file: /^immediatelyfast/i },
  { slug: 'entityculling', file: /^entityculling/i },
  { slug: 'moreculling', file: /^moreculling/i },
  { slug: 'badoptimizations', file: /^badoptimizations/i },
  { slug: 'krypton', file: /^krypton/i },
  { slug: 'dynamic-fps', file: /^dynamic-fps/i },
  { slug: 'lambdynamiclights', file: /^lambdynamiclights/i },
  { slug: 'fastserverpings', file: /^fastserverpings/i },
  { slug: 'ixeris', file: /^ixeris/i },
  { slug: 'slipstream', file: /^slipstream/i },
];

/** Everyday helpers: nothing here changes how the game plays, they only show more or tidy things up. */
export const QUALITY_MODS: { slug: string; file: RegExp }[] = [
  { slug: 'appleskin', file: /^appleskin/i },
  { slug: 'jade', file: /^jade/i },
  { slug: 'mouse-tweaks', file: /^mousetweaks/i },
  { slug: 'inventory-profiles-next', file: /^inventoryprofilesnext/i },
  { slug: 'chat-heads', file: /^chat[_-]heads/i },
  { slug: 'chatanimation', file: /^chatanimation/i },
  { slug: 'held-item-info', file: /^held-item-info/i },
  { slug: 'xaeros-minimap', file: /^xaerominimap/i },
  { slug: 'xaeros-world-map', file: /^xaeroworldmap/i },
  { slug: 'enchantment-descriptions', file: /^enchantmentdescriptions/i },
  { slug: 'resourcify', file: /^resourcify/i },
  // Not shown anywhere: it lets Rool Client open other mods' settings screens, so its own buttons are switched off below.
  { slug: 'modmenu', file: /^modmenu/i },
];

/**
 * Jade shows which tool breaks a block fastest once "Effective Tool" is on. Written only when Jade has no
 * settings file yet, so a choice the player makes later is never overwritten.
 */
async function ensureJadeConfig(gameDir: string) {
  const file = path.join(gameDir, 'config', 'jade', 'jade.json');
  if (fs.existsSync(file)) return;
  await fsp.mkdir(path.dirname(file), { recursive: true });
  await fsp.writeFile(file, JSON.stringify({ plugin: { minecraft: { harvest_tool: true, 'harvest_tool.effective_tool': true, breaking_progress: true } } }, null, 2));
}

/** Mods that change how the game looks. */
export const VISUAL_MODS: { slug: string; file: RegExp }[] = [
  { slug: 'wavey-capes', file: /^waveycapes/i },
  { slug: '3dskinlayers', file: /^skinlayers3d/i },
  { slug: 'itemphysic-lite', file: /^itemphysic/i },
  { slug: 'lambdabettergrass', file: /^lambdabettergrass/i },
  { slug: 'iris', file: /^iris/i },
];

/** Small tools for everyday play. */
export const UTILITY_MODS: { slug: string; file: RegExp }[] = [
  { slug: 'gamma-utils', file: /^gamma-utils/i },
  { slug: 'scrolltweaks', file: /^scrolltweaks/i },
  { slug: 'effecttimerplus', file: /^effecttimerplus/i },
  { slug: 'status-effect-bars', file: /^status-effect-bars/i },
  { slug: 'controlling', file: /^controlling/i },
  { slug: 'no-chat-reports', file: /^nochatreports/i },
];

/** Fix bugs and help find what went wrong when the game crashes. */
export const CRASH_MODS: { slug: string; file: RegExp }[] = [
  { slug: 'notenoughcrashes', file: /^notenoughcrashes/i },
  { slug: 'debugify', file: /^debugify/i },
  { slug: 'spark', file: /^spark/i },
];

/** Installs the mods of a set that are not in the folder yet, several at a time. A failed download never stops the game from starting. */
async function installSet(set: { slug: string; file: RegExp }[], modsDir: string, mc: string) {
  const have = (await fsp.readdir(modsDir)).filter((n) => /\.jar(\.disabled)?$/.test(n)); // one that was turned off stays off
  const todo = set.filter((m) => !have.some((n) => m.file.test(n)));
  if (!todo.length) return;
  // A mod with no release for this version yet is asked for again after six hours, not on every start.
  const file = path.join(modsDir, '..', 'rool-not-released.json');
  let missing: Record<string, number> = {};
  try {
    missing = JSON.parse(await fsp.readFile(file, 'utf8'));
  } catch {
    /* none yet */
  }
  const queue = todo.filter((m) => !(Date.now() - (missing[mc + '/' + m.slug] ?? 0) < 6 * 3600_000));
  let changed = false;
  const worker = async () => {
    for (let m = queue.shift(); m; m = queue.shift()) {
      try {
        await modrinth.install(m.slug, mc, 'fabric', modsDir);
      } catch (e) {
        if (!/No fabric version of this mod exists/.test(String(e))) continue; // offline: try again next time
        missing[mc + '/' + m.slug] = Date.now();
        changed = true;
      }
    }
  };
  await Promise.all([worker(), worker(), worker(), worker(), worker(), worker()]);
  if (changed) await fsp.writeFile(file, JSON.stringify(missing)).catch(() => undefined);
}

/** Mod Menu is only a helper here: its buttons on the title and pause screens stay hidden. Written once, when there is no file yet. */
async function ensureModMenuConfig(gameDir: string) {
  const file = path.join(gameDir, 'config', 'modmenu.json');
  if (fs.existsSync(file)) return;
  await fsp.mkdir(path.dirname(file), { recursive: true });
  await fsp.writeFile(file, JSON.stringify({ modify_title_screen: false, modify_game_menu: false, update_checker: false }, null, 2));
}

/**
 * OneConfig (the Polyfrost library, with its own menu) and the mods that need it are not part of Rool Client:
 * jars left by older builds are removed, because OneConfig would not start without them being removed together.
 */
const POLYFROST_JARS = /^(oneconfig|compose-bundle|poly(crosshair|hitbox|nametag|blur|time|weather|sprint)|crashpatch|blockhighlight|colorsaturation|damagetint|fovchanger|overflowanimations|overflowparticles)[-_.0-9+]/i;
async function removePolyfrost(modsDir: string) {
  for (const n of await fsp.readdir(modsDir).catch(() => [] as string[])) {
    if (/[.]jar([.]disabled)?$/i.test(n) && POLYFROST_JARS.test(n)) await fsp.rm(path.join(modsDir, n), { force: true });
  }
}

const sha1 = async (file: string) => crypto.createHash('sha1').update(await fsp.readFile(file)).digest('hex');

/**
 * Makes the instance's mods folder match the profile: installs (or updates) the Rool Client jar and
 * Fabric API when the profile uses the client, and removes the jar when it does not.
 */
export async function syncRoolClient(o: { gameDir: string; enabled: boolean; mc: string; loader?: string; performance?: boolean; quality?: boolean; visuals?: boolean; utility?: boolean; crash?: boolean }): Promise<'installed' | 'updated' | 'same' | 'off'> {
  const modsDir = path.join(o.gameDir, 'mods');
  const target = path.join(modsDir, CLIENT_JAR_NAME);
  const wanted = o.enabled && o.loader === 'fabric' && clientSupports(o.mc) && clientAvailable(o.mc);
  if (!wanted) {
    await fsp.rm(target, { force: true });
    await fsp.rm(target + '.disabled', { force: true });
    return 'off';
  }
  await fsp.mkdir(modsDir, { recursive: true });
  await fsp.rm(target + '.disabled', { force: true });
  // An older Rool Client build saved an invalid key (key.keyboard.-1) into options.txt, which crashes
  // the game when a world loads. Drop any such negative key binding before launching.
  const optionsFile = path.join(o.gameDir, 'options.txt');
  if (fs.existsSync(optionsFile)) {
    const text = await fsp.readFile(optionsFile, 'utf8');
    const cleaned = text.split(/\r?\n/).filter((l) => !/^key_[^:]+:key\.keyboard\.-\d+$/.test(l)).join('\n');
    if (cleaned !== text) await fsp.writeFile(optionsFile, cleaned);
  }
  const source = bundledJar(o.mc);
  const had = fs.existsSync(target);
  let result: 'installed' | 'updated' | 'same' = 'same';
  if (!had || (await sha1(target)) !== (await sha1(source))) {
    await fsp.copyFile(source, target);
    result = had ? 'updated' : 'installed';
  }
  const hasFabricApi = (await fsp.readdir(modsDir)).some((n) => /^fabric-api.*\.jar$/i.test(n));
  if (!hasFabricApi) {
    // Required by Rool Client. If this fails (offline) the game reports the missing dependency.
    await modrinth.install('fabric-api', o.mc, 'fabric', modsDir).catch(() => undefined);
  }
  if (o.performance) await installSet(PERFORMANCE_MODS, modsDir, o.mc);
  if (o.visuals) await installSet(VISUAL_MODS, modsDir, o.mc);
  if (o.utility) await installSet(UTILITY_MODS, modsDir, o.mc);
  if (o.crash) await installSet(CRASH_MODS, modsDir, o.mc);
  await removePolyfrost(modsDir);
  if (o.quality) {
    await installSet(QUALITY_MODS, modsDir, o.mc);
    await ensureJadeConfig(o.gameDir).catch(() => undefined);
    await ensureModMenuConfig(o.gameDir).catch(() => undefined);
  }
  return result;
}
