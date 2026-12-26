// Wallpaper Engine videos in Steam's folders.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const os = require('os');
const path = require('path');
const { listWallpapers } = require('../dist/wallpapers.js');

const make = (lib, id, project, files = []) => {
  const d = path.join(lib, 'steamapps', 'workshop', 'content', '431960', id);
  fs.mkdirSync(d, { recursive: true });
  fs.writeFileSync(path.join(d, 'project.json'), typeof project === 'string' ? project : JSON.stringify(project));
  for (const f of files) fs.writeFileSync(path.join(d, f), 'x');
  return d;
};

test('video wallpapers from every Steam folder are listed once, everything else is left out', () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'rool-we-'));
  const steam = path.join(root, 'Steam'), other = path.join(root, 'Other');
  make(steam, '1', { type: 'Video', title: 'Zebra', file: 'a 月.mp4', preview: 'preview.gif' }, ['a 月.mp4', 'preview.gif']);
  make(other, '2', '\uFEFF' + JSON.stringify({ type: 'video', title: 'Apple', file: 'b.webm' }), ['b.webm']);
  make(other, '3', { type: 'scene', title: 'Scene', file: 'scene.json' }, ['scene.json']);
  make(other, '4', { type: 'video', title: 'Not downloaded', file: 'c.mp4' });
  make(other, '5', { type: 'video', title: 'Old format', file: 'd.wmv' }, ['d.wmv']);
  make(other, '6', '{broken');
  make(other, '7', { type: 'video', title: 'Outside', file: '../2/b.webm' });
  const vdf = [steam, other].map((p, i) => `"${i}" { "path" "${p.replace(/\\/g, '\\\\')}" }`).join('\n');
  fs.writeFileSync(path.join(steam, 'steamapps', 'libraryfolders.vdf'), vdf);
  const list = listWallpapers(steam);
  assert.deepStrictEqual(list.map((w) => [w.id, w.title, path.basename(w.file), path.basename(w.preview)]), [['2', 'Apple', 'b.webm', ''], ['1', 'Zebra', 'a 月.mp4', 'preview.gif']]);
  fs.rmSync(root, { recursive: true });
});

test('no Steam, no wallpapers', () => assert.deepStrictEqual(listWallpapers(path.join(os.tmpdir(), 'no-steam-here')), []));
