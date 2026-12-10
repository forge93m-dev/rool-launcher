// Exporting a profile as a .zip and importing one. A zip made here has a small rool-profile.json next to copies of the
// profile's mods, settings, resource packs, shaders and (when asked) worlds. Only those folders are ever read back, and
// every path is checked, so a zip from somewhere else cannot write outside the profile.
import AdmZip from 'adm-zip';
import fs from 'fs';
import fsp from 'fs/promises';
import path from 'path';

export type Part = 'mods' | 'config' | 'resourcepacks' | 'shaderpacks' | 'saves';
export const PARTS: Part[] = ['mods', 'config', 'resourcepacks', 'shaderpacks', 'saves'];

/** What each part is made of, relative to the profile's folder. */
export const PART_PATHS: Record<Part, string[]> = {
  mods: ['mods'],
  config: ['config', 'options.txt', 'servers.dat'],
  resourcepacks: ['resourcepacks'],
  shaderpacks: ['shaderpacks'],
  saves: ['saves'],
};
const TOP_LEVEL = new Set(PARTS.flatMap((p) => PART_PATHS[p]));
export const MANIFEST = 'rool-profile.json';
const MAX_BYTES = 2.5 * 1024 ** 3;
const MAX_ENTRIES = 100_000;

export interface Manifest {
  t: 'rool-profile-zip';
  v: 1;
  name: string;
  mc: string;
  loader: 'vanilla' | 'fabric' | 'forge' | 'neoforge';
  lv?: string;
  color: number;
  ram?: number;
  rc?: boolean;
  parts: Part[];
  exported: string;
}

async function sizeOf(p: string): Promise<number> {
  const st = await fsp.stat(p).catch(() => null);
  if (!st) return 0;
  if (!st.isDirectory()) return st.size;
  let total = 0;
  for (const n of await fsp.readdir(p)) total += await sizeOf(path.join(p, n));
  return total;
}

/** How large each part is, so the window can show it before anything is written. */
export async function partSizes(gameDir: string): Promise<Record<Part, number>> {
  const out = {} as Record<Part, number>;
  for (const part of PARTS) {
    let n = 0;
    for (const rel of PART_PATHS[part]) n += await sizeOf(path.join(gameDir, rel));
    out[part] = n;
  }
  return out;
}

/** Writes the zip. skipFile names a file that is left out (the launcher puts Rool Client back by itself). */
export async function exportZip(gameDir: string, manifest: Manifest, dest: string, skipFile?: string): Promise<{ files: number; bytes: number }> {
  const sizes = await partSizes(gameDir);
  const bytes = manifest.parts.reduce((a, p) => a + sizes[p], 0);
  if (bytes > MAX_BYTES) throw new Error('This is too large for one zip (over 2.5 GB). Leave out the worlds.');
  const zip = new AdmZip();
  let files = 0;
  const add = async (rel: string) => {
    const abs = path.join(gameDir, rel);
    const st = await fsp.stat(abs).catch(() => null);
    if (!st) return;
    if (st.isDirectory()) {
      for (const n of await fsp.readdir(abs)) await add(path.posix.join(rel.split(path.sep).join('/'), n));
      return;
    }
    if (rel.endsWith('.part') || (skipFile && rel === skipFile)) return;
    zip.addLocalFile(abs, path.posix.dirname(rel) === '.' ? '' : path.posix.dirname(rel));
    files++;
  };
  for (const part of manifest.parts) for (const rel of PART_PATHS[part]) await add(rel);
  zip.addFile(MANIFEST, Buffer.from(JSON.stringify(manifest, null, 2)));
  await fsp.mkdir(path.dirname(dest), { recursive: true });
  await zip.writeZipPromise(dest);
  return { files, bytes };
}

export type ZipKind = 'rool' | 'modrinth' | 'curseforge' | 'files' | 'unknown';
export type Loader = 'vanilla' | 'fabric' | 'forge' | 'neoforge';

export interface ZipInfo {
  kind: ZipKind;
  manifest?: Manifest;
  /** Where the game files start inside the zip (a wrapper folder, .minecraft/ or overrides/), "" for the top. */
  strip: string;
  /** What the zip says about the profile; any of it can be missing. */
  meta: { name?: string; mc?: string; loader?: Loader; lv?: string; ramMb?: number };
  /** Which launcher made it, for the window. */
  from?: string;
  /** Mods a CurseForge pack lists but does not contain. */
  listedMods?: number;
}

