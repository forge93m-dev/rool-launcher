// Unit tests for the launcher's own logic. They run against the compiled files, so `npm test` builds first.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const os = require('os');
const path = require('path');
const http = require('http');

const { compareVersions, checkUpdates } = require('../dist/updates.js');
const { encodeShare, decodeShare } = require('../dist/share.js');
const { parseAddress } = require('../dist/servers.js');
const { clientSupports } = require('../dist/roolclient.js');
const { analyzeCrash } = require('../dist/crash.js');

test('compareVersions orders dotted versions', () => {
  assert.ok(compareVersions('1.10.0', '1.9.9') > 0);
  assert.ok(compareVersions('1.0', '1.0.0') === 0);
  assert.ok(compareVersions('0.9.9', '1.0.0') < 0);
  assert.ok(compareVersions('2', '1.99.99') > 0);
});

test('checkUpdates reads the latest GitHub release and only trusts https links', async () => {
  let status = 200;
  let answer = { tag_name: 'v0.2.0', html_url: 'https://github.com/o/r/releases/tag/v0.2.0', body: '## New\n* skins page' };
  const srv = http.createServer((req, res) => {
    assert.strictEqual(req.url, '/repos/o/r/releases/latest');
    res.statusCode = status;
    res.setHeader('Content-Type', 'application/json');
    res.end(JSON.stringify(answer));
  });
  await new Promise((r) => srv.listen(0, '127.0.0.1', r));
  const base = 'http://127.0.0.1:' + srv.address().port;
  try {
    const newer = await checkUpdates('o/r', '0.1.0', base);
    assert.strictEqual(newer.available, true);
    assert.strictEqual(newer.latest, '0.2.0');
    assert.strictEqual(newer.url, 'https://github.com/o/r/releases/tag/v0.2.0');
    assert.match(newer.notes, /skins page/);
    assert.strictEqual((await checkUpdates('o/r', '0.2.0', base)).available, false);
    answer = { tag_name: 'v9.0.0', html_url: 'http://insecure.example' };
    assert.strictEqual((await checkUpdates('o/r', '0.1.0', base)).url, undefined, 'plain http links are dropped');
    status = 404; // no release yet
    const none = await checkUpdates('o/r', '0.1.0', base);
    assert.strictEqual(none.available, false);
    assert.strictEqual(none.checked, true);
  } finally {
    srv.close();
  }
});

test('share codes survive a round trip and damaged ones are refused', () => {
  const profile = { t: 'rool-profile', v: 1, name: 'Test pack', mc: '26.3', loader: 'fabric', color: 3, mods: [{ v: 'abcDEF12', on: true }] };
  const back = decodeShare(encodeShare(profile));
  assert.strictEqual(back.name, 'Test pack');
  assert.strictEqual(back.mods.length, 1);
  assert.throws(() => decodeShare('rool1:not-a-real-code'));
  assert.throws(() => decodeShare('hello'));
});

test('server addresses default to port 25565', () => {
  assert.deepStrictEqual(parseAddress('play.example.com'), { host: 'play.example.com', port: 25565 });
  assert.deepStrictEqual(parseAddress('play.example.com:25570'), { host: 'play.example.com', port: 25570 });
});

test('Rool Client is offered for 26.1 to 26.4 and 1.21.11, 1.21.4 and 1.21.1 only', () => {
  assert.ok(clientSupports('26.3'));
  assert.ok(clientSupports('26.3.1'));
  assert.ok(clientSupports('1.21.11'));
  assert.ok(clientSupports('1.21.4'));
  assert.ok(clientSupports('1.21.1'));
  assert.ok(clientSupports('1.21.10'));
  assert.ok(clientSupports('1.21.9'));
  assert.ok(!clientSupports('1.21.8'));
  assert.ok(!clientSupports('1.21.5'));
  assert.ok(clientSupports('26.4'));
  assert.ok(!clientSupports('26.5'));
});

test('the crash analyser names out-of-memory and gives the memory fix', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'rool-crash-'));
  const report = await analyzeCrash({ lines: ['java.lang.OutOfMemoryError: Java heap space'], gameDir: dir, since: Date.now() - 1000, exitCode: 1, profileId: 'x' });
  assert.match(report.title, /memory/i);
  assert.ok(report.fixes.some((f) => f.kind === 'more-memory'));
});

