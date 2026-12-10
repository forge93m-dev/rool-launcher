// Models made in Blockbench: reading .bbmodel files for the cosmetics server.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const os = require('os');
const path = require('path');
const { scan, parseBbmodel } = require('../server/models.js');

const fixtures = path.join(__dirname, 'fixtures');
const read = (f) => fs.readFileSync(path.join(fixtures, f), 'utf8');

test('a hat is read with its cubes, faces and texture', () => {
  const m = parseBbmodel(read('hat-myhat.bbmodel'), 'head');
  assert.strictEqual(m.attach, 'head');
  assert.ok(m.cubes.length >= 2);
  assert.ok(m.png.length > 30);
  assert.ok(m.cubes.every((c) => c.part === 'head'));
});

test('cubes follow the body part of the group they sit in', () => {
  const m = parseBbmodel(read('extra-demo.bbmodel'), 'body');
  assert.deepStrictEqual(m.cubes.map((c) => c.part), ['right_arm', 'left_leg', 'body', 'head']);
});

test('hidden or not exported cubes are skipped', () => {
  const j = JSON.parse(read('extra-demo.bbmodel'));
  j.elements[0].visibility = false;
  j.elements[1].export = false;
  assert.strictEqual(parseBbmodel(JSON.stringify(j), 'body').cubes.length, 2);
});

test('files are found by their prefix and get the right slot and id', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'rool-models-'));
  fs.copyFileSync(path.join(fixtures, 'hat-myhat.bbmodel'), path.join(dir, 'hat-ears.bbmodel'));
  fs.copyFileSync(path.join(fixtures, 'extra-demo.bbmodel'), path.join(dir, 'extra-demo.bbmodel'));
  fs.writeFileSync(path.join(dir, 'wrongname.bbmodel'), '{}');
  const { items, problems } = scan(dir);
  const byId = Object.fromEntries(items.map((i) => [i.id, i]));
  assert.strictEqual(byId['m-ears'].type, 'hat');
  assert.strictEqual(byId['x-demo'].type, 'extra');
  assert.strictEqual(problems.length, 1);
});

test('a rotated group turns the cubes in it around the group pivot', () => {
  const j = JSON.parse(read('extra-demo.bbmodel'));
  const cube = j.elements[3];
  cube.from = [-1, 1, -1];
  cube.to = [1, 5, 1];
  cube.origin = [0, 1, 0];
  j.groups = [{ uuid: 'g1', name: 'head', origin: [0, 0, 0], rotation: [0, 0, 90] }];
  j.outliner = [{ uuid: 'g1', children: [cube.uuid] }];
  j.elements = [cube];
  const [c] = parseBbmodel(JSON.stringify(j), 'head').cubes;
  // turned a quarter turn about z: the cube that stood on the pivot now lies along x
  assert.ok(Math.abs(c.rotation[2] - 90) < 0.01);
  assert.ok(Math.abs(c.origin[0] + 1) < 0.01 && Math.abs(c.origin[1]) < 0.01);
});

test('groups named bob or spin mark their cubes as moving', () => {
  const j = JSON.parse(read('extra-demo.bbmodel'));
  const [a, b] = j.elements;
  j.elements = [a, b];
  j.outliner = [{ name: 'bob_spin', children: [a.uuid] }, b.uuid];
  const [x, y] = parseBbmodel(JSON.stringify(j), 'head').cubes;
  assert.deepStrictEqual(x.anim, ['bob', 'spin']);
  assert.strictEqual(y.anim, undefined);
});
