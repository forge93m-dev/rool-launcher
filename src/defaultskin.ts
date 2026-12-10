import AdmZip from 'adm-zip';
import fs from 'fs';
import { offlineUuid } from './launcher';

// Same order as net.minecraft.client.resources.DefaultPlayerSkin: nine slim skins, then nine wide ones.
const NAMES = ['alex', 'ari', 'efe', 'kai', 'makena', 'noor', 'steve', 'sunny', 'zuri'];

export interface DefaultVariant {
  slim: boolean;
  name: string;
}

/** Which built-in character the game gives an offline player: floorMod(uuid.hashCode(), 18). */
export function defaultVariant(username: string): DefaultVariant {
  const hex = offlineUuid(username).replace(/-/g, '');
  const hilo = BigInt('0x' + hex.slice(0, 16)) ^ BigInt('0x' + hex.slice(16));
  const hash = Number((hilo >> 32n) & 0xffffffffn) ^ Number(hilo & 0xffffffffn); // int32, like Java
  const idx = ((hash % 18) + 18) % 18;
  return { slim: idx < 9, name: NAMES[idx % 9] };
}

/** Reads the character's texture from the first client jar that has it. */
export function extractDefaultSkin(jars: string[], v: DefaultVariant): Buffer | null {
  const kind = v.slim ? 'slim' : 'wide';
  const paths = [`assets/minecraft/textures/entity/player/${kind}/${v.name}.png`, `assets/minecraft/textures/entity/${v.slim ? 'alex' : 'steve'}.png`];
  for (const jar of jars) {
    if (!fs.existsSync(jar)) continue;
    try {
      const zip = new AdmZip(jar);
      for (const p of paths) {
        const e = zip.getEntry(p);
        if (e) return e.getData();
      }
    } catch {
      /* unreadable jar: try the next one */
    }
  }
  return null;
}
