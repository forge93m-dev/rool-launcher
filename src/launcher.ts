import fs from 'fs';
import fsp from 'fs/promises';
import path from 'path';
import os from 'os';
import crypto from 'crypto';
import { spawn, ChildProcess } from 'child_process';
import { pipeline } from 'stream/promises';
import { Readable } from 'stream';
import AdmZip from 'adm-zip';

/* eslint-disable @typescript-eslint/no-explicit-any */
type Json = any;

export type Status = 'idle' | 'preparing' | 'running';
export interface Progress {
  phase: string;
  label: string;
  pct: number; // 0..1, or -1 for indeterminate
  speed?: number; // bytes/s
  files?: [number, number];
}
export interface Hooks {
  progress(p: Progress): void;
  log(line: string): void;
  status(s: Status, info?: { exitCode?: number | null; error?: string }): void;
}
export interface LaunchOptions {
  versionId: string;
  gameDir: string;
  username: string;
  ramMin: number;
  ramMax: number;
  javaPath: string;
  jvmArgs: string;
  loader?: string;
  join?: string; // host[:port] to connect to on start
  world?: string; // folder name of the world to open on start
  loaderVersion?: string; // pin an exact Fabric/Forge/NeoForge version (modpacks)
  env?: Record<string, string>; // for what must not stand on the command line, which ends up in logs
  beforeLaunch?: (ctx: { clientJar: string; versionId: string }) => Promise<void>;
}

const PLATFORM = process.platform;
const OS_NAME = PLATFORM === 'darwin' ? 'osx' : PLATFORM === 'win32' ? 'windows' : 'linux';
const ARCH = process.arch === 'arm64' ? 'arm64' : process.arch === 'ia32' ? 'x86' : 'x86_64';
const MANIFEST_URL = 'https://piston-meta.mojang.com/mc/game/version_manifest_v2.json';
const ASSET_URL = 'https://resources.download.minecraft.net';
const LAUNCHER_VERSION = '0.1.0';

export class Cancelled extends Error {
  constructor() {
    super('Cancelled');
  }
}

export function offlineUuid(name: string): string {
  const h = crypto.createHash('md5').update('OfflinePlayer:' + name).digest();
  h[6] = (h[6] & 0x0f) | 0x30;
  h[8] = (h[8] & 0x3f) | 0x80;
  const x = h.toString('hex');
  return `${x.slice(0, 8)}-${x.slice(8, 12)}-${x.slice(12, 16)}-${x.slice(16, 20)}-${x.slice(20)}`;
}

function sha1File(file: string): Promise<string> {
  return new Promise((resolve, reject) => {
    const h = crypto.createHash('sha1');
    fs.createReadStream(file)
      .on('data', (d) => h.update(d))
      .on('end', () => resolve(h.digest('hex')))
      .on('error', reject);
  });
}

function ruleOk(rules: Json[] | undefined): boolean {
  if (!rules || rules.length === 0) return true;
  let allowed = false;
  for (const r of rules) {
    let match = true;
    if (r.os) {
      if (r.os.name && r.os.name !== OS_NAME) match = false;
      if (r.os.arch && r.os.arch !== ARCH) match = false;
    }
    // Launcher features (demo mode, custom resolution, quick play...) are all off.
    if (r.features) match = false;
    if (match) allowed = r.action === 'allow';
  }
  return allowed;
}

function splitArgs(s: string): string[] {
  const out: string[] = [];
  const re = /"([^"]*)"|'([^']*)'|(\S+)/g;
  let m: RegExpExecArray | null;
  while ((m = re.exec(s))) out.push(m[1] ?? m[2] ?? m[3]);
  return out;
}

interface Task {
  url: string;
  dest: string;
  sha1?: string;
  size?: number;
}

