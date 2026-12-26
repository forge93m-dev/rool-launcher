// API tests for the cosmetics server. Run with: npm test
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const os = require('os');
const path = require('path');

process.env.DATA_DIR = fs.mkdtempSync(path.join(os.tmpdir(), 'rool-server-'));
fs.cpSync(path.join(__dirname, '../server/data/models'), path.join(process.env.DATA_DIR, 'models'), { recursive: true });
fs.mkdirSync(path.join(process.env.DATA_DIR, 'emotes')); // the real dances are not in the repository
for (const id of ['boat', 'zany']) fs.writeFileSync(path.join(process.env.DATA_DIR, 'emotes', id + '.json'), JSON.stringify({ name: id, length: 2, loop: 0, music: { title: 'Song', artist: 'Somebody', print: '9/n5' } }));
const { server } = require('../server/index.js');

let base;
test.before(async () => {
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  base = 'http://127.0.0.1:' + server.address().port;
});
test.after(() => server.close());

const call = async (method, p, body) => {
  const r = await fetch(base + p, { method, headers: { 'Content-Type': 'application/json' }, body: body ? JSON.stringify(body) : undefined });
  const type = r.headers.get('content-type');
  return { status: r.status, body: type.includes('json') ? await r.json() : Buffer.from(await r.arrayBuffer()) };
};

test('the catalog lists a cape, something for the back, the head and the shoulder, and moving capes say how many frames they have', async () => {
  const { body } = await call('GET', '/v1/catalog');
  assert.deepStrictEqual([...new Set(body.map((c) => c.type))].sort(), ['body', 'cape', 'extra', 'face', 'feet', 'hands', 'hat', 'wings']);
  const moving = body.find((c) => c.frames > 1);
  assert.ok(moving && moving.frameMs > 0);
});

test('pictures are PNGs, moving capes are taller than still ones', async () => {
  const still = await call('GET', '/v1/asset/aurora.png');
  const moving = await call('GET', '/v1/asset/prism.png');
  assert.strictEqual(still.body.readUInt32BE(16), 64);
  assert.strictEqual(still.body.readUInt32BE(20), 32);
  assert.strictEqual(moving.body.readUInt32BE(20), 32 * 12);
  assert.strictEqual((await call('GET', '/v1/asset/nope.png')).status, 404);
});

test('a name can wear something in each slot, and take it off again', async () => {
  assert.strictEqual((await call('PUT', '/v1/me', { name: 'Tester', slot: 'cape', id: 'm-cat' })).status, 400, 'a hat cannot go in the cape slot');
  assert.strictEqual((await call('PUT', '/v1/me', { name: 'ab', slot: 'cape', id: 'aurora' })).status, 400, 'names are 3-16 characters');
  assert.strictEqual((await call('PUT', '/v1/me', { name: 'Tester', slot: 'cape', id: 'prism' })).status, 200);
  assert.strictEqual((await call('PUT', '/v1/me', { name: 'Tester', slot: 'hat', id: 'm-cat' })).status, 200);
  assert.strictEqual((await call('PUT', '/v1/me', { name: 'tester', slot: 'wings', id: 'w-dragon' })).status, 200, 'names are not case sensitive');
  assert.deepStrictEqual((await call('GET', '/v1/players?names=Tester')).body.Tester, { cape: 'prism', wings: 'w-dragon', hat: 'm-cat' });
  await call('PUT', '/v1/me', { name: 'Tester', slot: 'hat', id: null });
  assert.deepStrictEqual((await call('GET', '/v1/players?names=Tester')).body.Tester, { cape: 'prism', wings: 'w-dragon' });
});

test('everything can be set in one request', async () => {
  const r = await call('PUT', '/v1/me', { name: 'Batch_one', worn: { cape: 'aurora', wings: 'w-dragon', hat: 'm-crown' } });
  assert.strictEqual(r.status, 200);
  assert.deepStrictEqual((await call('GET', '/v1/players?names=Batch_one')).body.Batch_one, { cape: 'aurora', wings: 'w-dragon', hat: 'm-crown' });
  assert.strictEqual((await call('PUT', '/v1/me', { name: 'Batch_one', worn: { cape: 'void' } })).status, 400);
});

const { Account } = require('../dist/account.js');
const player = () => new Account(fs.mkdtempSync(path.join(os.tmpdir(), 'rool-account-')), null, base);
const as = (who) => async (method, p, body) => {
  const r = await fetch(base + p, { method, headers: { 'Content-Type': 'application/json', 'X-Rool-Ticket': who.ticket() }, body: body ? JSON.stringify(body) : undefined });
  return { status: r.status, body: await r.json() };
};