test('a shared profile remembers that it uses Rool Client', () => {
  const profile = { t: 'rool-profile', v: 1, name: 'With client', mc: '26.3', loader: 'fabric', color: 3, rc: true, mods: [] };
  assert.strictEqual(decodeShare(encodeShare(profile)).rc, true);
  const plain = { t: 'rool-profile', v: 1, name: 'Plain', mc: '26.3', loader: 'fabric', color: 3, mods: [] };
  assert.strictEqual(decodeShare(encodeShare(plain)).rc, undefined);
});

test('a pinned Fabric Loader older than Rool Client needs is dropped', () => {
  const { pinTooOldForClient } = require('../dist/roolclient.js');
  assert.strictEqual(pinTooOldForClient('0.19.5'), true);
  assert.strictEqual(pinTooOldForClient('0.20.0'), true);
  assert.strictEqual(pinTooOldForClient('0.20.1'), false);
  assert.strictEqual(pinTooOldForClient('0.21.3'), false);
  assert.strictEqual(pinTooOldForClient(undefined), false);
});

test('each built Minecraft version has its own jar name, and patch versions use their base', () => {
  const { clientBase, bundledJar, clientSupports } = require('../dist/roolclient.js');
  assert.strictEqual(clientBase('26.2'), '26.2');
  assert.strictEqual(clientBase('26.3.1'), '26.3');
  assert.strictEqual(clientBase('1.21.5'), undefined);
  assert.ok(bundledJar('26.2').endsWith('rool-client-mc26.2.jar'));
  assert.ok(clientSupports('26.2') && clientSupports('26.3') && clientSupports('26.1.2') && !clientSupports('26.0'));
});

/* ---- the search for the broken mod ---- */
const { hunt, withUsers, startsFor } = require('../dist/culprit.js');
const mod = (id, needs = [], ids = [id]) => ({ file: id + '.jar', id, name: id, ids, needs });
/** A game that breaks when all the mods of one of `traps` are there, and never sees a mod without what it needs. */
function fakeGame(all, traps) {
  const seen = { starts: 0 };
  return [seen, async (mods) => {
    seen.starts++;
    const ids = new Set(mods.flatMap((m) => m.ids));
    for (const m of mods) for (const n of m.needs) assert.ok(ids.has(n) || !all.some((x) => x.ids.includes(n)), `${m.id} was started without ${n}`);
    return traps.some((t) => t.every((id) => ids.has(id))) ? 'bad' : 'ok';
  }];
}
const manyMods = () => [mod('api', [], ['api', 'api-events']), mod('lib', ['api']), ...Array.from({ length: 60 }, (_, i) => mod('m' + i, i % 3 ? ['api-events'] : i % 2 ? ['lib'] : []))];

test('the search finds any single broken mod in few starts', async () => {
  const all = manyMods();
  for (const m of all) {
    const [seen, game] = fakeGame(all, [[m.id]]);
    const r = await hunt(all, [], game);
    assert.deepStrictEqual(r.culprits.map((g) => g.map((x) => x.id)), [[m.id]]);
    assert.ok(r.sure && seen.starts <= startsFor(all.length), `${m.id}: ${seen.starts} starts`);
  }
});

test('the search finds two mods that only break the game together, and two that break it apart', async () => {
  const all = manyMods();
  for (const [a, b] of [['m3', 'm40'], ['lib', 'm8'], ['m58', 'm59'], ['m9', 'm10']]) {
    const pair = await hunt(all, [], fakeGame(all, [[a, b]])[1]);
    assert.deepStrictEqual(pair.culprits.map((g) => g.map((x) => x.id).sort()), [[a, b].sort()]);
    const apart = await hunt(all, [], fakeGame(all, [['m3'], ['m40']])[1]);
    assert.deepStrictEqual(apart.culprits.flat().map((x) => x.id).sort(), ['m3', 'm40']);
  }
});

test('the search trusts a suspect only when the game works without it', async () => {
  const all = manyMods();
  const [seen, game] = fakeGame(all, [['m7']]);
  assert.strictEqual((await hunt(all, ['m7'], game)).culprits[0][0].id, 'm7');
  assert.strictEqual(seen.starts, 2);
  assert.strictEqual((await hunt(all, ['m8'], fakeGame(all, [['m7']])[1])).culprits[0][0].id, 'm7');
});

test('the search says when it is not a mod', async () => {
  const all = manyMods();
  assert.strictEqual((await hunt(all, [], async () => 'ok')).kind, 'fine');
  assert.strictEqual((await hunt(all, [], async () => 'bad')).kind, 'not-mods');
  assert.strictEqual((await hunt(all, [], async () => 'unsure')).kind, 'mismatch');
  assert.deepStrictEqual([...withUsers([all[1]], all)].slice(0, 2).map((m) => m.id), ['lib', 'm3']);
});
