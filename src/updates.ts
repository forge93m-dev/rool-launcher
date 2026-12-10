// Checks whether a newer launcher exists. The answer comes from a small JSON file on the cosmetics server
// (/v1/updates), which the owner edits when a new version is ready.

export interface UpdateInfo {
  checked: boolean;
  available: boolean;
  current: string;
  latest?: string;
  url?: string;
  notes?: string;
  error?: string;
}

/** Compares dotted versions like 1.10.2 and 1.9: positive when a is newer than b. */
export function compareVersions(a: string, b: string): number {
  const pa = a.split('.').map((n) => parseInt(n, 10) || 0);
  const pb = b.split('.').map((n) => parseInt(n, 10) || 0);
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    const d = (pa[i] ?? 0) - (pb[i] ?? 0);
    if (d) return d;
  }
  return 0;
}

export async function checkUpdates(serverUrl: string, current: string): Promise<UpdateInfo> {
  try {
    const res = await fetch(serverUrl.replace(/\/+$/, '') + '/v1/updates', { signal: AbortSignal.timeout(6000) });
    if (!res.ok) throw new Error('The update server answered ' + res.status);
    const data = (await res.json()) as { launcher?: { version?: string; url?: string; notes?: string } };
    const l = data.launcher;
    if (!l || typeof l.version !== 'string') return { checked: true, available: false, current };
    const url = typeof l.url === 'string' && /^https:\/\//.test(l.url) ? l.url : undefined; // only secure links are ever opened
    return { checked: true, available: compareVersions(l.version, current) > 0, current, latest: l.version, url, notes: typeof l.notes === 'string' ? l.notes.slice(0, 400) : undefined };
  } catch (e) {
    return { checked: false, available: false, current, error: (e as Error).message };
  }
}
