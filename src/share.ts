import zlib from 'zlib';

export interface SharedProfile {
  t: 'rool-profile';
  v: 1;
  name: string;
  mc: string;
  loader: 'vanilla' | 'fabric' | 'forge' | 'neoforge';
  lv?: string; // pinned loader version
  color: number;
  ram?: number;
  rc?: boolean; // the profile uses Rool Client (the launcher installs it itself)
  mods: { v: string; on: boolean }[]; // Modrinth version ids
  pack?: { p: string; v: string }; // Modrinth project + version ids of a modpack
  skipped?: number; // mods that are not on Modrinth and could not be shared
}

const ID = /^[A-Za-z0-9]{6,12}$/;
const TOKEN = /^[0-9A-Za-z._+-]{1,48}$/;
const LOADERS = ['vanilla', 'fabric', 'forge', 'neoforge'];

export const encodeShare = (s: SharedProfile): string => 'rool1:' + zlib.deflateRawSync(Buffer.from(JSON.stringify(s))).toString('base64url');

/** Accepts a share code ("rool1:...") or the JSON of a .roolprofile file, and validates every field. */
export function decodeShare(text: string): SharedProfile {
  const t = text.trim();
  let json = t;
  if (t.startsWith('rool1:')) {
    try {
      json = zlib.inflateRawSync(Buffer.from(t.slice(6), 'base64url'), { maxOutputLength: 2_000_000 }).toString('utf8');
    } catch {
      throw new Error('That share code is damaged. Copy it again in full.');
    }
  }
  let o: any;
  try {
    o = JSON.parse(json);
  } catch {
    throw new Error('That is not a Rool profile share code or file.');
  }
  if (!o || o.t !== 'rool-profile' || o.v !== 1) throw new Error('That is not a Rool profile share code or file.');
  if (typeof o.name !== 'string' || typeof o.mc !== 'string' || !TOKEN.test(o.mc)) throw new Error('The shared profile is missing its Minecraft version.');
  const loader = LOADERS.includes(o.loader) ? o.loader : 'vanilla';
  const out: SharedProfile = {
    t: 'rool-profile',
    v: 1,
    name: o.name.slice(0, 32),
    mc: o.mc,
    loader,
    color: Number.isFinite(o.color) ? ((Math.round(o.color) % 360) + 360) % 360 : 150,
    mods: [],
  };
  if (typeof o.lv === 'string' && TOKEN.test(o.lv)) out.lv = o.lv;
  if (o.rc === true) out.rc = true;
  if (Number.isFinite(o.ram) && o.ram >= 512 && o.ram <= 65536) out.ram = Math.round(o.ram);
  if (Array.isArray(o.mods)) {
    if (o.mods.length > 400) throw new Error('That profile has too many mods.');
    for (const m of o.mods) if (m && typeof m.v === 'string' && ID.test(m.v)) out.mods.push({ v: m.v, on: m.on !== false });
  }
  if (o.pack && typeof o.pack.p === 'string' && typeof o.pack.v === 'string' && ID.test(o.pack.p) && ID.test(o.pack.v)) out.pack = { p: o.pack.p, v: o.pack.v };
  if (Number.isFinite(o.skipped)) out.skipped = Math.max(0, Math.round(o.skipped));
  return out;
}
