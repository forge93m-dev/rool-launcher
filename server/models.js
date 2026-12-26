// Reads cosmetic models made in Blockbench. Drop a .bbmodel file into data/models and it appears in the catalogue:
//   hat-<name>.bbmodel    a hat, attached to the head (the origin is the neck, the head's top is y = 8)
//   back-<name>.bbmodel   a back item such as wings or a backpack (the origin is the neck; the back of the torso is the plane z=2)
//   A group named flap beats like a wing, and a group named flaptip inside it bends after it; the hinge of each is the
//   pivot of the group's first cube.
//   A group named bob (floats up and down) or spin (turns slowly) moves the cubes in it; "bob_spin" does both. A group
//   bob2 floats opposite to bob, buzz trembles, rain1..rain3 fall one after another, hop jumps and squashes,
//   flutterp/flutterm are a pet's wings on the +x/-x side (hinged at their pivot). A group
//   named glow makes the whole model shine (fullbright), also in the dark: "bob_glow" floats and glows.
//   For animals: breathe swells gently, look turns a head now and then (ear and blink groups inside it twitch and
//   close), tail1..tail4 sway one after another. The hinge of each is the pivot of the group's first cube.
//   face-<name>.bbmodel   a mask or a beard, attached to the head like a hat
//   body-, hands-, feet-<name>.bbmodel  clothes; like extra, each cube in a group named after the part it follows. What is
//                         below the elbow (y = -6) or the knee (y = -18) bends with it in emotes, so cut long boxes there
//   sets.json             whole outfits: {"Samurai": ["hat-samurai-helmet", "face-menpo", ...]}
//   extra-<name>.bbmodel  anything on the body: put each cube in a group named after the part it follows (head, body,
//                         left_arm, right_arm, left_leg, right_leg); a cube outside every group follows the body
// The model must be a Blockbench "Generic Model" with cubes only and one embedded texture.
const fs = require('fs');
const path = require('path');

const FACES = ['north', 'east', 'south', 'west', 'up', 'down'];
const MAX_CUBES = 64;
const MAX_TEXTURE = 128;
const MAX_COORD = 64;
// the joints of the shoulder pets (dragon, owl, parrot: dhead, ohead, phead, ...), moved by DragonPet, OwlPet and ParrotPet
const PET = /^[dop](body|head|jaw|crest|legs|hind|front|smoke|(lid|ear|tuft|wing|tip|leg)[pm]|tail[1-4]|fire[1-6])$/;
const PARTS = ['head', 'body', 'left_arm', 'right_arm', 'left_leg', 'right_leg'];

/**
 * For every cube (by uuid): the body part it follows, from the groups it sits in, and the groups' own turns
 * (outermost first). Group details (origin, rotation, and often the name) are in j.groups, keyed by uuid.
 */
function groupInfo(j) {
  const byUuid = new Map((j.groups || []).filter((g) => g && g.uuid).map((g) => [g.uuid, g]));
  const found = new Map();
  const walk = (nodes, part, chain, anim) => {
    for (const node of nodes || []) {
      if (typeof node === 'string') {
        found.set(node, { part, chain, anim });
      } else if (node && typeof node === 'object') {
        const g = { ...(byUuid.get(node.uuid) || {}), ...node };
        const own = String(g.name || '').toLowerCase().trim().replace(/[ -]+/g, '_');
        const turn = Array.isArray(g.rotation) && g.rotation.some((d) => d) ? [{ origin: g.origin || [0, 0, 0], rotation: g.rotation }] : [];
        const words = own.split('_');
        const moves = ['bob', 'spin', 'glow', 'flap', 'flaptip', 'breathe', 'look', 'ear', 'blink', 'paw', 'haunch', 'tail1', 'tail2', 'tail3', 'tail4', 'bob2', 'buzz', 'hop', 'flutterp', 'flutterm', 'rain1', 'rain2', 'rain3'].concat(words.filter((w) => PET.test(w))).filter((w) => words.includes(w));
        walk(node.children, PARTS.includes(own) ? own : part, chain.concat(turn), [...new Set([...anim, ...moves])]);
      }
    }
  };
  walk(j.outliner, null, [], []);
  return found;
}

