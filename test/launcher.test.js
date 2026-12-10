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

test('checkUpdates reads /v1/updates and only trusts https links', async () => {
  let answer = { launcher: { version: '0.2.0', url: 'https://example.com/get', notes: 'New skins page' } };
  const srv = http.createServer((req, res) => {
    res.setHeader('Content-Type', 'application/json');
    res.end(JSON.stringify(answer));
  });
  await new Promise((r) => srv.listen(0, '127.0.0.1', r));
  const base = 'http://127.0.0.1:' + srv.address().port;
  try {
    const newer = await checkUpdates(base, '0.1.0');
    assert.strictEqual(newer.available, true);
    assert.strictEqual(newer.url, 'https://example.com/get');
    answer = { launcher: { version: '0.1.0', url: 'javascript:alert(1)' } };
    const same = await checkUpdates(base, '0.1.0');
    assert.strictEqual(same.available, false);
    assert.strictEqual(same.url, undefined);
    answer = { launcher: { version: '9.0.0', url: 'http://insecure.example' } };
    assert.strictEqual((await checkUpdates(base, '0.1.0')).url, undefined, 'plain http links are dropped');
  } finally {
    srv.close();
  }
  const offline = await checkUpdates('http://127.0.0.1:1', '0.1.0');
  assert.strictEqual(offline.checked, false);
  assert.strictEqual(offline.available, false);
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