class Tracker {
  done = 0;
  total = 0;
  files = 0;
  totalFiles = 0;
  private lastBytes = 0;
  private lastT = Date.now();
  private speed = 0;
  constructor(
    private phase: string,
    private label: string,
    private hooks: Hooks,
  ) {}
  add(n: number) {
    this.done += n;
    this.tick(false);
  }
  tick(force: boolean) {
    const now = Date.now();
    const dt = now - this.lastT;
    if (!force && dt < 120) return;
    if (dt > 0) {
      const inst = ((this.done - this.lastBytes) / dt) * 1000;
      this.speed = this.speed ? this.speed * 0.7 + inst * 0.3 : inst;
      this.lastBytes = this.done;
      this.lastT = now;
    }
    this.hooks.progress({
      phase: this.phase,
      label: this.label,
      pct: this.total > 0 ? Math.min(1, Math.max(0, this.done / this.total)) : -1,
      speed: this.speed,
      files: this.totalFiles ? [this.files, this.totalFiles] : undefined,
    });
  }
}

export class Launcher {
  status: Status = 'idle';
  private ac: AbortController | null = null;
  private child: ChildProcess | null = null;
  private manifestCache: Json | null = null;

  constructor(
    private root: string,
    private hooks: Hooks,
  ) {}

  private p(...parts: string[]) {
    return path.join(this.root, ...parts);
  }

  /* ---------------------------------------------------------------- network */

  private async fetchJson(url: string, timeoutMs = 10000): Promise<Json> {
    let lastErr: unknown;
    for (let i = 0; i < 3; i++) {
      try {
        const res = await fetch(url, { signal: AbortSignal.timeout(timeoutMs) });
        if (!res.ok) throw new Error(`HTTP ${res.status} for ${url}`);
        return await res.json();
      } catch (e) {
        lastErr = e;
        if (this.ac?.signal.aborted) throw new Cancelled();
      }
    }
    throw lastErr;
  }

  private manifestAt = 0;

  async getManifest(): Promise<Json> {
    const cache = this.p('version_manifest.json');
    if (this.manifestCache && Date.now() - this.manifestAt < 10 * 60_000) return this.manifestCache;
    try {
      const m = await this.fetchJson(MANIFEST_URL, 8000);
      this.manifestCache = m;
      this.manifestAt = Date.now();
      await fsp.mkdir(this.root, { recursive: true });
      await fsp.writeFile(cache, JSON.stringify(m));
      return m;
    } catch (e) {
      if (this.manifestCache) return this.manifestCache;
      try {
        this.manifestCache = JSON.parse(await fsp.readFile(cache, 'utf8'));
        return this.manifestCache;
      } catch {
        throw new Error('Could not reach Mojang servers and no cached version list exists. Check your connection.');
      }
    }
  }

  private async downloadOne(t: Task, tracker: Tracker | null, onTotal?: (n: number) => void) {
    const signal = this.ac!.signal;
    let lastErr: unknown;
    for (let attempt = 0; attempt < 4; attempt++) {
      if (signal.aborted) throw new Cancelled();
      let got = 0;
      try {
        await this.ensureDir(path.dirname(t.dest));
        const tmp = t.dest + '.part';
        const hash = t.sha1 ? crypto.createHash('sha1') : null;
        const res = await fetch(t.url, { signal });
        if (!res.ok || !res.body) throw new Error(`HTTP ${res.status} for ${t.url}`);
        onTotal?.(Number(res.headers.get('content-length') ?? 0));
        const src = Readable.fromWeb(res.body as any);
        src.on('data', (c: Buffer) => {
          got += c.length;
          hash?.update(c); // hashed while it streams, so the file is not read a second time
          tracker?.add(c.length);
        });
        await pipeline(src, fs.createWriteStream(tmp), { signal });
        if (hash && hash.digest('hex') !== t.sha1) throw new Error(`Checksum mismatch for ${t.url}`);
        await fsp.rename(tmp, t.dest);
        return;
      } catch (e) {
        lastErr = e;
        tracker?.add(-got);
        if (signal.aborted) throw new Cancelled();
        await new Promise((r) => setTimeout(r, 400 * (attempt + 1)));
      }
    }
    throw lastErr;
  }

  private madeDirs = new Set<string>();
  private async ensureDir(dir: string) {
    if (this.madeDirs.has(dir)) return;
    await fsp.mkdir(dir, { recursive: true });
    this.madeDirs.add(dir);
  }

  private async needsDownload(t: Task): Promise<boolean> {
    try {
      const st = await fsp.stat(t.dest);
      if (t.size !== undefined) return st.size !== t.size;
      if (t.sha1) return (await sha1File(t.dest)) !== t.sha1;
      return false;
    } catch {
      return true;
    }
  }

