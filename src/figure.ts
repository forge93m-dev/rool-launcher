import fs from 'fs';
import fsp from 'fs/promises';
import path from 'path';

/**
 * What the character on the home page wears and does. Models, pictures and emotes are the game's own: they come from the
 * cosmetics server and are kept on disk, so that the character looks the same without a connection.
 */
export type Slot = 'cape' | 'wings' | 'hat' | 'face' | 'body' | 'hands' | 'feet' | 'extra';
export interface Worn {
  id: string;
  picture: string; // data URL
  model?: unknown;
  frames: number;
  frameMs: number;
}
export type Outfit = Partial<Record<Slot, Worn>>;

const SLOTS: Slot[] = ['cape', 'wings', 'hat', 'face', 'body', 'hands', 'feet', 'extra'];
const ID = /^[a-z0-9_-]{1,32}$/;
const MAX = 2_000_000;

export class Figure {
  private readonly fresh = new Map<string, Promise<Buffer | null>>();

  constructor(private readonly server: string, private readonly cache: string) {}

  /** A file of the server: the newest once per run, the kept copy when the server does not answer. */
  private get(rel: string, keep: string): Promise<Buffer | null> {
    const known = this.fresh.get(keep);
    if (known) return known;
    const file = path.join(this.cache, keep);
    const job = (async () => {
      try {
        const r = await fetch(this.server + rel, { signal: AbortSignal.timeout(8000) });
        if (r.status === 404) return null;
        if (!r.ok) throw new Error('HTTP ' + r.status);
        const buf = Buffer.from(await r.arrayBuffer());
        if (buf.length > MAX) throw new Error('Too large');
        await fsp.mkdir(this.cache, { recursive: true });
        await fsp.writeFile(file, buf);
        return buf;
      } catch {
        this.fresh.delete(keep); // asked again next time
        return fs.existsSync(file) ? fsp.readFile(file) : null;
      }
    })();
    this.fresh.set(keep, job);
    return job;
  }

  private async json(rel: string, keep: string): Promise<any> {
    const buf = await this.get(rel, keep);
    try {
      return buf && JSON.parse(buf.toString('utf8'));
    } catch {
      return null;
    }
  }

  async outfit(name: string): Promise<Outfit> {
    const keep = `worn-${name.toLowerCase()}.json`;
    this.fresh.delete(keep); // what is worn may have been changed in the game
    const [players, catalog] = await Promise.all([this.json('/v1/players?names=' + encodeURIComponent(name), keep), this.json('/v1/catalog', 'catalog.json')]);
    const worn = Object.entries(players ?? {}).find(([n]) => n.toLowerCase() === name.toLowerCase())?.[1] as Record<string, string> | undefined;
    const out: Outfit = {};
    await Promise.all(
      SLOTS.map(async (slot) => {
        const id = worn?.[slot];
        if (typeof id !== 'string' || !ID.test(id)) return;
        const item = Array.isArray(catalog) ? catalog.find((c: any) => c?.id === id) : null;
        const [png, model] = await Promise.all([this.get(`/v1/asset/${id}.png`, id + '.png'), slot === 'cape' || !item?.model ? null : this.json(`/v1/model/${id}.json`, id + '.json')]);
        if (!png || (slot !== 'cape' && !model)) return;
        out[slot] = { id, picture: 'data:image/png;base64,' + png.toString('base64'), model: model ?? undefined, frames: item?.frames ?? 1, frameMs: item?.frameMs ?? 100 };
      }),
    );
    return out;
  }

  /** An emote by its id, or null when it is not there. */
  async emote(id: string): Promise<unknown> {
    if (!ID.test(id)) return null;
    const e = await this.json(`/v1/emote/${id}.json`, `emote-${id}.json`);
    return e && typeof e.data === 'string' ? { ...e, id } : null;
  }
}
