// Profiles from other launchers: finding their instance folders, reading what version and loader they use, and copying
// them into a new profile. Nothing is moved or changed in the other launcher; files are copied.
import AdmZip from 'adm-zip';
import fs from 'fs';
import fsp from 'fs/promises';
import os from 'os';
import path from 'path';
import { Part, PARTS, PART_PATHS, partSizes } from './archive';

export type Loader = 'vanilla' | 'fabric' | 'forge' | 'neoforge';

export interface Found {
  launcher: string; // "Vortex", "Prism / MultiMC", "CurseForge", "Minecraft" or "Folder"
  name: string;
  dir: string; // the instance folder as the other launcher keeps it
  game: string; // the folder with mods, config, saves ... in it
  mc?: string;
  loader?: Loader;
  lv?: string; // loader version, when the other launcher says it
  ramMb?: number;
  sizes: Record<Part, number>;
}

const MC = /^\d+(\.\d+){1,2}([-+._A-Za-z0-9]*)?$/;
const KNOWN = new Set(PARTS.flatMap((p) => PART_PATHS[p]));

const isDir = (p: string) => {
  try {
    return fs.statSync(p).isDirectory();
  } catch {
    return false;
  }
};
const isFile = (p: string) => {
  try {
    return fs.statSync(p).isFile();
  } catch {
    return false;
  }
};
const readJson = (p: string): any => {
  try {
    return JSON.parse(fs.readFileSync(p, 'utf8').replace(/^﻿/, ''));
  } catch {
    return null;
  }
};
const loaderOf = (s: unknown): Loader | undefined => {
  const t = String(s ?? '').toLowerCase();
  if (t.includes('neoforge')) return 'neoforge';
  if (t.includes('fabric')) return 'fabric';
  if (t.includes('forge')) return 'forge';
  if (t === 'vanilla' || t === 'none') return 'vanilla';
  return undefined;
};

/** The folder that holds the game files of an instance, or null when this folder is not an instance. */
function gameFolder(dir: string): string | null {
  for (const sub of ['.minecraft', 'minecraft']) {
    const g = path.join(dir, sub);
    if (isDir(g) && [...KNOWN].some((n) => fs.existsSync(path.join(g, n)))) return g;
  }
  if ([...KNOWN].some((n) => fs.existsSync(path.join(dir, n)))) return dir;
  return null;
}

/** Looks at the jars in mods/ to tell Fabric from Forge from NeoForge. */
function loaderFromMods(game: string): Loader | undefined {
  let names: string[] = [];
  try {
    names = fs.readdirSync(path.join(game, 'mods')).filter((n) => /\.jar$/i.test(n)).slice(0, 12);
  } catch {
    return undefined;
  }
  const votes: Record<string, number> = {};
  for (const n of names) {
    try {
      const entries = new AdmZip(path.join(game, 'mods', n)).getEntries().map((e) => e.entryName);
      if (entries.includes('fabric.mod.json')) votes.fabric = (votes.fabric ?? 0) + 1;
      else if (entries.includes('META-INF/neoforge.mods.toml')) votes.neoforge = (votes.neoforge ?? 0) + 1;
      else if (entries.includes('META-INF/mods.toml')) votes.forge = (votes.forge ?? 0) + 1;
    } catch {
      /* not readable: skip */
    }
  }
  const best = Object.entries(votes).sort((a, b) => b[1] - a[1])[0];
  return best ? (best[0] as Loader) : undefined;
}

/** Reads one instance folder from any launcher this knows about; null when it does not look like an instance. */
export async function readInstance(dir: string): Promise<Found | null> {
  if (!isDir(dir)) return null;
  const base = path.basename(dir);
  let launcher = 'Folder';
  let name = base;
  let mc: string | undefined;
  let loader: Loader | undefined;
  let lv: string | undefined;
  let ramMb: number | undefined;

  const vortex = readJson(path.join(dir, 'instance.json'));
  const prismCfg = isFile(path.join(dir, 'instance.cfg')) ? fs.readFileSync(path.join(dir, 'instance.cfg'), 'utf8') : '';
  const prismPack = readJson(path.join(dir, 'mmc-pack.json'));
  const cf = readJson(path.join(dir, 'minecraftinstance.json'));

  if (vortex && typeof vortex.Version === 'string') {
    launcher = 'Vortex';
    name = String(vortex.Name || base);
    mc = vortex.Version;
    loader = loaderOf(vortex.Loader);
    lv = typeof vortex.LoaderVersion === 'string' ? vortex.LoaderVersion : undefined;
    if (Number(vortex.RamGbOverride) > 0) ramMb = Math.round(Number(vortex.RamGbOverride) * 1024);
  } else if (prismPack && Array.isArray(prismPack.components)) {
    launcher = 'Prism / MultiMC';
    const m = /^name=(.*)$/m.exec(prismCfg);
    if (m) name = m[1].trim() || base;
    for (const c of prismPack.components) {
      if (c.uid === 'net.minecraft') mc = c.version;
      else if (c.uid === 'net.fabricmc.fabric-loader' || c.uid === 'org.quiltmc.quilt-loader') {
        loader = 'fabric';
        lv = c.version;
      } else if (c.uid === 'net.neoforged') {
        loader = 'neoforge';
        lv = c.version;
      } else if (c.uid === 'net.minecraftforge') {
        loader = 'forge';
        lv = c.version;
      }
    }
    loader ??= 'vanilla';
    const ram = /^MaxMemAlloc=(\d+)$/m.exec(prismCfg);
    if (ram) ramMb = Number(ram[1]);
  } else if (cf && typeof cf.gameVersion === 'string') {
    launcher = 'CurseForge';
    name = String(cf.name || base);
    mc = cf.gameVersion;
    const bl = String(cf.baseModLoader?.name ?? '');
    loader = loaderOf(bl) ?? 'vanilla';
    lv = bl.split('-')[1];
  } else if (base === '.minecraft' || base === 'minecraft') {
    launcher = 'Minecraft';
    name = 'Minecraft (default folder)';
  }

  const game = gameFolder(dir);
  if (!game) return null;
  if (!mc && MC.test(base)) mc = base;
  loader ??= loaderFromMods(game);
  const sizes = await partSizes(game);
  return { launcher, name, dir, game, mc: mc && MC.test(mc) ? mc : undefined, loader, lv, ramMb, sizes };
}

