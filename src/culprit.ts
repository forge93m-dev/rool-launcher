import AdmZip from 'adm-zip';
import fs from 'fs';
import fsp from 'fs/promises';
import path from 'path';
import { Launcher, LaunchOptions } from './launcher';

/**
 * Finds the mod that breaks the game by starting it again and again with part of the mods, halving what is left each time.
 * All of it happens in a copy of the profile, so the player's mods, settings and worlds are only read.
 */
export interface Mod {
  file: string;
  id: string;
  name: string;
  ids: string[]; // everything the jar brings along: its own id, what it provides, and the mods packed inside it
  needs: string[];
}
/** ok: the game started. bad: it broke. unsure: it could not be tried like this (a mod was missing another one). */
export type Outcome = 'ok' | 'bad' | 'unsure';
export interface Found {
  /** fine: it starts now. mismatch: a mod asks for one that is missing or too old, which the game itself names. */
  kind: 'fine' | 'mismatch' | 'not-mods' | 'mods';
  /** The guilty ones; two when a mod only breaks the game together with another. */
  culprits: Mod[][];
  /** Whether the game was seen to start without them. */
  sure: boolean;
}

/* ------------------------------------------------------------ the mods */
const BUILT_IN = new Set(['minecraft', 'java', 'fabricloader', 'fabric-loader', 'mixinextras']);

function readJar(jar: string | Buffer, depth = 0): { id: string; name: string; ids: string[]; needs: string[] } | null {
  try {
    const zip = new AdmZip(jar);
    const e = zip.getEntry('fabric.mod.json');
    if (!e) return null;
    // some mods have raw line breaks inside their texts, which strict JSON does not allow
    const j = JSON.parse(e.getData().toString('utf8').replace(/[\u0000-\u001f]+/g, ' '));
    const ids: string[] = [j.id, ...(Array.isArray(j.provides) ? j.provides : [])];
    for (const n of depth < 3 && Array.isArray(j.jars) ? j.jars : []) {
      const inner = typeof n?.file === 'string' && zip.getEntry(n.file);
      const r = inner && readJar(inner.getData(), depth + 1);
      if (r) ids.push(...r.ids);
    }
    return { id: String(j.id), name: typeof j.name === 'string' ? j.name : String(j.id), ids: [...new Set(ids)], needs: Object.keys(j.depends ?? {}).filter((d) => !BUILT_IN.has(d)) };
  } catch {
    return null;
  }
}

export async function readMods(dir: string): Promise<Mod[]> {
  const out: Mod[] = [];
  for (const file of (await fsp.readdir(dir).catch(() => [] as string[])).sort()) {
    if (!file.endsWith('.jar')) continue;
    out.push({ file, ...(readJar(path.join(dir, file)) ?? { id: file, name: file, ids: [], needs: [] }) });
    await new Promise((r) => setImmediate(r)); // the window stays alive while many jars are read
  }
  return out;
}

/** The mods a mod cannot do without, as far as they are there. */
function direct(mod: Mod, all: Mod[]): Mod[] {
  const out = new Set<Mod>();
  for (const need of mod.needs) {
    if (mod.ids.includes(need)) continue;
    const by = all.find((m) => m.id === need) ?? all.find((m) => m.ids.includes(need));
    if (by && by !== mod) out.add(by);
  }
  return [...out];
}
export function withNeeds(mods: Mod[], all: Mod[]): Set<Mod> {
  const out = new Set<Mod>();
  const add = (m: Mod) => {
    if (out.has(m)) return;
    out.add(m);
    direct(m, all).forEach(add);
  };
  mods.forEach(add);
  return out;
}
/** These mods and everything that needs them. */
export function withUsers(mods: Mod[], all: Mod[]): Set<Mod> {
  return new Set(all.filter((m) => [...withNeeds([m], all)].some((n) => mods.includes(n))));
}
/** Every mod after the ones it needs, so that the first so many of them can always run. */
function ordered(all: Mod[]): Mod[] {
  const out = new Set<Mod>();
  const visit = (m: Mod, path: Mod[]) => {
    if (out.has(m) || path.includes(m)) return;
    direct(m, all).forEach((d) => visit(d, [...path, m]));
    out.add(m);
  };
  all.forEach((m) => visit(m, []));
  return [...out];
}