  private async downloadAll(tasks: Task[], phase: string, label: string) {
    const tracker = new Tracker(phase, label, this.hooks);
    tracker.tick(true);
    const todo: Task[] = [];
    // Check what is already on disk in parallel batches; thousands of one-by-one checks are slow.
    for (let i = 0; i < tasks.length; i += 64) {
      const batch = tasks.slice(i, i + 64);
      const need = await Promise.all(batch.map((t) => this.needsDownload(t)));
      batch.forEach((t, j) => need[j] && todo.push(t));
    }
    tracker.total = todo.reduce((a, t) => a + (t.size ?? 0), 0);
    tracker.totalFiles = todo.length;
    tracker.tick(true);
    let idx = 0;
    const worker = async () => {
      while (idx < todo.length) {
        if (this.ac!.signal.aborted) throw new Cancelled();
        const t = todo[idx++];
        await this.downloadOne(t, tracker);
        tracker.files++;
        tracker.tick(false);
      }
    };
    await Promise.all(Array.from({ length: Math.min(32, todo.length) }, worker));
    tracker.tick(true);
  }

  /* ------------------------------------------------------------------- java */

  private async findJavaBin(dir: string): Promise<string | null> {
    const exe = PLATFORM === 'win32' ? 'java.exe' : 'java';
    const walk = async (d: string, depth: number): Promise<string | null> => {
      if (depth > 6) return null;
      let entries: fs.Dirent[];
      try {
        entries = await fsp.readdir(d, { withFileTypes: true });
      } catch {
        return null;
      }
      const bin = entries.find((e) => e.name === 'bin' && e.isDirectory());
      if (bin) {
        const cand = path.join(d, 'bin', exe);
        if (fs.existsSync(cand)) return cand;
      }
      for (const e of entries) {
        if (e.isDirectory() && e.name !== 'bin' && e.name !== 'lib') {
          const r = await walk(path.join(d, e.name), depth + 1);
          if (r) return r;
        }
      }
      return null;
    };
    return walk(dir, 0);
  }

  private async ensureJava(major: number, arch: 'x64' | 'aarch64'): Promise<string> {
    const dir = this.p('runtime', `${major}-${arch}`);
    const marker = path.join(dir, '.installed');
    if (fs.existsSync(marker)) {
      const bin = await this.findJavaBin(dir);
      if (bin) return bin;
    }
    await fsp.rm(dir, { recursive: true, force: true });
    await fsp.mkdir(dir, { recursive: true });
    const osName = PLATFORM === 'win32' ? 'windows' : PLATFORM === 'darwin' ? 'mac' : 'linux';
    const url = `https://api.adoptium.net/v3/binary/latest/${major}/ga/${osName}/${arch}/jre/hotspot/normal/eclipse`;
    const archive = path.join(dir, PLATFORM === 'win32' ? 'jre.zip' : 'jre.tar.gz');

    const tracker = new Tracker('java', `Downloading Java ${major}`, this.hooks);
    tracker.tick(true);
    await this.downloadOne({ url, dest: archive }, tracker, (n) => {
      tracker.total = n;
    });
    tracker.tick(true);

    this.hooks.progress({ phase: 'java', label: `Installing Java ${major}`, pct: -1 });
    if (archive.endsWith('.zip')) {
      new AdmZip(archive).extractAllTo(dir, true);
    } else {
      await new Promise<void>((resolve, reject) => {
        const c = spawn('tar', ['-xzf', archive, '-C', dir]);
        c.on('error', reject);
        c.on('exit', (code) => (code === 0 ? resolve() : reject(new Error('Failed to extract Java runtime'))));
      });
    }
    await fsp.rm(archive, { force: true });
    const bin = await this.findJavaBin(dir);
    if (!bin) throw new Error('Java runtime was downloaded but no java executable was found');
    if (PLATFORM !== 'win32') await fsp.chmod(bin, 0o755);
    await fsp.writeFile(marker, new Date().toISOString());
    return bin;
  }

  /* ------------------------------------------------------------------ launch */

