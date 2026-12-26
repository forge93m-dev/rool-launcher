import { app, BrowserWindow, clipboard, ClipboardItem, dialog, ipcMain, nativeImage, safeStorage, shell } from 'electron';
import { execFile } from 'child_process';
import fs from 'fs';
import fsp from 'fs/promises';
import os from 'os';
import path from 'path';
import { pathToFileURL } from 'url';
import crypto from 'crypto';
import { Launcher } from './launcher';
import * as modrinth from './modrinth';
import { ping } from './servers';
import { applySkin, validateSkin } from './skin';
import { defaultVariant, extractDefaultSkin } from './defaultskin';
import * as modpack from './modpack';
import { analyzeCrash, findModFile, Fix } from './crash';
import { Account, NameInfo } from './account';
import { Figure } from './figure';
import { hunt, readMods, startsFor, Stopped, Trials, withUsers } from './culprit';
import { listWallpapers, steamFolder } from './wallpapers';
import { backupWorlds, childPath, lastWorld, listBackups, listShots, listWorlds, restoreBackup } from './library';
import { decodeShare, encodeShare, SharedProfile } from './share';
import { CLIENT_JAR_NAME, CLIENT_MC, CLIENT_VERSIONS, clientAvailable, clientSupports, pinTooOldForClient, syncRoolClient } from './roolclient';
import { checkUpdates, RELEASES_REPO } from './updates';
import type { AppUpdater } from 'electron-updater';
import * as res from './resources';
import * as archive from './archive';
import * as foreign from './foreign';

type Loader = 'vanilla' | 'fabric' | 'forge' | 'neoforge';
interface Profile {
  id: string;
  name: string;
  version: string; // a version id, or "latest" for the newest release
  color: number; // hue 0..360
  loader?: Loader;
  loaderVersion?: string; // pinned by modpacks
  roolClient?: boolean; // install the Rool Client mod (Fabric on a supported Minecraft version)
  /** Which sets of mods come with Rool Client in this profile. A missing key follows the default from Settings. */
  bundles?: { performance?: boolean; quality?: boolean; visual?: boolean; utility?: boolean; crash?: boolean };
  ramMax?: number; // overrides the global setting
  javaPath?: string; // overrides the global setting
  /** The folder under instances/ that holds this profile's game files; a missing value means the folder is named after the id. */
  dir?: string;
  lastPlayed?: number;
  playTime?: number; // milliseconds spent in the game with this profile
}
interface SavedSkin {
  id: string;
  name: string;
}
interface Server {
  id: string;
  name: string;
  address: string;
}
interface Config {
  username: string;
  ramMin: number;
  ramMax: number;
  javaPath: string;
  jvmArgs: string;
  showSnapshots: boolean;
  showOld: boolean;
  codeSaved?: string; // the account whose recovery code the player has put away
  character?: boolean; // the player's character on the home page (default on)
  onLaunch: 'minimize' | 'keep' | 'close';
  armModel?: 'auto' | 'wide' | 'slim';
  performanceBundle?: boolean; // install speed-up mods next to Rool Client (default on)
  qualityBundle?: boolean; // install everyday helper mods next to Rool Client (default on)
  visualBundle?: boolean; // mods that change how the game looks (default on)
  utilityBundle?: boolean; // small everyday tools (default on)
  crashBundle?: boolean; // crash fixers and profilers (default on)
  ramAuto?: boolean; // choose the memory from the computer's free memory when a profile has none of its own (default on)
  lastServer?: string; // id of the server joined last, for the one-click button
  bgMode?: 'landscape' | 'screenshot' | 'file'; // the background of the launcher window
  bgFile?: string; // the picture or video picked for bgMode 'file'
  skins: SavedSkin[];
  activeSkin: string; // id of the skin in use, '' for the game's default
  profiles: Profile[];
  servers: Server[];
  selected: string;
  window?: { width: number; height: number; maximized: boolean };
}

/**
 * On Windows, programs started from a packaged app (for example another app's terminal) get their
 * AppData folder redirected to a hidden per-app location. Fabric compares file paths and breaks when
 * the game files live there, so the launcher keeps its data in the home folder, which is never redirected.
 */
function useStableDataFolder() {
  if (process.platform !== 'win32') return;
  const legacy = app.getPath('userData');
  const stable = process.env.ROOL_DATA_DIR || path.join(os.homedir(), '.rool-launcher'); // the variable lets tests run beside a launcher that is already open
  app.setPath('userData', stable);
  try {
    if (!fs.existsSync(path.join(legacy, 'config.json')) || fs.existsSync(path.join(stable, 'config.json'))) return;
    // First run after the move: bring over profiles, skins and the downloaded game files.
    fs.mkdirSync(stable, { recursive: true });
    for (const item of ['skins', 'default-skins', 'minecraft', 'skin.png', 'config.json']) {
      const from = path.join(legacy, item);
      if (fs.existsSync(from)) fs.cpSync(from, path.join(stable, item), { recursive: true });
    }
  } catch (e) {
    console.error('Could not move the old launcher data', e);
  }
}
useStableDataFolder();

const root = path.join(app.getPath('userData'), 'minecraft');
const cfgFile = path.join(app.getPath('userData'), 'config.json');
const skinFile = path.join(app.getPath('userData'), 'skin.png'); // legacy single-skin location
const skinsDir = path.join(app.getPath('userData'), 'skins');
const skinPath = (id: string) => path.join(skinsDir, `${id}.png`);
const LOADERS: Loader[] = ['vanilla', 'fabric', 'forge', 'neoforge'];
const defaultProfile = (): Profile => ({ id: crypto.randomUUID(), name: 'Latest Release', version: 'latest', color: 150, loader: 'vanilla' });

function defaults(): Config {
  const p = defaultProfile();
  const totalMb = Math.floor(os.totalmem() / 1048576);
  return {
    username: 'Player',
    ramMin: 512,
    ramMax: Math.max(1024, Math.min(4096, Math.floor(totalMb / 2 / 256) * 256)),
    javaPath: '',
    jvmArgs: '',
    showSnapshots: false,
    showOld: false,
    character: true,
    onLaunch: 'minimize',
    armModel: 'auto',
    skins: [],
    activeSkin: '',
    profiles: [p],
    servers: [],
    selected: p.id,
  };
}

const COSMETICS_SERVER = 'https://yeee.tailce5b04.ts.net'; // the Rool server: the cosmetics the game shows
const roolServer = process.env.ROOL_COSMETICS || COSMETICS_SERVER; // the variable is for tests
const figure = new Figure(roolServer, path.join(app.getPath('userData'), 'figure')); // the character on the home page
let config: Config = defaults();
function loadConfig() {
  try {
    config = { ...defaults(), ...JSON.parse(fs.readFileSync(cfgFile, 'utf8')) };
    if (!config.profiles.some((p) => p.id === config.selected)) config.selected = config.profiles[0]?.id ?? '';
    // Older versions kept one skin at userData/skin.png: move it into the library.
    if (fs.existsSync(skinFile)) {
      const id = crypto.randomUUID();
      fs.mkdirSync(skinsDir, { recursive: true });
      fs.copyFileSync(skinFile, skinPath(id));
      fs.rmSync(skinFile, { force: true });
      config.skins.push({ id, name: 'My skin' });
      config.activeSkin = id;
      saveConfig();
    }
  } catch {
    config = defaults();
  }
}
function saveConfig() {
  fs.mkdirSync(path.dirname(cfgFile), { recursive: true });
  const tmp = cfgFile + '.tmp';
  fs.writeFileSync(tmp, JSON.stringify(config, null, 2));
  fs.renameSync(tmp, cfgFile);
}

let win: BrowserWindow | null = null;
const gameLines: string[] = [];
let lastLaunch: { profileId: string; startedAt: number } | null = null;
let session: { profileId: string; start: number } | null = null; // the game run that is being timed
const send = (ch: string, ...a: unknown[]) => win?.webContents.send(ch, ...a);

