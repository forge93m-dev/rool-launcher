// Zip export and import of profiles.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const os = require('os');
const path = require('path');
const AdmZip = require('adm-zip');
const archive = require('../dist/archive.js');

const tmp = (n) => fs.mkdtempSync(path.join(os.tmpdir(), 'rool-zip-' + n + '-'));
const write = (dir, rel, text = 'x') => {
  fs.mkdirSync(path.dirname(path.join(dir, rel)), { recursive: true });
  fs.writeFileSync(path.join(dir, rel), text);
};
const manifest = (parts) => ({ t: 'rool-profile-zip', v: 1, name: 'My profile', mc: '26.3', loader: 'fabric', color: 90, ram: 4096, rc: true, parts, exported: 'now' });

test('a profile survives export and import, and only the chosen parts are in the zip', async () => {
  const src = tmp('src');
  write(src, 'mods/a.jar', 'jar-a');
  write(src, 'mods/rool-client.jar', 'client');
  write(src, 'mods/b.jar.disabled', 'jar-b');
  write(src, 'mods/c.jar.part', 'half');
  write(src, 'config/sodium.json', '{}');
  write(src, 'options.txt', 'fov:70');
  write(src, 'resourcepacks/P.zip', 'pack');
  write(src, 'saves/World/level.dat', 'world');
  write(src, 'logs/latest.log', 'log');
  const zipFile = path.join(tmp('out'), 'p.zip');
  const r = await archive.exportZip(src, manifest(['mods', 'config', 'resourcepacks']), zipFile, 'mods/rool-client.jar');
  assert.strictEqual(r.files, 5); // a.jar, b.jar.disabled, sodium.json, options.txt, P.zip
  const names = new AdmZip(zipFile).getEntries().map((e) => e.entryName);
  assert.ok(names.includes('rool-profile.json'));
  assert.ok(!names.some((n) => n.startsWith('saves') || n.startsWith('logs') || n.endsWith('.part') || n.includes('rool-client.jar')));

  const info = archive.inspectZip(zipFile);
  assert.strictEqual(info.kind, 'rool');
  assert.strictEqual(info.manifest.name, 'My profile');
  assert.strictEqual(info.manifest.rc, true);

  const dest = tmp('dest');
  const back = await archive.extractInto(zipFile, dest);
  assert.strictEqual(back.files, 5);
  assert.strictEqual(fs.readFileSync(path.join(dest, 'mods', 'a.jar'), 'utf8'), 'jar-a');
  assert.strictEqual(fs.readFileSync(path.join(dest, 'options.txt'), 'utf8'), 'fov:70');
  assert.ok(!fs.existsSync(path.join(dest, 'saves')));
});

test('worlds are included only when asked', async () => {
  const src = tmp('w');
  write(src, 'saves/World/level.dat', 'world');
  const zipFile = path.join(tmp('out'), 'w.zip');
  await archive.exportZip(src, manifest(['saves']), zipFile);
  const dest = tmp('wd');
  await archive.extractInto(zipFile, dest);
  assert.strictEqual(fs.readFileSync(path.join(dest, 'saves', 'World', 'level.dat'), 'utf8'), 'world');
});

test('a zip cannot write outside the profile or take unknown folders', async () => {
  const z = new AdmZip();
  z.addFile('mods/ok.jar', Buffer.from('ok'));
  z.addFile('../escape.txt', Buffer.from('bad'));
  z.addFile('mods/../../escape2.txt', Buffer.from('bad'));
  z.addFile('C:/Windows/evil.txt', Buffer.from('bad'));
  z.addFile('random/file.txt', Buffer.from('bad'));
  const root = tmp('slip');
  const zipFile = path.join(root, 'evil.zip');
  z.writeZip(zipFile);
  const dest = path.join(root, 'profile');
  fs.mkdirSync(dest);
  const r = await archive.extractInto(zipFile, dest);
  assert.strictEqual(r.files, 1);
  assert.strictEqual(r.skipped, 4);
  assert.ok(fs.existsSync(path.join(dest, 'mods', 'ok.jar')));
  assert.ok(!fs.existsSync(path.join(root, 'escape.txt')));
  assert.ok(!fs.existsSync(path.join(root, 'escape2.txt')));
});