  async play(o: LaunchOptions): Promise<void> {
    if (this.status !== 'idle') throw new Error('Already launching');
    this.ac = new AbortController();
    this.setStatus('preparing');
    try {
      await this.prepareAndSpawn(o);
    } catch (e: any) {
      this.child = null;
      this.setStatus('idle', e instanceof Cancelled ? {} : { error: e?.message ?? String(e) });
    }
  }

  cancel() {
    if (this.status === 'preparing') this.ac?.abort();
  }

  /** Makes sure the newest release's client jar is on disk (the game's default skins live inside it). */
  async ensureLatestClient(): Promise<string> {
    if (this.status !== 'idle') throw new Error('The launcher is busy');
    const prev = this.ac;
    this.ac = new AbortController();
    try {
      const manifest = await this.getManifest();
      const v = await this.loadVersion(manifest.latest.release);
      const c = v.downloads.client;
      const task = { url: c.url, dest: this.p('versions', v.id, `${v.id}.jar`), sha1: c.sha1, size: c.size };
      if (await this.needsDownload(task)) await this.downloadOne(task, null);
      return task.dest;
    } finally {
      this.ac = prev;
    }
  }

  kill() {
    if (this.status === 'running') this.child?.kill();
  }

  private setStatus(s: Status, info?: { exitCode?: number | null; error?: string }) {
    this.status = s;
    this.hooks.status(s, info);
  }

  private async loadVersion(id: string): Promise<Json> {
    const file = this.p('versions', id, `${id}.json`);
    try {
      return JSON.parse(await fsp.readFile(file, 'utf8'));
    } catch {
      /* fall through to download */
    }
    const manifest = await this.getManifest();
    const entry = manifest.versions.find((v: Json) => v.id === id);
    if (!entry) throw new Error(`Unknown Minecraft version: ${id}`);
    await this.downloadOne({ url: entry.url, dest: file, sha1: entry.sha1 }, null);
    return JSON.parse(await fsp.readFile(file, 'utf8'));
  }

  /** Vanilla version JSON, or a mod-loader profile merged on top of it. */
  private async resolveVersion(o: LaunchOptions): Promise<Json> {
    const base = await this.loadVersion(o.versionId);
    if (o.loader === 'fabric') return this.merge(base, await this.fabricProfile(o.versionId, o.loaderVersion));
    if (o.loader === 'forge' || o.loader === 'neoforge') return this.merge(base, await this.forgeProfile(o, base));
    return base;
  }

  private merge(base: Json, child: Json): Json {
    const hasArgs = base.arguments || child.arguments;
    return {
      ...base,
      ...child,
      jarId: base.id,
      libraries: [...(child.libraries ?? []), ...(base.libraries ?? [])],
      arguments: hasArgs
        ? {
            game: [...(base.arguments?.game ?? []), ...(child.arguments?.game ?? [])],
            jvm: [...(base.arguments?.jvm ?? []), ...(child.arguments?.jvm ?? [])],
          }
        : undefined,
      minecraftArguments: base.minecraftArguments ?? child.minecraftArguments,
    };
  }

  private installedVersion(test: (name: string) => boolean): string | undefined {
    const dir = this.p('versions');
    return fs.existsSync(dir) ? fs.readdirSync(dir).filter(test).sort().pop() : undefined;
  }

  /** The newest stable Fabric Loader for a version. Asked once in six hours, so that starting the game does not wait for it. */
  private async newestFabric(mc: string): Promise<string> {
    const file = this.p('fabric-newest.json');
    let known: Record<string, { ver: string; at: number }> = {};
    try {
      known = JSON.parse(await fsp.readFile(file, 'utf8'));
    } catch {
      /* none yet */
    }
    const had = known[mc];
    if (had && Date.now() - had.at < 6 * 3600_000) return had.ver;
    const list = await this.fetchJson(`https://meta.fabricmc.net/v2/versions/loader/${mc}`);
    const pick = list.find((x: Json) => x.loader.stable) ?? list[0];
    if (!pick) throw new Error(`Fabric does not support Minecraft ${mc}`);
    known[mc] = { ver: pick.loader.version as string, at: Date.now() };
    await fsp.mkdir(this.root, { recursive: true });
    await fsp.writeFile(file, JSON.stringify(known)).catch(() => undefined);
    return known[mc].ver;
  }

