import AdmZip from 'adm-zip';
import fs from 'fs';
import fsp from 'fs/promises';
import path from 'path';

export type FixKind = 'more-memory' | 'less-memory' | 'auto-java' | 'clear-jvm' | 'disable-mod' | 'open-mods' | 'open-report';
export interface Fix {
  kind: FixKind;
  label: string;
  modId?: string;
}
export interface CrashReport {
  title: string;
  summary: string;
  details: string;
  reportFile?: string;
  fixes: Fix[];
  exitCode: number;
  profileId: string;
  /** Whether a world was open or being opened. */
  inWorld: boolean;
}

/** Game output arrives as log4j XML for vanilla; flatten it back to plain text. */
const cleanLine = (l: string) => l.replace(/<\/?log4j:[^>]*>/g, '').replace(/<!\[CDATA\[|\]\]>/g, '');

async function newestCrashReport(gameDir: string, since: number): Promise<{ file: string; text: string } | null> {
  const dir = path.join(gameDir, 'crash-reports');
  if (!fs.existsSync(dir)) return null;
  const candidates: { file: string; mtime: number }[] = [];
  for (const n of await fsp.readdir(dir)) {
    if (!n.endsWith('.txt')) continue;
    const st = await fsp.stat(path.join(dir, n)).catch(() => null);
    if (st && st.mtimeMs >= since - 10000) candidates.push({ file: path.join(dir, n), mtime: st.mtimeMs });
  }
  candidates.sort((a, b) => b.mtime - a.mtime);
  if (!candidates.length) return null;
  const buf = await fsp.readFile(candidates[0].file);
  return { file: candidates[0].file, text: buf.subarray(0, 300000).toString('utf8') };
}

/** The mod id declared inside a jar (Fabric, Quilt or Forge metadata). */
export function modIdOfJar(jar: string): string | null {
  try {
    const zip = new AdmZip(jar);
    for (const f of ['fabric.mod.json', 'quilt.mod.json']) {
      const e = zip.getEntry(f);
      if (e) {
        const j = JSON.parse(e.getData().toString('utf8'));
        return j.id ?? j.quilt_loader?.id ?? null;
      }
    }
    for (const f of ['META-INF/mods.toml', 'META-INF/neoforge.mods.toml']) {
      const e = zip.getEntry(f);
      const m = e && /modId\s*=\s*"([^"]+)"/.exec(e.getData().toString('utf8'));
      if (m) return m[1];
    }
  } catch {
    /* unreadable jar */
  }
  return null;
}

export function findModFile(modsDir: string, modId: string): string | null {
  if (!fs.existsSync(modsDir)) return null;
  for (const n of fs.readdirSync(modsDir)) {
    if (!n.endsWith('.jar')) continue;
    if (modIdOfJar(path.join(modsDir, n)) === modId) return n;
  }
  return null;
}

