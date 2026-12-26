import crypto from 'crypto';
import fs from 'fs';
import fsp from 'fs/promises';
import path from 'path';

/* eslint-disable @typescript-eslint/no-explicit-any */
const API = 'https://api.modrinth.com/v2';
export const UA = 'RoolLauncher/0.1.0 (offline-friendly desktop launcher)';

export async function api(p: string, init?: RequestInit): Promise<any> {
  const res = await fetch(API + p, { ...init, headers: { 'User-Agent': UA, ...(init?.headers ?? {}) }, signal: AbortSignal.timeout(15000) });
  if (!res.ok) throw new Error(`Modrinth returned ${res.status}`);
  return res.json();
}

export interface ModHit {
  id: string;
  title: string;
  description: string;
  icon: string | null;
  downloads: number;
  author: string;
  /** A wide picture of the project (its featured gallery image), or null. */
  banner: string | null;
  /** Short labels: where it runs, then its categories and loaders. */
  tags: string[];
  follows: number;
  /** When the project was last updated (ms since 1970). */
  updated: number;
}

/** Turns a Modrinth search hit into what the cards show. */
export function hitInfo(h: any) {
  const side = (v: string | undefined) => v === 'required' || v === 'optional';
  const c = side(h.client_side);
  const sv = side(h.server_side);
  const where = c && sv ? 'Client or server' : c ? 'Client' : sv ? 'Server' : null;
  return {
    id: h.project_id,
    title: h.title,
    description: h.description,
    icon: h.icon_url ?? null,
    downloads: h.downloads,
    author: h.author,
    banner: h.featured_gallery ?? (Array.isArray(h.gallery) ? h.gallery[0] : null) ?? null,
    tags: [...(where ? [where] : []), ...(h.display_categories ?? h.categories ?? [])].slice(0, 6),
    follows: h.follows ?? 0,
    updated: Date.parse(h.date_modified) || 0,
  };
}

export async function search(query: string, mc: string, loader: string, offset = 0): Promise<{ hits: ModHit[]; total: number }> {
  const facets = [['project_type:mod'], [`versions:${mc}`], [`categories:${loader}`]];
  const q = new URLSearchParams({
    query,
    facets: JSON.stringify(facets),
    limit: '20',
    offset: String(offset),
    index: query ? 'relevance' : 'downloads',
  });
  const d = await api(`/search?${q}`);
  return {
    total: d.total_hits,
    hits: d.hits.map(hitInfo),
  };
}

interface FileInfo {
  filename: string;
  url: string;
  sha1: string;
  project: string;
}

async function pickVersion(projectId: string, mc: string, loader: string): Promise<any> {
  const q = new URLSearchParams({ game_versions: JSON.stringify([mc]), loaders: JSON.stringify([loader]) });
  const versions: any[] = await api(`/project/${projectId}/version?${q}`);
  return versions.find((v) => v.version_type === 'release') ?? versions[0];
}

/** Resolves the newest compatible file for a project plus any required dependencies. */
async function resolve(projectId: string, mc: string, loader: string, seen = new Set<string>(), depth = 0): Promise<FileInfo[]> {
  if (seen.has(projectId) || depth > 3) return [];
  seen.add(projectId);
  const v = await pickVersion(projectId, mc, loader);
  if (!v) {
    if (depth === 0) throw new Error(`No ${loader} version of this mod exists for Minecraft ${mc}`);
    return [];
  }
  const f = v.files.find((x: any) => x.primary) ?? v.files[0];
  const out: FileInfo[] = [{ filename: path.basename(f.filename), url: f.url, sha1: f.hashes.sha1, project: projectId }];
  for (const dep of v.dependencies ?? []) {
    if (dep.dependency_type !== 'required') continue;
    let pid: string | undefined = dep.project_id;
    if (!pid && dep.version_id) pid = (await api(`/version/${dep.version_id}`)).project_id;
    if (pid) out.push(...(await resolve(pid, mc, loader, seen, depth + 1)));
  }
  return out;
}

export async function install(projectId: string, mc: string, loader: string, modsDir: string): Promise<string[]> {
  const files = await resolve(projectId, mc, loader);
  await fsp.mkdir(modsDir, { recursive: true });
  const installed: string[] = [];
  for (const f of files) {
    const dest = path.join(modsDir, f.filename);
    if (fs.existsSync(dest)) continue;
    const res = await fetch(f.url, { headers: { 'User-Agent': UA }, signal: AbortSignal.timeout(120000) });
    if (!res.ok) throw new Error(`Download failed (${res.status}) for ${f.filename}`);
    const buf = Buffer.from(await res.arrayBuffer());
    if (crypto.createHash('sha1').update(buf).digest('hex') !== f.sha1) throw new Error(`Checksum mismatch for ${f.filename}`);
    const tmp = `${dest}.${crypto.randomUUID()}.part`;
    await fsp.writeFile(tmp, buf);
    await fsp.rename(tmp, dest).catch(async (e) => {
      await fsp.rm(tmp, { force: true });
      if (!fs.existsSync(dest)) throw e; // the other install got there first
    });
    installed.push(f.filename);
  }
  return installed;
}

export interface InstalledMod {
  file: string;
  enabled: boolean;
  size: number;
  hash: string;
  title?: string;
  icon?: string | null;
  projectId?: string;
  versionId?: string;
}

const hashes = new Map<string, { stamp: string; hash: string }>();
async function fileHash(file: string): Promise<{ hash: string; size: number }> {
  const st = await fsp.stat(file);
  const stamp = `${st.size}:${st.mtimeMs}`;
  let known = hashes.get(file);
  if (known?.stamp !== stamp) {
    known = { stamp, hash: crypto.createHash('sha1').update(await fsp.readFile(file)).digest('hex') };
    hashes.set(file, known);
  }
  return { hash: known.hash, size: st.size };
}

