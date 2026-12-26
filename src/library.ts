import { execFile } from 'child_process';
import fs from 'fs';
import fsp from 'fs/promises';
import path from 'path';

export interface World {
  name: string;
  size: number;
  mtime: number;
  icon: string | null;
}
export interface Shot {
  file: string;
  mtime: number;
  size: number;
}
export interface Backup {
  file: string;
  name: string;
  size: number;
  mtime: number;
}

/** Resolves a user-supplied name inside base, refusing anything that escapes it. */
export function childPath(base: string, name: string): string {
  const clean = path.basename(String(name));
  if (!clean || clean === '.' || clean === '..') throw new Error('Invalid name');
  return path.join(base, clean);
}

async function dirSize(dir: string): Promise<number> {
  let total = 0;
  let entries: fs.Dirent[];
  try {
    entries = await fsp.readdir(dir, { withFileTypes: true });
  } catch {
    return 0;
  }
  for (const e of entries) {
    const p = path.join(dir, e.name);
    if (e.isDirectory()) total += await dirSize(p);
    else if (e.isFile()) total += (await fsp.stat(p).catch(() => null))?.size ?? 0;
  }
  return total;
}

export async function listWorlds(instDir: string): Promise<World[]> {
  const saves = path.join(instDir, 'saves');
  if (!fs.existsSync(saves)) return [];
  const worlds: World[] = [];
  for (const e of await fsp.readdir(saves, { withFileTypes: true })) {
    if (!e.isDirectory()) continue;
    const dir = path.join(saves, e.name);
    const level = await fsp.stat(path.join(dir, 'level.dat')).catch(() => null);
    if (!level) continue; // not a world (e.g. leftovers)
    let icon: string | null = null;
    const iconFile = path.join(dir, 'icon.png');
    if (fs.existsSync(iconFile)) {
      const buf = await fsp.readFile(iconFile);
      if (buf.length < 200000) icon = 'data:image/png;base64,' + buf.toString('base64');
    }
    worlds.push({ name: e.name, size: await dirSize(dir), mtime: level.mtimeMs, icon });
  }
  return worlds.sort((a, b) => b.mtime - a.mtime);
}

/** The folder name of the world played last, or null. Cheap: it does not measure the worlds. */
export async function lastWorld(instDir: string): Promise<string | null> {
  const saves = path.join(instDir, 'saves');
  let best: { name: string; mtime: number } | null = null;
  for (const e of await fsp.readdir(saves, { withFileTypes: true }).catch(() => [])) {
    if (!e.isDirectory()) continue;
    const level = await fsp.stat(path.join(saves, e.name, 'level.dat')).catch(() => null);
    if (level && (!best || level.mtimeMs > best.mtime)) best = { name: e.name, mtime: level.mtimeMs };
  }
  return best?.name ?? null;
}

export async function listShots(instDir: string): Promise<Shot[]> {
  const dir = path.join(instDir, 'screenshots');
  if (!fs.existsSync(dir)) return [];
  const shots: Shot[] = [];
  for (const n of await fsp.readdir(dir)) {
    if (!/\.(png|jpe?g)$/i.test(n)) continue;
    const st = await fsp.stat(path.join(dir, n)).catch(() => null);
    if (st?.isFile()) shots.push({ file: n, mtime: st.mtimeMs, size: st.size });
  }
  return shots.sort((a, b) => b.mtime - a.mtime).slice(0, 300);
}

export async function listBackups(dir: string): Promise<Backup[]> {
  if (!fs.existsSync(dir)) return [];
  const out: Backup[] = [];
  for (const n of await fsp.readdir(dir)) {
    if (!/\.(zip|tar\.gz)$/.test(n)) continue;
    const st = await fsp.stat(path.join(dir, n)).catch(() => null);
    if (st?.isFile()) out.push({ file: n, name: n.replace(/-\d{4}-\d\d-\d\d-\d\d-\d\d-\d\d\.(zip|tar\.gz)$/, ''), size: st.size, mtime: st.mtimeMs });
  }
  return out.sort((a, b) => b.mtime - a.mtime);
}

// On Windows use the system bsdtar (it reads and writes zip); a different tar earlier on PATH may not.
const TAR = process.platform === 'win32' ? path.join(process.env.SystemRoot ?? 'C:\\Windows', 'System32', 'tar.exe') : 'tar';
const run = (cmd: string, args: string[]) =>
  new Promise<void>((resolve, reject) => execFile(cmd, args, { maxBuffer: 1 << 24 }, (e, _o, stderr) => (e ? reject(new Error(stderr || e.message)) : resolve())));

const useZip = process.platform !== 'linux';
const stamp = () => new Date().toISOString().replace(/[:T]/g, '-').slice(0, 19);

/** Archives one world (or every world when world is null) into backupDir. Returns the archive name. */
export async function backupWorlds(instDir: string, backupDir: string, world: string | null): Promise<string> {
  const saves = path.join(instDir, 'saves');
  let names: string[];
  if (world) {
    if (!fs.existsSync(childPath(saves, world))) throw new Error('World not found');
    names = [path.basename(world)];
  } else {
    names = (await listWorlds(instDir)).map((w) => w.name);
    if (!names.length) throw new Error('No worlds to back up yet. Play first.');
  }
  await fsp.mkdir(backupDir, { recursive: true });
  const out = path.join(backupDir, `${(world ?? 'All worlds').replace(/[^\w. -]+/g, '_')}-${stamp()}.${useZip ? 'zip' : 'tar.gz'}`);
  await run(TAR, useZip ? ['-a', '-cf', out, '-C', saves, ...names] : ['-czf', out, '-C', saves, ...names]);
  return path.basename(out);
}

/** Restores a backup next to the existing worlds, never overwriting them. Returns the world folders created. */
export async function restoreBackup(instDir: string, archive: string): Promise<string[]> {
  const tmp = path.join(instDir, '.restore-tmp');
  const saves = path.join(instDir, 'saves');
  await fsp.rm(tmp, { recursive: true, force: true });
  await fsp.mkdir(tmp, { recursive: true });
  await fsp.mkdir(saves, { recursive: true });
  try {
    await run(TAR, ['-xf', archive, '-C', tmp]);
    let base = tmp;
    if (fs.existsSync(path.join(tmp, 'saves'))) base = path.join(tmp, 'saves'); // older whole-saves backups
    const restored: string[] = [];
    for (const e of await fsp.readdir(base, { withFileTypes: true })) {
      if (!e.isDirectory()) continue;
      let name = e.name;
      for (let n = 1; fs.existsSync(path.join(saves, name)); n++) name = `${e.name} (restored${n > 1 ? ' ' + n : ''})`;
      await fsp.rename(path.join(base, e.name), path.join(saves, name));
      restored.push(name);
    }
    if (!restored.length) throw new Error('That backup does not contain any worlds');
    return restored;
  } finally {
    await fsp.rm(tmp, { recursive: true, force: true });
  }
}