  private async fabricProfile(mc: string, pinned?: string): Promise<Json> {
    let fid: string;
    try {
      let ver = pinned;
      if (!ver) {
        ver = await this.newestFabric(mc);
      }
      fid = `fabric-loader-${ver}-${mc}`;
      const file = this.p('versions', fid, `${fid}.json`);
      if (!fs.existsSync(file)) {
        const url = `https://meta.fabricmc.net/v2/versions/loader/${mc}/${ver}/profile/json`;
        await this.downloadOne({ url, dest: file }, null);
      }
    } catch (e) {
      if (e instanceof Cancelled) throw e;
      const cached = pinned ? undefined : this.installedVersion((n) => n.startsWith('fabric-loader-') && n.endsWith('-' + mc));
      if (!cached) throw e;
      fid = cached;
    }
    return JSON.parse(await fsp.readFile(this.p('versions', fid, `${fid}.json`), 'utf8'));
  }

  private async forgeProfile(o: LaunchOptions, base: Json): Promise<Json> {
    const mc = o.versionId;
    const neo = o.loader === 'neoforge';
    let prefix = '';
    if (neo) {
      const m = /^1\.(\d+)(?:\.(\d+))?$/.exec(mc);
      if (!m || +m[1] < 20 || (+m[1] === 20 && +(m[2] ?? 0) < 2)) throw new Error('NeoForge supports Minecraft 1.20.2 and newer (releases only)');
      prefix = `${m[1]}.${m[2] ?? 0}.`;
    }
    let id: string;
    let url = '';
    const label = neo ? 'NeoForge' : 'Forge';
    try {
      if (neo) {
        let ver = o.loaderVersion;
        if (!ver) {
          const data = await this.fetchJson('https://maven.neoforged.net/api/maven/versions/releases/net/neoforged/neoforge');
          const all: string[] = (data.versions as string[]).filter((v) => v.startsWith(prefix));
          ver = [...all].reverse().find((v) => !/alpha|beta/.test(v)) ?? all[all.length - 1];
        }
        if (!ver) throw new Error(`No NeoForge build found for Minecraft ${mc}`);
        url = `https://maven.neoforged.net/releases/net/neoforged/neoforge/${ver}/neoforge-${ver}-installer.jar`;
        id = `neoforge-${ver}`;
      } else {
        let ver = o.loaderVersion;
        if (!ver) {
          const promos = (await this.fetchJson('https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json')).promos;
          ver = promos[`${mc}-recommended`] ?? promos[`${mc}-latest`];
        }
        if (!ver) throw new Error(`No Forge build found for Minecraft ${mc}`);
        url = `https://maven.minecraftforge.net/net/minecraftforge/forge/${mc}-${ver}/forge-${mc}-${ver}-installer.jar`;
        id = `${mc}-forge-${ver}`;
      }
    } catch (e) {
      if (e instanceof Cancelled) throw e;
      const cached = this.installedVersion((n) => (neo ? n.startsWith('neoforge-' + prefix) : n.startsWith(mc + '-forge-')));
      if (!cached) throw e;
      id = cached;
    }
    const file = this.p('versions', id, `${id}.json`);
    if (!fs.existsSync(file)) {
      await this.runInstaller(o, base, url, label);
      if (!fs.existsSync(file)) throw new Error(`${label} installer finished but did not create ${id}`);
    }
    return JSON.parse(await fsp.readFile(file, 'utf8'));
  }

