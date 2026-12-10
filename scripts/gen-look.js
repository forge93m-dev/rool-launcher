// Writes the Rool Look post-effect files (one per preset and strength) into the client's resources.
//   node scripts/gen-look.js
const fs = require('fs');
const path = require('path');

const out = path.join(__dirname, '..', 'client', 'rool-client', 'src', 'client', 'resources', 'assets', 'roolclient', 'post_effect');
fs.mkdirSync(out, { recursive: true });

// saturation, contrast, brightness, vignette, tint r g b, sharpen
const NEUTRAL = [1, 1, 0, 0, 1, 1, 1, 0];
const PRESETS = {
  vivid: [1.35, 1.10, 0.0, 0.10, 1.00, 1.00, 1.00, 0.35],
  cinematic: [0.90, 1.18, -0.02, 0.35, 1.02, 0.98, 0.94, 0.15],
  warm: [1.12, 1.06, 0.01, 0.15, 1.08, 1.00, 0.90, 0.10],
  cool: [1.08, 1.06, 0.0, 0.15, 0.92, 0.99, 1.08, 0.10],
  soft: [0.95, 0.92, 0.03, 0.20, 1.02, 1.00, 1.03, 0.0],
};
const STRENGTHS = { 1: 0.5, 2: 1.0, 3: 1.5 };

const GLOW = { vivid: 0.30, cinematic: 0.28, warm: 0.25, cool: 0.18, soft: 0.50 };
const pass = (frag, inputs, output, uniforms) => ({ vertex_shader: 'minecraft:core/screenquad', fragment_shader: frag, inputs, output, ...(uniforms ? { uniforms } : {}) });
const blur = (dir, input, output) => pass('minecraft:post/box_blur', [{ sampler_name: 'In', target: input, bilinear: true }], output, { BlurConfig: [{ name: 'BlurDir', type: 'vec2', value: dir }, { name: 'Radius', type: 'float', value: 14.0 }] });

for (const [name, p] of Object.entries(PRESETS)) {
  for (const [level, k] of Object.entries(STRENGTHS)) {
    const v = p.map((x, i) => +(NEUTRAL[i] + (x - NEUTRAL[i]) * k).toFixed(4));
    for (const glow of [false, true]) {
      const amount = glow ? +(GLOW[name] * k).toFixed(3) : 0;
      const look = pass('roolclient:post/look', [{ sampler_name: 'In', target: 'minecraft:main' }, { sampler_name: 'Bloom', target: glow ? 'glow' : 'minecraft:main', bilinear: true }], 'swap', {
        LookConfig: [
          { name: 'Grade', type: 'vec4', value: [v[0], v[1], v[2], Math.max(0, v[3])] },
          { name: 'Tint', type: 'vec4', value: [v[4], v[5], v[6], Math.max(0, v[7])] },
          { name: 'Glow', type: 'vec4', value: [amount, 0, 0, 0] },
        ],
      });
      const blit = pass('minecraft:post/blit', [{ sampler_name: 'In', target: 'swap' }], 'minecraft:main', { BlitConfig: [{ name: 'ColorModulate', type: 'vec4', value: [1, 1, 1, 1] }] });
      const passes = glow
        ? [pass('roolclient:post/bright', [{ sampler_name: 'In', target: 'minecraft:main' }], 'glow'), blur([1, 0], 'glow', 'glow2'), blur([0, 1], 'glow2', 'glow'), look, blit]
        : [look, blit];
      const json = { targets: glow ? { swap: {}, glow: {}, glow2: {} } : { swap: {} }, passes };
      fs.writeFileSync(path.join(out, `look_${name}_${level}${glow ? 'g' : ''}.json`), JSON.stringify(json, null, 2) + '\n');
    }
  }
}
console.log('wrote', Object.keys(PRESETS).length * Object.keys(STRENGTHS).length * 2, 'files');
