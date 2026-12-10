// Rool cosmetics server. Stores which cosmetic each player wears and serves the cosmetic textures.
// No dependencies: run it with `node index.js` (Node 18 or newer).
// There are no accounts: whoever asks can set what a name wears. That is fine for a group of friends; the
// server only stores names and cosmetic ids, nothing private.
const http = require('http');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const zlib = require('zlib');

const PORT = Number(process.env.PORT) || 8787;
const DATA_DIR = process.env.DATA_DIR || path.join(__dirname, 'data');
const DB_FILE = path.join(DATA_DIR, 'players.json');

/* ------------------------------------------------------------- cosmetics */

// Every cosmetic is a picture the game paints on a model it already knows:
//   cape   64x32 (the layout Minecraft uses). Animated capes stack frames downwards: 64 x (32 * frames).
//   wings  64x32, one picture for both wings.
//   hat    64x32, a brim and a crown.
const SLOTS = ['cape', 'wings', 'hat', 'extra'];
const mixc = (a, b, k) => [0, 1, 2].map((i) => Math.round(a[i] * (1 - k) + b[i] * k));
const hsv = (h, s2, v) => {
  const f = (n) => { const k = (n + h * 6) % 6; return Math.round((v - v * s2 * Math.max(0, Math.min(k, 4 - k, 1))) * 255); };
  return [f(5), f(3), f(1)];
};

const ITEMS = [
  { id: 'aurora', name: 'Aurora', type: 'cape', a: [44, 221, 133], b: [53, 211, 224], pattern: 'gradient' },
  { id: 'ember', name: 'Ember', type: 'cape', a: [255, 93, 108], b: [255, 180, 84], pattern: 'gradient' },
  { id: 'midnight', name: 'Midnight', type: 'cape', a: [20, 24, 40], b: [77, 163, 255], pattern: 'stripes' },
  { id: 'orchid', name: 'Orchid', type: 'cape', a: [167, 139, 250], b: [236, 72, 153], pattern: 'gradient' },
  { id: 'snow', name: 'Snow', type: 'cape', a: [235, 240, 248], b: [150, 170, 200], pattern: 'checker' },
  { id: 'forest', name: 'Forest', type: 'cape', a: [34, 110, 60], b: [120, 180, 80], pattern: 'stripes' },
  { id: 'prism', name: 'Prism', type: 'cape', pattern: 'prism', frames: 12, frameMs: 90 },
  { id: 'tide', name: 'Tide', type: 'cape', a: [20, 60, 140], b: [90, 220, 235], pattern: 'tide', frames: 12, frameMs: 110 },
  { id: 'angel', name: 'Angel wings', type: 'wings', a: [250, 250, 255], b: [150, 190, 255], pattern: 'feathers' },
  { id: 'inferno', name: 'Inferno wings', type: 'wings', a: [255, 90, 40], b: [255, 210, 90], pattern: 'feathers' },
  { id: 'void', name: 'Void wings', type: 'wings', a: [30, 12, 60], b: [170, 80, 255], pattern: 'feathers' },
  { id: 'tophat', name: 'Top hat', type: 'hat', a: [28, 28, 34], b: [220, 50, 60], pattern: 'hat' },
  { id: 'gentleman', name: 'Gold top hat', type: 'hat', a: [235, 235, 240], b: [240, 190, 60], pattern: 'hat' },
  { id: 'emerald', name: 'Emerald hat', type: 'hat', a: [20, 120, 70], b: [120, 240, 170], pattern: 'hat' },
];

function crc32(buf) {
  let crc = ~0;
  for (const byte of buf) {
    crc ^= byte;
    for (let k = 0; k < 8; k++) crc = crc & 1 ? 0xedb88320 ^ (crc >>> 1) : crc >>> 1;
  }
  return ~crc >>> 0;
}