  /** Runs the official Forge/NeoForge installer headlessly against our shared game directory. */
  private async runInstaller(o: LaunchOptions, base: Json, url: string, label: string) {
    const signal = this.ac!.signal;
    this.hooks.progress({ phase: 'loader', label: `Downloading ${label} installer`, pct: -1 });
    const jar = this.p('installers', path.basename(url));
    await this.downloadOne({ url, dest: jar }, null);

    // The installer expects the vanilla jar and a launcher_profiles.json to exist.
    const client = base.downloads?.client;
    if (client) {
      const task = { url: client.url, dest: this.p('versions', base.id, `${base.id}.jar`), sha1: client.sha1, size: client.size };
      await this.downloadAll([task], 'loader', 'Preparing Minecraft');
    }
    const lp = this.p('launcher_profiles.json');
    if (!fs.existsSync(lp)) await fsp.writeFile(lp, '{"profiles":{}}');

    let java = o.javaPath.trim();
    if (!java) java = await this.ensureJava(base.javaVersion?.majorVersion ?? 8, process.arch === 'arm64' && PLATFORM !== 'win32' ? 'aarch64' : 'x64');
    this.hooks.progress({ phase: 'loader', label: `Installing ${label} (this can take a few minutes)`, pct: -1 });
    await new Promise<void>((resolve, reject) => {
      const c = spawn(java, ['-jar', jar, '--installClient', this.root], { cwd: this.root, windowsHide: true });
      const tail: string[] = [];
      const onData = (d: Buffer) => {
        for (const l of d.toString().split(/\r?\n/)) {
          if (!l.trim()) continue;
          this.hooks.log(`[installer] ${l}`);
          tail.push(l);
          if (tail.length > 8) tail.shift();
        }
      };
      c.stdout.on('data', onData);
      c.stderr.on('data', onData);
      signal.addEventListener('abort', () => c.kill());
      c.on('error', (e) => reject(new Error(`Could not run the ${label} installer: ${e.message}`)));
      c.on('exit', (code) => {
        if (signal.aborted) reject(new Cancelled());
        else if (code === 0) resolve();
        else reject(new Error(`${label} installer failed (code ${code}): ${tail.slice(-3).join(' | ')}`));
      });
    });
  }

