import dns from 'dns/promises';
import net from 'net';

/* eslint-disable @typescript-eslint/no-explicit-any */
export interface PingResult {
  online: boolean;
  motd?: string;
  players?: { online: number; max: number };
  version?: string;
  latency?: number;
  icon?: string;
  error?: string;
}

export function parseAddress(address: string): { host: string; port: number } {
  const a = address.trim();
  const i = a.lastIndexOf(':');
  if (i > 0 && /^\d+$/.test(a.slice(i + 1))) return { host: a.slice(0, i), port: +a.slice(i + 1) };
  return { host: a, port: 25565 };
}

const varint = (n: number): Buffer => {
  const out: number[] = [];
  do {
    let b = n & 0x7f;
    n >>>= 7;
    if (n) b |= 0x80;
    out.push(b);
  } while (n);
  return Buffer.from(out);
};

function readVarint(buf: Buffer, off: number): [number, number] | null {
  let value = 0;
  for (let i = 0; i < 5; i++) {
    if (off + i >= buf.length) return null;
    const b = buf[off + i];
    value |= (b & 0x7f) << (7 * i);
    if (!(b & 0x80)) return [value, i + 1];
  }
  throw new Error('Bad VarInt');
}

const flatten = (d: any): string => {
  if (d == null) return '';
  if (typeof d === 'string') return d;
  return (d.text ?? '') + (d.extra ?? []).map(flatten).join('');
};

export async function ping(address: string): Promise<PingResult> {
  let { host, port } = parseAddress(address);
  const explicit = address.trim().lastIndexOf(':') > 0 && /:\d+$/.test(address.trim());
  if (!explicit && !net.isIP(host)) {
    try {
      const srv = await dns.resolveSrv(`_minecraft._tcp.${host}`);
      if (srv[0]) {
        host = srv[0].name;
        port = srv[0].port;
      }
    } catch {
      /* no SRV record: use the plain host */
    }
  }
  const original = parseAddress(address).host;
  return new Promise<PingResult>((resolve) => {
    const started = Date.now();
    let buf = Buffer.alloc(0);
    let done = false;
    const finish = (r: PingResult) => {
      if (done) return;
      done = true;
      sock.destroy();
      resolve(r);
    };
    const sock = net.connect({ host, port });
    sock.setTimeout(6000, () => finish({ online: false, error: 'Timed out' }));
    sock.on('error', (e) => finish({ online: false, error: e.message.includes('ENOTFOUND') ? 'Unknown host' : 'Offline' }));
    sock.on('connect', () => {
      const h = Buffer.from(original, 'utf8');
      const port16 = Buffer.alloc(2);
      port16.writeUInt16BE(port);
      const body = Buffer.concat([varint(0), varint(765), varint(h.length), h, port16, varint(1)]);
      sock.write(Buffer.concat([varint(body.length), body]));
      sock.write(Buffer.from([1, 0]));
    });
    sock.on('data', (d: Buffer) => {
      buf = Buffer.concat([buf, d]);
      try {
        const len = readVarint(buf, 0);
        if (!len || buf.length < len[1] + len[0]) return;
        let off = len[1];
        const id = readVarint(buf, off)!;
        off += id[1];
        const slen = readVarint(buf, off);
        if (!slen) return;
        off += slen[1];
        if (buf.length < off + slen[0]) return;
        const json = JSON.parse(buf.subarray(off, off + slen[0]).toString('utf8'));
        finish({
          online: true,
          motd: flatten(json.description).replace(/§./g, '').trim(),
          players: { online: json.players?.online ?? 0, max: json.players?.max ?? 0 },
          version: json.version?.name,
          latency: Date.now() - started,
          icon: typeof json.favicon === 'string' && json.favicon.startsWith('data:image/png') ? json.favicon : undefined,
        });
      } catch (e: any) {
        finish({ online: false, error: 'Invalid response' });
      }
    });
  });
}