/** What Modrinth said about a set of files, kept for a few minutes so that looking at the list again is instant. */
let described: { key: string; at: number; info: Map<string, Partial<InstalledMod>> } | undefined;

export async function listInstalled(modsDir: string): Promise<InstalledMod[]> {
  if (!fs.existsSync(modsDir)) return [];
  const names = (await fsp.readdir(modsDir)).filter((n) => n.endsWith('.jar') || n.endsWith('.jar.disabled'));
  const mods: InstalledMod[] = [];
  const byHash: Record<string, InstalledMod> = {};
  const read = await Promise.all(names.map(async (n) => ({ n, ...(await fileHash(path.join(modsDir, n))) })));
  for (const { n, hash, size } of read) {
    const mod: InstalledMod = { file: n, enabled: n.endsWith('.jar'), size, hash };
    mods.push(mod);
    byHash[hash] = mod;
  }
  // Best effort: ask Modrinth what these files are, to show real names and icons.
  try {
    const key = Object.keys(byHash).sort().join();
    if (names.length && !(described?.key === key && Date.now() - described.at < 5 * 60_000)) {
      const found = await api('/version_files', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ hashes: Object.keys(byHash), algorithm: 'sha1' }),
      });
      const info = new Map<string, Partial<InstalledMod>>();
      for (const [hash, ver] of Object.entries<any>(found)) info.set(hash, { projectId: ver.project_id, versionId: ver.id });
      const ids = [...new Set([...info.values()].map((i) => i.projectId))];
      if (ids.length) {
        const projects: any[] = await api(`/projects?ids=${encodeURIComponent(JSON.stringify(ids))}`);
        const byId = new Map(projects.map((p) => [p.id, p]));
        for (const i of info.values()) {
          const p = byId.get(i.projectId);
          if (p) Object.assign(i, { title: p.title, icon: p.icon_url ?? null });
        }
      }
      described = { key, at: Date.now(), info };
    }
    if (described?.key === key) for (const [hash, i] of described.info) Object.assign(byHash[hash], i);
  } catch {
    /* offline or API hiccup: filenames are fine */
  }
  return mods.sort((a, b) => (a.title ?? a.file).localeCompare(b.title ?? b.file));
}

export interface ModUpdate {
  file: string;
  version: string; // human version number of the update
  filename: string;
  url: string;
  sha1: string;
}

/** Asks Modrinth for the newest compatible version of every installed mod. */
export async function checkModUpdates(mods: InstalledMod[], mc: string, loader: string): Promise<ModUpdate[]> {
  const known = mods.filter((m) => m.projectId);
  if (!known.length) return [];
  const latest: Record<string, any> = await api('/version_files/update', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ hashes: known.map((m) => m.hash), algorithm: 'sha1', loaders: [loader], game_versions: [mc] }),
  });
  const out: ModUpdate[] = [];
  for (const m of known) {
    const v = latest[m.hash];
    if (!v) continue;
    const f = v.files.find((x: any) => x.primary) ?? v.files[0];
    if (!f || f.hashes.sha1 === m.hash) continue;
    out.push({ file: m.file, version: v.version_number, filename: path.basename(f.filename), url: f.url, sha1: f.hashes.sha1 });
  }
  return out;
}

async function fetchVerified(url: string, sha1: string, name: string): Promise<Buffer> {
  if (new URL(url).origin !== 'https://cdn.modrinth.com') throw new Error('Refusing to download from outside Modrinth');
  const res = await fetch(url, { headers: { 'User-Agent': UA }, signal: AbortSignal.timeout(120000) });
  if (!res.ok) throw new Error(`Download failed (${res.status}) for ${name}`);
  const buf = Buffer.from(await res.arrayBuffer());
  if (crypto.createHash('sha1').update(buf).digest('hex') !== sha1) throw new Error(`Checksum mismatch for ${name}`);
  return buf;
}

/** Replaces an installed mod with its newer file, keeping its enabled/disabled state. */
export async function applyModUpdate(modsDir: string, u: ModUpdate): Promise<string> {
  const oldPath = path.join(modsDir, path.basename(u.file));
  if (!fs.existsSync(oldPath)) throw new Error('That mod is no longer installed');
  const newName = path.basename(u.filename) + (u.file.endsWith('.disabled') ? '.disabled' : '');
  const buf = await fetchVerified(u.url, u.sha1, u.filename);
  const dest = path.join(modsDir, newName);
  await fsp.writeFile(dest + '.part', buf);
  await fsp.rename(dest + '.part', dest);
  if (dest !== oldPath) await fsp.rm(oldPath, { force: true });
  return newName;
}

/** Downloads one specific mod version (used when importing a shared profile). */
export async function downloadVersionFile(versionId: string, modsDir: string): Promise<string> {
  if (!/^[A-Za-z0-9]{6,12}$/.test(versionId)) throw new Error('Invalid mod version in the shared profile');
  const v = await api(`/version/${versionId}`);
  const f = v.files.find((x: any) => x.primary) ?? v.files[0];
  const name = path.basename(f.filename);
  const dest = path.join(modsDir, name);
  await fsp.mkdir(modsDir, { recursive: true });
  if (!fs.existsSync(dest)) {
    const buf = await fetchVerified(f.url, f.hashes.sha1, name);
    await fsp.writeFile(dest + '.part', buf);
    await fsp.rename(dest + '.part', dest);
  }
  return name;
}
