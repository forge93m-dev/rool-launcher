// Reading profiles from other launchers and copying them.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const os = require('os');
const path = require('path');
const AdmZip = require('adm-zip');
const foreign = require('../dist/foreign.js');

const tmp = () => fs.mkdtempSync(path.join(os.tmpdir(), 'rool-foreign-'));
const write = (root, rel, text = 'x') => {
  fs.mkdirSync(path.dirname(path.join(root, rel)), { recursive: true });
  fs.writeFileSync(path.join(root, rel), text);
};

test('a Vortex instance is read from its instance.json', async () => {
  const d = tmp();
  write(d, 'instance.json', JSON.stringify({ Name: 'Survival', Version: '26.3', Loader: 'Fabric', LoaderVersion: '0.19.5', RamGbOverride: 6 }));
  write(d, 'mods/a.jar');
  write(d, 'saves/World/level.dat');
  const f = await foreign.readInstance(d);
  assert.strictEqual(f.launcher, 'Vortex');
  assert.strictEqual(f.name, 'Survival');
  assert.strictEqual(f.mc, '26.3');
  assert.strictEqual(f.loader, 'fabric');
  assert.strictEqual(f.lv, '0.19.5');
  assert.strictEqual(f.ramMb, 6144);
});

test('a Prism instance keeps its game files in .minecraft and its versions in mmc-pack.json', async () => {
  const d = tmp();
  write(d, 'instance.cfg', 'name=My Prism Pack\nMaxMemAlloc=3000\n');
  write(d, 'mmc-pack.json', JSON.stringify({ components: [{ uid: 'net.minecraft', version: '1.21.1' }, { uid: 'net.fabricmc.fabric-loader', version: '0.16.9' }] }));
  write(d, '.minecraft/mods/a.jar');
  const f = await foreign.readInstance(d);
  assert.strictEqual(f.launcher, 'Prism / MultiMC');
  assert.strictEqual(f.name, 'My Prism Pack');
  assert.strictEqual(f.mc, '1.21.1');
  assert.strictEqual(f.loader, 'fabric');
  assert.ok(f.game.endsWith('.minecraft'));
  assert.strictEqual(f.ramMb, 3000);
});

test('a CurseForge instance is read from minecraftinstance.json', async () => {
  const d = tmp();
  write(d, 'minecraftinstance.json', JSON.stringify({ name: 'CF Pack', gameVersion: '1.20.1', baseModLoader: { name: 'forge-47.2.0' } }));
  write(d, 'mods/a.jar');
  const f = await foreign.readInstance(d);
  assert.strictEqual(f.launcher, 'CurseForge');
  assert.strictEqual(f.mc, '1.20.1');
  assert.strictEqual(f.loader, 'forge');
});

test('a plain folder: the version comes from its name and the loader from the mods', async () => {
  const root = tmp();
  const d = path.join(root, '1.21.4');
  const z = new AdmZip();
  z.addFile('fabric.mod.json', Buffer.from('{}'));
  fs.mkdirSync(path.join(d, 'mods'), { recursive: true });
  z.writeZip(path.join(d, 'mods', 'm.jar'));
  const f = await foreign.readInstance(d);
  assert.strictEqual(f.launcher, 'Folder');
  assert.strictEqual(f.mc, '1.21.4');
  assert.strictEqual(f.loader, 'fabric');
});

test('a folder with several instances lists each once; one instance folder is one instance', async () => {
  const root = tmp();
  for (const n of ['A', 'B']) write(root, `instances/${n}/instance.json`, JSON.stringify({ Name: n, Version: '26.3', Loader: 'Fabric' }));
  write(root, 'instances/A/mods/x.jar');
  write(root, 'instances/B/mods/y.jar');
  write(root, 'cache/junk.txt');
  const all = await foreign.findInstances(root);
  assert.deepStrictEqual(all.map((x) => x.name).sort(), ['A', 'B']);
  const one = await foreign.findInstances(path.join(root, 'instances', 'A'));
  assert.strictEqual(one.length, 1);
});

test('a folder that is not an instance gives nothing', async () => {
  const d = tmp();
  write(d, 'readme.txt');
  assert.deepStrictEqual(await foreign.findInstances(d), []);
});

test('copying brings the chosen parts and leaves the original alone', async () => {
  const src = tmp();
  write(src, 'mods/a.jar', 'jar');
  write(src, 'mods/b.jar.part', 'half');
  write(src, 'config/c.json', '{}');
  write(src, 'saves/W/level.dat', 'world');
  const dest = path.join(tmp(), 'new');
  const steps = [];
  await foreign.copyInstance(src, dest, ['mods', 'saves'], (part) => steps.push(part));
  assert.deepStrictEqual(steps, ['mods', 'saves']);
  assert.strictEqual(fs.readFileSync(path.join(dest, 'mods', 'a.jar'), 'utf8'), 'jar');
  assert.ok(!fs.existsSync(path.join(dest, 'mods', 'b.jar.part')));
  assert.ok(!fs.existsSync(path.join(dest, 'config')));
  assert.strictEqual(fs.readFileSync(path.join(dest, 'saves', 'W', 'level.dat'), 'utf8'), 'world');
  assert.ok(fs.existsSync(path.join(src, 'mods', 'a.jar')));
});