/* ---------------------------------------------------------- the search */
/**
 * `test` starts the game with these mods. `suspects`: ids the crash itself points at; leaving one of them out is tried first,
 * which often ends the search at once.
 */
export async function hunt(mods: Mod[], suspects: string[], test: (mods: Mod[], left: number) => Promise<Outcome>): Promise<Found> {
  const all = ordered(mods);
  const none: Found = { kind: 'fine', culprits: [], sure: true };
  const now = await test(all, all.length);
  if (now === 'ok') return none;
  if (now === 'unsure') return { ...none, kind: 'mismatch' };

  for (const id of suspects.slice(0, 2)) {
    const m = all.find((x) => x.id === id) ?? all.find((x) => x.ids.includes(id));
    if (!m) continue;
    const without = withUsers([m], all);
    // a library half of the mods stand on is not worth a try: without it hardly anything is left that could break
    if (without.size > Math.max(3, all.length / 4)) continue;
    if ((await test(all.filter((x) => !without.has(x)), all.length)) === 'ok') return { kind: 'mods', culprits: [[m]], sure: true };
  }
  if ((await test([], all.length)) !== 'ok') return { ...none, kind: 'not-mods' };

  /** The first mod of `pool` that breaks the game when it joins `fixed` and the ones before it. With all of `pool` it breaks. */
  const first = async (fixed: Set<Mod>, pool: Mod[]): Promise<number> => {
    let good = 0;
    let bad = pool.length;
    while (bad - good > 1) {
      let mid = (good + bad) >> 1;
      let r = await test([...fixed, ...pool.slice(0, mid)], bad - good);
      for (let more = 0; r === 'unsure' && more < 3 && mid + 1 < bad; more++) r = await test([...fixed, ...pool.slice(0, ++mid)], bad - good);
      if (r === 'bad') bad = mid;
      else good = mid;
    }
    return bad - 1;
  };

  const culprits: Mod[][] = [];
  let left = all;
  for (let round = 0; round < 3; round++) {
    const at = await first(new Set(), left);
    const guilty = left[at];
    const own = withNeeds([guilty], left);
    const before = left.slice(0, at).filter((m) => !own.has(m));
    const found = [guilty];
    // alone it may be harmless: then another one before it is part of the trouble
    if (before.length && (await test([...own], before.length)) === 'ok') found.push(before[await first(own, before)]);
    culprits.push(found);
    const gone = withUsers([guilty], left);
    left = left.filter((m) => !gone.has(m));
    if (!left.length || (await test(left, 1)) === 'ok') return { kind: 'mods', culprits, sure: true };
  }
  return { kind: 'mods', culprits, sure: false };
}

/** About how many times the game will be started. */
export const startsFor = (mods: number) => 4 + Math.ceil(Math.log2(Math.max(1, mods)));

/* ------------------------------------------------- starting the game */
export class Stopped extends Error {
  constructor() {
    super('Stopped');
  }
}

/** Starts the game in a copy of a profile and sees whether it gets to the title screen, or into the world. */
export class Trials {
  private readonly game: Launcher;
  private stopped = false;
  private line: (l: string) => void = () => undefined;
  private ended: (code: number | null, error?: string) => void = () => undefined;

  constructor(root: string, private readonly dir: string, private readonly from: string, private readonly options: Omit<LaunchOptions, 'gameDir' | 'world'>, private readonly world: string | null,
    /** How long the game must live on after it got there. */
    private readonly calm = world ? 15_000 : 9_000) {
    this.game = new Launcher(root, {
      progress: () => undefined,
      log: (l) => this.line(l),
      status: (s, info) => {
        if (s === 'idle') this.ended(info?.exitCode ?? null, info?.error);
      },
    });
  }

