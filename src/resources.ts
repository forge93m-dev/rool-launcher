// Resource packs and shader packs: what is installed in a profile, which one is in use, and downloading new ones from
// Modrinth. Resource packs go to resourcepacks/, shaders to shaderpacks/ (Iris reads them).
import crypto from 'crypto';
import fs from 'fs';
import fsp from 'fs/promises';
import path from 'path';
import { api, hitInfo, UA } from './modrinth';
import AdmZip from 'adm-zip';

/* eslint-disable @typescript-eslint/no-explicit-any */
export type Kind = 'resourcepack' | 'shader';
const FOLDER: Record<Kind, string> = { resourcepack: 'resourcepacks', shader: 'shaderpacks' };
const LOADERS: Record<Kind, string[]> = { resourcepack: ['minecraft'], shader: ['iris'] };

export const packDir = (gameDir: string, kind: Kind) => path.join(gameDir, FOLDER[kind]);

export interface PackInfo {
  file: string;
  size: number;
  folder: boolean;
  /** The pack's own picture (pack.png) as a data URL, or null. */
  icon: string | null;
}

/** Reads pack.png from a resource pack (zip or folder). Shader packs have none. */
async function packIcon(full: string, folder: boolean): Promise<string | null> {
  try {
    let data: Buffer | null = null;
    if (folder) data = await fsp.readFile(path.join(full, 'pack.png')).catch(() => null);
    else data = new AdmZip(full).getEntry('pack.png')?.getData() ?? null;
    return data && data.length < 600_000 ? 'data:image/png;base64,' + data.toString('base64') : null;
  } catch {
    return null;
  }
}

export async function listPacks(gameDir: string, kind: Kind): Promise<PackInfo[]> {
  const dir = packDir(gameDir, kind);
  let names: string[] = [];
  try {
    names = await fsp.readdir(dir);
  } catch {
    return [];
  }
  const out: PackInfo[] = [];
  for (const file of names) {
    if (file.startsWith('.') || file.endsWith('.part')) continue;
    const st = await fsp.stat(path.join(dir, file)).catch(() => null);
    if (!st) continue;
    if (st.isDirectory() || /\.zip$/i.test(file)) {
      const full = path.join(dir, file);
      out.push({ file, size: st.isDirectory() ? 0 : st.size, folder: st.isDirectory(), icon: kind === 'resourcepack' ? await packIcon(full, st.isDirectory()) : null });
    }
  }
  return out.sort((a, b) => a.file.localeCompare(b.file));
}

const safeName = (file: string) => {
  const name = path.basename(String(file));
  if (!name || name.startsWith('.')) throw new Error('Not a pack file');
  return name;
};

export async function removePack(gameDir: string, kind: Kind, file: string) {
  const name = safeName(file);
  await fsp.rm(path.join(packDir(gameDir, kind), name), { recursive: true, force: true });
  if (kind === 'resourcepack') await setResourcePack(gameDir, name, false);
  else if ((await activeShader(gameDir)) === name) await setShader(gameDir, null);
}

/* ------------------------------------------------------------------ search and download */

export interface PackHit {
  id: string;
  title: string;
  description: string;
  icon: string | null;
  downloads: number;
  author: string;
  banner: string | null;
  tags: string[];
  follows: number;
  updated: number;
}

/** Looks packs up on Modrinth. With anyVersion the Minecraft version is not required to match (many packs are not re-marked for every version). */
export async function searchPacks(kind: Kind, query: string, mc: string, anyVersion: boolean, offset = 0): Promise<{ hits: PackHit[]; total: number }> {
  const facets: string[][] = [[`project_type:${kind}`]];
  if (!anyVersion) facets.push([`versions:${mc}`]);
  const q = new URLSearchParams({ query, facets: JSON.stringify(facets), limit: '20', offset: String(offset), index: query ? 'relevance' : 'downloads' });
  const d = await api(`/search?${q}`);
  return {
    total: d.total_hits,
    hits: d.hits.map(hitInfo),
  };
}