test('zips are told apart by what is in them', () => {
  const make = (names, contents = {}) => {
    const z = new AdmZip();
    for (const n of names) z.addFile(n, Buffer.from(contents[n] ?? '{}'));
    const f = path.join(tmp('kind'), 'x.zip');
    z.writeZip(f);
    return f;
  };
  assert.strictEqual(archive.inspectZip(make(['modrinth.index.json'])).kind, 'modrinth');
  assert.strictEqual(archive.inspectZip(make(['manifest.json'], { 'manifest.json': JSON.stringify({ minecraft: { version: '1.20.1', modLoaders: [{ id: 'forge-47.2.0', primary: true }] }, files: [{}, {}] }) })).kind, 'curseforge');
  assert.strictEqual(archive.inspectZip(make(['mods/a.jar'])).kind, 'files');
  assert.strictEqual(archive.inspectZip(make(['readme.txt'])).kind, 'unknown');
  assert.strictEqual(archive.inspectZip(make(['rool-profile.json'])).kind, 'unknown'); // a manifest that is not valid
});

test('sizes of each part are reported', async () => {
  const src = tmp('sz');
  write(src, 'mods/a.jar', '12345');
  write(src, 'config/a.json', '12');
  const s = await archive.partSizes(src);
  assert.strictEqual(s.mods, 5);
  assert.strictEqual(s.config, 2);
  assert.strictEqual(s.saves, 0);
});

const zipOf = (entries) => {
  const z = new AdmZip();
  for (const [n, c] of Object.entries(entries)) z.addFile(n, Buffer.from(c));
  const f = path.join(tmp('an'), 'pack.zip');
  z.writeZip(f);
  return f;
};

test('a zip from Prism, with a wrapper folder, gives its name, versions and the folder with the game files', async () => {
  const f = zipOf({
    'My Pack/instance.cfg': ['name=My Pack', 'MaxMemAlloc=5000', ''].join('\n'),
    'My Pack/mmc-pack.json': JSON.stringify({ components: [{ uid: 'net.minecraft', version: '1.21.1' }, { uid: 'net.fabricmc.fabric-loader', version: '0.16.9' }] }),
    'My Pack/.minecraft/mods/a.jar': 'jar',
    'My Pack/.minecraft/options.txt': 'fov:70',
    'My Pack/.minecraft/logs/latest.log': 'log',
  });
  const i = archive.analyzeZip(f);
  assert.strictEqual(i.kind, 'files');
  assert.strictEqual(i.from, 'Prism / MultiMC');
  assert.deepStrictEqual([i.meta.name, i.meta.mc, i.meta.loader, i.meta.lv, i.meta.ramMb], ['My Pack', '1.21.1', 'fabric', '0.16.9', 5000]);
  assert.strictEqual(i.strip, 'My Pack/.minecraft/');
  const dest = tmp('pd');
  const r = await archive.extractInto(f, dest, i.strip);
  assert.strictEqual(r.files, 2);
  assert.strictEqual(fs.readFileSync(path.join(dest, 'mods', 'a.jar'), 'utf8'), 'jar');
  assert.ok(!fs.existsSync(path.join(dest, 'logs')));
});

test('a CurseForge pack zip takes its files from overrides and says how many mods it lists', async () => {
  const f = zipOf({
    'manifest.json': JSON.stringify({ name: 'CF Pack', overrides: 'overrides', minecraft: { version: '1.20.1', modLoaders: [{ id: 'forge-47.2.0', primary: true }] }, files: [{ projectID: 1, fileID: 2 }, { projectID: 3, fileID: 4 }] }),
    'overrides/config/x.toml': 'a=1',
    'overrides/mods/local.jar': 'jar',
  });
  const i = archive.analyzeZip(f);
  assert.strictEqual(i.kind, 'curseforge');
  assert.deepStrictEqual([i.meta.name, i.meta.mc, i.meta.loader, i.meta.lv, i.listedMods], ['CF Pack', '1.20.1', 'forge', '47.2.0', 2]);
  const dest = tmp('cd');
  const r = await archive.extractInto(f, dest, i.strip);
  assert.strictEqual(r.files, 2);
  assert.ok(fs.existsSync(path.join(dest, 'config', 'x.toml')));
});

test('a Vortex zip, and a plain zip of a game folder, are read too', () => {
  const v = archive.analyzeZip(zipOf({ 'instance.json': JSON.stringify({ Name: 'Survival', Version: '26.3', Loader: 'Fabric', LoaderVersion: '0.19.5' }), 'mods/a.jar': 'x' }));
  assert.deepStrictEqual([v.from, v.meta.name, v.meta.mc, v.meta.loader], ['Vortex', 'Survival', '26.3', 'fabric']);
  const plain = archive.analyzeZip(zipOf({ '1.21.4/mods/a.jar': 'x', '1.21.4/config/c.json': '{}' }));
  assert.strictEqual(plain.kind, 'files');
  assert.strictEqual(plain.strip, '1.21.4/');
  assert.strictEqual(plain.meta.mc, '1.21.4');
});