/** A folder the user picked: either one instance, or a folder with several (a launcher's "instances" folder). */
export async function findInstances(folder: string): Promise<Found[]> {
  // a folder that carries its own instance file is one instance
  const meta = ['instance.json', 'instance.cfg', 'mmc-pack.json', 'minecraftinstance.json'].some((n) => fs.existsSync(path.join(folder, n)));
  if (meta) {
    const one = await readInstance(folder);
    if (one) return [one];
  }
  const out: Found[] = [];
  const roots = [folder, path.join(folder, 'instances'), path.join(folder, 'profiles'), path.join(folder, 'Instances')];
  const seen = new Set<string>();
  for (const root of roots) {
    if (!isDir(root)) continue;
    for (const n of await fsp.readdir(root).catch(() => [] as string[])) {
      const p = path.join(root, n);
      const key = process.platform === 'linux' ? p : p.toLowerCase(); // Windows and macOS folders do not care about capitals
      if (seen.has(key) || n.startsWith('.') || n === 'cache') continue;
      seen.add(key);
      const f = await readInstance(p);
      if (f) out.push(f);
    }
  }
  if (out.length) return out.slice(0, 200);
  // nothing inside: the folder may itself be a plain game folder (mods, saves ... directly in it)
  const direct = await readInstance(folder);
  return direct ? [direct] : [];
}

/** The folders other launchers use by default on this computer. */
export function knownFolders(): string[] {
  const home = os.homedir();
  const list: string[] = [];
  if (process.platform === 'win32') {
    const roaming = process.env.APPDATA ?? path.join(home, 'AppData', 'Roaming');
    const local = process.env.LOCALAPPDATA ?? path.join(home, 'AppData', 'Local');
    list.push(path.join(roaming, '.minecraft'), path.join(roaming, 'PrismLauncher', 'instances'), path.join(roaming, 'PolyMC', 'instances'), path.join(roaming, 'MultiMC', 'instances'),
      path.join(roaming, 'ModrinthApp', 'profiles'), path.join(home, 'curseforge', 'minecraft', 'Instances'), path.join(home, 'Documents', 'curseforge', 'minecraft', 'Instances'),
      path.join(local, 'Programs', 'PrismLauncher', 'instances'));
  } else if (process.platform === 'darwin') {
    const support = path.join(home, 'Library', 'Application Support');
    list.push(path.join(support, 'minecraft'), path.join(support, 'PrismLauncher', 'instances'), path.join(support, 'PolyMC', 'instances'), path.join(support, 'ModrinthApp', 'profiles'), path.join(home, 'Documents', 'curseforge', 'minecraft', 'Instances'));
  } else {
    list.push(path.join(home, '.minecraft'), path.join(home, '.local', 'share', 'PrismLauncher', 'instances'));
  }
  return list.filter(isDir);
}

/** Every instance found in the default folders of other launchers. */
export async function findKnown(): Promise<Found[]> {
  const out: Found[] = [];
  for (const f of knownFolders()) out.push(...(await findInstances(f)));
  return out;
}

/** Copies the chosen parts of an instance into a new profile folder. onStep is told which part is being copied. */
export async function copyInstance(game: string, dest: string, parts: Part[], onStep: (part: Part, n: number, total: number) => void): Promise<number> {
  await fsp.mkdir(dest, { recursive: true });
  let copied = 0;
  const chosen = PARTS.filter((p) => parts.includes(p));
  for (let i = 0; i < chosen.length; i++) {
    onStep(chosen[i], i, chosen.length);
    for (const rel of PART_PATHS[chosen[i]]) {
      const from = path.join(game, rel);
      if (!fs.existsSync(from)) continue;
      await fsp.cp(from, path.join(dest, rel), {
        recursive: true,
        filter: (src) => !src.endsWith('.part') && path.basename(src) !== 'session.lock',
      });
      copied++;
    }
  }
  return copied;
}