/* A turn is Rz * Ry * Rx (Blockbench's order), angles in degrees. */
const rad = (d) => (d * Math.PI) / 180;
function matrix([x, y, z]) {
  const [sx, cx, sy, cy, sz, cz] = [Math.sin(rad(x)), Math.cos(rad(x)), Math.sin(rad(y)), Math.cos(rad(y)), Math.sin(rad(z)), Math.cos(rad(z))];
  return [
    [cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx],
    [sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx],
    [-sy, cy * sx, cy * cx],
  ];
}
const mul = (A, B) => A.map((r, i) => B[0].map((_, j) => r[0] * B[0][j] + r[1] * B[1][j] + r[2] * B[2][j]));
const apply = (M, v) => M.map((r) => r[0] * v[0] + r[1] * v[1] + r[2] * v[2]);
function euler(R) {
  const y = Math.asin(Math.max(-1, Math.min(1, -R[2][0])));
  const x = Math.atan2(R[2][1], R[2][2]);
  const z = Math.atan2(R[1][0], R[0][0]);
  return [x, y, z].map((r) => Math.round(((r * 180) / Math.PI) * 10000) / 10000);
}

/** Folds the turns of the groups a cube sits in into the cube itself (its pivot moves with the group). */
function applyGroups(cube, chain) {
  let { from, to, origin } = cube;
  let R = matrix(cube.rotation || [0, 0, 0]);
  let turned = !!cube.rotation;
  for (let i = chain.length - 1; i >= 0; i--) {
    const og = chain[i].origin;
    const Rg = matrix(chain[i].rotation);
    const moved = apply(Rg, [origin[0] - og[0], origin[1] - og[1], origin[2] - og[2]]);
    const next = [og[0] + moved[0], og[1] + moved[1], og[2] + moved[2]];
    const shift = [next[0] - origin[0], next[1] - origin[1], next[2] - origin[2]];
    from = from.map((v, k) => v + shift[k]);
    to = to.map((v, k) => v + shift[k]);
    origin = next;
    R = mul(Rg, R);
    turned = true;
  }
  const r4 = (v) => v.map((n) => Math.round(n * 10000) / 10000);
  return { ...cube, from: r4(from), to: r4(to), origin: r4(origin), rotation: turned ? euler(R) : null };
}

function num(n) {
  if (typeof n !== 'number' || !Number.isFinite(n)) throw new Error('A number was expected');
  return Math.round(n * 10000) / 10000;
}
const vec = (v) => {
  if (!Array.isArray(v) || v.length !== 3) throw new Error('A position needs three numbers');
  return v.map(num);
};