test('an owned nickname can only be changed by its owner', async () => {
  const anna = player(), boris = player();
  assert.strictEqual((await anna.claim('Anna_01')).state, 'mine');
  assert.strictEqual((await boris.claim('anna_01')).state, 'taken', 'case makes no difference');
  const wear = { name: 'Anna_01', slot: 'cape', id: 'aurora' };
  assert.strictEqual((await call('PUT', '/v1/me', wear)).status, 403, 'without a ticket');
  assert.strictEqual((await as(boris)('PUT', '/v1/me', wear)).status, 403, 'with a stranger’s ticket');
  assert.strictEqual((await call('PUT', '/v1/dance', { name: 'Anna_01', id: 'boat' })).status, 403);
  assert.strictEqual((await as(anna)('PUT', '/v1/me', wear)).status, 200);
  assert.strictEqual((await as(anna)('PUT', '/v1/dance', { name: 'Anna_01', id: 'boat' })).status, 200);
  assert.strictEqual((await call('GET', '/v1/players?names=Anna_01')).body.Anna_01.cape, 'aurora', 'everybody still sees it');
  assert.strictEqual((await as(boris)('POST', '/v1/release', { name: 'Anna_01' })).status, 403);
  assert.strictEqual((await anna.release('Anna_01')).state, 'free');
  assert.ok(!(await call('GET', '/v1/players?names=Anna_01')).body.Anna_01);
  assert.strictEqual((await boris.claim('Anna_01')).state, 'mine');
});

test('a changed, foreign or old ticket proves nothing', async () => {
  const { keyOf } = require('../server/accounts.js')(fs.mkdtempSync(path.join(os.tmpdir(), 'rool-acc-')));
  const a = player(), b = player(), t = a.ticket(), [k, until, sig] = t.split('.');
  assert.ok(keyOf(t));
  assert.strictEqual(keyOf([b.ticket().split('.')[0], until, sig].join('.')), null);
  assert.strictEqual(keyOf([k, Number(until) + 1, sig].join('.')), null);
  assert.strictEqual(keyOf(a.ticket(-1)), null, 'ran out');
  assert.strictEqual(keyOf(a.ticket(60)), null, 'would live too long');
  for (const x of ['', 'x', '..', t + 'a', null]) assert.strictEqual(keyOf(x), null);
  const r = await fetch(base + '/v1/account?name=Anna_01', { headers: { 'X-Rool-Ticket': 'nonsense' } });
  assert.strictEqual(r.status, 401);
});

test('one player owns at most three nicknames, and nobody owns Player', async () => {
  const c = player();
  assert.strictEqual((await c.claim('Player')).state, 'reserved');
  for (const n of ['Cat_1', 'Cat_2', 'Cat_3']) assert.strictEqual((await c.claim(n)).state, 'mine');
  assert.strictEqual((await c.claim('Cat_4')).state, 'limit');
  await c.release('Cat_1');
  assert.deepStrictEqual((await c.claim('Cat_4')).names.sort(), ['Cat_2', 'Cat_3', 'Cat_4']);
});

test('owners survive a restart and a damaged file; a forgotten name is free again', () => {
  const make = require('../server/accounts.js');
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'rool-acc-'));
  let day = 0;
  const open = () => make(dir, () => Date.UTC(2026, 0, 1) + day * 86400_000);
  assert.strictEqual(open().claim('Dora', 'k1', () => true), 'mine');
  assert.strictEqual(open().claim('Dora', 'k2', () => true), 'taken');
  fs.writeFileSync(path.join(dir, 'accounts.json'), '{"names": {"do');
  assert.strictEqual(open().claim('Dora', 'k2', () => true), 'taken', 'the backup is used');
  day = 100; assert.strictEqual(open().claim('Dora', 'k1', () => true), 'mine');
  day = 250; assert.strictEqual(open().claim('Dora', 'k2', () => true), 'taken', 'used on day 100');
  day = 281; assert.strictEqual(open().claim('Dora', 'k2', () => true), 'mine');
  fs.rmSync(path.join(dir, 'backups'), { recursive: true });
  fs.writeFileSync(path.join(dir, 'accounts.json'), 'broken');
  assert.throws(open, /damaged/);
});

test('the recovery code brings the same key back, and a typo is noticed', () => {
  const a = player(), b = player(), code = a.code();
  assert.match(code, /^([0-9A-Z]{4}-){6}[0-9A-Z]{4}$/);
  assert.notStrictEqual(a.id(), b.id());
  b.restore(code.toLowerCase().replace(/-/g, ' '));
  assert.strictEqual(a.id(), b.id());
  assert.strictEqual(new Account(b.dir, null, base).id(), a.id(), 'also after a restart');
  const wrong = (code[0] === '7' ? '6' : '7') + code.slice(1);
  assert.throws(() => b.restore(wrong), /code/);
  assert.throws(() => b.restore('1234'), /code/);
  assert.strictEqual(b.id(), a.id());
});