/** Downloads the newest release of a pack. Returns the file name and whether the pack is marked for this Minecraft version. */
export async function installPack(kind: Kind, projectId: string, mc: string, gameDir: string): Promise<{ file: string; compatible: boolean }> {
  if (!/^[A-Za-z0-9]{6,12}$/.test(projectId)) throw new Error('Invalid project');
  const find = async (withVersion: boolean, withLoader: boolean): Promise<any[]> => {
    const q = new URLSearchParams();
    if (withVersion) q.set('game_versions', JSON.stringify([mc]));
    if (withLoader) q.set('loaders', JSON.stringify(LOADERS[kind]));
    return api(`/project/${projectId}/version?${q}`);
  };
  let compatible = true;
  let versions = await find(true, true);
  if (!versions.length) versions = await find(true, false);
  if (!versions.length) {
    compatible = false;
    versions = await find(false, true);
    if (!versions.length) versions = await find(false, false);
  }
  const v = versions.find((x) => x.version_type === 'release') ?? versions[0];
  if (!v) throw new Error('This pack has no downloadable version');
  const f = v.files.find((x: any) => x.primary) ?? v.files[0];
  const name = path.basename(f.filename);
  if (!/\.zip$/i.test(name)) throw new Error('This download is not a .zip pack');
  const dir = packDir(gameDir, kind);
  const dest = path.join(dir, name);
  await fsp.mkdir(dir, { recursive: true });
  if (!fs.existsSync(dest)) {
    const res = await fetch(f.url, { headers: { 'User-Agent': UA }, signal: AbortSignal.timeout(300_000) });
    if (!res.ok) throw new Error(`Download failed (${res.status})`);
    const buf = Buffer.from(await res.arrayBuffer());
    if (crypto.createHash('sha1').update(buf).digest('hex') !== f.hashes.sha1) throw new Error('The downloaded file is damaged, try again');
    await fsp.writeFile(dest + '.part', buf);
    await fsp.rename(dest + '.part', dest);
  }
  return { file: name, compatible };
}

/* ------------------------------------------------------------------ which pack is in use */

const optionsFile = (gameDir: string) => path.join(gameDir, 'options.txt');

function readPackList(text: string): string[] {
  const line = text.split(/\r?\n/).find((l) => l.startsWith('resourcePacks:'));
  if (!line) return ['vanilla'];
  try {
    const list = JSON.parse(line.slice('resourcePacks:'.length));
    return Array.isArray(list) ? list.map(String) : ['vanilla'];
  } catch {
    return ['vanilla'];
  }
}

/** The resource packs the game will load, by file name. */
export async function activeResourcePacks(gameDir: string): Promise<string[]> {
  const text = await fsp.readFile(optionsFile(gameDir), 'utf8').catch(() => '');
  return readPackList(text).filter((p) => p.startsWith('file/')).map((p) => p.slice(5));
}

/** Turns a resource pack on (it goes on top of the others) or off, by editing options.txt. */
export async function setResourcePack(gameDir: string, file: string, on: boolean) {
  const name = safeName(file);
  const text = await fsp.readFile(optionsFile(gameDir), 'utf8').catch(() => '');
  let list = readPackList(text).filter((p) => p !== `file/${name}`);
  if (on) list.push(`file/${name}`);
  if (!list.includes('vanilla')) list = ['vanilla', ...list];
  const next = `resourcePacks:${JSON.stringify(list)}`;
  const lines = text ? text.split(/\r?\n/) : [];
  const at = lines.findIndex((l) => l.startsWith('resourcePacks:'));
  if (at >= 0) lines[at] = next;
  else lines.push(next);
  await fsp.writeFile(optionsFile(gameDir), lines.filter((l, i) => l !== '' || i < lines.length - 1).join('\n') + '\n');
}

const irisFile = (gameDir: string) => path.join(gameDir, 'config', 'iris.properties');

export async function activeShader(gameDir: string): Promise<string | null> {
  const text = await fsp.readFile(irisFile(gameDir), 'utf8').catch(() => '');
  const enabled = /^enableShaders\s*=\s*true\s*$/m.test(text);
  const pack = /^shaderPack\s*=\s*(.+?)\s*$/m.exec(text);
  return enabled && pack ? pack[1] : null;
}

/** Chooses the shader Iris loads (null turns shaders off). */
export async function setShader(gameDir: string, file: string | null) {
  const name = file === null ? null : safeName(file);
  const text = await fsp.readFile(irisFile(gameDir), 'utf8').catch(() => '');
  const keep = text.split(/\r?\n/).filter((l) => l.trim() && !/^(shaderPack|enableShaders)\s*=/.test(l));
  if (name) keep.push(`shaderPack=${name}`);
  keep.push(`enableShaders=${name ? 'true' : 'false'}`);
  await fsp.mkdir(path.dirname(irisFile(gameDir)), { recursive: true });
  await fsp.writeFile(irisFile(gameDir), keep.join('\n') + '\n');
}

/** Iris is the mod that runs shader packs. */
export async function hasIris(gameDir: string): Promise<boolean> {
  const names = await fsp.readdir(path.join(gameDir, 'mods')).catch(() => [] as string[]);
  return names.some((n) => /^iris/i.test(n) && /\.jar$/i.test(n));
}
