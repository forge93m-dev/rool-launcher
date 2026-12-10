// Resource packs and shaders: listing, choosing which one is used, removing.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const os = require('os');
const path = require('path');
const res = require('../dist/resources.js');

const dir = () => fs.mkdtempSync(path.join(os.tmpdir(), 'rool-res-'));

test('packs are listed: zip files and folders, nothing else', async () => {
  const d = dir();
  fs.mkdirSync(path.join(d, 'resourcepacks', 'Folder Pack'), { recursive: true });
  fs.writeFileSync(path.join(d, 'resourcepacks', 'A.zip'), 'x');
  fs.writeFileSync(path.join(d, 'resourcepacks', 'notes.txt'), 'x');
  fs.writeFileSync(path.join(d, 'resourcepacks', 'B.zip.part'), 'x');
  const list = await res.listPacks(d, 'resourcepack');
  assert.deepStrictEqual(list.map((p) => p.file), ['A.zip', 'Folder Pack']);
  assert.deepStrictEqual(await res.listPacks(d, 'shader'), []);
});

test('a resource pack is turned on and off in options.txt, keeping everything else', async () => {
  const d = dir();
  fs.writeFileSync(path.join(d, 'options.txt'), 'fov:0.5\nresourcePacks:["vanilla","file/Old.zip"]\nlang:en_us\n');
  await res.setResourcePack(d, 'New.zip', true);
  assert.deepStrictEqual(await res.activeResourcePacks(d), ['Old.zip', 'New.zip']);
  await res.setResourcePack(d, 'Old.zip', false);
  assert.deepStrictEqual(await res.activeResourcePacks(d), ['New.zip']);
  const text = fs.readFileSync(path.join(d, 'options.txt'), 'utf8');
  assert.ok(text.includes('fov:0.5') && text.includes('lang:en_us'));
  assert.ok(text.includes('"vanilla"'));
});

test('options.txt is created when there is none', async () => {
  const d = dir();
  await res.setResourcePack(d, 'First.zip', true);
  assert.deepStrictEqual(await res.activeResourcePacks(d), ['First.zip']);
});

test('the shader for Iris is chosen in iris.properties', async () => {
  const d = dir();
  fs.mkdirSync(path.join(d, 'config'));
  fs.writeFileSync(path.join(d, 'config', 'iris.properties'), 'colorSpace=SRGB\nshaderPack=Old.zip\nenableShaders=false\n');
  assert.strictEqual(await res.activeShader(d), null);
  await res.setShader(d, 'Complementary.zip');
  assert.strictEqual(await res.activeShader(d), 'Complementary.zip');
  assert.ok(fs.readFileSync(path.join(d, 'config', 'iris.properties'), 'utf8').includes('colorSpace=SRGB'));
  await res.setShader(d, null);
  assert.strictEqual(await res.activeShader(d), null);
});

test('removing a pack also takes it out of use, and paths cannot escape the folder', async () => {
  const d = dir();
  fs.mkdirSync(path.join(d, 'resourcepacks'));
  fs.writeFileSync(path.join(d, 'resourcepacks', 'A.zip'), 'x');
  fs.writeFileSync(path.join(d, 'secret.txt'), 'keep');
  await res.setResourcePack(d, 'A.zip', true);
  await res.removePack(d, 'resourcepack', '../secret.txt'); // only the file name is used
  assert.ok(fs.existsSync(path.join(d, 'secret.txt')));
  await res.removePack(d, 'resourcepack', 'A.zip');
  assert.deepStrictEqual(await res.listPacks(d, 'resourcepack'), []);
  assert.deepStrictEqual(await res.activeResourcePacks(d), []);
});

test('Iris is found by its jar name', async () => {
  const d = dir();
  assert.strictEqual(await res.hasIris(d), false);
  fs.mkdirSync(path.join(d, 'mods'));
  fs.writeFileSync(path.join(d, 'mods', 'iris-fabric-1.8.jar'), 'x');
  assert.strictEqual(await res.hasIris(d), true);
});
