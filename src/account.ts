import crypto from 'crypto';
import fs from 'fs';
import path from 'path';

/**
 * The player's Rool account: a secret made on this computer, which nobody else ever gets. It makes an Ed25519 key, and the
 * server remembers which key owns a nickname. The recovery code is the secret itself, written so that people can copy it.
 */
export type NameState = 'mine' | 'taken' | 'free' | 'limit' | 'reserved' | 'offline' | 'clock' | 'old';
export interface NameInfo {
  state: NameState;
  names: string[];
}
/** How the secret is locked on disk (Windows ties it to the user); null where the system offers nothing. */
export interface Box {
  lock(text: string): Buffer;
  open(data: Buffer): string;
}

const LETTERS = '0123456789ABCDEFGHJKMNPQRSTVWXYZ'; // no I, L, O or U, which are easily misread
const check = (secret: Buffer) => crypto.createHash('sha256').update('rool-code-1').update(secret).digest().readUInt16BE(0) >> 4;

export function toCode(secret: Buffer): string {
  let n = (BigInt('0x' + secret.toString('hex')) << 12n) | BigInt(check(secret));
  let out = '';
  for (let i = 0; i < 28; i++, n >>= 5n) out = LETTERS[Number(n & 31n)] + out;
  return out.match(/.{4}/g)!.join('-');
}

export function fromCode(text: string): Buffer {
  const clean = text.toUpperCase().replace(/[\s-]/g, '').replace(/O/g, '0').replace(/[IL]/g, '1');
  if (clean.length !== 28 || [...clean].some((c) => !LETTERS.includes(c))) throw new Error('This is not a recovery code. It has 7 groups of 4 letters and numbers.');
  let n = 0n;
  for (const c of clean) n = (n << 5n) | BigInt(LETTERS.indexOf(c));
  const secret = Buffer.from((n >> 12n).toString(16).padStart(32, '0'), 'hex');
  if (check(secret) !== Number(n & 4095n)) throw new Error('There is a typo in the recovery code. Check it once more.');
  return secret;
}

export class Account {
  /** The file is there, but this computer cannot open it (it was copied from another one). Only the recovery code helps. */
  locked = false;
  private secret: Buffer | null = null;
  private key: crypto.KeyObject | null = null;
  private readonly file: string;

  constructor(readonly dir: string, private readonly box: Box | null, private readonly server: string) {
    this.file = path.join(dir, 'account.json');
    if (!fs.existsSync(this.file)) {
      this.store(crypto.randomBytes(16));
      return;
    }
    try {
      const j = JSON.parse(fs.readFileSync(this.file, 'utf8'));
      const data = Buffer.from(String(j.secret), 'base64');
      const secret = Buffer.from(j.locked ? this.unlock(data) : data.toString(), 'hex');
      if (secret.length !== 16) throw new Error('damaged');
      this.use(secret);
    } catch {
      this.locked = true;
    }
  }

  private unlock(data: Buffer): string {
    if (!this.box) throw new Error('locked');
    return this.box.open(data);
  }

  private use(secret: Buffer) {
    const seed = crypto.createHash('sha256').update('rool-account-1').update(secret).digest();
    this.key = crypto.createPrivateKey({ key: Buffer.concat([Buffer.from('302e020100300506032b657004220420', 'hex'), seed]), format: 'der', type: 'pkcs8' });
    this.secret = secret;
    this.locked = false;
  }

  private store(secret: Buffer) {
    const text = secret.toString('hex');
    const data = this.box ? this.box.lock(text) : Buffer.from(text);
    fs.mkdirSync(this.dir, { recursive: true });
    fs.writeFileSync(this.file + '.tmp', JSON.stringify({ v: 1, locked: !!this.box, secret: data.toString('base64') }), { mode: 0o600 });
    fs.renameSync(this.file + '.tmp', this.file);
    this.use(secret);
  }

  /** The public half: what the server knows this player by. */
  id(): string {
    if (!this.key) return '';
    return (crypto.createPublicKey(this.key).export({ format: 'der', type: 'spki' }) as Buffer).subarray(-32).toString('base64url');
  }

  code(): string {
    return this.secret ? toCode(this.secret) : '';
  }

  /** Puts another account in place of this one; the old file is kept beside it. */
  restore(code: string) {
    const secret = fromCode(code);
    if (this.secret?.equals(secret)) return;
    if (fs.existsSync(this.file)) fs.copyFileSync(this.file, path.join(this.dir, `account-before-${Date.now()}.json`));
    this.store(secret);
  }

  /** Proves this account to the server for some days. The game gets one of these, never the secret. */
  ticket(days = 7): string {
    if (!this.key) return '';
    const head = `${this.id()}\n${Math.floor(Date.now() / 1000 + days * 86400)}`;
    return `${head.replace('\n', '.')}.${crypto.sign(null, Buffer.from('rool-ticket-1\n' + head), this.key).toString('base64url')}`;
  }

  private async ask(method: string, rel: string, name?: string): Promise<NameInfo> {
    if (!this.key) return { state: 'offline', names: [] };
    try {
      const r = await fetch(this.server + rel, {
        method, signal: AbortSignal.timeout(8000),
        headers: { 'Content-Type': 'application/json', 'X-Rool-Ticket': this.ticket() },
        body: name === undefined ? undefined : JSON.stringify({ name }),
      });
      if (!r.ok) return { state: r.status === 403 ? 'taken' : r.status === 401 ? 'clock' : r.status === 404 ? 'old' : 'offline', names: [] };
      const j = (await r.json()) as Partial<NameInfo>;
      return { state: j.state ?? 'free', names: Array.isArray(j.names) ? j.names.map(String) : [] };
    } catch {
      return { state: 'offline', names: [] };
    }
  }

  look = (name: string) => this.ask('GET', '/v1/account?name=' + encodeURIComponent(name));
  claim = (name: string) => this.ask('POST', '/v1/claim', name);
  release = (name: string) => this.ask('POST', '/v1/release', name);
}
