// API tests for the cosmetics server. Run with: npm test
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const os = require('os');
const path = require('path');

process.env.DATA_DIR = fs.mkdtempSync(path.join(os.tmpdir(), 'rool-server-'));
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

test('the catalog lists capes, wings and hats, and moving capes say how many frames they have', async () => {
  const { body } = await call('GET', '/v1/catalog');
  assert.deepStrictEqual([...new Set(body.map((c) => c.type))].sort(), ['cape', 'hat', 'wings']);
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
  assert.strictEqual((await call('PUT', '/v1/me', { name: 'Tester', slot: 'cape', id: 'tophat' })).status, 400, 'a hat cannot go in the cape slot');
  assert.strictEqual((await call('PUT', '/v1/me', { name: 'ab', slot: 'cape', id: 'aurora' })).status, 400, 'names are 3-16 characters');
  assert.strictEqual((await call('PUT', '/v1/me', { name: 'Tester', slot: 'cape', id: 'prism' })).status, 200);
  assert.strictEqual((await call('PUT', '/v1/me', { name: 'Tester', slot: 'hat', id: 'tophat' })).status, 200);
  assert.strictEqual((await call('PUT', '/v1/me', { name: 'tester', slot: 'wings', id: 'angel' })).status, 200, 'names are not case sensitive');
  assert.deepStrictEqual((await call('GET', '/v1/players?names=Tester')).body.Tester, { cape: 'prism', wings: 'angel', hat: 'tophat' });
  await call('PUT', '/v1/me', { name: 'Tester', slot: 'hat', id: null });
  assert.deepStrictEqual((await call('GET', '/v1/players?names=Tester')).body.Tester, { cape: 'prism', wings: 'angel' });
});

test('everything can be set in one request', async () => {
  const r = await call('PUT', '/v1/me', { name: 'Batch_one', worn: { cape: 'aurora', wings: 'void', hat: 'emerald' } });
  assert.strictEqual(r.status, 200);
  assert.deepStrictEqual((await call('GET', '/v1/players?names=Batch_one')).body.Batch_one, { cape: 'aurora', wings: 'void', hat: 'emerald' });
  assert.strictEqual((await call('PUT', '/v1/me', { name: 'Batch_one', worn: { cape: 'void' } })).status, 400);
});

test('there is no claim or ticket any more', async () => {
  assert.strictEqual((await call('POST', '/v1/claim', { name: 'Tester' })).status, 404);
  assert.strictEqual((await call('POST', '/v1/ticket', { name: 'Tester' })).status, 404);
});

test('updates endpoint answers', async () => {
  const { body } = await call('GET', '/v1/updates');
  assert.ok(body.launcher.version && body.client.version);
});