const loaderOf = (s: unknown): Loader | undefined => {
  const t = String(s ?? '').toLowerCase();
  return t.includes('neoforge') ? 'neoforge' : t.includes('fabric') || t.includes('quilt') ? 'fabric' : t.includes('forge') ? 'forge' : t === 'vanilla' ? 'vanilla' : undefined;
};
const asJson = (text: string): any => {
  try {
    return JSON.parse(text.replace(/^\uFEFF/, ''));
  } catch {
    return null;
  }
};

/** What kind of zip this is, from its table of contents and its small description files. */
export function analyzeZip(file: string): ZipInfo {
  const none: ZipInfo = { kind: 'unknown', strip: '', meta: {} };
  let zip: AdmZip;
  try {
    zip = new AdmZip(file);
  } catch {
    return none;
  }
  const names = zip.getEntries().filter((e) => !e.isDirectory).map((e) => e.entryName.replace(/\\/g, '/')).filter((n) => !n.startsWith('__MACOSX/'));
  const set = new Set(names);
  // some launchers wrap everything in one folder named after the instance
  const tops = new Set(names.map((n) => n.split('/')[0]));
  const prefixes = [''];
  if (tops.size === 1) {
    const only = [...tops][0];
    if (names.every((n) => n.startsWith(only + '/'))) prefixes.push(only + '/');
  }
  const text = (p: string) => zip.readAsText(p);
  const has = (p: string) => set.has(p);
  const anyUnder = (p: string) => names.some((n) => n.startsWith(p));
  const known = (p: string) => names.some((n) => n.startsWith(p) && TOP_LEVEL.has(n.slice(p.length).split('/')[0]));

  for (const p of prefixes) {
    if (has(p + MANIFEST)) {
      const m = parseManifest(text(p + MANIFEST));
      return m ? { kind: 'rool', manifest: m, strip: p, meta: { name: m.name, mc: m.mc, loader: m.loader, lv: m.lv, ramMb: m.ram }, from: 'Rool Launcher' } : none;
    }
    if (has(p + 'modrinth.index.json')) return { kind: 'modrinth', strip: p, meta: {}, from: 'Modrinth' };
    if (has(p + 'manifest.json')) {
      const o = asJson(text(p + 'manifest.json'));
      if (o && o.minecraft) {
        const ml = (o.minecraft.modLoaders ?? []).find((x: any) => x.primary) ?? (o.minecraft.modLoaders ?? [])[0];
        const id = String(ml?.id ?? '');
        return {
          kind: 'curseforge', strip: p + (typeof o.overrides === 'string' && o.overrides ? o.overrides : 'overrides') + '/',
          meta: { name: typeof o.name === 'string' ? o.name : undefined, mc: o.minecraft.version, loader: loaderOf(id) ?? 'vanilla', lv: id.split('-')[1] },
          from: 'CurseForge', listedMods: Array.isArray(o.files) ? o.files.length : 0,
        };
      }
    }
    if (has(p + 'instance.cfg') || has(p + 'mmc-pack.json')) {
      const game = anyUnder(p + '.minecraft/') ? p + '.minecraft/' : anyUnder(p + 'minecraft/') ? p + 'minecraft/' : p;
      const cfg = has(p + 'instance.cfg') ? text(p + 'instance.cfg') : '';
      const pack = has(p + 'mmc-pack.json') ? asJson(text(p + 'mmc-pack.json')) : null;
      const meta: ZipInfo['meta'] = { loader: 'vanilla' };
      const nm = /^name=(.*)$/m.exec(cfg);
      if (nm) meta.name = nm[1].trim();
      const ram = /^MaxMemAlloc=(\d+)$/m.exec(cfg);
      if (ram) meta.ramMb = Number(ram[1]);
      for (const c of pack?.components ?? []) {
        if (c.uid === 'net.minecraft') meta.mc = c.version;
        else if (c.uid === 'net.fabricmc.fabric-loader' || c.uid === 'org.quiltmc.quilt-loader') Object.assign(meta, { loader: 'fabric', lv: c.version });
        else if (c.uid === 'net.neoforged') Object.assign(meta, { loader: 'neoforge', lv: c.version });
        else if (c.uid === 'net.minecraftforge') Object.assign(meta, { loader: 'forge', lv: c.version });
      }
      return { kind: 'files', strip: game, meta, from: 'Prism / MultiMC' };
    }
    if (has(p + 'instance.json')) {
      const o = asJson(text(p + 'instance.json'));
      if (o && typeof o.Version === 'string') {
        return { kind: 'files', strip: p, meta: { name: o.Name, mc: o.Version, loader: loaderOf(o.Loader), lv: o.LoaderVersion, ramMb: Number(o.RamGbOverride) > 0 ? Math.round(o.RamGbOverride * 1024) : undefined }, from: 'Vortex' };
      }
    }
    if (has(p + 'minecraftinstance.json')) {
      const o = asJson(text(p + 'minecraftinstance.json'));
      if (o && typeof o.gameVersion === 'string') {
        const bl = String(o.baseModLoader?.name ?? '');
        return { kind: 'files', strip: p, meta: { name: o.name, mc: o.gameVersion, loader: loaderOf(bl) ?? 'vanilla', lv: bl.split('-')[1] }, from: 'CurseForge' };
      }
    }
  }
  // a plain zip of a game folder (mods, config, saves ... directly in it, or inside .minecraft/)
  for (const p of prefixes) {
    for (const sub of ['', '.minecraft/', 'minecraft/']) {
      if (known(p + sub)) {
        const wrapper = p.replace(/\/$/, '');
        const base = wrapper ? wrapper : path.basename(file).replace(/\.zip$/i, '');
        const ver = /^\d+(\.\d+){1,2}$/.exec(base) ? base : undefined;
        return { kind: 'files', strip: p + sub, meta: { name: base, mc: ver }, from: 'a zip file' };
      }
    }
  }
  return none;
}