function png(width, height, pixel) {
  const chunk = (type, data) => {
    const len = Buffer.alloc(4);
    len.writeUInt32BE(data.length);
    const td = Buffer.concat([Buffer.from(type), data]);
    const crc = Buffer.alloc(4);
    crc.writeUInt32BE(crc32(td));
    return Buffer.concat([len, td, crc]);
  };
  const header = Buffer.alloc(13);
  header.writeUInt32BE(width, 0);
  header.writeUInt32BE(height, 4);
  header[8] = 8;
  header[9] = 6;
  const raw = Buffer.alloc((width * 4 + 1) * height);
  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      const o = y * (width * 4 + 1) + 1 + x * 4;
      const [r, g, b, a] = pixel(x, y);
      raw[o] = r; raw[o + 1] = g; raw[o + 2] = b; raw[o + 3] = a;
    }
  }
  return Buffer.concat([Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]), chunk('IHDR', header), chunk('IDAT', zlib.deflateSync(raw)), chunk('IEND', Buffer.alloc(0))]);
}

// One pixel of a 64x32 picture. `frame`/`frames` only matter for moving capes.
function paint(c, x, y, frame = 0, frames = 1) {
  const t = y / 31;
  const edge = x === 0 || y === 0 || x === 63 || y === 31 ? 0.78 : 1;
  const shade = (rgb, e = 1) => [Math.round(rgb[0] * e), Math.round(rgb[1] * e), Math.round(rgb[2] * e), 255];
  const phase = frame / frames;
  switch (c.pattern) {
    case 'stripes': return shade(mixc(c.a, c.b, Math.floor(x / 3) % 2 ? 0.25 + t * 0.4 : 0.75 - t * 0.3), edge);
    case 'checker': return shade(mixc(c.a, c.b, (Math.floor(x / 4) + Math.floor(y / 4)) % 2 ? 0.2 : 0.8), edge);
    case 'prism': return shade(hsv((x / 64 * 0.5 + t * 0.25 + phase) % 1, 0.65, 0.95), edge);
    case 'tide': return shade(mixc(c.a, c.b, 0.5 + 0.5 * Math.sin((x / 64 * 2 + t * 3 + phase * 2) * Math.PI)), edge);
    case 'feathers': {
      // long feathers 3 pixels wide: dark root, bright tip, a dark seam between neighbours, every other one a shade lighter
      const col = x % 3;
      const k = Math.pow(Math.min(1, (y % 16) / 15), 1.3);
      let rgb = mixc(c.a, c.b, k);
      if (Math.floor(x / 3) % 2) rgb = mixc(rgb, [255, 255, 255], 0.18);
      if (col === 2) rgb = mixc(rgb, [0, 0, 0], 0.35);
      return shade(rgb);
    }
    case 'hat': {
      // brim (rows 0-10) is the dark colour; the crown (rows 12-23) too, with a band of the second colour
      if (y > 23) return [0, 0, 0, 0];
      const band = y >= 20 && y <= 21;
      return shade(band ? c.b : c.a, y < 11 ? 0.85 : 1);
    }
    default: return shade(mixc(c.a, c.b, t), edge);
  }
}

function makeImage(c) {
  const frames = c.frames || 1;
  return png(64, 32 * frames, (x, y) => paint(c, x, y % 32, Math.floor(y / 32), frames));
}

const ASSET_DIR = path.join(DATA_DIR, 'cosmetics');
fs.mkdirSync(ASSET_DIR, { recursive: true });
for (const c of ITEMS) {
  const file = path.join(ASSET_DIR, c.id + '.png');
  // Pictures are rewritten when the built-in design changes; a hand-made file with a new id is left alone.
  fs.writeFileSync(file, makeImage(c));
}
const itemType = new Map(ITEMS.map((c) => [c.id, c.type]));
const builtIn = ITEMS.map(({ id, name, type, frames, frameMs }) => ({ id, name, type, ...(frames ? { frames, frameMs } : {}) }));

/* ------------------------------------------------ models made in Blockbench */

const { scan: scanModels } = require('./models');
const MODEL_DIR = path.join(DATA_DIR, 'models');
fs.mkdirSync(MODEL_DIR, { recursive: true });
let modelItems = new Map(); // id -> {name, type, model}
let modelStamp = '';
let modelProblems = [];