/** Turns a .bbmodel file's text into {attach, width, height, cubes, png}. Throws a readable message when it cannot be used. */
function parseBbmodel(text, attach) {
  const j = JSON.parse(text);
  const tex = (j.textures || [])[0];
  if (!tex || typeof tex.source !== 'string' || !tex.source.startsWith('data:image/png;base64,')) throw new Error('The texture must be saved inside the model (add it in Blockbench and save)');
  const png = Buffer.from(tex.source.slice('data:image/png;base64,'.length), 'base64');
  if (png.length < 33 || png.readUInt32BE(12) !== 0x49484452) throw new Error('The texture is not a PNG');
  const imgW = png.readUInt32BE(16);
  const imgH = png.readUInt32BE(20);
  if (imgW > MAX_TEXTURE || imgH > MAX_TEXTURE) throw new Error(`The texture is larger than ${MAX_TEXTURE}x${MAX_TEXTURE}`);
  const width = (j.resolution && j.resolution.width) || tex.uv_width || imgW;
  const height = (j.resolution && j.resolution.height) || tex.uv_height || imgH;
  // a cube that is hidden (eye icon) or switched off for export is a helper, for example a head to model around
  const elements = (j.elements || []).filter((e) => e.export !== false && e.visibility !== false);
  if (!elements.length) throw new Error('The model has no cubes');
  if (elements.length > MAX_CUBES) throw new Error(`The model has more than ${MAX_CUBES} cubes`);
  const groups = groupInfo(j);
  const cubes = elements.map((e) => {
    if ((e.type || 'cube') !== 'cube') throw new Error('Only cubes can be used, not meshes');
    const from = vec(e.from);
    const to = vec(e.to);
    for (const n of [...from, ...to]) if (Math.abs(n) > MAX_COORD) throw new Error(`A cube reaches further than ${MAX_COORD} pixels from the origin`);
    const origin = e.origin ? vec(e.origin) : [0, 0, 0];
    const rotation = e.rotation ? vec(e.rotation) : null;
    const faces = {};
    if (e.box_uv) {
      // Box UV: the six faces follow Minecraft's layout from uv_offset
      const [u, v] = e.uv_offset || [0, 0];
      const dx = Math.max(0, to[0] - from[0]);
      const dy = Math.max(0, to[1] - from[1]);
      const dz = Math.max(0, to[2] - from[2]);
      faces.north = [u + dz, v + dz, u + dz + dx, v + dz + dy];
      faces.east = [u + dz + dx, v + dz, u + 2 * dz + dx, v + dz + dy];
      faces.south = [u + 2 * dz + dx, v + dz, u + 2 * dz + 2 * dx, v + dz + dy];
      faces.west = [u, v + dz, u + dz, v + dz + dy];
      faces.up = [u + dz, v, u + dz + dx, v + dz];
      faces.down = [u + dz + dx, v, u + dz + 2 * dx, v + dz];
    } else {
      for (const f of FACES) {
        const face = e.faces && e.faces[f];
        if (face && Array.isArray(face.uv) && face.uv.length === 4 && face.texture !== null) faces[f] = face.uv.map(num);
      }
    }
    const info = groups.get(e.uuid) || { part: null, chain: [], anim: [] };
    const cube = applyGroups({ from, to, origin, rotation, faces }, info.chain);
    for (const n of [...cube.from, ...cube.to]) if (Math.abs(n) > MAX_COORD) throw new Error(`A cube reaches further than ${MAX_COORD} pixels from the origin`);
    return { ...cube, part: info.part || (attach === 'head' ? 'head' : 'body'), ...(info.anim.length ? { anim: info.anim } : {}) };
  });
  return { attach, width, height, cubes, png };
}

/** What a file name starts with: the id's prefix, the slot and what the model hangs on. */
const KINDS = {
  hat: ['m-', 'hat', 'head'],
  face: ['f-', 'face', 'head'],
  back: ['w-', 'wings', 'back'],
  body: ['b-', 'body', 'body'],
  hands: ['h-', 'hands', 'body'],
  feet: ['s-', 'feet', 'body'],
  extra: ['x-', 'extra', 'body'],
};

/** Scans the models folder. Returns [{id, name, type, set, model, png}]; files that cannot be used are listed in `problems`. */
function scan(dir) {
  const items = [];
  const problems = [];
  let files = [];
  try {
    files = fs.readdirSync(dir).filter((f) => f.toLowerCase().endsWith('.bbmodel'));
  } catch {
    return { items, problems };
  }
  const setOf = new Map();
  try {
    const file = path.join(dir, 'sets.json');
    if (fs.existsSync(file)) for (const [name, list] of Object.entries(JSON.parse(fs.readFileSync(file, 'utf8')))) for (const f of list) setOf.set(f, name);
  } catch (e) {
    problems.push(`sets.json: ${e.message}`);
  }
  for (const file of files) {
    const m = /^(hat|face|back|body|hands|feet|extra)-([a-z0-9_-]{1,24})\.bbmodel$/i.exec(file);
    if (!m) {
      problems.push(`${file}: the name must start with ${Object.keys(KINDS).map((k) => k + '-').join(', ')} and end with .bbmodel`);
      continue;
    }
    const [prefix, type, attach] = KINDS[m[1].toLowerCase()];
    const id = prefix + m[2].toLowerCase();
    try {
      const model = parseBbmodel(fs.readFileSync(path.join(dir, file), 'utf8'), attach);
      const png = model.png;
      delete model.png;
      const name = m[2].replace(/[-_]+/g, ' ').replace(/^./, (c) => c.toUpperCase());
      const set = setOf.get(file.slice(0, -'.bbmodel'.length).toLowerCase());
      items.push({ id, name, type, ...(set ? { set } : {}), model, png });
    } catch (e) {
      problems.push(`${file}: ${e.message}`);
    }
  }
  return { items, problems };
}

module.exports = { scan, parseBbmodel };