export async function analyzeCrash(i: { lines: string[]; gameDir: string; since: number; exitCode: number; profileId: string }): Promise<CrashReport> {
  const report = await newestCrashReport(i.gameDir, i.since);
  const logLines = i.lines.map(cleanLine).filter((l) => l.trim());
  // Only the top of a crash report (the error and its stack) is searched for causes; the long system
  // details below it mention things like OpenGL on every report and would give false matches.
  const reportCore = (report?.text ?? '').split('A detailed walkthrough')[0];
  const text = reportCore + '\n' + logLines.join('\n');
  const fixes: Fix[] = [];
  let title = '';
  let summary = '';
  // Parts of Fabric itself are never a mod the player can turn off.
  const internalMod = (id?: string) => !!id && /^(fabric-|fabricloader|fabric_loader|mixinextras|minecraft$|java$)/.test(id);
  const add = (f: Fix) => {
    if (f.kind === 'disable-mod' && internalMod(f.modId)) return;
    if (!fixes.some((x) => x.kind === f.kind && x.modId === f.modId)) fixes.push(f);
  };

  if (/trying to load [\w.]+ from target class loader|cannot be cast to class org\.spongepowered\.asm\.mixin\.extensibility\.IMixinConfigPlugin/.test(text)) {
    title = 'Fabric could not start';
    summary = 'Fabric found its own files through two different paths, which happens when Windows redirects the launcher’s data folder. It is not caused by a mod. Restart the launcher (it now keeps its files in your user folder) and try again.';
  } else if (/OutOfMemoryError|Java heap space|GC overhead limit/.test(text)) {
    title = 'The game ran out of memory';
    summary = 'Minecraft needed more RAM than it was allowed to use. Giving this profile more memory usually fixes it.';
    add({ kind: 'more-memory', label: 'Give it 2 GB more memory' });
  } else if (/Could not reserve enough space|Invalid maximum heap size|Invalid initial heap size|Too small initial heap/.test(text)) {
    title = 'Not enough free memory to start';
    summary = 'The launcher asked for more memory than your computer can give right now. Lower the amount or close other programs.';
    add({ kind: 'less-memory', label: 'Use less memory' });
  } else if (/Could not create the Java Virtual Machine|Unrecognized (VM )?option|Unrecognized option/.test(text)) {
    title = 'Java would not start';
    summary = 'Java rejected one of the extra arguments in Settings. Clearing them should fix it.';
    add({ kind: 'clear-jvm', label: 'Clear extra Java arguments' });
  } else if (/UnsupportedClassVersionError|compiled by a more recent version of the Java Runtime|class file version \d+/.test(text)) {
    title = 'Wrong Java version';
    summary = 'This Minecraft version needs a different Java than the one being used. Automatic Java picks the right one for you.';
    add({ kind: 'auto-java', label: 'Use automatic Java' });
  } else if (/Incompatible mod set|Mod resolution failed|Some of your mods are incompatible|Could not find required mod|Missing or unsupported mandatory dependencies|requires (version|any version)/i.test(text)) {
    title = 'Your mods do not fit together';
    summary = 'A mod needs another mod (or another version of one) that is missing or wrong. Check the mods list for the ones named below, or update everything.';
    add({ kind: 'open-mods', label: 'Open mods' });
  } else if (/Mixin apply failed|InvalidInjectionException|MixinTransformerError|Critical injection failure|MixinApplyError/.test(text)) {
    title = 'A mod broke the game';
    summary = 'A mod tried to change Minecraft in a way that does not work with this version or with another mod.';
    const m = /Mixin apply for mod ([\w.-]+) failed/.exec(text) ?? /\b([\w-]+)\.mixins\.json/.exec(text);
    if (m) add({ kind: 'disable-mod', label: `Turn off “${m[1]}”`, modId: m[1] });
    add({ kind: 'open-mods', label: 'Open mods' });
  } else if (/InputConstants\.isKeyDown|KeyMapping\.setAll/.test(text)) {
    title = 'A key binding is invalid';
    summary = 'A mod registered a key binding the game cannot read. Update that mod, or turn it off.';
    add({ kind: 'open-mods', label: 'Open mods' });
  } else if (/GLFW error|WGL: The driver does not appear to support OpenGL|Pixel format not accelerated|GL_INVALID|No OpenGL|Failed to create (the )?window/.test(text)) {
    title = 'Graphics problem';
    summary = 'Your graphics driver could not run the game. Update your graphics driver, and try without shader or rendering mods.';
  } else if (/NoClassDefFoundError|ClassNotFoundException|NoSuchMethodError|NoSuchFieldError/.test(text)) {
    title = 'A mod does not match this version';
    summary = 'A mod is missing a library or was made for a different Minecraft or loader version.';
    add({ kind: 'open-mods', label: 'Open mods' });
  }

  // Suspected mods listed by the crash report itself.
  const sus = /Suspected Mods?:\s*([^\n]+)/.exec(report?.text ?? '');
  if (sus && !/^\s*none/i.test(sus[1])) {
    for (const m of sus[1].matchAll(/\(([\w.-]+)\)/g)) if (m[1] !== 'minecraft') add({ kind: 'disable-mod', label: `Turn off “${m[1]}”`, modId: m[1] });
  }

  const desc = /^Description:\s*(.+)$/m.exec(report?.text ?? '')?.[1];
  if (!title) {
    title = desc ? `Minecraft crashed: ${desc}` : `The game closed unexpectedly (code ${i.exitCode})`;
    summary = report ? 'Minecraft wrote a crash report. The key part is shown below; the full report can be opened.' : 'No crash report was written. The last lines of the game log are shown below.';
  }

  let details: string;
  if (report) {
    const lines = report.text.split(/\r?\n/);
    const start = Math.max(0, lines.findIndex((l) => l.startsWith('Description:')));
    details = lines.slice(start, start + 22).join('\n');
  } else {
    details = logLines.slice(-25).join('\n');
  }
  if (report) add({ kind: 'open-report', label: 'Open crash report' });
  return { title, summary, details: details.slice(0, 4000), reportFile: report?.file, inWorld: /Starting integrated minecraft server|logged in with entity id|joined the game/.test(logLines.join('\n')), fixes, exitCode: i.exitCode, profileId: i.profileId };
}