  stop() {
    this.stopped = true;
    this.game.cancel();
    this.game.kill();
  }

  async prepare() {
    await fsp.rm(this.dir, { recursive: true, force: true });
    await fsp.mkdir(path.join(this.dir, 'mods'), { recursive: true });
    for (const item of ['config', 'defaultconfigs']) {
      const src = path.join(this.from, item);
      if (fs.existsSync(src)) await fsp.cp(src, path.join(this.dir, item), { recursive: true });
    }
    // a small silent window; the player's own packs stay out of it
    const kept = (await fsp.readFile(path.join(this.from, 'options.txt'), 'utf8').catch(() => '')).split(/\r?\n/)
      .filter((l) => l && !/^(fullscreen|soundCategory_master|pauseOnLostFocus|resourcePacks|incompatibleResourcePacks|onboardAccessibility|tutorialStep|skipMultiplayerWarning|enableVsync|maxFps):/.test(l));
    await fsp.writeFile(path.join(this.dir, 'options.txt'), [...kept, 'fullscreen:false', 'soundCategory_master:0.0', 'pauseOnLostFocus:false', 'onboardAccessibility:false', 'tutorialStep:none', 'maxFps:30', ''].join('\n'));
    if (this.world) {
      const src = path.join(this.from, 'saves', this.world);
      await fsp.cp(src, path.join(this.dir, 'saves', this.world), { recursive: true, filter: (f) => path.basename(f) !== 'session.lock' });
    }
  }

  async clean() {
    await fsp.rm(this.dir, { recursive: true, force: true, maxRetries: 5, retryDelay: 400 }).catch(() => undefined);
  }

  async run(mods: Mod[]): Promise<Outcome> {
    if (this.stopped) throw new Stopped();
    const into = path.join(this.dir, 'mods');
    await fsp.rm(into, { recursive: true, force: true, maxRetries: 5, retryDelay: 400 });
    await fsp.mkdir(into, { recursive: true });
    for (const m of mods) {
      const src = path.join(this.from, 'mods', m.file);
      // the same file under a second name: no copying, and removing it here leaves the player's one alone
      await fsp.link(src, path.join(into, m.file)).catch(() => fsp.copyFile(src, path.join(into, m.file)));
    }
    const reports = path.join(this.dir, 'crash-reports');
    await fsp.rm(reports, { recursive: true, force: true });

    return new Promise<Outcome>((resolve, reject) => {
      let result: Outcome | null = null;
      let there: NodeJS.Timeout | undefined;
      const end = (r: Outcome) => {
        if (result) return;
        result = r;
        this.game.kill();
      };
      const crashed = () => fs.existsSync(reports) && fs.readdirSync(reports).length > 0;
      // some mods catch a crash and show a screen instead of closing the game, but the report is written all the same
      const watch = setInterval(() => crashed() && end('bad'), 1000);
      const limit = setTimeout(() => end('bad'), 6 * 60_000); // hangs
      this.line = (l) => {
        if (/Incompatible mods? (set )?found|Mod resolution (failed|encountered an incompatible mod set)|Some of your mods are incompatible/i.test(l)) return end('unsure');
        const arrived = this.world ? /joined the game|logged in with entity id/.test(l) : /Sound engine started|Error starting SoundSystem/.test(l);
        if (arrived && !there) there = setTimeout(() => end(crashed() ? 'bad' : 'ok'), this.calm);
      };
      this.ended = (code, error) => {
        clearInterval(watch);
        clearTimeout(limit);
        clearTimeout(there);
        this.line = () => undefined;
        if (this.stopped) reject(new Stopped());
        else if (result) resolve(result);
        else if (error) reject(new Error(error));
        else if (code === 0 && !crashed()) reject(new Error('The game window was closed, so the search was stopped. Let it open and close by itself.'));
        else resolve('bad');
      };
      this.game.play({ ...this.options, gameDir: this.dir, world: this.world ?? undefined }).catch(reject);
    });
  }
}
