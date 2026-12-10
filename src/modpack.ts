import AdmZip from 'adm-zip';
import crypto from 'crypto';
import fs from 'fs';
import fsp from 'fs/promises';
import path from 'path';
import { api, hitInfo, UA } from './modrinth';

/* eslint-disable @typescript-eslint/no-explicit-any */
export interface PackHit {
  id: string;
  title: string;
  description: string;
  icon: string | null;
  downloads: number;
  author: string;
}
export interface PackMeta {
  name: string;
  mc: string;
  loader: 'fabric' | 'forge' | 'neoforge';
  loaderVersion: string;
  projectId: string;
  versionId: string;
  versionNumber: string;
}
/** Written into the instance so updates know which files belong to the pack. */
export interface PackInfo {
  projectId: string;
  versionId: string;
  versionNumber: string;
  files: string[];
}
const INFO_FILE = '.rool-pack.json';

export async function searchPacks(query: string, offset = 0): Promise<{ hits: PackHit[]; total: number }> {
  const q = new URLSearchParams({
    query,
    facets: JSON.stringify([['project_type:modpack']]),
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

export function readPackInfo(dir: string): PackInfo | null {
  try {
    return JSON.parse(fs.readFileSync(path.join(dir, INFO_FILE), 'utf8'));
  } catch {
    return null;
  }
}

/** Newest release version of a modpack project. */
export async function latestPackVersion(projectId: string): Promise<{ id: string; number: string }> {
  const versions: any[] = await api(`/project/${projectId}/version`);
  const v = versions.find((x) => x.version_type === 'release') ?? versions[0];
  if (!v) throw new Error('This modpack has no downloadable versions');
  return { id: v.id, number: v.version_number };
}

async function fetchBuffer(url: string, sha1?: string): Promise<Buffer> {
  const res = await fetch(url, { headers: { 'User-Agent': UA }, signal: AbortSignal.timeout(180000) });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  const buf = Buffer.from(await res.arrayBuffer());
  if (sha1 && crypto.createHash('sha1').update(buf).digest('hex') !== sha1) throw new Error('Checksum mismatch');
  return buf;
}

/**
 * Installs a Modrinth .mrpack into dir. With opts.update the pack's old files are replaced
 * and existing config/override files are left alone so the user's changes survive.
 */
export async function installPack(
  projectId: string,
  dir: string,
  onProgress: (pct: number, label: string) => void,
  opts: { versionId?: string; update?: boolean; localFile?: string } = {},
): Promise<PackMeta> {
  let v: any;
  let zip: AdmZip;
  if (opts.localFile) {
    // A pack file the player already has: nothing to look up, and it cannot be updated from Modrinth later.
    v = { id: 'local', version_number: 'local' };
    onProgress(0, 'Reading modpack');
    zip = new AdmZip(opts.localFile);
  } else {
    if (opts.versionId) v = await api(`/version/${opts.versionId}`);
    else {
      const versions: any[] = await api(`/project/${projectId}/version`);
      v = versions.find((x) => x.version_type === 'release') ?? versions[0];
    }
    if (!v) throw new Error('This modpack has no downloadable versions');
    const file = v.files.find((x: any) => x.primary) ?? v.files[0];
    onProgress(0, 'Downloading modpack');
    zip = new AdmZip(await fetchBuffer(file.url, file.hashes?.sha1));
  }
  const index = JSON.parse(zip.readAsText('modrinth.index.json') || 'null');
  if (!index) throw new Error('This is not a valid Modrinth modpack');

  const dep = index.dependencies ?? {};
  const mc: string | undefined = dep.minecraft;
  if (!mc) throw new Error('Modpack does not say which Minecraft version it needs');
  let loader: PackMeta['loader'];
  let loaderVersion: string;
  if (dep['fabric-loader']) [loader, loaderVersion] = ['fabric', dep['fabric-loader']];
  else if (dep.neoforge) [loader, loaderVersion] = ['neoforge', dep.neoforge];
  else if (dep.forge) [loader, loaderVersion] = ['forge', dep.forge];
  else if (dep['quilt-loader']) throw new Error('This modpack needs Quilt, which the launcher does not support yet');
  else throw new Error('This modpack uses an unsupported mod loader');

  const root = path.resolve(dir);
  const safe = (rel: string) => {
    const p = path.resolve(root, rel);
    if (p !== root && !p.startsWith(root + path.sep)) throw new Error('Modpack contains an unsafe file path');
    return p;
  };
  await fsp.mkdir(root, { recursive: true });

  const files: any[] = (index.files ?? []).filter((f: any) => f.env?.client !== 'unsupported');
  const newPaths = new Set<string>(files.map((f) => String(f.path)));

  if (opts.update) {
    // Remove only the files the old version of the pack installed and the new one no longer has.
    for (const old of readPackInfo(root)?.files ?? []) if (!newPaths.has(old)) await fsp.rm(safe(old), { force: true });
  }

  let done = 0;
  let next = 0;
  const worker = async () => {
    while (next < files.length) {
      const f = files[next++];
      const dest = safe(f.path);
      let ok = false;
      if (opts.update && fs.existsSync(dest) && f.hashes?.sha1) {
        const have = crypto.createHash('sha1').update(await fsp.readFile(dest)).digest('hex');
        ok = have === f.hashes.sha1;
      }
      for (const url of ok ? [] : f.downloads ?? []) {
        try {
          await fsp.mkdir(path.dirname(dest), { recursive: true });
          await fsp.writeFile(dest, await fetchBuffer(url, f.hashes?.sha1));
          ok = true;
          break;
        } catch {
          /* try the next mirror */
        }
      }
      if (!ok) throw new Error(`Could not download ${f.path}`);
      done++;
      onProgress(done / (files.length + 1), `Downloading mods (${done}/${files.length})`);
    }
  };
  await Promise.all(Array.from({ length: Math.min(16, files.length) }, worker));

  onProgress(files.length / (files.length + 1), 'Applying pack files');
  for (const prefix of ['overrides/', 'client-overrides/']) {
    for (const e of zip.getEntries()) {
      if (e.isDirectory || !e.entryName.startsWith(prefix)) continue;
      const dest = safe(e.entryName.slice(prefix.length));
      if (opts.update && fs.existsSync(dest)) continue; // keep the user's edited configs
      await fsp.mkdir(path.dirname(dest), { recursive: true });
      await fsp.writeFile(dest, e.getData());
    }
  }

  const info: PackInfo = { projectId, versionId: v.id, versionNumber: v.version_number, files: [...newPaths] };
  await fsp.writeFile(path.join(root, INFO_FILE), JSON.stringify(info));
  onProgress(1, 'Done');
  return { name: String(index.name ?? 'Modpack').slice(0, 32), mc, loader, loaderVersion, projectId, versionId: v.id, versionNumber: v.version_number };
}
