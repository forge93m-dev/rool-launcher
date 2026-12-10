// Checks whether a newer launcher exists: the newest GitHub release of the project, compared with the running version.

export interface UpdateInfo {
  checked: boolean;
  available: boolean;
  current: string;
  latest?: string;
  url?: string;
  notes?: string;
  error?: string;
  /** True when the launcher can download and install the update itself. */
  canInstall?: boolean;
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

/** The GitHub repository whose releases announce new launcher versions. */
export const RELEASES_REPO = 'forge93m-dev/rool-launcher';

/** Asks GitHub for the newest published release. Drafts and pre-releases are never offered. */
export async function checkUpdates(repo: string, current: string, api = 'https://api.github.com'): Promise<UpdateInfo> {
  try {
    const res = await fetch(`${api}/repos/${repo}/releases/latest`, { headers: { Accept: 'application/vnd.github+json', 'User-Agent': 'rool-launcher' }, signal: AbortSignal.timeout(8000) });
    if (res.status === 404) return { checked: true, available: false, current }; // nothing released yet
    if (!res.ok) throw new Error('GitHub answered ' + res.status);
    const r = (await res.json()) as { tag_name?: string; html_url?: string; body?: string };
    if (typeof r.tag_name !== 'string') return { checked: true, available: false, current };
    const latest = r.tag_name.replace(/^v/i, '');
    const url = typeof r.html_url === 'string' && /^https:\/\//.test(r.html_url) ? r.html_url : undefined; // only secure links are ever opened
    const notes = typeof r.body === 'string' ? r.body.replace(/[#*`>\r\n]+/g, ' ').trim().slice(0, 300) : undefined;
    return { checked: true, available: compareVersions(latest, current) > 0, current, latest, url, notes: notes || undefined };
  } catch (e) {
    return { checked: false, available: false, current, error: (e as Error).message };
  }
}