/** Reads data/models again when a file there changed, so a model can be dropped in while the server runs. */
function refreshModels() {
  let stamp = '';
  try {
    for (const f of fs.readdirSync(MODEL_DIR)) stamp += f + fs.statSync(path.join(MODEL_DIR, f)).mtimeMs + ';';
  } catch { /* no folder */ }
  if (stamp === modelStamp) return;
  modelStamp = stamp;
  const { items, problems } = scanModels(MODEL_DIR);
  for (const id of modelItems.keys()) itemType.delete(id);
  modelItems = new Map();
  for (const it of items) {
    fs.writeFileSync(path.join(ASSET_DIR, it.id + '.png'), it.png);
    modelItems.set(it.id, { name: it.name, type: it.type, model: it.model });
    itemType.set(it.id, it.type);
  }
  modelProblems = problems;
  for (const p of problems) console.log('Model not used - ' + p);
}
refreshModels();
const fullCatalog = () => {
  refreshModels();
  return [...builtIn, ...[...modelItems].map(([id, m]) => ({ id, name: m.name, type: m.type, model: true }))];
};

/* -------------------------------------------------------------- updates */

const UPDATES_FILE = path.join(DATA_DIR, 'updates.json');
const DEFAULT_UPDATES = { launcher: { version: '0.1.0' }, client: { version: '1.0.0' } };
if (!fs.existsSync(UPDATES_FILE)) fs.writeFileSync(UPDATES_FILE, JSON.stringify(DEFAULT_UPDATES, null, 2));
// Read on every request so that editing the file takes effect at once; a broken file never breaks the server.
function readUpdates() {
  try {
    const u = JSON.parse(fs.readFileSync(UPDATES_FILE, 'utf8'));
    return { launcher: u.launcher || DEFAULT_UPDATES.launcher, client: u.client || DEFAULT_UPDATES.client };
  } catch {
    return DEFAULT_UPDATES;
  }
}

/* -------------------------------------------------------------- storage */

let db = { players: {} };
try {
  db = JSON.parse(fs.readFileSync(DB_FILE, 'utf8'));
} catch {
  /* first run */
}
let saveTimer = null;
function save() {
  clearTimeout(saveTimer);
  saveTimer = setTimeout(() => {
    const tmp = DB_FILE + '.tmp';
    fs.writeFileSync(tmp, JSON.stringify(db));
    fs.renameSync(tmp, DB_FILE);
  }, 200);
}

const sha = (t) => crypto.createHash('sha256').update(t).digest('hex');
const validName = (n) => typeof n === 'string' && /^[A-Za-z0-9_]{3,16}$/.test(n);

/** What a player wears, as {cape, wings, hat, extra}. Players saved before slots existed had a single cape. */
function worn(p) {
  const w = { ...(p.worn || {}) };
  if (p.cosmetic && !w.cape) w.cape = p.cosmetic;
  for (const slot of SLOTS) if (!itemType.has(w[slot]) || itemType.get(w[slot]) !== slot) delete w[slot];
  return w;
}

/* ----------------------------------------------------------- rate limit */

const hits = new Map();
function limited(ip, bucket, max, windowMs) {
  const key = bucket + ip;
  const now = Date.now();
  const list = (hits.get(key) || []).filter((t) => now - t < windowMs);
  list.push(now);
  hits.set(key, list);
  return list.length > max;
}
setInterval(() => hits.clear(), 60 * 60 * 1000).unref();

/* --------------------------------------------------------------- server */

function send(res, status, body, type = 'application/json') {
  const data = type === 'application/json' ? JSON.stringify(body) : body;
  res.writeHead(status, { 'Content-Type': type, 'Content-Length': Buffer.byteLength(data), 'Cache-Control': type === 'image/png' ? 'public, max-age=300' : 'no-store' });
  res.end(data);
}

function readJson(req) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const parts = [];
    req.on('data', (d) => {
      size += d.length;
      if (size > 2048) {
        reject(new Error('too large'));
      } else parts.push(d);
    });
    req.on('end', () => {
      try {
        resolve(JSON.parse(Buffer.concat(parts).toString('utf8') || '{}'));
      } catch {
        reject(new Error('bad json'));
      }
    });
    req.on('error', reject);
  });
}