const launcher = new Launcher(root, {
  progress: (p) => send('progress', p),
  log: (l) => {
    gameLines.push(l);
    if (gameLines.length > 800) gameLines.shift();
    send('log', l);
  },
  status: (s, info) => {
    send('status', s, info);
    // Play time: counted from the moment the game is running until it exits.
    if (s === 'running' && lastLaunch) session = { profileId: lastLaunch.profileId, start: Date.now() };
    if (s === 'idle' && session) {
      // A name changed in the game's Wardrobe is kept: the game leaves it in config/roolname.txt.
      try {
        const file = path.join(instanceDir(session.profileId), 'config', 'roolname.txt');
        if (fs.existsSync(file)) {
          const name = fs.readFileSync(file, 'utf8').trim();
          fs.rmSync(file, { force: true });
          if (validName(name) && name !== config.username) {
            config.username = name;
            saveConfig();
            send('config', config);
            send('notice', 'Your name is now ' + name);
            void ownName();
          }
        }
      } catch {
        /* the name stays as it was */
      }
      const p = config.profiles.find((x) => x.id === session!.profileId);
      if (p) {
        p.playTime = (p.playTime ?? 0) + Math.max(0, Date.now() - session.start);
        saveConfig();
        send('config', config);
      }
      session = null;
    }
    if (s === 'idle' && info?.exitCode && lastLaunch) {
      const ll = lastLaunch;
      lastLaunch = null;
      analyzeCrash({ lines: [...gameLines], gameDir: instanceDir(ll.profileId), since: ll.startedAt, exitCode: info.exitCode, profileId: ll.profileId })
        .then((rep) => { send('crash', rep); if (win?.isMinimized()) win.restore(); })
        .catch(() => undefined);
    }
    if (!win) return;
    if (s === 'running') {
      if (config.onLaunch === 'minimize') win.minimize();
      else if (config.onLaunch === 'close') win.close();
    } else if (s === 'idle' && config.onLaunch === 'minimize' && win.isMinimized()) win.restore();
  },
});

function createWindow() {
  const mac = process.platform === 'darwin';
  const saved = config.window;
  win = new BrowserWindow({
    width: saved?.width ?? 1120,
    height: saved?.height ?? 720,
    minWidth: 940,
    minHeight: 620,
    show: false,
    frame: mac,
    titleBarStyle: mac ? 'hiddenInset' : undefined,
    trafficLightPosition: mac ? { x: 20, y: 20 } : undefined,
    backgroundColor: '#0a0c10',
    title: 'Rool Launcher',
    icon: path.join(__dirname, '..', 'build', 'icon.png'),
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, nodeIntegration: false },
  });
  if (saved?.maximized) win.maximize();
  win.setMenuBarVisibility(false);
  win.once('ready-to-show', () => win?.show());
  win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  win.webContents.on('will-navigate', (e) => e.preventDefault());
  win.on('close', () => {
    if (!win) return;
    const b = win.getNormalBounds();
    config.window = { width: b.width, height: b.height, maximized: win.isMaximized() };
    saveConfig();
  });
  win.on('closed', () => (win = null));
  win.loadFile(path.join(__dirname, '..', 'renderer', 'index.html'));
  // Developer check: ROOL_SHOTS=<folder> takes a picture of every page and quits.
  const shots = process.env.ROOL_SHOTS;
  if (shots) {
    win.webContents.once('did-finish-load', async () => {
      const w = win;
      if (!w) return;
      fs.mkdirSync(shots, { recursive: true });
      const wait = (ms: number) => new Promise((r) => setTimeout(r, ms));
      await wait(2500);
      for (const page of process.env.ROOL_SHOTS_FAST ? [] : ['play', 'mods', 'packs', 'resources', 'shaders', 'library', 'settings']) {
        await w.webContents.executeJavaScript(`document.querySelector('[data-page="${page}"]').click(); new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)))`);
        await wait(2600);
        fs.writeFileSync(path.join(shots, page + '.png'), (await w.webContents.capturePage()).toPNG());
        if (page === 'mods') {
          await w.webContents.executeJavaScript(`[...document.querySelectorAll('#page-mods .seg button')].find((b) => b.textContent.startsWith('Installed')).click()`);
          await wait(1500);
          fs.writeFileSync(path.join(shots, 'mods-installed.png'), (await w.webContents.capturePage()).toPNG());
        }
        if (page === 'settings') {
          for (const tab of ['Background', 'Memory', 'Java', 'Launcher']) {
            await w.webContents.executeJavaScript(`[...document.querySelectorAll('.set-tabs button')].find((b) => b.textContent === '${tab}').click()`);
            await wait(1200);
            fs.writeFileSync(path.join(shots, 'settings-' + tab.toLowerCase() + '.png'), (await w.webContents.capturePage()).toPNG());
          }
        }
        if (page === 'resources' || page === 'shaders') {
          await w.webContents.executeJavaScript(`[...document.querySelectorAll('#page-${page} .seg button')].find((b) => b.textContent === 'Browse').click()`);
          await wait(3500);
          fs.writeFileSync(path.join(shots, page + '-browse.png'), (await w.webContents.capturePage()).toPNG());
        }
      }
      await w.webContents.executeJavaScript(`document.querySelector('[data-page="play"]').click(); profileModal(null); new Promise((r) => setTimeout(r, 600))`);
      await w.webContents.executeJavaScript(`[...document.querySelectorAll('.modal .seg button')].find((b) => b.textContent === 'Rool Client').click(); new Promise((r) => setTimeout(r, 500))`);
      await w.webContents.executeJavaScript(`document.querySelectorAll('.scrim, .scrim .modal').forEach((e) => { e.style.animation = 'none'; e.style.opacity = '1'; })`);
      await wait(600);
      fs.writeFileSync(path.join(shots, 'newinstance.txt'), String(await w.webContents.executeJavaScript(`JSON.stringify({ n: document.querySelector('#modal-root').children.length, cls: document.querySelector('#modal-root').firstElementChild && document.querySelector('#modal-root').firstElementChild.className, rect: document.querySelector('.modal') && document.querySelector('.modal').getBoundingClientRect(), op: document.querySelector('.scrim') && getComputedStyle(document.querySelector('.scrim')).opacity })`)));
      fs.writeFileSync(path.join(shots, 'newinstance.png'), (await w.webContents.capturePage()).toPNG());
      await w.webContents.executeJavaScript(`document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' })); new Promise((r) => setTimeout(r, 400))`);
      w.webContents.sendInputEvent({ type: 'mouseMove', x: 20, y: 300 });
      await wait(1200);
      fs.writeFileSync(path.join(shots, 'hover.png'), (await w.webContents.capturePage()).toPNG());
      await w.webContents.executeJavaScript(`document.querySelector('[data-page="play"]').click(); document.querySelector('.inst-btn').click(); 1`);
      await wait(1500);
      fs.writeFileSync(path.join(shots, 'picker.png'), (await w.webContents.capturePage()).toPNG());
      app.quit();
    });
  }
}

const validName = (n: string) => /^[A-Za-z0-9_]{3,16}$/.test(n);
const profileById = (id: string) => {
  const p = config.profiles.find((x) => x.id === id);
  if (!p) throw new Error('Profile not found');
  return p;
};
const instancesRoot = () => path.join(root, 'instances');
const instanceDir = (id: string) => path.join(instancesRoot(), config.profiles.find((p) => p.id === id)?.dir ?? id);