/** Kept for callers that only need the kind and the Rool manifest. */
export function inspectZip(file: string): { kind: ZipKind; manifest?: Manifest } {
  const i = analyzeZip(file);
  return { kind: i.kind, manifest: i.manifest };
}

function parseManifest(text: string): Manifest | null {
  try {
    const o = JSON.parse(text);
    if (!o || o.t !== 'rool-profile-zip' || o.v !== 1 || typeof o.name !== 'string' || typeof o.mc !== 'string') return null;
    if (!/^[0-9A-Za-z._+-]{1,48}$/.test(o.mc)) return null;
    const loaders = ['vanilla', 'fabric', 'forge', 'neoforge'];
    return {
      t: 'rool-profile-zip',
      v: 1,
      name: o.name.slice(0, 32),
      mc: o.mc,
      loader: loaders.includes(o.loader) ? o.loader : 'vanilla',
      lv: typeof o.lv === 'string' && /^[0-9A-Za-z._+-]{1,48}$/.test(o.lv) ? o.lv : undefined,
      color: Number.isFinite(o.color) ? ((Math.round(o.color) % 360) + 360) % 360 : 150,
      ram: Number.isFinite(o.ram) && o.ram >= 512 && o.ram <= 65536 ? Math.round(o.ram) : undefined,
      rc: o.rc === true,
      parts: Array.isArray(o.parts) ? o.parts.filter((p: unknown): p is Part => PARTS.includes(p as Part)) : [],
      exported: String(o.exported ?? ''),
    };
  } catch {
    return null;
  }
}

/**
 * Copies the files of a zip into a profile's folder. Only the known folders and files are taken (mods, config,
 * resourcepacks, shaderpacks, saves, options.txt, servers.dat); anything else, and any path that leaves the folder, is skipped.
 */
export async function extractInto(file: string, gameDir: string, strip = ''): Promise<{ files: number; skipped: number }> {
  const zip = new AdmZip(file);
  const entries = zip.getEntries();
  if (entries.length > MAX_ENTRIES) throw new Error('This zip has too many files.');
  const root = path.resolve(gameDir);
  let total = 0;
  for (const e of entries) total += e.header.size;
  if (total > MAX_BYTES * 2) throw new Error('This zip is too large to import.');
  let files = 0;
  let skipped = 0;
  for (const e of entries) {
    if (e.isDirectory) continue;
    const full = e.entryName.replace(/\\/g, '/');
    if (strip && !full.startsWith(strip)) {
      if (full !== strip + MANIFEST && !full.startsWith('__MACOSX/')) skipped++;
      continue;
    }
    const rel = full.slice(strip.length);
    const parts = rel.split('/');
    if (rel.startsWith('/') || /^[A-Za-z]:/.test(rel) || parts.some((p) => p === '..' || p === '') || !TOP_LEVEL.has(parts[0])) {
      if (rel !== MANIFEST) skipped++;
      continue;
    }
    const dest = path.resolve(root, ...parts);
    if (dest !== root && !dest.startsWith(root + path.sep)) {
      skipped++;
      continue;
    }
    await fsp.mkdir(path.dirname(dest), { recursive: true });
    await fsp.writeFile(dest + '.part', e.getData());
    await fsp.rename(dest + '.part', dest);
    files++;
  }
  return { files, skipped };
}

export const exists = (p: string) => fs.existsSync(p);
