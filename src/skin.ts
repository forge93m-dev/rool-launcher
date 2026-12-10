import AdmZip from 'adm-zip';
import fs from 'fs';
import fsp from 'fs/promises';
import path from 'path';

const PACK = 'RoolSkin';
const DEFAULT_SKINS = ['alex', 'ari', 'efe', 'kai', 'makena', 'noor', 'steve', 'sunny', 'zuri'];

/** Throws unless the file is a PNG skin (64xN, N = 32 or 64, or an HD multiple of that). */
export function validateSkin(buf: Buffer): void {
  const sig = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  if (buf.length < 24 || !buf.subarray(0, 8).equals(sig)) throw new Error('That file is not a PNG image');
  const w = buf.readUInt32BE(16);
  const h = buf.readUInt32BE(20);
  if (w % 64 !== 0 || w > 1024 || (h !== w && h !== w / 2)) throw new Error(`Skins must be 64×64 or 64×32 pixels (this one is ${w}×${h})`);
}

function packFormat(clientJar: string): number {
  try {
    const v = JSON.parse(new AdmZip(clientJar).readAsText('version.json'));
    const n = v.resource_major ?? (typeof v.pack_version === 'object' ? v.pack_version?.resource : v.pack_version);
    if (typeof n === 'number') return n;
  } catch {
    /* fall through */
  }
  return 15;
}

/** Minecraft 1.12 and older reference resource packs by bare name instead of "file/name". */
const isLegacyOptions = (mc: string) => {
  const m = /^1\.(\d+)/.exec(mc);
  return !!m && +m[1] <= 12;
};

async function setOptionsPack(gameDir: string, mc: string, enable: boolean) {
  const file = path.join(gameDir, 'options.txt');
  const exists = fs.existsSync(file);
  if (!exists && !enable) return;
  const lines = exists ? (await fsp.readFile(file, 'utf8')).split(/\r?\n/) : [];
  const idx = lines.findIndex((l) => l.startsWith('resourcePacks:'));
  const legacy = isLegacyOptions(mc);
  const id = legacy ? PACK : `file/${PACK}`;
  let list: string[] = [];
  if (idx >= 0) {
    try {
      list = JSON.parse(lines[idx].slice('resourcePacks:'.length));
    } catch {
      list = [];
    }
  }
  list = list.filter((x) => x !== PACK && x !== `file/${PACK}`);
  if (enable) {
    if (!legacy && !list.includes('vanilla')) list.unshift('vanilla');
    list.push(id);
  }
  const line = `resourcePacks:${JSON.stringify(list)}`;
  if (idx >= 0) lines[idx] = line;
  else lines.unshift(line);
  await fsp.writeFile(file, lines.filter((l, i) => l || i < lines.length - 1).join('\n') + '\n');
}

/** Installs (or removes) a resource pack that replaces the default Steve/Alex skins with the user's skin. */
export async function applySkin(o: { skinFile: string | null; gameDir: string; clientJar: string; mcVersion: string }) {
  const dir = path.join(o.gameDir, 'resourcepacks', PACK);
  if (!o.skinFile || !fs.existsSync(o.skinFile)) {
    await fsp.rm(dir, { recursive: true, force: true });
    await setOptionsPack(o.gameDir, o.mcVersion, false);
    return;
  }
  const skin = await fsp.readFile(o.skinFile);
  const fmt = packFormat(o.clientJar);
  await fsp.rm(dir, { recursive: true, force: true });
  const tex = path.join(dir, 'assets', 'minecraft', 'textures', 'entity');
  const targets = [path.join(tex, 'steve.png'), path.join(tex, 'alex.png')];
  for (const kind of ['wide', 'slim']) for (const n of DEFAULT_SKINS) targets.push(path.join(tex, 'player', kind, `${n}.png`));
  for (const t of targets) {
    await fsp.mkdir(path.dirname(t), { recursive: true });
    await fsp.writeFile(t, skin);
  }
  const mcmeta = {
    pack: {
      pack_format: fmt,
      min_format: fmt,
      max_format: fmt,
      supported_formats: { min_inclusive: 1, max_inclusive: 9999 },
      description: 'Your Rool Launcher skin',
    },
  };
  await fsp.writeFile(path.join(dir, 'pack.mcmeta'), JSON.stringify(mcmeta));
  await setOptionsPack(o.gameDir, o.mcVersion, true);
}