/** A folder name for a profile: its own name, made safe for Windows, with " (1)", " (2)" ... added when the name is taken. */
function folderName(name: string, self?: Profile): string {
  let base = name.replace(/[<>:"/\\|?*\x00-\x1f]/g, '').replace(/[. ]+$/, '').trim().slice(0, 60);
  if (!base || /^(con|prn|aux|nul|com\d|lpt\d)$/i.test(base)) base = 'Profile';
  const taken = (n: string) =>
    fs.existsSync(path.join(instancesRoot(), n)) || config.profiles.some((p) => p !== self && (p.dir ?? p.id).toLowerCase() === n.toLowerCase());
  let n = base;
  for (let i = 1; taken(n); i++) n = `${base} (${i})`;
  return n;
}

/** Gives the profile a folder named after it; a folder that already exists under the id is renamed. Keeps the id folder when that fails. */
function adoptFolder(p: Profile) {
  if (p.dir) return;
  const from = path.join(instancesRoot(), p.id);
  try {
    const name = folderName(p.name, p);
    if (fs.existsSync(from)) fs.renameSync(from, path.join(instancesRoot(), name));
    p.dir = name;
  } catch {
    /* the game may be using the folder: it stays under its id and is tried again next start */
  }
}
const backupsDir = (id: string) => path.join(root, 'backups', id);

async function resolveVersionId(p: Profile): Promise<string> {
  return p.version === 'latest' ? (await launcher.getManifest()).latest.release : p.version;
}

function uniqueName(base: string, except?: Profile): string {
  const taken = new Set(config.profiles.filter((x) => x !== except).map((x) => x.name.toLowerCase()));
  let name = base;
  for (let n = 1; taken.has(name.toLowerCase()); n++) name = `${base} (${n})`;
  return name;
}

/**
 * Memory for the game when the user has not set it: half of the computer's memory, but no more than what is free right
 * now (three quarters of it), at least 2 GB and, when the computer has room, at least 4 GB (many mods need that), at most 8 GB.
 */
function autoRam(): number {
  const total = os.totalmem() / 1048576;
  const free = os.freemem() / 1048576;
  let mb = Math.min(total / 2, Math.max(free * 0.75, 4096));
  mb = Math.max(Math.min(2048, total / 2), Math.min(mb, 8192));
  return Math.floor(mb / 256) * 256;
}

let theAccount: Account | null = null;
/** The player's Rool account. Windows can only lock and open its secret once the app is ready, so it is read late. */
function account(): Account {
  const box = safeStorage.isEncryptionAvailable() ? { lock: (s: string) => safeStorage.encryptString(s), open: (b: Buffer) => safeStorage.decryptString(b) } : null;
  return (theAccount ??= new Account(app.getPath('userData'), box, roolServer));
}

/** Makes the nickname this player's own, if nobody has it yet, and tells the window how it went. */
async function ownName(): Promise<NameInfo> {
  const name = config.username;
  const info = await account().claim(name);
  if (name === config.username) send('account', { ...accountView(), ...info });
  return info;
}
const accountView = () => ({ name: config.username, locked: account().locked, saved: config.codeSaved === account().id() });

async function startGame(profileId: string, join?: string, world?: string) {
  if (trials) throw new Error('The search for the broken mod is still running');
  const profile = profileById(profileId);
  if (!validName(config.username)) throw new Error('Set a valid username in Settings first');
  const versionId = await resolveVersionId(profile);
  if (profile.roolClient && profile.loader === 'fabric' && pinTooOldForClient(profile.loaderVersion)) {
    profile.loaderVersion = undefined; // Rool Client needs a newer Fabric Loader than the one pinned: the newest is used
  }
  profile.lastPlayed = Date.now();
  saveConfig();
  send('config', config);
  gameLines.length = 0;
  lastLaunch = { profileId: profile.id, startedAt: Date.now() };
  const ramMax = profile.ramMax ?? (config.ramAuto !== false ? autoRam() : config.ramMax);
  void launcher.play({
    versionId,
    gameDir: instanceDir(profile.id),
    username: config.username,
    env: profile.roolClient ? { ROOL_TICKET: account().ticket() } : undefined, // lets the game change what this nickname wears
    ramMin: Math.min(config.ramMin, ramMax),
    ramMax,
    javaPath: profile.javaPath || config.javaPath,
    jvmArgs: [config.jvmArgs, profile.roolClient ? `-Drool.cosmetics=${roolServer}` : ''].filter(Boolean).join(' '),
    loader: profile.loader,
    loaderVersion: profile.loaderVersion,
    join,
    world,
    beforeLaunch: async ({ clientJar }) => {
      const synced = await syncRoolClient({ gameDir: instanceDir(profile.id), enabled: !!profile.roolClient, mc: versionId, loader: profile.loader, performance: profile.bundles?.performance ?? config.performanceBundle !== false, quality: profile.bundles?.quality ?? config.qualityBundle !== false, visuals: profile.bundles?.visual ?? config.visualBundle !== false, utility: profile.bundles?.utility ?? config.utilityBundle !== false, crash: profile.bundles?.crash ?? config.crashBundle !== false });
      if (synced === 'updated') send('notice', 'Rool Client was updated to the newest version');
      else if (synced === 'installed') send('notice', 'Rool Client was added to this profile');
      await applySkin({ skinFile: config.activeSkin && fs.existsSync(skinPath(config.activeSkin)) ? skinPath(config.activeSkin) : null, gameDir: instanceDir(profile.id), clientJar, mcVersion: versionId });
    },
  });
}

const opensWorlds = (version: string) => !/^1\.(\d|1\d)(\.|$)/.test(version) && !/^(b|a|rd|c|inf)/.test(version);

/** The search for the mod that breaks the game, while it runs. */
let trials: Trials | null = null;

async function findCulprit(a: { profileId: string; world: boolean; suspects?: string[] }) {
  if (trials || launcher.status !== 'idle') throw new Error('Close the game first');
  const profile = profileById(a.profileId);
  if (profile.loader !== 'fabric') throw new Error('This works for Fabric profiles only');
  const dir = instanceDir(profile.id);
  const versionId = await resolveVersionId(profile);
  const world = a.world && opensWorlds(profile.version) ? await lastWorld(dir) : null;
  if (a.world && !world) throw new Error('This profile has no world to try');
  const ramMax = profile.ramMax ?? (config.ramAuto !== false ? autoRam() : config.ramMax);
  const run = new Trials(root, path.join(root, 'mod-check'), dir, {
    versionId, username: config.username, ramMin: Math.min(config.ramMin, ramMax), ramMax,
    javaPath: profile.javaPath || config.javaPath, jvmArgs: config.jvmArgs, loader: profile.loader, loaderVersion: profile.loaderVersion,
  }, world);
  trials = run;
  try {
    send('hunt', { starts: 0, label: 'Copying the profile' });
    const mods = await readMods(path.join(dir, 'mods'));
    if (!mods.length) throw new Error('This profile has no mods');
    await run.prepare();
    let starts = 0;
    const found = await hunt(mods, (a.suspects ?? []).map(String), (some, left) => {
      send('hunt', { starts: ++starts, about: Math.max(starts, startsFor(mods.length)), left, on: some.length, all: mods.length });
      return run.run(some);
    });
    return {
      ...found, starts,
      culprits: found.culprits.map((group) => group.map((m) => ({ id: m.id, name: m.name, file: m.file, also: [...withUsers([m], mods)].filter((x) => x !== m).map((x) => ({ name: x.name, file: x.file })) }))),
    };
  } catch (e) {
    if (e instanceof Stopped) return null;
    throw e;
  } finally {
    await run.clean();
    trials = null;
  }
}

async function modContext(profileId: string) {
  const profile = profileById(profileId);
  const loader = profile.loader ?? 'vanilla';
  if (loader === 'vanilla') throw new Error('This profile has no mod loader. Edit it and choose Fabric, Forge or NeoForge.');
  return { profile, loader, mc: await resolveVersionId(profile), modsDir: path.join(instanceDir(profile.id), 'mods') };
}
const safeModPath = (modsDir: string, file: string) => {
  const name = path.basename(file);
  if (!/\.jar(\.disabled)?$/.test(name)) throw new Error('Not a mod file');
  return path.join(modsDir, name);
};

function run(cmd: string, args: string[]): Promise<void> {
  return new Promise((resolve, reject) => execFile(cmd, args, (e, _o, stderr) => (e ? reject(new Error(stderr || e.message)) : resolve())));
}

function registerIpc() {
  ipcMain.handle('init', () => ({ config, platform: process.platform, totalMem: Math.floor(os.totalmem() / 1048576) }));
  ipcMain.handle('versions', async () => {
    const m = await launcher.getManifest();
    return { latest: m.latest, versions: m.versions.map((v: any) => ({ id: v.id, type: v.type, date: v.releaseTime })) };
  });
  ipcMain.handle('config:set', (_e, patch: Partial<Config>) => {
    if (patch.username !== undefined && !validName(patch.username)) throw new Error('Username must be 3-16 letters, numbers or underscores');
    const { profiles: _p, servers: _v, selected: _s, skins: _k, activeSkin: _a, ...rest } = patch;
    const renamed = rest.username !== undefined && rest.username !== config.username;
    config = { ...config, ...rest };
    if (renamed) void ownName();
    if (patch.selected && config.profiles.some((p) => p.id === patch.selected)) config.selected = patch.selected;
    saveConfig();
    return config;
  });

  /* ---- profiles ---- */
  ipcMain.handle('profile:save', (_e, p: Partial<Profile> & { name: string; version: string }) => {
    const existing = p.id ? config.profiles.find((x) => x.id === p.id) : undefined;
    const loader: Loader = LOADERS.includes(p.loader as Loader) ? (p.loader as Loader) : 'vanilla';
    const roolClient = loader === 'fabric' && p.roolClient === true;
    const label = (p.version === 'latest' ? 'Latest Release' : p.version) + (roolClient ? ' Rool Client' : loader === 'vanilla' ? '' : ' ' + loader[0].toUpperCase() + loader.slice(1));
    const name = uniqueName(String(p.name).trim().slice(0, 32) || label, existing);
    const ramMax = p.ramMax && p.ramMax >= 512 ? Math.floor(p.ramMax) : undefined;
    const javaPath = p.javaPath?.trim() || undefined;
    const b = p.bundles;
    const bundles = roolClient && b ? { performance: b.performance !== false, quality: b.quality !== false, visual: b.visual !== false, utility: b.utility !== false, crash: b.crash !== false } : undefined;
    if (existing) {
      const keepPin = existing.loader === loader && existing.version === p.version;
      Object.assign(existing, { name, version: p.version, color: p.color ?? existing.color, loader, ramMax, javaPath, roolClient, bundles, loaderVersion: keepPin ? existing.loaderVersion : undefined });
    }
    else {
      const np: Profile = { id: crypto.randomUUID(), name, version: p.version, color: p.color ?? Math.floor(Math.random() * 360), loader, ramMax, javaPath, roolClient, bundles };
      config.profiles.push(np);
      adoptFolder(np);
      config.selected = np.id;
    }
    saveConfig();
    return config;
  });
  ipcMain.handle('profile:delete', (_e, id: string) => {
    config.profiles = config.profiles.filter((p) => p.id !== id);
    if (config.selected === id) config.selected = config.profiles[0]?.id ?? '';
    saveConfig();
    return config;
  });
  ipcMain.handle('profile:duplicate', async (_e, id: string) => {
    const src = profileById(id);
    const copy: Profile = { ...src, id: crypto.randomUUID(), name: uniqueName(src.name), lastPlayed: undefined, dir: undefined };
    copy.dir = folderName(copy.name);
    config.profiles.push(copy);
    // Copy the setup (mods, configs, options, servers) but not the worlds.
    for (const item of ['mods', 'config', 'options.txt', 'servers.dat']) {
      const from = path.join(instanceDir(src.id), item);
      if (fs.existsSync(from)) await fsp.cp(from, path.join(instanceDir(copy.id), item), { recursive: true });
    }
    config.selected = copy.id;
    saveConfig();
    return config;
  });
  ipcMain.handle('profile:backup', async (_e, id: string) => {
    profileById(id);
    const name = await backupWorlds(instanceDir(id), backupsDir(id), null);
    shell.showItemInFolder(path.join(backupsDir(id), name));
    return name;
  });

  /* ---- game ---- */
  ipcMain.handle('play', (_e, id: string) => startGame(id));
  ipcMain.handle('figure:outfit', () => figure.outfit(config.username));
  ipcMain.handle('figure:emote', (_e, id: string) => figure.emote(String(id)));
  // The game can open a world by itself since 1.20.
  ipcMain.handle('play:last-world', async (_e, id: string) => {
    const p = profileById(id);
    return opensWorlds(p.version) ? lastWorld(instanceDir(p.id)) : null;
  });
  ipcMain.handle('play:world', async (_e, a: { id: string; world: string }) => {
    const saves = path.join(instanceDir(profileById(a.id).id), 'saves');
    if (!fs.existsSync(path.join(childPath(saves, a.world), 'level.dat'))) throw new Error('That world is not there any more');
    return startGame(a.id, undefined, a.world);
  });
  ipcMain.handle('join', (_e, serverId: string) => {
    const s = config.servers.find((x) => x.id === serverId);
    if (!s) throw new Error('Server not found');
    if (!config.selected) throw new Error('Create a profile first');
    config.lastServer = s.id;
    saveConfig();
    send('config', config);
    return startGame(config.selected, s.address);
  });
  ipcMain.handle('cancel', () => launcher.cancel());
  ipcMain.handle('kill', () => launcher.kill());
  ipcMain.handle('open-folder', (_e, id: string) => {
    fs.mkdirSync(instanceDir(id), { recursive: true });
    return shell.openPath(instanceDir(id));
  });
  const BG_VIDEO = ['mp4', 'webm'];
  ipcMain.handle('bg:pick', async () => {
    const r = await dialog.showOpenDialog(win!, { title: 'Pick a background picture or video', properties: ['openFile'], filters: [{ name: 'Pictures and videos', extensions: ['png', 'jpg', 'jpeg', 'gif', 'webp', ...BG_VIDEO] }] });
    if (r.canceled || !r.filePaths[0]) return null;
    config.bgFile = r.filePaths[0];
    config.bgMode = 'file';
    saveConfig();
    return config;
  });
  // Wallpaper Engine's videos. The window gets names and pictures; what it picks is looked up here again by its number.
  const wallpapers = async () => { const steam = await steamFolder(); return steam ? listWallpapers(steam) : []; };
  ipcMain.handle('bg:wallpapers', async () => (await wallpapers()).map((w) => ({ id: w.id, title: w.title, preview: w.preview && pathToFileURL(w.preview).href, on: w.file === config.bgFile })));
  ipcMain.handle('bg:wallpaper', async (_e, id: string) => {
    const w = (await wallpapers()).find((x) => x.id === id);
    if (!w) throw new Error('This wallpaper is not on the computer any more');
    config.bgFile = w.file;
    config.bgMode = 'file';
    saveConfig();
    return config;
  });
  ipcMain.handle('bg:file', () => {
    const file = config.bgFile;
    if (!file || !fs.existsSync(file)) return null;
    return { url: pathToFileURL(file).href, video: BG_VIDEO.includes(path.extname(file).slice(1).toLowerCase()) };
  });

  ipcMain.handle('pick-java', async () => {
    const r = await dialog.showOpenDialog(win!, { properties: ['openFile'], title: 'Select Java executable' });
    return r.canceled ? null : r.filePaths[0];
  });

  /* ---- skin ---- */
  const skinData = (id: string) => 'data:image/png;base64,' + fs.readFileSync(skinPath(id)).toString('base64');
  const skinState = () => {
    config.skins = config.skins.filter((s) => fs.existsSync(skinPath(s.id)));
    if (config.activeSkin && !config.skins.some((s) => s.id === config.activeSkin)) config.activeSkin = '';
    return { active: config.activeSkin, skins: config.skins.map((s) => ({ id: s.id, name: s.name, url: skinData(s.id) })) };
  };
  const uniqueSkinName = (base: string) => {
    const taken = new Set(config.skins.map((s) => s.name.toLowerCase()));
    let name = base;
    for (let n = 2; taken.has(name.toLowerCase()); n++) name = `${base} (${n})`;
    return name;
  };
  ipcMain.handle('skin:get', () => (config.activeSkin && fs.existsSync(skinPath(config.activeSkin)) ? skinData(config.activeSkin) : null));
  ipcMain.handle('skins:list', () => skinState());
  ipcMain.handle('skins:add', async () => {
    const r = await dialog.showOpenDialog(win!, { title: 'Add skins', properties: ['openFile', 'multiSelections'], filters: [{ name: 'PNG skin', extensions: ['png'] }] });
    const errors: string[] = [];
    let last = '';
    for (const f of r.canceled ? [] : r.filePaths) {
      try {
        const buf = await fsp.readFile(f);
        validateSkin(buf);
        const id = crypto.randomUUID();
        await fsp.mkdir(skinsDir, { recursive: true });
        await fsp.writeFile(skinPath(id), buf);
        config.skins.push({ id, name: uniqueSkinName(path.basename(f, path.extname(f)).trim().slice(0, 24) || 'Skin') });
        last = id;
      } catch (e: any) {
        errors.push(`${path.basename(f)}: ${e.message}`);
      }
    }
    if (last) config.activeSkin = last;
    saveConfig();
    return { ...skinState(), errors };
  });
  ipcMain.handle('skins:use', (_e, id: string) => {
    if (id && !config.skins.some((s) => s.id === id)) throw new Error('Skin not found');
    config.activeSkin = id || '';
    saveConfig();
    return skinState();
  });
  ipcMain.handle('skins:rename', (_e, a: { id: string; name: string }) => {
    const s = config.skins.find((x) => x.id === a.id);
    if (!s) throw new Error('Skin not found');
    const base = String(a.name).trim().slice(0, 24);
    if (base) {
      const taken = new Set(config.skins.filter((x) => x !== s).map((x) => x.name.toLowerCase()));
      let name = base;
      for (let n = 2; taken.has(name.toLowerCase()); n++) name = `${base} (${n})`;
      s.name = name;
      saveConfig();
    }
    return skinState();
  });
  ipcMain.handle('skins:delete', async (_e, id: string) => {
    config.skins = config.skins.filter((s) => s.id !== id);
    if (config.activeSkin === id) config.activeSkin = '';
    await fsp.rm(skinPath(id), { force: true });
    saveConfig();
    return skinState();
  });
  ipcMain.handle('skin:default', async () => {
    const v = defaultVariant(config.username);
    const cache = path.join(app.getPath('userData'), 'default-skins', `${v.slim ? 'slim' : 'wide'}-${v.name}.png`);
    let buf: Buffer | null = fs.existsSync(cache) ? await fsp.readFile(cache) : null;
    if (!buf) {
      const versionsDir = path.join(root, 'versions');
      const jars = fs.existsSync(versionsDir)
        ? fs.readdirSync(versionsDir).map((d) => path.join(versionsDir, d, d + '.jar')).filter((j) => fs.existsSync(j)).sort((a, b) => fs.statSync(b).mtimeMs - fs.statSync(a).mtimeMs)
        : [];
      buf = extractDefaultSkin(jars, v);
      if (!buf) buf = extractDefaultSkin([await launcher.ensureLatestClient()], v);
      if (!buf) throw new Error('Could not find the default skin in the game files');
      await fsp.mkdir(path.dirname(cache), { recursive: true });
      await fsp.writeFile(cache, buf);
    }
    return { url: 'data:image/png;base64,' + buf.toString('base64'), slim: v.slim, name: v.name };
  });
  /* ---- drag and drop ---- */
  ipcMain.handle('drop:install', async (_e, a: { paths: string[]; profileId?: string }) => {
    const done: string[] = [];
    const problems: string[] = [];
    for (const file of a.paths.slice(0, 20)) {
      const name = path.basename(file);
      try {
        if (/\.jar$/i.test(name)) {
          if (!a.profileId) throw new Error('Pick a profile first');
          const c = await modContext(a.profileId);
          await fsp.mkdir(c.modsDir, { recursive: true });
          await fsp.copyFile(file, safeModPath(c.modsDir, name));
          done.push(name);
        } else if (/\.mrpack$/i.test(name)) {
          const id = crypto.randomUUID();
          const dir = instanceDir(id);
          try {
            const meta = await modpack.installPack('', dir, (pct, label) => send('pack-progress', { pct, label }), { localFile: file });
            config.profiles.push({ id, name: uniqueName(meta.name), version: meta.mc, color: Math.floor(Math.random() * 12) * 30, loader: meta.loader, loaderVersion: meta.loaderVersion });
            adoptFolder(config.profiles[config.profiles.length - 1]);
            config.selected = id;
            saveConfig();
            done.push(name);
          } catch (e) {
            await fsp.rm(dir, { recursive: true, force: true });
            throw e;
          }
        } else {
          problems.push(name + ': only .jar mods and .mrpack modpacks can be dropped here');
        }
      } catch (e) {
        problems.push(name + ': ' + (e as Error).message);
      }
    }
    return { done, problems, config };
  });

  /* ---- modpacks ---- */
  ipcMain.handle('packs:search', (_e, a: { query: string; offset?: number }) => modpack.searchPacks(String(a.query ?? '').trim(), a.offset ?? 0));
  ipcMain.handle('packs:install', async (_e, projectId: string) => {
    const id = crypto.randomUUID();
    const dir = instanceDir(id);
    try {
      const meta = await modpack.installPack(projectId, dir, (pct, label) => send('pack-progress', { pct, label }));
      const totalMb = Math.floor(os.totalmem() / 1048576);
      const ramMax = Math.max(config.ramMax, Math.min(6144, Math.floor(totalMb / 2 / 256) * 256));
      config.profiles.push({ id, name: uniqueName(meta.name), version: meta.mc, color: Math.floor(Math.random() * 12) * 30, loader: meta.loader, loaderVersion: meta.loaderVersion, ramMax: ramMax > config.ramMax ? ramMax : undefined });
      adoptFolder(config.profiles[config.profiles.length - 1]);
      config.selected = id;
      saveConfig();
      return config;
    } catch (e) {
      await fsp.rm(dir, { recursive: true, force: true });
      throw e;
    }
  });


  ipcMain.handle('client:info', () => ({ available: clientAvailable(), pattern: CLIENT_MC.source, versions: CLIENT_VERSIONS.filter((v) => clientAvailable(v)) }));

  /* ---- updates ---- */
  ipcMain.handle('mods:updates', async (_e, id: string) => {
    const c = await modContext(id);
    return modrinth.checkModUpdates(await modrinth.listInstalled(c.modsDir), c.mc, c.loader);
  });
  ipcMain.handle('mods:update', async (_e, a: { profileId: string; update: modrinth.ModUpdate }) => {
    const c = await modContext(a.profileId);
    return modrinth.applyModUpdate(c.modsDir, a.update);
  });
  ipcMain.handle('packs:check', async (_e, id: string) => {
    profileById(id);
    const info = modpack.readPackInfo(instanceDir(id));
    if (!info || !info.projectId) return null; // packs added from a file have nothing to compare with
    const latest = await modpack.latestPackVersion(info.projectId);
    return { current: info.versionNumber, latest: latest.number, available: latest.id !== info.versionId };
  });
  ipcMain.handle('packs:update', async (_e, id: string) => {
    const p = profileById(id);
    if (launcher.status !== 'idle') throw new Error('Close the game before updating a modpack');
    const info = modpack.readPackInfo(instanceDir(id));
    if (!info?.projectId) throw new Error('This profile was not installed from a Modrinth modpack, so it cannot be updated automatically');
    const latest = await modpack.latestPackVersion(info.projectId);
    const meta = await modpack.installPack(info.projectId, instanceDir(id), (pct, label) => send('pack-progress', { id, pct, label }), { versionId: latest.id, update: true });
    Object.assign(p, { version: meta.mc, loader: meta.loader, loaderVersion: meta.loaderVersion });
    saveConfig();
    return config;
  });

  /* ---- screenshots, worlds, backups ---- */
  const shotPath = (id: string, file: string) => childPath(path.join(instanceDir(profileById(id).id), 'screenshots'), file);
  ipcMain.handle('lib:worlds', (_e, id: string) => listWorlds(instanceDir(profileById(id).id)));
  ipcMain.handle('lib:shots', (_e, id: string) => listShots(instanceDir(profileById(id).id)));
  ipcMain.handle('lib:thumb', (_e, a: { id: string; file: string; width?: number }) => {
    const img = nativeImage.createFromPath(shotPath(a.id, a.file));
    if (img.isEmpty()) return null;
    const out = img.resize({ width: Math.min(a.width ?? 360, 1600), quality: 'good' });
    return 'data:image/jpeg;base64,' + out.toJPEG(82).toString('base64');
  });
  ipcMain.handle('lib:shot-open', (_e, a: { id: string; file: string }) => shell.openPath(shotPath(a.id, a.file)));
  ipcMain.handle('lib:shot-copy', async (_e, a: { id: string; file: string }) => {
    const png = nativeImage.createFromPath(shotPath(a.id, a.file)).toPNG();
    await clipboard.write([new ClipboardItem({ 'image/png': new Blob([new Uint8Array(png)], { type: 'image/png' }) })]);
  });
  ipcMain.handle('lib:shot-delete', (_e, a: { id: string; file: string }) => fsp.rm(shotPath(a.id, a.file), { force: true }));
  ipcMain.handle('lib:folder', async (_e, a: { id: string; sub: 'screenshots' | 'saves' }) => {
    const dir = path.join(instanceDir(profileById(a.id).id), a.sub === 'saves' ? 'saves' : 'screenshots');
    await fsp.mkdir(dir, { recursive: true });
    return shell.openPath(dir);
  });
  ipcMain.handle('lib:world-open', (_e, a: { id: string; world: string }) => shell.openPath(childPath(path.join(instanceDir(profileById(a.id).id), 'saves'), a.world)));
  ipcMain.handle('lib:world-backup', (_e, a: { id: string; world: string | null }) => backupWorlds(instanceDir(profileById(a.id).id), backupsDir(a.id), a.world));
  ipcMain.handle('lib:world-delete', async (_e, a: { id: string; world: string }) => {
    if (launcher.status === 'running') throw new Error('Close the game before deleting a world');
    const dir = childPath(path.join(instanceDir(profileById(a.id).id), 'saves'), a.world);
    if (!fs.existsSync(path.join(dir, 'level.dat'))) throw new Error('That folder is not a world');
    await fsp.rm(dir, { recursive: true, force: true });
  });
  ipcMain.handle('lib:backups', (_e, id: string) => listBackups(backupsDir(profileById(id).id)));
  ipcMain.handle('lib:backup-restore', (_e, a: { id: string; file: string }) => restoreBackup(instanceDir(profileById(a.id).id), childPath(backupsDir(a.id), a.file)));
  ipcMain.handle('lib:backup-delete', (_e, a: { id: string; file: string }) => fsp.rm(childPath(backupsDir(profileById(a.id).id), a.file), { force: true }));
  ipcMain.handle('lib:backup-reveal', (_e, a: { id: string; file: string }) => shell.showItemInFolder(childPath(backupsDir(profileById(a.id).id), a.file)));

  /* ---- crash helper ---- */
  ipcMain.handle('crash:fix', async (_e, a: { profileId: string; fix: Fix }) => {
    const p = profileById(a.profileId);
    const totalMb = Math.floor(os.totalmem() / 1048576);
    let message = '';
    switch (a.fix.kind) {
      case 'more-memory': {
        const cur = p.ramMax ?? config.ramMax;
        const next = Math.min(cur + 2048, Math.max(1024, Math.floor((totalMb * 0.75) / 256) * 256));
        if (next <= cur) throw new Error('This computer has no more memory to give this profile');
        p.ramMax = next;
        message = `This profile now uses ${next / 1024} GB of memory`;
        break;
      }
      case 'less-memory': {
        const cur = p.ramMax ?? config.ramMax;
        p.ramMax = Math.max(1024, Math.floor((cur * 0.6) / 256) * 256);
        message = `This profile now uses ${p.ramMax / 1024} GB of memory`;
        break;
      }
      case 'auto-java':
        p.javaPath = undefined;
        config.javaPath = '';
        message = 'Automatic Java will be used';
        break;
      case 'clear-jvm':
        config.jvmArgs = '';
        message = 'Extra Java arguments cleared';
        break;
      case 'disable-mod': {
        const modsDir = path.join(instanceDir(p.id), 'mods');
        const file = a.fix.modId ? findModFile(modsDir, a.fix.modId) : null;
        if (!file) throw new Error(`Could not find a mod with id "${a.fix.modId}" in this profile`);
        await fsp.rename(path.join(modsDir, file), path.join(modsDir, file + '.disabled'));
        message = `Turned off ${file}`;
        break;
      }
      default:
        throw new Error('Nothing to do');
    }
    saveConfig();
    return { config, message };
  });
  ipcMain.handle('crash:open', (_e, file: string) => {
    const resolved = path.resolve(String(file));
    if (!resolved.startsWith(path.resolve(root) + path.sep)) throw new Error('Refusing to open a file outside the launcher folder');
    return shell.openPath(resolved);
  });

  /* ---- profile sharing ---- */
  async function buildShare(id: string): Promise<SharedProfile> {
    const p = profileById(id);
    const dir = instanceDir(id);
    const s: SharedProfile = {
      t: 'rool-profile',
      v: 1,
      name: p.name,
      mc: await resolveVersionId(p),
      loader: p.loader ?? 'vanilla',
      color: p.color,
      mods: [],
    };
    if (p.loaderVersion) s.lv = p.loaderVersion;
    if (p.ramMax) s.ram = p.ramMax;
    if (p.roolClient) s.rc = true;
    const info = modpack.readPackInfo(dir);
    if (info) s.pack = { p: info.projectId, v: info.versionId };
    else if (s.loader !== 'vanilla') {
      const mods = await modrinth.listInstalled(path.join(dir, 'mods'));
      // The Rool Client jar is not on Modrinth, but the launcher puts it back by itself, so it is not counted as lost.
      const own = mods.filter((m) => !(p.roolClient && m.file.replace(/.disabled$/, '') === CLIENT_JAR_NAME));
      for (const mod of own) if (mod.versionId) s.mods.push({ v: mod.versionId, on: mod.enabled });
      s.skipped = own.length - s.mods.length;
    }
    return s;
  }
  ipcMain.handle('share:code', async (_e, id: string) => {
    const s = await buildShare(id);
    return { code: encodeShare(s), mods: s.mods.length, skipped: s.skipped ?? 0, pack: !!s.pack };
  });
  ipcMain.handle('share:save', async (_e, id: string) => {
    const s = await buildShare(id);
    const r = await dialog.showSaveDialog(win!, { title: 'Save profile', defaultPath: `${s.name.replace(/[^\w. -]+/g, '_')}.roolprofile`, filters: [{ name: 'Rool profile', extensions: ['roolprofile'] }] });
    if (r.canceled || !r.filePath) return null;
    await fsp.writeFile(r.filePath, JSON.stringify(s, null, 2));
    return r.filePath;
  });
  ipcMain.handle('share:open-file', async () => {
    const r = await dialog.showOpenDialog(win!, { title: 'Open a shared profile', properties: ['openFile'], filters: [{ name: 'Rool profile', extensions: ['roolprofile', 'json'] }] });
    if (r.canceled || !r.filePaths[0]) return null;
    const st = await fsp.stat(r.filePaths[0]);
    if (st.size > 2_000_000) throw new Error('That file is too large to be a shared profile');
    return fsp.readFile(r.filePaths[0], 'utf8');
  });
  ipcMain.handle('share:import', async (_e, text: string) => {
    const s = decodeShare(String(text));
    const id = crypto.randomUUID();
    const dir = instanceDir(id);
    let mc = s.mc;
    let loader: Loader = s.loader;
    let loaderVersion = s.lv;
    let failed = 0;
    try {
      if (s.pack) {
        const meta = await modpack.installPack(s.pack.p, dir, (pct, label) => send('pack-progress', { pct, label }), { versionId: s.pack.v });
        ({ mc, loader, loaderVersion } = { mc: meta.mc, loader: meta.loader, loaderVersion: meta.loaderVersion });
      } else if (loader !== 'vanilla') {
        const modsDir = path.join(dir, 'mods');
        await fsp.mkdir(modsDir, { recursive: true });
        let done = 0;
        for (const m of s.mods) {
          try {
            const name = await modrinth.downloadVersionFile(m.v, modsDir);
            if (!m.on) await fsp.rename(path.join(modsDir, name), path.join(modsDir, name + '.disabled'));
          } catch {
            failed++;
          }
          done++;
          send('pack-progress', { pct: done / s.mods.length, label: `Downloading mods (${done}/${s.mods.length})` });
        }
      }
      config.profiles.push({ id, name: uniqueName(s.name || 'Shared profile'), version: mc, color: s.color, loader, loaderVersion, ramMax: s.ram, roolClient: s.rc && loader === 'fabric' && clientSupports(mc) ? true : undefined });
      adoptFolder(config.profiles[config.profiles.length - 1]);
      config.selected = id;
      saveConfig();
      return { config, failed, skipped: s.skipped ?? 0 };
    } catch (e) {
      await fsp.rm(dir, { recursive: true, force: true });
      throw e;
    }
  });

  /* ---- zip export and import ---- */
  ipcMain.handle('zip:sizes', (_e, id: string) => archive.partSizes(instanceDir(profileById(id).id)));
  ipcMain.handle('zip:export', async (_e, a: { profileId: string; parts: string[] }) => {
    const p = profileById(a.profileId);
    const parts = archive.PARTS.filter((x) => a.parts.includes(x));
    if (!parts.length) throw new Error('Choose what to put in the zip');
    const mc = await resolveVersionId(p).catch(() => p.version);
    const manifest: archive.Manifest = {
      t: 'rool-profile-zip', v: 1, name: p.name, mc, loader: p.loader ?? 'vanilla', lv: p.loaderVersion, color: p.color, ram: p.ramMax, rc: !!p.roolClient, parts, exported: new Date().toISOString(),
    };
    const r = await dialog.showSaveDialog(win!, { title: 'Export profile', defaultPath: p.name.replace(/[^\w. -]+/g, '_') + '.zip', filters: [{ name: 'Zip file', extensions: ['zip'] }] });
    if (r.canceled || !r.filePath) return null;
    const out = await archive.exportZip(instanceDir(p.id), manifest, r.filePath, p.roolClient ? 'mods/' + CLIENT_JAR_NAME : undefined);
    shell.showItemInFolder(r.filePath);
    return { file: r.filePath, ...out };
  });
  const pickZip = async () => {
    const r = await dialog.showOpenDialog(win!, { title: 'Import a zip', properties: ['openFile'], filters: [{ name: 'Profile or modpack', extensions: ['zip', 'mrpack'] }] });
    return r.canceled || !r.filePaths[0] ? null : r.filePaths[0];
  };
  const newProfile = (p: Profile) => {
    config.profiles.push(p);
    adoptFolder(p);
    config.selected = p.id;
    saveConfig();
  };
  // A zip from any launcher becomes a NEW profile. A zip made here and a Modrinth pack have all they need; any other
  // zip comes back as "confirm", so the window can show what was found (name, version, loader) before anything is written.
  ipcMain.handle('zip:import', async () => {
    const file = await pickZip();
    if (!file) return null;
    const info = archive.analyzeZip(file);
    if (info.kind === 'unknown') throw new Error('This zip has no mods, settings, packs or worlds the launcher knows.');
    if (info.kind === 'modrinth') {
      const id = crypto.randomUUID();
      const dir = instanceDir(id);
      try {
        const meta = await modpack.installPack('', dir, (pct, label) => send('pack-progress', { pct, label }), { localFile: file });
        newProfile({ id, name: uniqueName(meta.name), version: meta.mc, color: Math.floor(Math.random() * 12) * 30, loader: meta.loader, loaderVersion: meta.loaderVersion });
        return { kind: 'profile', name: meta.name, files: 0, skipped: 0, config };
      } catch (e) {
        await fsp.rm(dir, { recursive: true, force: true });
        throw e;
      }
    }
    if (info.kind === 'rool' && info.manifest) {
      const m = info.manifest;
      const id = crypto.randomUUID();
      const dir = instanceDir(id);
      try {
        await fsp.mkdir(dir, { recursive: true });
        const x = await archive.extractInto(file, dir, info.strip);
        const loader = m.loader as Loader;
        newProfile({ id, name: uniqueName(m.name), version: m.mc, color: m.color, loader, loaderVersion: m.lv, ramMax: m.ram, roolClient: m.rc && loader === 'fabric' && clientSupports(m.mc) ? true : undefined });
        return { kind: 'profile', name: m.name, files: x.files, skipped: x.skipped, config };
      } catch (e) {
        await fsp.rm(dir, { recursive: true, force: true });
        throw e;
      }
    }
    return { kind: 'confirm', file, from: info.from ?? 'a zip file', meta: info.meta, listedMods: info.listedMods ?? 0 };
  });
  ipcMain.handle('zip:import-as', async (_e, a: { file: string; name: string; mc: string; loader: string; lv?: string; ramMb?: number }) => {
    const file = String(a.file);
    const info = archive.analyzeZip(file); // the window is not trusted: the zip is read again
    if (info.kind !== 'files' && info.kind !== 'curseforge') throw new Error('This zip can not be imported that way.');
    const id = crypto.randomUUID();
    const dir = instanceDir(id);
    try {
      await fsp.mkdir(dir, { recursive: true });
      const mc = /^[0-9A-Za-z._+-]{1,48}$/.test(String(a.mc)) ? String(a.mc) : 'latest';
      const loader = (['vanilla', 'fabric', 'forge', 'neoforge'].includes(a.loader) ? a.loader : 'vanilla') as Loader;
      send('pack-progress', { pct: 0.3, label: 'Copying files…' });
      const x = await archive.extractInto(file, dir, info.strip);
      newProfile({
        id, name: uniqueName(String(a.name || info.meta.name || 'Imported profile').slice(0, 32)), version: mc, color: Math.floor(Math.random() * 12) * 30, loader,
        ramMax: Number.isFinite(a.ramMb) && (a.ramMb as number) >= 512 ? Math.round(a.ramMb as number) : undefined,
      });
      return { name: config.profiles[config.profiles.length - 1].name, files: x.files, skipped: x.skipped, listedMods: info.listedMods ?? 0, config };
    } catch (e) {
      await fsp.rm(dir, { recursive: true, force: true });
      throw e;
    }
  });
  // the older way: the files of a zip go into a profile that is already there
  ipcMain.handle('zip:add', async (_e, a: { profileId: string }) => {
    const file = await pickZip();
    if (!file) return null;
    const info = archive.analyzeZip(file);
    if (info.kind === 'unknown' || info.kind === 'modrinth') throw new Error('This zip has no mods, settings, packs or worlds that can be added.');
    const p = profileById(a.profileId);
    const x = await archive.extractInto(file, instanceDir(p.id), info.strip);
    return { name: p.name, files: x.files, skipped: x.skipped };
  });

  /* ---- profiles from other launchers ---- */
  ipcMain.handle('foreign:known', () => foreign.findKnown());
  ipcMain.handle('foreign:browse', async () => {
    const r = await dialog.showOpenDialog(win!, { title: 'Pick an instance, or a folder with several instances', properties: ['openDirectory'] });
    if (r.canceled || !r.filePaths[0]) return null;
    return { folder: r.filePaths[0], items: await foreign.findInstances(r.filePaths[0]) };
  });
  ipcMain.handle('foreign:import', async (_e, items: { game: string; name: string; mc: string; loader: string; lv?: string; ramMb?: number; parts: string[] }[]) => {
    if (!Array.isArray(items) || !items.length) throw new Error('Choose at least one profile');
    let imported = 0;
    const problems: string[] = [];
    for (let n = 0; n < items.length; n++) {
      const it = items[n];
      const id = crypto.randomUUID();
      const dir = instanceDir(id);
      try {
        if (!it || typeof it.game !== 'string' || !fs.existsSync(it.game) || !fs.statSync(it.game).isDirectory()) throw new Error('The folder is gone');
        const mc = /^[0-9A-Za-z._+-]{1,48}$/.test(String(it.mc)) ? String(it.mc) : 'latest';
        const loader = (['vanilla', 'fabric', 'forge', 'neoforge'].includes(it.loader) ? it.loader : 'vanilla') as Loader;
        const parts = archive.PARTS.filter((p) => (it.parts ?? []).includes(p));
        await foreign.copyInstance(it.game, dir, parts, (part, i, total) => send('pack-progress', { pct: (n + i / total) / items.length, label: 'Copying ' + part + ' of ' + (String(it.name).slice(0, 30) || 'profile') + '…' }));
        config.profiles.push({
          id, name: uniqueName(String(it.name || 'Imported profile').slice(0, 32)), version: mc, color: Math.floor(Math.random() * 12) * 30, loader,
          ramMax: Number.isFinite(it.ramMb) && (it.ramMb as number) >= 512 ? Math.round(it.ramMb as number) : undefined,
        });
        config.selected = id;
        imported++;
      } catch (e) {
        await fsp.rm(dir, { recursive: true, force: true });
        problems.push((String(it?.name) || 'A profile') + ': ' + (e as Error).message);
      }
    }
    saveConfig();
    return { imported, problems, config };
  });

  /* ---- servers ---- */
  ipcMain.handle('server:save', (_e, s: { id?: string; name: string; address: string }) => {
    const address = String(s.address).trim();
    if (!address) throw new Error('Enter a server address');
    const name = String(s.name).trim().slice(0, 40) || address;
    const existing = s.id ? config.servers.find((x) => x.id === s.id) : undefined;
    if (existing) Object.assign(existing, { name, address });
    else config.servers.push({ id: crypto.randomUUID(), name, address });
    saveConfig();
    return config;
  });
  ipcMain.handle('server:delete', (_e, id: string) => {
    config.servers = config.servers.filter((s) => s.id !== id);
    saveConfig();
    return config;
  });
  ipcMain.handle('server:ping', (_e, address: string) => ping(address));

  /* ---- updates ---- */
  // Packaged builds on Windows and Linux update themselves from the GitHub release. macOS builds are unsigned, which blocks that, so they open the release page.
  const canSelfUpdate = app.isPackaged && process.platform !== 'darwin';
  // Loaded only when an update is installed: it is heavy, and the window should not wait for it.
  let loaded: AppUpdater | undefined;
  const updater = () => {
    if (loaded) return loaded;
    loaded = (require('electron-updater') as typeof import('electron-updater')).autoUpdater;
    loaded.autoDownload = false;
    loaded.autoInstallOnAppQuit = false;
    loaded.on('download-progress', (p) => send('update-progress', Math.round(p.percent)));
    return loaded;
  };
  let updateUrl: string | undefined;
  let installing = false;
  ipcMain.handle('update:check', async () => {
    const info = await checkUpdates(RELEASES_REPO, app.getVersion());
    updateUrl = info.url;
    return { ...info, canInstall: canSelfUpdate };
  });
  ipcMain.handle('update:install', async () => {
    if (!canSelfUpdate) {
      if (updateUrl) await shell.openExternal(updateUrl);
      return 'opened';
    }
    if (installing) return 'busy';
    installing = true;
    try {
      const autoUpdater = updater();
      const found = await autoUpdater.checkForUpdates();
      if (!found?.isUpdateAvailable) throw new Error('This release has no installer for your system yet');
      await autoUpdater.downloadUpdate();
      setImmediate(() => autoUpdater.quitAndInstall(true, true));
      return 'installing';
    } finally {
      installing = false;
    }
  });
  ipcMain.handle('open:url', (_e, url: string) => {
    if (!/^https:\/\//.test(String(url))) throw new Error('Only secure links can be opened');
    return shell.openExternal(String(url));
  });

  /* ---- the Rool account ---- */
  ipcMain.handle('account:get', async () => ({ ...accountView(), ...(await ownName()) }));
  ipcMain.handle('account:code', () => account().code());
  ipcMain.handle('account:copy', () => { clipboard.writeText(account().code()); });
  ipcMain.handle('account:save', async () => {
    const r = await dialog.showSaveDialog(win!, { title: 'Save the recovery code', defaultPath: `Rool recovery code (${config.username}).txt`, filters: [{ name: 'Text', extensions: ['txt'] }] });
    if (r.canceled || !r.filePath) return false;
    await fsp.writeFile(r.filePath, `Rool Launcher recovery code for ${config.username}\r\n\r\n${account().code()}\r\n\r\nWhoever has this code owns the nickname. Do not show it to anybody.\r\n`);
    return true;
  });
  ipcMain.handle('account:saved', () => { config.codeSaved = account().id(); saveConfig(); });
  ipcMain.handle('account:restore', async (_e, code: string) => {
    account().restore(String(code));
    config.codeSaved = account().id(); // whoever types the code has it
    saveConfig();
    const info = await ownName();
    return { ...accountView(), ...info };
  });
  ipcMain.handle('account:release', async (_e, name: string) => ({ ...accountView(), ...(await account().release(String(name))) }));

  /* ---- the search for the broken mod ---- */
  ipcMain.handle('hunt:start', (_e, a: { profileId: string; world: boolean; suspects?: string[] }) => findCulprit(a));
  ipcMain.handle('hunt:stop', () => trials?.stop());
  ipcMain.handle('hunt:off', async (_e, a: { profileId: string; files: string[] }) => {
    const c = await modContext(a.profileId);
    for (const file of a.files) {
      if (file === CLIENT_JAR_NAME) {
        // the launcher puts this one in place itself, so it is turned off in the profile
        profileById(a.profileId).roolClient = false;
        saveConfig();
        continue;
      }
      const f = safeModPath(c.modsDir, String(file));
      if (!f.endsWith('.disabled') && fs.existsSync(f)) await fsp.rename(f, f + '.disabled');
    }
  });

  /* ---- mods ---- */
  ipcMain.handle('mods:context', async (_e, id: string) => {
    const p = profileById(id);
    const loader = p.loader ?? 'vanilla';
    return { loader, mc: await resolveVersionId(p).catch(() => p.version), name: p.name };
  });
  ipcMain.handle('mods:search', async (_e, a: { profileId: string; query: string; offset?: number }) => {
    const c = await modContext(a.profileId);
    return modrinth.search(String(a.query ?? '').trim(), c.mc, c.loader, a.offset ?? 0);
  });
  ipcMain.handle('mods:install', async (_e, a: { profileId: string; projectId: string }) => {
    const c = await modContext(a.profileId);
    return modrinth.install(a.projectId, c.mc, c.loader, c.modsDir);
  });
  ipcMain.handle('mods:list', async (_e, id: string) => {
    const c = await modContext(id);
    return modrinth.listInstalled(c.modsDir);
  });
  ipcMain.handle('mods:remove', async (_e, a: { profileId: string; file: string }) => {
    const c = await modContext(a.profileId);
    await fsp.rm(safeModPath(c.modsDir, a.file), { force: true });
  });
  ipcMain.handle('mods:toggle', async (_e, a: { profileId: string; file: string }) => {
    const c = await modContext(a.profileId);
    const f = safeModPath(c.modsDir, a.file);
    await fsp.rename(f, f.endsWith('.disabled') ? f.slice(0, -'.disabled'.length) : f + '.disabled');
  });
  /* ---- resource packs and shaders ---- */
  const resKind = (k: unknown): res.Kind => (k === 'shader' ? 'shader' : 'resourcepack');
  ipcMain.handle('res:state', async (_e, a: { profileId: string; kind: string }) => {
    const p = profileById(a.profileId);
    const dir = instanceDir(p.id);
    const kind = resKind(a.kind);
    return {
      packs: await res.listPacks(dir, kind),
      active: kind === 'shader' ? [await res.activeShader(dir)].filter(Boolean) : await res.activeResourcePacks(dir),
      iris: await res.hasIris(dir),
      loader: p.loader ?? 'vanilla',
    };
  });
  ipcMain.handle('res:search', async (_e, a: { profileId: string; kind: string; query: string; anyVersion?: boolean; offset?: number }) => {
    const p = profileById(a.profileId);
    return res.searchPacks(resKind(a.kind), String(a.query ?? '').trim(), await resolveVersionId(p).catch(() => p.version), !!a.anyVersion, a.offset ?? 0);
  });
  ipcMain.handle('res:install', async (_e, a: { profileId: string; kind: string; projectId: string }) => {
    const p = profileById(a.profileId);
    return res.installPack(resKind(a.kind), String(a.projectId), await resolveVersionId(p).catch(() => p.version), instanceDir(p.id));
  });
  ipcMain.handle('res:remove', async (_e, a: { profileId: string; kind: string; file: string }) => {
    await res.removePack(instanceDir(profileById(a.profileId).id), resKind(a.kind), a.file);
  });
  ipcMain.handle('res:use', async (_e, a: { profileId: string; kind: string; file: string | null; on: boolean }) => {
    const dir = instanceDir(profileById(a.profileId).id);
    if (resKind(a.kind) === 'shader') await res.setShader(dir, a.on ? a.file : null);
    else await res.setResourcePack(dir, String(a.file), !!a.on);
  });
  ipcMain.handle('res:iris', async (_e, profileId: string) => {
    const c = await modContext(profileId);
    if (c.loader !== 'fabric') throw new Error('Shaders need a Fabric profile (Iris runs on Fabric). Edit the profile and choose Fabric.');
    await modrinth.install('iris', c.mc, 'fabric', c.modsDir);
  });
  ipcMain.handle('res:folder', async (_e, a: { profileId: string; kind: string }) => {
    const dir = res.packDir(instanceDir(profileById(a.profileId).id), resKind(a.kind));
    await fsp.mkdir(dir, { recursive: true });
    return shell.openPath(dir);
  });
  ipcMain.handle('ram:auto', () => autoRam());

  ipcMain.handle('mods:folder', async (_e, id: string) => {
    const dir = path.join(instanceDir(profileById(id).id), 'mods');
    await fsp.mkdir(dir, { recursive: true });
    return shell.openPath(dir);
  });

  ipcMain.on('win', (_e, a: string) => {
    if (!win) return;
    if (a === 'min') win.minimize();
    else if (a === 'max') (win.isMaximized() ? win.unmaximize() : win.maximize());
    else if (a === 'close') win.close();
  });
}

const lock = app.requestSingleInstanceLock();
if (!lock) app.quit();
else {
  app.on('second-instance', () => {
    if (win) {
      if (win.isMinimized()) win.restore();
      win.focus();
    }
  });
  app.whenReady().then(() => {
    loadConfig();
    for (const p of config.profiles) adoptFolder(p); // older profiles still sit in folders named by a random code
    saveConfig();
    registerIpc();
    createWindow();
  });
  app.on('window-all-closed', () => app.quit());
  app.on('before-quit', () => trials?.stop());
}