const server = http.createServer(async (req, res) => {
  let ip = req.socket.remoteAddress || '?';
  // Behind a tunnel every request arrives from this machine; use the forwarded address so players are told apart.
  if (/^(::1|127\.|::ffff:127\.)/.test(ip) && req.headers['x-forwarded-for']) ip = String(req.headers['x-forwarded-for']).split(',')[0].trim();
  const url = new URL(req.url, 'http://x');
  try {
    if (limited(ip, 'all', 300, 60_000)) return send(res, 429, { error: 'Too many requests' });

    if (req.method === 'GET' && url.pathname === '/v1/catalog') return send(res, 200, fullCatalog());

    const modelMatch = /^\/v1\/model\/([a-z0-9_-]+)\.json$/.exec(url.pathname);
    if (req.method === 'GET' && modelMatch) {
      refreshModels();
      const m = modelItems.get(modelMatch[1]);
      return m ? send(res, 200, m.model) : send(res, 404, { error: 'Unknown model' });
    }

    // What the launcher and the client check to see whether a newer version exists. The owner edits data/updates.json.
    if (req.method === 'GET' && url.pathname === '/v1/updates') return send(res, 200, readUpdates());

    const capeMatch = /^\/v1\/(?:asset|cape)\/([a-z0-9_-]+)\.png$/.exec(url.pathname);
    if (req.method === 'GET' && capeMatch) {
      refreshModels();
      if (!itemType.has(capeMatch[1])) return send(res, 404, { error: "Unknown cosmetic" });
      return send(res, 200, fs.readFileSync(path.join(ASSET_DIR, capeMatch[1] + ".png")), "image/png");
    }

    if (req.method === 'GET' && url.pathname === '/v1/players') {
      const names = (url.searchParams.get('names') || '').split(',').filter(validName).slice(0, 60);
      const out = {};
      for (const n of names) {
        const p = db.players[n.toLowerCase()];
        const w = p && worn(p);
        if (w && Object.keys(w).length) out[p.name] = w;
      }
      return send(res, 200, out);
    }

    // Sets what a name wears. {name, slot, id} changes one slot (id null takes it off); {name, worn: {cape, wings, hat, extra}}
    // sets everything in one request.
    if (req.method === 'PUT' && url.pathname === '/v1/me') {
      const body = await readJson(req);
      if (!validName(body.name)) return send(res, 400, { error: 'Invalid name' });
      if (limited(ip, 'put', 120, 60_000)) return send(res, 429, { error: 'Slow down a little' });
      const key = body.name.toLowerCase();
      let p = db.players[key];
      if (!p) {
        // A new name; one address cannot create unlimited records.
        if (limited(ip, 'new', 30, 24 * 60 * 60_000)) return send(res, 429, { error: 'Too many new names from this address today' });
        p = db.players[key] = { name: body.name, worn: {}, updated: Date.now() };
      }
      const changes = body.worn && typeof body.worn === 'object' ? body.worn : { [body.slot || 'cape']: body.slot ? body.id : body.cosmetic };
      const next = worn(p);
      for (const [slot, id] of Object.entries(changes)) {
        if (!SLOTS.includes(slot)) return send(res, 400, { error: 'Unknown slot' });
        if (id !== null && id !== undefined && itemType.get(id) !== slot) return send(res, 400, { error: 'Unknown cosmetic' });
        if (id === null || id === undefined) delete next[slot]; else next[slot] = id;
      }
      p.worn = next;
      delete p.cosmetic;
      delete p.tokenHash;
      p.updated = Date.now();
      save();
      return send(res, 200, { name: p.name, worn: p.worn });
    }

    if (req.method === 'DELETE' && url.pathname === '/v1/admin/name') {
      const given = Buffer.from(sha(String(req.headers['x-admin-key'] || '')));
      const want = Buffer.from(sha(String(process.env.ADMIN_KEY || 'xnone')));
      if (!process.env.ADMIN_KEY || !crypto.timingSafeEqual(given, want)) return send(res, 401, { error: 'Not allowed' });
      const n = String(url.searchParams.get('name') || '').toLowerCase();
      const had = !!db.players[n];
      delete db.players[n];
      save();
      return send(res, 200, { released: had });
    }

    send(res, 404, { error: 'Not found' });
  } catch (e) {
    const tooLarge = e.message === 'too large';
    if (tooLarge) res.on('finish', () => req.socket.destroy());
    send(res, tooLarge ? 413 : 400, { error: e.message });
  }
});

if (require.main === module) {
  server.listen(PORT, () => console.log(`Rool cosmetics server listening on port ${PORT} (${Object.keys(db.players).length} players)`));
}
module.exports = { server };
