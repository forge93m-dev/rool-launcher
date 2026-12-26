// The video wallpapers Steam downloaded for Wallpaper Engine, so one can be the background of the launcher window.
// Only videos: scenes and web pages are drawn by Wallpaper Engine itself, there is no file to play.
import { execFile } from 'child_process';
import * as fs from 'fs';
import * as path from 'path';

export interface Wallpaper {
  id: string; // the number in the Steam Workshop
  title: string;
  file: string;
  preview: string; // a picture, or '' when there is none
}

const APP = '431960';
const PLAYS = ['.mp4', '.webm']; // what the launcher window can play
const PICTURES = ['.jpg', '.jpeg', '.png', '.gif', '.webp'];

/** A file named by project.json, only when it really lies in the wallpaper's own folder. */
function inside(dir: string, name: unknown, kinds: string[]): string {
  if (typeof name !== 'string' || !name) return '';
  const file = path.resolve(dir, name);
  return file.startsWith(path.resolve(dir) + path.sep) && kinds.includes(path.extname(file).toLowerCase()) && fs.existsSync(file) ? file : '';
}

/** The folders Steam installs into: its own and the ones on other disks. */
function libraries(steam: string): string[] {
  const out = [steam];
  try {
    const text = fs.readFileSync(path.join(steam, 'steamapps', 'libraryfolders.vdf'), 'utf8');
    for (const m of text.matchAll(/"path"\s+"([^"]+)"/g)) out.push(m[1].replace(/\\\\/g, '\\'));
  } catch { /* only its own folder then */ }
  return out;
}

export function listWallpapers(steam: string): Wallpaper[] {
  const found = new Map<string, Wallpaper>(); // Steam lists its own folder twice, so each number counts once
  for (const lib of libraries(steam)) {
    const content = path.join(lib, 'steamapps', 'workshop', 'content', APP);
    let ids: string[] = [];
    try { ids = fs.readdirSync(content); } catch { continue; }
    for (const id of ids) {
      if (found.has(id)) continue;
      const dir = path.join(content, id);
      try {
        const p = JSON.parse(fs.readFileSync(path.join(dir, 'project.json'), 'utf8').replace(/^\uFEFF/, ''));
        const file = String(p.type).toLowerCase() === 'video' ? inside(dir, p.file, PLAYS) : '';
        if (file) found.set(id, { id, title: String(p.title || '').trim() || id, file, preview: inside(dir, p.preview, PICTURES) });
      } catch { /* half downloaded or not a wallpaper */ }
    }
  }
  return [...found.values()].sort((a, b) => a.title.localeCompare(b.title));
}

/** Where Steam is, or '' when it is not installed. */
export async function steamFolder(): Promise<string> {
  if (process.platform !== 'win32') return '';
  const text = await new Promise<string>((resolve) => execFile('reg', ['query', 'HKCU\\Software\\Valve\\Steam', '/v', 'SteamPath'], { windowsHide: true }, (e, out) => resolve(e ? '' : out)));
  const dir = /SteamPath\s+REG_SZ\s+(.+)/.exec(text)?.[1].trim() || 'C:\\Program Files (x86)\\Steam';
  return fs.existsSync(dir) ? dir : '';
}
