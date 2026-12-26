// Who owns which nickname. An owner is a public key; the private one never leaves the player's computer, so a stolen
// copy of this file lets nobody in. A request proves its key with a ticket, a short text the launcher signs:
//   <public key>.<valid until, seconds>.<signature>      (keys and signatures: Ed25519, base64url)
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const DAY = 24 * 60 * 60 * 1000;
const NAMES_PER_KEY = 3;
const FORGOTTEN = 180 * DAY; // a name nobody proved for this long may be taken by somebody else
const LONGEST_TICKET = 9 * DAY;
const BACKUPS = 14;
const RESERVED = new Set(['player']); // the name every new launcher starts with
const SPKI = Buffer.from('302a300506032b6570032100', 'hex'); // what comes before a raw Ed25519 key in its usual wrapping

module.exports = function accounts(dataDir, now = Date.now) {
  const file = path.join(dataDir, 'accounts.json');
  const backupDir = path.join(dataDir, 'backups');
  const backups = () => { try { return fs.readdirSync(backupDir).filter((f) => /^accounts-\d{4}-\d\d-\d\d\.json$/.test(f)).sort(); } catch { return []; } };
  const read = (f) => {
    const j = JSON.parse(fs.readFileSync(f, 'utf8'));
    if (!j || typeof j.names !== 'object' || !j.names) throw new Error('not an accounts file');
    return new Map(Object.entries(j.names));
  };

  /** Lower-case nickname -> {name, key, since, seen}. */
  let names = new Map();
  if (fs.existsSync(file)) {
    try {
      names = read(file);
    } catch (e) {
      // never go on with an empty list: everybody's name would be free to take
      const last = backups().pop();
      if (!last) throw new Error(`${file} is damaged and there is no backup: ${e.message}`);
      names = read(path.join(backupDir, last));
      fs.copyFileSync(file, file + '.damaged');
      console.log(`accounts.json was damaged; using the backup ${last}`);
    }
  }

  function save() {
    const text = JSON.stringify({ names: Object.fromEntries(names) });
    fs.writeFileSync(file + '.tmp', text);
    fs.renameSync(file + '.tmp', file);
    fs.mkdirSync(backupDir, { recursive: true });
    fs.writeFileSync(path.join(backupDir, `accounts-${new Date(now()).toISOString().slice(0, 10)}.json`), text);
    for (const old of backups().slice(0, -BACKUPS)) fs.rmSync(path.join(backupDir, old), { force: true });
  }

  /** The key a ticket proves, or null when it proves nothing. */
  function keyOf(ticket) {
    const m = /^([A-Za-z0-9_-]{43})\.(\d{10})\.([A-Za-z0-9_-]{86})$/.exec(String(ticket || ''));
    if (!m) return null;
    const until = Number(m[2]) * 1000;
    if (until < now() || until > now() + LONGEST_TICKET) return null;
    try {
      const raw = Buffer.from(m[1], 'base64url');
      const key = crypto.createPublicKey({ key: Buffer.concat([SPKI, raw]), format: 'der', type: 'spki' });
      if (!crypto.verify(null, Buffer.from(`rool-ticket-1\n${m[1]}\n${m[2]}`), key, Buffer.from(m[3], 'base64url'))) return null;
      return raw.toString('base64url'); // one spelling per key
    } catch {
      return null;
    }
  }

  const owner = (name) => {
    const r = names.get(name.toLowerCase());
    return r && now() - r.seen < FORGOTTEN ? r : null;
  };
  const namesOf = (key) => [...names.values()].filter((r) => r.key === key && owner(r.name)).map((r) => r.name);

  return {
    keyOf,
    namesOf,
    owned: (name) => !!owner(name),

    /** 'mine', 'taken', 'reserved' or 'limit'. A free name becomes this key's; `allowNew` says whether this address may take one more. */
    claim(name, key, allowNew) {
      const low = name.toLowerCase();
      const r = owner(name);
      if (r) {
        if (r.key !== key) return 'taken';
        if (now() - r.seen > DAY || r.name !== name) { r.seen = now(); r.name = name; save(); }
        return 'mine';
      }
      if (RESERVED.has(low)) return 'reserved';
      if (namesOf(key).length >= NAMES_PER_KEY || !allowNew()) return 'limit';
      names.set(low, { name, key, since: now(), seen: now() });
      save();
      return 'mine';
    },

    /** Whether a request may act for this name: its owner may; for a name nobody owns, anybody. */
    may(name, key, allowNew) {
      if (key) return this.claim(name, key, allowNew) !== 'taken';
      return !owner(name);
    },

    release(name, key) {
      const r = owner(name);
      if (!r || r.key !== key) return false;
      names.delete(name.toLowerCase());
      save();
      return true;
    },
    /** The server's owner sets a name free. */
    free(name) {
      const had = names.delete(name.toLowerCase());
      if (had) save();
      return had;
    },
  };
};