  private async prepareAndSpawn(o: LaunchOptions) {
    const signal = this.ac!.signal;
    this.hooks.progress({ phase: 'version', label: 'Resolving version', pct: -1 });
    const v = await this.resolveVersion(o);
    const id: string = v.id;
    const jarId: string = v.jarId ?? id;
    if (o.loader && o.loader !== 'vanilla') await fsp.mkdir(path.join(o.gameDir, 'mods'), { recursive: true });
    const versionDir = this.p('versions', id);
    const libsDir = this.p('libraries');
    const assetsDir = this.p('assets');
    const nativesDir = path.join(versionDir, 'natives');

    /* ---- gather downloads ---- */
    const tasks: Task[] = [];
    const classpath: string[] = [];
    const nativeJars: { file: string; exclude: string[] }[] = [];
    let hasArmNatives = false;
    const seen = new Set<string>();
    const seenLibs = new Set<string>();

    for (const lib of (v.libraries ?? []) as Json[]) {
      if (!ruleOk(lib.rules)) continue;
      // Keep only the first version of a library (loader libraries are listed before vanilla's).
      const [lg, la, , lc] = String(lib.name ?? '').split(':');
      const libKey = `${lg}:${la}:${lc ?? ''}`;
      if (lib.name && seenLibs.has(libKey)) continue;
      seenLibs.add(libKey);
      if (/arm64|aarch_?64/.test(lib.name ?? '')) hasArmNatives = true;
      const dl = lib.downloads ?? {};
      let art = dl.artifact;
      if (!art && lib.url && lib.name) {
        // Maven-style library without a downloads block (Fabric)
        const [g, a, ver] = (lib.name as string).split(':');
        const rel = `${g.replace(/\./g, '/')}/${a}/${ver}/${a}-${ver}.jar`;
        art = { path: rel, url: (lib.url as string).replace(/\/?$/, '/') + rel };
      }
      if (art && art.path) {
        const dest = path.join(libsDir, art.path);
        if (!seen.has(dest)) {
          seen.add(dest);
          if (art.url) tasks.push({ url: art.url, dest, sha1: art.sha1, size: art.size });
          classpath.push(dest);
        }
      }
      const key: string | undefined = lib.natives?.[OS_NAME]?.replace('${arch}', ARCH === 'x86' ? '32' : '64');
      if (key && dl.classifiers?.[key]) {
        const c = dl.classifiers[key];
        const dest = path.join(libsDir, c.path);
        if (!seen.has(dest)) {
          seen.add(dest);
          tasks.push({ url: c.url, dest, sha1: c.sha1, size: c.size });
        }
        nativeJars.push({ file: dest, exclude: lib.extract?.exclude ?? ['META-INF/'] });
      }
    }

    const clientJar = path.join(this.p('versions', jarId), `${jarId}.jar`);
    const client = v.downloads?.client;
    if (!client) throw new Error(`Version ${id} has no client download`);
    tasks.push({ url: client.url, dest: clientJar, sha1: client.sha1, size: client.size });

    // logging config (patches log4shell on older versions)
    let logArg: string | null = null;
    const logCfg = v.logging?.client;
    if (logCfg?.file) {
      const dest = path.join(assetsDir, 'log_configs', logCfg.file.id);
      tasks.push({ url: logCfg.file.url, dest, sha1: logCfg.file.sha1, size: logCfg.file.size });
      logArg = (logCfg.argument as string).replace('${path}', dest);
    }

    // assets
    const aIdx = v.assetIndex;
    const idxFile = path.join(assetsDir, 'indexes', `${aIdx.id}.json`);
    if (!aIdx.sha1 || (await sha1File(idxFile).catch(() => '')) !== aIdx.sha1) {
      await this.downloadOne({ url: aIdx.url, dest: idxFile, sha1: aIdx.sha1 }, null).catch(async (e) => {
        if (e instanceof Cancelled || !fs.existsSync(idxFile)) throw e;
      });
    }
    const index: Json = JSON.parse(await fsp.readFile(idxFile, 'utf8'));
    const objects: [string, Json][] = Object.entries(index.objects ?? {});
    const uniqueHashes = new Map<string, number>();
    for (const [, obj] of objects) uniqueHashes.set(obj.hash, obj.size);
    for (const [hash, size] of uniqueHashes) {
      tasks.push({
        url: `${ASSET_URL}/${hash.slice(0, 2)}/${hash}`,
        dest: path.join(assetsDir, 'objects', hash.slice(0, 2), hash),
        sha1: hash,
        size,
      });
    }

    /* ---- Java ---- */
    const major: number = v.javaVersion?.majorVersion ?? 8;
    let javaBin = o.javaPath.trim();
    if (javaBin) {
      if (!fs.existsSync(javaBin)) throw new Error(`Custom Java path does not exist: ${javaBin}`);
    } else {
      let arch: 'x64' | 'aarch64' = process.arch === 'arm64' ? 'aarch64' : 'x64';
      // Windows-on-ARM and old macOS versions without ARM natives run through x64 emulation.
      if (process.arch === 'arm64' && (PLATFORM === 'win32' || (PLATFORM === 'darwin' && !hasArmNatives))) arch = 'x64';
      javaBin = await this.ensureJava(major, arch);
    }
    if (signal.aborted) throw new Cancelled();

    /* ---- download everything ---- */
    await this.downloadAll(tasks, 'files', `Downloading Minecraft ${id}`);

    /* ---- natives ---- */
    this.hooks.progress({ phase: 'prepare', label: 'Preparing game files', pct: -1 });
    await fsp.rm(nativesDir, { recursive: true, force: true });
    await fsp.mkdir(nativesDir, { recursive: true });
    for (const nj of nativeJars) {
      for (const e of new AdmZip(nj.file).getEntries()) {
        if (e.isDirectory || nj.exclude.some((x) => e.entryName.startsWith(x))) continue;
        await fsp.writeFile(path.join(nativesDir, path.basename(e.entryName)), e.getData());
      }
    }

    // legacy asset layouts
    let gameAssets = assetsDir;
    if (index.virtual || index.map_to_resources) {
      const target = index.map_to_resources ? path.join(o.gameDir, 'resources') : path.join(assetsDir, 'virtual', 'legacy');
      for (const [name, obj] of objects) {
        const dest = path.join(target, name);
        if (fs.existsSync(dest)) continue;
        await fsp.mkdir(path.dirname(dest), { recursive: true });
        await fsp.copyFile(path.join(assetsDir, 'objects', obj.hash.slice(0, 2), obj.hash), dest);
      }
      gameAssets = target;
    }
    await fsp.mkdir(o.gameDir, { recursive: true });
    let jarOnPath = clientJar;
    if (jarId !== id && (o.loader === 'forge' || o.loader === 'neoforge')) {
      // Forge/NeoForge expect the client jar under the loader profile's own name (see their -DignoreList).
      jarOnPath = path.join(versionDir, `${id}.jar`);
      if (!fs.existsSync(jarOnPath)) await fsp.copyFile(clientJar, jarOnPath);
    }
    classpath.push(jarOnPath);
    await o.beforeLaunch?.({ clientJar, versionId: o.versionId });

    /* ---- arguments ---- */
    const vars: Record<string, string> = {
      auth_player_name: o.username,
      version_name: id,
      game_directory: o.gameDir,
      assets_root: assetsDir,
      assets_index_name: aIdx.id,
      auth_uuid: offlineUuid(o.username).replace(/-/g, ''),
      auth_access_token: '0',
      auth_session: '0',
      clientid: '',
      auth_xuid: '',
      user_type: 'legacy',
      user_properties: '{}',
      version_type: v.type ?? 'release',
      game_assets: gameAssets,
      natives_directory: nativesDir,
      launcher_name: 'RoolLauncher',
      launcher_version: LAUNCHER_VERSION,
      classpath: classpath.join(path.delimiter),
      library_directory: libsDir,
      classpath_separator: path.delimiter,
    };
    const sub = (s: string) => s.replace(/\$\{(\w+)\}/g, (_, k) => vars[k] ?? '');
    const collect = (list: Json[] | undefined): string[] => {
      const out: string[] = [];
      for (const a of list ?? []) {
        if (typeof a === 'string') out.push(sub(a));
        else if (ruleOk(a.rules)) for (const x of Array.isArray(a.value) ? a.value : [a.value]) out.push(sub(x));
      }
      return out;
    };

    let jvm: string[];
    let game: string[];
    if (v.arguments) {
      jvm = collect(v.arguments.jvm);
      game = collect(v.arguments.game);
    } else {
      jvm = [sub('-Djava.library.path=${natives_directory}'), '-cp', sub('${classpath}')];
      game = splitArgs(sub(v.minecraftArguments ?? ''));
    }
    if (o.world && JSON.stringify(v.arguments?.game ?? '').includes('quickPlaySingleplayer')) game.push('--quickPlaySingleplayer', o.world);
    if (o.join) {
      const i = o.join.lastIndexOf(':');
      const host = i > 0 ? o.join.slice(0, i) : o.join;
      const port = i > 0 ? o.join.slice(i + 1) : '25565';
      if (JSON.stringify(v.arguments?.game ?? '').includes('quickPlayMultiplayer')) game.push('--quickPlayMultiplayer', `${host}:${port}`);
      else game.push('--server', host, '--port', port);
    }
    if (logArg) jvm.push(logArg);
    if (PLATFORM === 'darwin' && !jvm.includes('-XstartOnFirstThread') && /lwjgl.*3\./.test(JSON.stringify(v.libraries))) {
      jvm.unshift('-XstartOnFirstThread');
    }
    const args = [`-Xms${o.ramMin}M`, `-Xmx${o.ramMax}M`, ...splitArgs(o.jvmArgs), ...jvm, v.mainClass, ...game];

    /* ---- spawn ---- */
    this.hooks.progress({ phase: 'launch', label: 'Starting Minecraft', pct: -1 });
    this.hooks.log(`[launcher] ${javaBin} ${args.map((a) => (a.includes(' ') ? `"${a}"` : a)).join(' ').slice(0, 400)}...`);
    const child = spawn(javaBin, args, { cwd: o.gameDir, env: { ...process.env, ...o.env }, windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] });
    this.child = child;

    await new Promise<void>((resolve, reject) => {
      let started = false;
      const pipeLines = (stream: Readable) => {
        let buf = '';
        stream.setEncoding('utf8');
        stream.on('data', (d: string) => {
          buf += d;
          const lines = buf.split(/\r?\n/);
          buf = lines.pop() ?? '';
          for (const l of lines) this.hooks.log(l);
        });
      };
      pipeLines(child.stdout!);
      pipeLines(child.stderr!);
      child.once('spawn', () => {
        started = true;
        this.setStatus('running');
        resolve();
      });
      child.once('error', (e) => {
        if (!started) reject(new Error(`Could not start Java: ${e.message}`));
      });
      child.once('exit', (code) => {
        this.child = null;
        if (started) this.setStatus('idle', { exitCode: code });
      });
    });
  }
}