test('a key that Windows cannot open is kept, not replaced by a new one', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'rool-account-'));
  const box = (n) => ({ lock: (s) => Buffer.from(n + s), open: (b) => { const s = b.toString(); if (!s.startsWith(n)) throw new Error('other computer'); return s.slice(n.length); } });
  const code = new Account(dir, box('A'), base).code();
  const file = path.join(dir, 'account.json'), before = fs.readFileSync(file, 'utf8');
  const moved = new Account(dir, box('B'), base);
  assert.strictEqual(moved.locked, true);
  assert.strictEqual(moved.ticket(), '');
  assert.strictEqual(fs.readFileSync(file, 'utf8'), before);
  moved.restore(code);
  assert.strictEqual(moved.code(), code);
});

test('a dance names its song but the server never has it', async () => {
  for (const f of ['boat.ogg', 'twerk.wav']) fs.writeFileSync(path.join(process.env.DATA_DIR, 'emotes', f), 'x');
  const { body } = await call('GET', '/v1/emotes');
  assert.ok(body.length > 0 && body.every((e) => !('song' in e)));
  assert.ok(body.every((e) => !e.sound));
  for (const f of ['boat.ogg', 'twerk.wav']) assert.strictEqual((await call('GET', '/v1/emote/' + f)).status, 404);
  const boat = JSON.parse((await call('GET', '/v1/emote/boat.json')).body.toString());
  assert.ok(boat.music.title && boat.music.print);
});

test('dancing along keeps the time of whoever began', async () => {
  const dance = (body) => call('PUT', '/v1/dance', body);
  assert.strictEqual((await dance({ name: 'Leader', id: 'boat' })).status, 200);
  await new Promise((r) => setTimeout(r, 120));
  assert.strictEqual((await dance({ name: 'Friend', id: 'boat', with: 'Leader' })).status, 200);
  assert.strictEqual((await dance({ name: 'Third', id: 'zany', with: 'Leader' })).status, 400, 'not what the leader dances');
  let { body } = await call('GET', '/v1/dancing?names=Leader,Friend,Third');
  assert.ok(Math.abs(body.Leader.ms - body.Friend.ms) < 5 && body.Friend.ms >= 100);
  assert.ok(!body.Friend.with && !body.Third);
  await dance({ name: 'Leader', id: null });
  ({ body } = await call('GET', '/v1/dancing?names=Leader,Friend'));
  assert.ok(!body.Leader && body.Friend, 'the friend goes on alone');
  assert.strictEqual((await dance({ name: 'Third', id: 'boat', with: 'Leader' })).status, 400, 'nobody to follow any more');
});

test('everything comes in one file, and an item keeps its version until it changes', async () => {
  const list = (await call('GET', '/v1/catalog')).body;
  const all = JSON.parse(require('zlib').gunzipSync((await call('GET', '/v1/pack')).body).toString('utf8'));
  assert.deepStrictEqual(Object.keys(all).sort(), list.map((c) => c.id).sort());
  for (const c of list) {
    assert.match(c.v, /^[a-f0-9]{12}$/);
    assert.strictEqual(all[c.id].v, c.v);
    assert.strictEqual(!!all[c.id].model, !!c.model);
  }
  const some = list.find((c) => c.model);
  assert.ok(Buffer.from(all[some.id].png, 'base64').equals((await call('GET', `/v1/asset/${some.id}.png`)).body));
  assert.deepStrictEqual(all[some.id].model, (await call('GET', `/v1/model/${some.id}.json`)).body);
});

test('updates endpoint answers', async () => {
  const { body } = await call('GET', '/v1/updates');
  assert.ok(body.launcher.version && body.client.version);
});

test('a whole outfit is offered as a set, is put on in one request, and every item has a model', async () => {
  const { body } = await call('GET', '/v1/catalog');
  const kitsune = body.filter((c) => c.set === 'Kitsune');
  assert.deepStrictEqual(kitsune.map((c) => c.type).sort(), ['body', 'extra', 'face', 'feet', 'hands', 'hat', 'wings']);
  for (const c of body.filter((i) => i.set)) assert.ok((await call('GET', `/v1/model/${c.id}.json`)).body.cubes.length, c.id);
  const worn = Object.fromEntries(kitsune.map((c) => [c.type, c.id]));
  assert.strictEqual((await call('PUT', '/v1/me', { name: 'Fox_one', worn: { ...worn, cape: null } })).status, 200);
  assert.deepStrictEqual((await call('GET', '/v1/players?names=Fox_one')).body.Fox_one, worn);
  const off = Object.fromEntries(Object.keys(worn).map((slot) => [slot, null]));
  assert.strictEqual((await call('PUT', '/v1/me', { name: 'Fox_one', worn: off })).status, 200);
  assert.ok(!Object.keys((await call('GET', '/v1/players?names=Fox_one')).body.Fox_one || {}).length);
});
