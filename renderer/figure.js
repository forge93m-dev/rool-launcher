/* The character on the home page: the player's own skin, wearing what is worn in the game, moved by the game's own emotes.
   Everything is in the game's model space (pixels, y down, the player looks towards -z) and turned round when drawn. */
const Figure = (() => {

/* ------------------------------------------------------------------ maths */
const clamp = (x, a = 0, b = 1) => Math.max(a, Math.min(b, x));
const smooth = (x) => { const c = clamp(x); return c * c * (3 - 2 * c); };
const lerp = (a, b, k) => a + (b - a) * k;
const qmul = (a, b) => [
  a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1], a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
  a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3], a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]];
const qaxis = (x, y, z, a) => { const s = Math.sin(a / 2); return [x * s, y * s, z * s, Math.cos(a / 2)]; };
/** The game's turn of a part: around x, then y, then z. */
const qeuler = (x, y, z) => qmul(qaxis(0, 0, 1, z), qmul(qaxis(0, 1, 0, y), qaxis(1, 0, 0, x)));
const qnorm = (q) => { const l = Math.hypot(...q) || 1; return q.map((v) => v / l); };
function qmix(a, b, k) {
  const s = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3] < 0 ? -1 : 1;
  return qnorm([0, 1, 2, 3].map((i) => a[i] + (b[i] * s - a[i]) * k));
}
function qrot(q, v) {
  const [x, y, z, w] = q;
  const tx = 2 * (y * v[2] - z * v[1]), ty = 2 * (z * v[0] - x * v[2]), tz = 2 * (x * v[1] - y * v[0]);
  return [v[0] + w * tx + y * tz - z * ty, v[1] + w * ty + z * tx - x * tz, v[2] + w * tz + x * ty - y * tx];
}
const add = (a, b) => [a[0] + b[0], a[1] + b[1], a[2] + b[2]];
const sub = (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
const mul = (a, k) => [a[0] * k, a[1] * k, a[2] * k];
const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
const unit = (a) => mul(a, 1 / (Math.hypot(...a) || 1));
/** The shortest turn from one direction to another. */
function qbetween(a, b) {
  const d = dot(a, b);
  if (d < -0.9999) return qaxis(...unit(Math.abs(a[0]) < 0.9 ? cross(a, [1, 0, 0]) : cross(a, [0, 1, 0])), Math.PI);
  return qnorm([...cross(a, b), 1 + d]);
}

/* A place is {m: 3x3 rows, t: position}. */
const HERE = { m: [1, 0, 0, 0, 1, 0, 0, 0, 1], t: [0, 0, 0] };
const at = (p, v) => {
  const m = p.m;
  return [m[0] * v[0] + m[1] * v[1] + m[2] * v[2] + p.t[0], m[3] * v[0] + m[4] * v[1] + m[5] * v[2] + p.t[1], m[6] * v[0] + m[7] * v[1] + m[8] * v[2] + p.t[2]];
};
function inside(p, pos, q, s) {
  const [x, y, z, w] = q;
  const r = [
    1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w),
    2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w),
    2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)];
  const m = new Array(9);
  for (let i = 0; i < 3; i++) for (let j = 0; j < 3; j++) m[i * 3 + j] = (p.m[i * 3] * r[j] + p.m[i * 3 + 1] * r[3 + j] + p.m[i * 3 + 2] * r[6 + j]) * s[j];
  return { m, t: at(p, pos) };
}

/* ------------------------------------------------------------- model parts */
/** Like the game's ModelPart: a place, a turn, a stretch, faces and children. */
class Part {
  constructor(x = 0, y = 0, z = 0, xRot = 0, yRot = 0, zRot = 0) {
    Object.assign(this, { x, y, z, xRot, yRot, zRot, xScale: 1, yScale: 1, zScale: 1, visible: true, q: null, faces: [], kids: [] });
    this.first = { x, y, z };
  }
  child(p) { this.kids.push(p); return p; }
  /** Puts it where a bone is: x y z and a quaternion. */
  put(b) { this.x = b[0]; this.y = b[1]; this.z = b[2]; this.q = [b[3], b[4], b[5], b[6]]; }
  draw(place, out) {
    if (!this.visible) return;
    const p = inside(place, [this.x, this.y, this.z], this.q || qeuler(this.xRot, this.yRot, this.zRot), [this.xScale, this.yScale, this.zScale]);
    for (const f of this.faces) out.face(f.at.map((v) => at(p, v)), f.uv);
    for (const k of this.kids) k.draw(p, out);
  }
}
/** Parts that turn around a point other than the origin; `pivot` is what turns. */
function hinged(point, parts) {
  const pivot = new Part(...point);
  const back = pivot.child(new Part(-point[0], -point[1], -point[2]));
  back.kids.push(...parts);
  return pivot;
}

/** The six faces of a box in the game's skin layout; corners go top left, bottom left, bottom right, top right. */
function boxFaces(lo, hi, u, v, w, h, d, tw, th) {
  const [x0, y0, z0] = lo, [x1, y1, z1] = hi;
  const f = (a, b, c, e, pu, pv, pw, ph) => ({ at: [a, b, c, e], uv: [pu / tw, pv / th, (pu + pw) / tw, (pv + ph) / th] });
  return [
    f([x0, y0, z0], [x0, y1, z0], [x1, y1, z0], [x1, y0, z0], u + d, v + d, w, h),
    f([x1, y0, z1], [x1, y1, z1], [x0, y1, z1], [x0, y0, z1], u + 2 * d + w, v + d, w, h),
    f([x0, y0, z1], [x0, y1, z1], [x0, y1, z0], [x0, y0, z0], u, v + d, d, h),
    f([x1, y0, z0], [x1, y1, z0], [x1, y1, z1], [x1, y0, z1], u + d + w, v + d, d, h),
    f([x0, y0, z1], [x0, y0, z0], [x1, y0, z0], [x1, y0, z1], u + d, v, w, d),
    f([x0, y1, z0], [x0, y1, z1], [x1, y1, z1], [x1, y1, z0], u + d + w, v, w, d)];
}

/** A cube of a Blockbench model (y up there, x the other way). */
function cubePart(c, tw, th) {
  const o = c.origin, r = c.rotation || [0, 0, 0], rad = Math.PI / 180;
  const part = new Part(-o[0], -o[1], o[2], -r[0] * rad, -r[1] * rad, r[2] * rad);
  let x0 = o[0] - c.to[0], x1 = o[0] - c.from[0], y0 = o[1] - c.to[1], y1 = o[1] - c.from[1], z0 = c.from[2] - o[2], z1 = c.to[2] - o[2];
  // the two sides of something flat, like the skin of a wing, are kept a hair apart, or they flicker through each other
  if (x1 - x0 < 0.02) { x0 -= 0.01; x1 += 0.01; }
  if (y1 - y0 < 0.02) { y0 -= 0.01; y1 += 0.01; }
  if (z1 - z0 < 0.02) { z0 -= 0.01; z1 += 0.01; }
  const corners = {
    north: [[x0, y0, z0], [x0, y1, z0], [x1, y1, z0], [x1, y0, z0]],
    south: [[x1, y0, z1], [x1, y1, z1], [x0, y1, z1], [x0, y0, z1]],
    east: [[x0, y0, z1], [x0, y1, z1], [x0, y1, z0], [x0, y0, z0]],
    west: [[x1, y0, z0], [x1, y1, z0], [x1, y1, z1], [x1, y0, z1]],
    up: [[x0, y0, z1], [x0, y0, z0], [x1, y0, z0], [x1, y0, z1]],
    down: [[x0, y1, z0], [x0, y1, z1], [x1, y1, z1], [x1, y1, z0]],
  };
  for (const [name, spots] of Object.entries(corners)) {
    const uv = c.faces[name];
    if (!uv || uv[0] === uv[2] || uv[1] === uv[3]) continue;
    part.faces.push({ at: spots, uv: [uv[0] / tw, Math.min(uv[1], uv[3]) / th, uv[2] / tw, Math.max(uv[1], uv[3]) / th] });
  }
  return part;
}

/* ------------------------------------------------------------ shoulder pets */
/* Pet and its three acts are the game's Pet.java, OwlPet.java, ParrotPet.java and DragonPet.java, line by line. */
const BONE = /^[dop](body|head|jaw|crest|legs|hind|front|smoke|(lid|ear|tuft|wing|tip|leg)[pm]|tail[1-4]|fire[1-6])$/;
const boneOf = (c) => (c.anim || []).find((w) => BONE.test(w)) || null;
class Pet {
  static feel = null;
  static inPlace = false;
  static headTurn = 0;
  static armSwing = 0;
  constructor(cubes, tw, th) {
    this.pivots = {}; this.hinges = {}; this.rise = 0; this.turned = 0;
    const own = {};
    for (const c of cubes) {
      const b = boneOf(c);
      if (!this.hinges[b]) this.hinges[b] = [-c.origin[0], -c.origin[1], c.origin[2]];
      (own[b] ||= []).push(cubePart(c, tw, th));
    }
    const carried = (by) => Object.keys(own).filter((b) => this.carrier(b) === by).map((b) => {
      const p = hinged(this.hinges[b], [...own[b], ...carried(b)]);
      p.flame = b.startsWith('dfire');
      return (this.pivots[b] = p);
    });
    this.whole = new Part();
    this.whole.kids.push(...carried(''));
    this.shoulder = new Part();
    this.shoulder.child(this.whole);
  }
  static read = (p) => [p.x, p.y, p.z, p.xRot, p.yRot, p.zRot, p.xScale, p.yScale, p.zScale];
  animate(t) {
    if (!Pet.feel) { this.pose(this.whole, t); return; }
    const feel = Pet.feel, parts = [...Object.values(this.pivots), this.whole, this.shoulder];
    this.pose(this.whole, t);
    const before = parts.map(Pet.read);
    this.pose(this.whole, this.quiet());
    parts.forEach((p, i) => {
      const a = before[i];
      const b = Pet.read(p).map((v, k) => {
        let d = v - a[k];
        if (k > 2 && k < 6) d -= 2 * Math.PI * Math.round(d / (2 * Math.PI));
        return a[k] + d * feel[0];
      });
      [p.x, p.y, p.z, p.xRot, p.yRot, p.zRot, p.xScale, p.yScale, p.zScale] = b;
      p.visible = b[6] > 0.01 && b[7] > 0.01;
    });
    this.enjoy(feel[1], feel[2], t);
    if (feel.length > 8) this.act(feel[6], feel[7], feel[8], t);
    if (feel[3] > 0.01) this.flutter(feel[3], feel[3] * smooth(2 * feel[5]), Math.sin(t * 34));
    this.more('ptail1', 0.85 * feel[5], 0, 0);
    this.more('dtail1', (0.75 + 0.9 * Math.max(0, feel[4])) * feel[5], 0, 0);
    this.more('dtail2', 0.3 * feel[5], 0, 0);
    this.whole.yScale *= 1 - feel[4];
    this.whole.xScale *= 1 + 0.5 * feel[4];
    this.whole.zScale *= 1 + 0.5 * feel[4];
  }
  turn(b, x, y, z) { const p = this.pivots[b]; if (p) { p.xRot = x; p.yRot = y; p.zRot = z; } }
  more(b, x, y, z) { const p = this.pivots[b]; if (p) { p.xRot += x; p.yRot += y; p.zRot += z; } }
  place(b, x, y, z) { const p = this.pivots[b], h = this.hinges[b]; if (p) { p.x = h[0] + x; p.y = h[1] + y; p.z = h[2] + z; } }
  size(b, x, y, z) { const p = this.pivots[b]; if (p) { p.xScale = x; p.yScale = y; p.zScale = z; p.visible = x > 0.01 && y > 0.01; } }
  swell(b, x, y, z) { const p = this.pivots[b]; if (p) this.size(b, p.xScale * x, p.yScale * y, p.zScale * z); }
  shut(b, much) { const p = this.pivots[b]; this.size(b, 1, Math.max(much, p ? p.yScale : 0), 1); }
  perch(whole, centre, half, turning, riding) {
    const yaw = clamp(Pet.headTurn, -0.9, 0.9) * turning;
    this.turned = Math.abs(Math.sin(yaw));
    const scale = 1 - 0.2 * this.turned, out = centre + 0.7 * this.turned;
    const need = Math.min(4.5 + half * scale, centre) - out * Math.cos(yaw);
    const along = this.turned < 0.01 ? 0 : clamp(need / this.turned, 0, 1.4) * Math.sign(yaw);
    whole.yRot = yaw;
    whole.xScale = whole.yScale = whole.zScale = scale;
    whole.x = centre * scale * Math.cos(yaw) - out;
    whole.y = 0;
    whole.z = along - centre * scale * Math.sin(yaw);
    const tip = clamp(0.7 * Pet.armSwing, -0.5, 0.5) * riding * (1 - smooth(this.turned / 0.6));
    this.shoulder.xRot = tip;
    this.shoulder.y = 2 - 2 * Math.cos(tip);
    this.shoulder.z = -2 * Math.sin(tip);
    const rest = Math.min(Math.PI / 4, Math.abs(Pet.armSwing - tip)), cos = Math.cos(rest);
    this.rise = Math.min(2 * cos + 2 * Math.sin(rest), 2 / cos + 1.2 * Math.sin(rest) / cos) - 2;
  }
  static sin = Math.sin;
  static smooth = smooth;
  static during = (t, from, to, edge) => smooth((t - from) / edge) * smooth((to - t) / edge);
  static within = (s, length) => s - length * Math.floor(s / length);
  static held(t, move, steps) {
    let value = steps[steps.length - 1][1];
    for (const s of steps) {
      if (t < s[0]) break;
      value += (s[1] - value) * smooth((t - s[0]) / (s.length > 2 ? s[2] : move));
    }
    return value;
  }
}
const P = Pet;

class OwlPet extends Pet {
	static ACT = 26;
	static ROUND = 2;
	static MEASURE = 7;
	static WONDER = 10;
	static PUFF = 12.4;
	static DOZE = 15.4;
	static START = 20.6;
	static STRETCH = 22.6;

	carrier(bone) {
		switch (bone) {
			case "obody": case "olegs": return "";
			case "olidp": case "olidm": case "otuftp": case "otuftm": return "ohead";
			default: return "obody";
		}
	}

	pose(whole, seconds) {
		let t = P.within(seconds, OwlPet.ACT);
		this.perch(whole, 6.9, 1.65, 1, 1);
		whole.y = -this.rise;

		let dozing = P.during(t, OwlPet.DOZE, OwlPet.START + 0.12, 0.12) * P.smooth((t - OwlPet.DOZE) / 2.2);
		let since = t - OwlPet.START;
		let shock = since > 0 ? P.smooth(since / 0.08) * P.smooth((1.7 - since) / 0.5) : 0;
		let hop = since > 0 && since < 0.42 ? P.sin(Math.PI * since / 0.42) : 0;
		let puff = P.during(t, OwlPet.PUFF, OwlPet.PUFF + 2.2, 0.45);
		let ruffle = P.during(t, OwlPet.PUFF + 0.8, OwlPet.PUFF + 1.7, 0.2) * P.sin(t * 34);
		let stretch = P.during(t, OwlPet.STRETCH, OwlPet.STRETCH + 2.2, 0.7);
		let wonder = P.during(t, OwlPet.WONDER, OwlPet.WONDER + 1.9, 0.3);
		let measure = P.during(t, OwlPet.MEASURE, OwlPet.MEASURE + 2.4, 0.3);
		let breath = P.sin(seconds * (dozing > 0.5 ? 1.1 : 1.7));

		// --- body: round and calm, fluffed up while cold, sinking while asleep ---
		let fat = 0.02 * breath + 0.17 * puff * (1 - 0.7 * this.turned) + 0.05 * dozing - 0.09 * shock;
		this.size("obody", 1 + fat, 1 + 0.025 * breath + 0.05 * puff - 0.08 * dozing + 0.13 * shock, 1 + fat);
		this.place("obody", 0, -1.5 * hop, 0);
		this.place("olegs", 0, -1.5 * hop, 0);
		this.turn("obody", 0.1 * dozing - 0.08 * shock, 0.05 * ruffle, -0.1 * stretch + 0.03 * ruffle);

		// --- head: held quite still, then turned in one go; once it goes right round the back ---
		let yaw = P.held(t, 0.16, [[0, 0], [0.7, 0.5], [1.5, 0], [OwlPet.ROUND, 2.75, 1.9], [OwlPet.ROUND + 3.1, 0.25, 0.3], [OwlPet.ROUND + 4.1, 0],
			[OwlPet.MEASURE, 0], [OwlPet.WONDER - 0.3, 0.35], [OwlPet.PUFF, 0], [OwlPet.DOZE - 0.4, 0.2], [OwlPet.DOZE + 1, 0, 0.8], [OwlPet.START + 0.1, 0.8, 0.1], [OwlPet.START + 0.7, -0.35, 0.1], [OwlPet.START + 1.3, 0],
			[OwlPet.STRETCH + 0.8, 0.6], [OwlPet.STRETCH + 2.2, 0]]);
		// nodding off: the head sinks, jerks up a little, and sinks again
		let nod = dozing * (0.34 + 0.12 * P.sin((t - OwlPet.DOZE) * 2.6)) - 0.25 * P.during(t, OwlPet.DOZE + 2.5, OwlPet.DOZE + 2.9, 0.14) * dozing;
		this.turn("ohead", nod - 0.12 * shock + 0.05 * ruffle, yaw + 0.25 * ruffle, -1.15 * wonder - 0.06 * dozing);
		// weighing up a distance: the face keeps looking ahead while the head draws a ring
		let ring = (t - OwlPet.MEASURE) * 4.6;
		this.place("ohead", -0.55 * measure * P.sin(ring), 0.22 * measure * (1 + Math.cos(ring)) + 0.35 * dozing - 0.08 * shock - 0.2 * wonder, -0.25 * measure);

		// --- eyes: slow lids; the outer one winks; wide open when startled ---
		let both = Math.max(P.during(seconds % 5.3, 2, 2.36, 0.14), P.during(t, OwlPet.ROUND + 2.2, OwlPet.ROUND + 2.7, 0.18));
		let drowsy = dozing * (0.75 + 0.25 * P.smooth((t - OwlPet.DOZE - 3) / 0.6));
		let awake = 1 - shock;
		this.size("olidp", 1, Math.max(Math.max(both, drowsy), P.during(t, OwlPet.WONDER + 0.8, OwlPet.WONDER + 1.25, 0.13)) * awake, 1);
		this.size("olidm", 1, Math.max(both, drowsy) * awake, 1);
		let ears = 0.5 * shock + 0.25 * wonder - 0.45 * dozing - 0.2 * puff;
		this.turn("otuftp", 0, 0, 0.6 * ears);
		this.turn("otuftm", 0, 0, -0.6 * ears);

		// --- wings: one is stretched out and down; both fly up at the start; they lift off the body while it is fluffed up ---
		let alarm = shock * (0.75 + 0.35 * P.sin(since * 30) * (1 - P.smooth(since / 0.7)));
		this.turn("owingp", -0.55 * stretch, 0, 1.35 * alarm + 0.95 * stretch + 0.22 * puff + 0.12 * Math.abs(ruffle));
		this.turn("owingm", 0, 0, -(Pet.inPlace ? 1.2 : 0.3) * alarm - 0.15 * puff * (1 - this.turned) - 0.1 * Math.abs(ruffle));
	}

	quiet() {
		return 0.3;
	}

	enjoy(much, rub, seconds) {
		// melts: round and fluffy, eyes shut, the head tipped into the hand
		this.more("ohead", 0.1 * much, -0.3 * much, (0.3 + 0.09 * rub) * much);
		this.more("obody", 0, 0, (0.07 + 0.03 * rub) * much);
		this.size("obody", 1 + 0.1 * much, 1 + (0.02 * P.sin(seconds * 3) - 0.03) * much, 1 + 0.1 * much);
		this.shut("olidp", much);
		this.shut("olidm", much);
		this.more("otuftp", 0, 0, -0.25 * much);
		this.more("otuftm", 0, 0, 0.25 * much);
	}

	act(yaw, asleep, shock, seconds) {
		let breath = P.sin(seconds * 2.4);
		this.more("ohead", 0.42 * asleep - 0.2 * shock, yaw, -0.12 * asleep);
		this.place("ohead", 0, 0.55 * asleep + 0.1 * breath * asleep - 0.25 * shock, -0.2 * asleep);
		let fat = (0.24 + 0.05 * breath) * asleep - 0.12 * shock;
		this.swell("obody", 1 + fat, 1 - 0.08 * asleep + 0.03 * breath * asleep + 0.17 * shock, 1 + fat);
		this.shut("olidp", asleep);
		this.shut("olidm", asleep);
		this.swell("olidp", 1, 1 - shock, 1);
		this.swell("olidm", 1, 1 - shock, 1);
		let ears = 0.45 * shock - 0.35 * asleep;
		this.more("otuftp", 0, 0, ears);
		this.more("otuftm", 0, 0, -ears);
		this.more("owingp", 0, 0, 0.22 * asleep + (1.1 + 0.35 * P.sin(seconds * 31)) * shock);
		this.more("owingm", 0, 0, -0.14 * asleep - (0.8 + 0.35 * P.sin(seconds * 31)) * shock);
	}

	flutter(outer, inner, beat) {
		let slow = 1.35 + 0.22 * beat;
		this.more("owingp", 0, 0, slow * outer);
		this.more("owingm", 0, 0, -slow * inner);
	}
}

class ParrotPet extends Pet {
	static ACT = 20;
	static DANCE = 0.4;
	static DANCE_END = 5.6;
	static PREEN = 6.4;
	static SCREAM = 9.4;
	static SIDLE = 11.6;
	static HANG = 12.6;
	static CLIMB = 16;
	static HOME = 17.2;

	static TEMPO = 2.1;

	static EDGE = 1.9;

	carrier(bone) {
		switch (bone) {
			case "pbody": case "plegp": case "plegm": return "";
			case "pcrest": case "pjaw": case "plidp": case "plidm": return "phead";
			default: return "pbody";
		}
	}

	pose(whole, seconds) {
		let t = P.within(seconds, ParrotPet.ACT);
		let dance = P.during(t, ParrotPet.DANCE, ParrotPet.DANCE_END, 0.35);
		let beat = (t - ParrotPet.DANCE) * ParrotPet.TEMPO;
		let bounce = Math.abs(P.sin(Math.PI * beat));
		let side = P.sin(Math.PI * beat * 0.5 + Math.PI / 4);
		side = Math.sign(side) * Math.sqrt(Math.abs(side)); // stays on either side, crosses quickly
		let second = beat > 5.5; // the second half of the dance is wilder
		let wild = dance * P.smooth((beat - 5.2) / 0.6);
		let preen = P.during(t, ParrotPet.PREEN, ParrotPet.PREEN + 2.4, 0.3);
		let nibble = preen * P.sin(t * 24) * (0.5 + 0.5 * P.sin(t * 5));
		let draw = P.during(t, ParrotPet.SCREAM - 0.05, ParrotPet.SCREAM + 0.45, 0.2);
		let scream = P.during(t, ParrotPet.SCREAM + 0.35, ParrotPet.SCREAM + 1.6, 0.1);

		// --- over the edge: tips over, swings to a stop, and flaps back up ---
		let walk = P.smooth((t - ParrotPet.SIDLE) / 0.9) * (1 - P.smooth((t - ParrotPet.HOME) / 0.9));
		let walking = P.during(t, ParrotPet.SIDLE, ParrotPet.SIDLE + 0.9, 0.1) + P.during(t, ParrotPet.HOME, ParrotPet.HOME + 0.9, 0.1);
		let sinceDrop = t - ParrotPet.HANG;
		let hang = 0;
		if (sinceDrop > 0) {
			let drop = Math.min(1, sinceDrop / 0.55);
			hang = drop * drop;
			hang += sinceDrop > 0.55 ? 0.2 * P.sin((sinceDrop - 0.55) * 5.2) * Math.exp(-(sinceDrop - 0.55) * 0.55) : 0;
			hang *= 1 - P.smooth((t - ParrotPet.CLIMB) / 0.7);
		}
		let climb = P.during(t, ParrotPet.CLIMB - 0.1, ParrotPet.CLIMB + 0.95, 0.12);
		let over = 2.05 * hang;
		let step = (walking + 0.6 * dance) * P.sin(t * (walking > 0.1 ? 22 : Math.PI * ParrotPet.TEMPO));

		// the whole bird turns about its feet, which hold on to the shoulder
		let feet = -6.6;
		this.perch(whole, -feet, 1.4, 1 - walk, 1);
		whole.zRot = -over;
		whole.x += -ParrotPet.EDGE * walk + 0.15 * hang + feet - feet * Math.cos(over);
		whole.y = -this.rise * (1 - Math.max(0, hang) * 0.7) - 0.12 * dance + feet * P.sin(over);

		// --- body ---
		this.place("pbody", -0.35 * side * dance, -0.42 * bounce * dance - 0.2 * draw, 0);
		this.turn("pbody", 0.28 * scream - 0.2 * draw + 0.12 * wild * bounce, 0.35 * wild * side - 0.1 * preen, (side > 0 ? 0.12 : 0.26) * side * dance + 0.06 * step * (1 - dance));
		this.size("pbody", 1 - 0.03 * bounce * dance, 1 + 0.06 * bounce * dance + 0.07 * draw + 0.02 * P.sin(seconds * 3.1), 1);
		this.place("plegp", 0, -0.45 * Math.max(0, step), 0);
		this.place("plegm", 0, -0.45 * Math.max(0, -step), 0);

		// --- head: jerky glances; nods to the beat; buried in the wing; upright in the world while hanging ---
		let glance = P.held(t, 0.09, [[0, 0.2], [ParrotPet.DANCE_END, 0.7], [ParrotPet.DANCE_END + 0.45, 0.1], [ParrotPet.PREEN + 2.5, 0.6], [ParrotPet.SCREAM - 0.2, 0.15],
			[ParrotPet.SIDLE - 0.2, 0.7], [ParrotPet.HANG + 0.9, -0.5], [ParrotPet.HANG + 1.5, 0.6], [ParrotPet.HANG + 2.3, 0], [ParrotPet.HOME + 1, 0.8], [ParrotPet.HOME + 1.5, 0.2], [ParrotPet.HOME + 2.1, 0.5], [ParrotPet.ACT - 0.1, 0.2]]);
		let cock = P.held(t, 0.1, [[0, 0], [ParrotPet.DANCE_END + 0.2, 0.4], [ParrotPet.PREEN, 0], [ParrotPet.HANG + 1.1, 0.7], [ParrotPet.HANG + 1.9, -0.5], [ParrotPet.CLIMB, 0], [ParrotPet.HOME + 1.2, 0.5], [ParrotPet.HOME + 1.9, 0]]);
		let ahead = (1 - dance) * (1 - preen);
		this.turn("phead", 0.42 * dance * (bounce - 0.45) + 0.5 * preen + 0.12 * nibble - 0.5 * scream + 0.06 * scream * P.sin(t * 40),
			glance * ahead + 2.0 * preen + 0.15 * nibble, cock * ahead - 0.3 * side * dance + (second ? 0.25 * wild * side : 0) + 0.2 * preen);
		this.place("phead", 0, -0.35 * scream - 0.15 * bounce * dance + 0.25 * preen, -0.3 * scream);
		this.turn("pjaw", 0.75 * scream * (0.8 + 0.2 * P.sin(t * 33)) + 0.25 * Math.max(0, nibble) + 0.3 * P.during(t, ParrotPet.HANG + 1.6, ParrotPet.HANG + 2, 0.1), 0, 0);
		let crest = Math.max(Math.max(0.9 * dance, scream), 0.7 * climb);
		this.turn("pcrest", 0.55 - 0.85 * crest, 0, 0);
		let blink = Math.max(P.during(seconds % 2.3, 1, 1.14, 0.05), 0.8 * preen);
		this.size("plidp", 1, blink, 1);
		this.size("plidm", 1, blink, 1);

		// --- wings: out on every second beat, one held up for preening, both spread for a scream, flapping on the way up ---
		let flap = climb * (0.75 + 0.65 * P.sin(t * 42));
		let shrug = wild * 1.0 * bounce + 0.3 * dance * bounce * (1 - wild);
		let swing = hang * 0.35 * P.smooth(hang);
		this.turn("pwingp", -0.35 * preen, 0, shrug + 0.6 * preen + 1.15 * scream + flap * (1 - 0.9 * Math.min(1, hang * 1.6)) + 0.1 * Math.abs(step) * walking);
		// next to the player's head there is room only for a little of it, and all of it out at the edge
		let room = Pet.inPlace ? 1 : (0.24 * (1 - this.turned) + 0.3 * walk) + 0.5 * Math.min(1, Math.max(0, hang));
		this.turn("pwingm", 0, 0, -room * (shrug + 1.15 * scream + flap + swing));

		// --- tail: wags with the dance, fans the air while swinging ---
		// (clear of the back of the arm)
		this.turn("ptail1", 0.92 + 0.1 * P.sin(seconds * 3.1) + 0.1 * scream + 0.2 * climb * P.sin(t * 21), 0, -0.35 * side * dance * (1 - Math.min(1, 1.4 * this.turned)) + 0.3 * hang * P.sin(sinceDrop * 5.2 - 1));
	}

	quiet() {
		return 0;
	}

	enjoy(much, rub, seconds) {
		// crest up, bobbing, a foot tapping along as it cannot keep still
		this.more("phead", 0.14 * rub * much, -0.3 * much, (0.32 + 0.12 * rub) * much);
		this.more("pbody", 0, 0, (0.13 + 0.03 * rub) * much); // it is narrow, so it leans over to the hand
		this.more("pcrest", (-0.8 + 0.12 * rub) * much, 0, 0);
		this.place("plegp", 0, -0.45 * Math.max(0, P.sin(seconds * 18)) * much, 0);
		this.more("pwingp", 0, 0, 0.12 * (1 + rub) * much);
		this.more("ptail1", 0, 0, 0.25 * P.sin(seconds * 9) * much);
		this.shut("plidp", much);
		this.shut("plidm", much);
	}

	act(side, dance, five, seconds) {
		let bounce = (1 - side * side) * dance;
		this.place("pbody", 0.5 * side * dance, -0.6 * bounce, 0);
		this.more("pbody", 0.1 * bounce, 0.3 * side * dance, -0.2 * side * dance + 0.1 * five);
		this.swell("pbody", 1 - 0.04 * bounce, 1 + 0.08 * bounce, 1);
		this.more("phead", 0.4 * (0.5 - bounce) * dance - 0.2 * five, -0.25 * five, 0.34 * side * dance);
		this.more("pcrest", -0.85 * Math.max(dance, five), 0, 0);
		this.place("plegp", 0, -0.6 * Math.max(0, side) * dance, 0);
		this.place("plegm", 0, -0.6 * Math.max(0, -side) * dance, 0);
		this.more("pjaw", 0.35 * Math.max(bounce, five), 0, 0);
		this.more("pwingp", 0, 0, 0.95 * bounce + 0.4 * five);
		this.more("pwingm", 0, 0, -0.75 * bounce - 1.95 * five);
		this.more("ptail1", 0, 0, 0.4 * side * dance);
	}

	flutter(outer, inner, beat) {
		this.more("pwingp", 0, 0, (1.1 + 0.6 * beat) * outer);
		this.more("pwingm", 0, 0, -(1.1 + 0.6 * beat) * inner);
	}
}

class DragonPet extends Pet {
	static ACT = 18;
	static YAWN = 2.4;
	static ROAR = 5.2;
	static TAKEOFF = 9;
	static FLIGHT = 5.2;
	static LANDED = DragonPet.TAKEOFF + DragonPet.FLIGHT;

	static SHOULDER = 6.4;

	static AWAY = 7;

	carrier(bone) {
		switch (bone) {
			case "dbody": return "";
			case "djaw": case "dlidp": case "dlidm": case "dearp": case "dearm": case "dsmoke": return "dhead";
			case "dtipp": return "dwingp";
			case "dtipm": return "dwingm";
			case "dtail2": return "dtail1";
			case "dtail3": return "dtail2";
			case "dtail4": return "dtail3";
			default: return bone.startsWith("dfire") ? "dhead" : "dbody";
		}
	}

	static burning(seconds) {
		if (Pet.feel != null && !Pet.inPlace) {
			return Pet.feel.length > 8 && Pet.feel[6] > 0.01;
		}
		let t = P.within(seconds, DragonPet.ACT);
		return t > DragonPet.ROAR + 0.8 && t < DragonPet.ROAR + 2.7;
	}

	static round(flight) {
		let u = Math.max(0, Math.min(1, (flight - 0.06) / 0.88));
		return u - P.sin(2 * Math.PI * u) / (2 * Math.PI);
	}

	static out(flight) {
		return P.smooth(flight / 0.2) * P.smooth((1 - flight) / 0.2);
	}

	static flownTo(seconds) {
		let flight = (P.within(seconds, DragonPet.ACT) - DragonPet.TAKEOFF) / DragonPet.FLIGHT;
		if (flight <= 0.04 || flight >= 0.96) {
			return null;
		}
		let angle = 2 * Math.PI * DragonPet.round(flight);
		let r = DragonPet.SHOULDER + DragonPet.AWAY * DragonPet.out(flight);
		return [(r * Math.cos(angle)), (-r * Math.sin(angle))];
	}

	pose(orbit, seconds) {
		let t = P.within(seconds, DragonPet.ACT);
		let flying = t > DragonPet.TAKEOFF && t < DragonPet.LANDED;
		let flight = flying ? (t - DragonPet.TAKEOFF) / DragonPet.FLIGHT : 0;
		let air = flying ? P.smooth(flight / 0.08) * P.smooth((1 - flight) / 0.06) : 0;
		let outwards = flying ? DragonPet.out(flight) : 0;
		let perched = 1 - air;

		// --- what it is up to ---
		let yawn = P.during(t, DragonPet.YAWN, DragonPet.YAWN + 1.5, 0.45);
		let inhale = P.during(t, DragonPet.ROAR, DragonPet.ROAR + 0.95, 0.4);
		let fire = P.during(t, DragonPet.ROAR + 0.85, DragonPet.ROAR + 2.35, 0.18);
		let spread = P.during(t, DragonPet.ROAR + 0.1, DragonPet.ROAR + 2.7, 0.4); // wings up while it breathes fire
		let crouch = P.during(t, DragonPet.TAKEOFF - 0.45, DragonPet.TAKEOFF + 0.12, 0.24);
		let sinceLanding = t - DragonPet.LANDED;
		let landing = sinceLanding > 0 ? P.sin(sinceLanding * 13) * Math.exp(-sinceLanding * 5.5) : 0;
		let shake = P.during(t, DragonPet.LANDED + 0.9, DragonPet.LANDED + 1.9, 0.25) * P.sin(t * 30);
		// one full roll while passing in front of the player
		let roll = P.smooth((flight - 0.32) / 0.17);
		let rolling = flying ? P.sin(Math.PI * Math.max(0, Math.min(1, (flight - 0.32) / 0.17))) : 0;
		let flare = flying ? P.during(flight, 0.8, 1.02, 0.1) : 0; // rears up to brake before touching down

		// --- the beat of the wings: 1 at the top, -1 at the bottom, down quicker than up ---
		let cycle = t * 2.9;
		let beat = Math.cos(2 * Math.PI * cycle + 0.45 * P.sin(2 * Math.PI * cycle));
		let late = Math.cos(2 * Math.PI * (cycle - 0.17) + 0.45 * P.sin(2 * Math.PI * (cycle - 0.17)));

		// --- the whole animal ---
		let stay = Pet.inPlace;
		this.perch(orbit, DragonPet.SHOULDER, 1.75, 1 - outwards, perched);
		orbit.yRot -= stay || !flying ? 0 : 2 * Math.PI * DragonPet.round(flight);
		let swing = flying ? 1 - Math.cos(2 * Math.PI * Math.max(0, Math.min(1, (flight - 0.06) / 0.88))) : 0; // how fast it goes round, 0..2
		let breath = P.sin(seconds * 2.3);
		let height = 5.5 * outwards + 1.2 * P.sin(flight * 4 * Math.PI) * outwards - 0.55 * late * air;
		if (stay) {
			height *= 0.3;
		}
		let aside = DragonPet.AWAY * outwards;
		let climb = flying ? P.during(flight, -0.05, 0.24, 0.12) : 0;
		let rolled = flying ? 2 * Math.PI * roll : 0;
		let lean = -0.42 * climb - 0.6 * flare + 0.13 * swing * air - 0.3 * inhale - 0.16 * spread + 0.12 * crouch;
		this.turn("dbody", lean, 0, (stay ? 0.1 : 0.27) * swing * air + rolled + 0.12 * shake);
		// the roll goes round the middle of the body, not round its feet
		this.place("dbody", (stay ? 0 : -aside) - 2.6 * P.sin(rolled), -height - (this.rise + 1.1 * P.sin(Math.max(0, -lean))) * perched - 2.6 * (1 - Math.cos(rolled)), 0);
		let squash = 0.24 * crouch + 0.3 * landing;
		this.size("dbody", 1 + 0.015 * breath * perched + 0.4 * squash, 1 + 0.035 * breath * perched - squash + 0.09 * climb + 0.06 * inhale, 1 + 0.4 * squash);

		// --- head ---
		let yaws = [0, 0.5, 0.5, 0, 0, 0.45, 0];
		let tilts = [0, 0, 0.18, 0.08, 0, 0, 0.15];
		let glance = DragonPet.ACT / (2 * yaws.length); // so that the act ends on the glance it starts from
		let step = Math.trunc(t / glance);
		let f = P.smooth((t / glance - step) * glance / 0.32);
		let now = step % yaws.length;
		let before = (step + yaws.length - 1) % yaws.length;
		let calm = perched * (1 - spread) * (1 - yawn) * (1 - crouch);
		let yaw = (yaws[before] + (yaws[now] - yaws[before]) * f) * calm;
		let tilt = (tilts[before] + (tilts[now] - tilts[before]) * f) * calm;
		let recoil = fire * 0.04 * P.sin(t * 47);
		this.turn("dhead", -0.42 * yawn - 0.55 * inhale + 0.3 * fire + recoil + 0.05 * breath * perched + 0.3 * climb + 0.4 * flare + 0.2 * landing
				- 0.08 * late * air, yaw + (0.4 + 0.2 * P.sin((t - DragonPet.ROAR) * 5)) * fire + 0.3 * shake - 0.18 * swing * air, tilt - 0.35 * shake);
		this.place("dhead", 0, 0, 0.35 * inhale - 0.3 * fire);
		this.turn("djaw", 0.62 * yawn + 0.18 * inhale + (0.5 + 0.06 * P.sin(t * 41)) * fire + 0.22 * rolling, 0, 0);
		let blink = Math.max(P.during(seconds % 2.9, 1.1, 1.27, 0.06), Math.max(yawn, Math.abs(shake) > 0.02 ? 1 : 0));
		let lids = blink * (1 - fire) + 0.3 * fire;
		this.size("dlidp", 1, lids, 1);
		this.size("dlidm", 1, lids, 1);
		// ears: up when it listens, flat when it is fast, spits fire or shakes
		let flat = Math.max(0.55 * air, Math.max(0.6 * fire, 0.5 * yawn));
		let twitch = P.during(seconds % 3.7, 2, 2.3, 0.12);
		this.turn("dearp", 0, 0.45 * flat, 0.3 * twitch - 0.4 * flat + 0.3 * shake);
		this.turn("dearm", 0, -0.55 - 0.15 * flat, 0.4 * flat + 0.3 * shake);

		// --- wings: folded in three along the body, held up, or beating. Each opens only where the player leaves room ---
		let shuffle = perched * P.during(t, 1.2, 1.9, 0.2) * 0.14 * P.sin(t * 26) + 0.1 * shake;
		let balance = sinceLanding > 0 && sinceLanding < 0.9 ? P.smooth(1 - sinceLanding / 0.9) : 0;
		let beating = air * (1 - rolling);
		for (let side = -1; side <= 1; side += 2) {
			let inner = side < 0;
			// next to the head there is room only once it has flown clear
			let room = inner && !stay ? P.smooth((outwards - 0.35) / 0.4) : 1;
			let open = Math.max(Math.max(spread, balance) * (inner && !stay ? 0 : 1), air * (1 - 0.7 * rolling) * room);
			let lift = open * (0.95 * spread * perched + 0.06 * P.sin(t * 19) * fire + 0.8 * balance * perched + beating * (0.2 + 0.8 * beat))
				+ (1 - open) * (0.1 + 0.05 * breath) + shuffle;
			let fold = 1.4 * (1 - open);
			let bend = beating * open * (0.6 * (late - beat) - 0.1) - 0.35 * spread * perched * open;
			this.turn(inner ? "dwingm" : "dwingp", 0, side * (fold + open * (0.12 + air * 0.2 * beat)), side * lift);
			this.turn(inner ? "dtipm" : "dtipp", 0, side * (-2.85 * (1 - open) + 0.15 * open), side * bend);
		}

		// --- tail: hangs behind the shoulder and swishes; streams out in the air ---
		let flick = perched * P.during(t, 4.2, 5, 0.2) * P.sin(t * 15);
		for (let i = 1; i <= 4; i++) {
			let lag = i * 0.8;
			let sway = perched * 0.24 * P.sin(seconds * 1.9 - lag) + air * 0.2 * P.sin(t * 7 - lag) + 0.13 * i * flick + 0.2 * shake;
			sway = Math.min(sway, 0.06 + air); // not into the back of the player's head
			let droop = -0.16 * perched + air * (0.14 * P.sin(2 * Math.PI * cycle - lag) + 0.05) + 0.3 * spread * perched - 0.25 * landing - 0.25 * flare;
			this.turn("dtail" + i, i == 1 ? droop * 0.5 : droop, sway - 0.12 * swing * air, 0);
		}
		// the feet stay flat on the shoulder when the body leans; in the air the legs trail
		let steady = -lean * perched;
		this.turn("dhind", steady + 0.9 * air * (1 - flare) - 0.4 * flare, 0, 0);
		this.turn("dfront", steady + 0.7 * air * (1 - flare) - 0.7 * flare - 0.5 * inhale, 0, 0);
		this.place("dfront", 0, -1.4 * P.sin(lean) * perched * (1 - inhale), 0);

		// --- fire: puffs leave the mouth one after another; the yellow ones burn close to it, then orange, red at the end ---
		for (let i = 0; i < 6; i++) {
			let kind = i % 3;
			let rate = 1.9;
			let p = t * rate + i / 6;
			p -= Math.floor(p);
			let born = t - p / rate;
			let lit = born > DragonPet.ROAR + 0.9 && born < DragonPet.ROAR + 2.05;
			let hottest = 0.16 + 0.3 * kind; // how far along its way this colour burns brightest
			let s = lit ? P.smooth(1 - Math.abs(p - hottest) / 0.34) * (0.6 + 0.55 * p) * (1 + 0.12 * P.sin(t * 37 + i * 2)) : 0;
			this.place("dfire" + (i + 1), 0.5 * p * P.sin(t * 9 + i * 2.1), -0.9 * p * p, 0.3 - 6.2 * p);
			this.turn("dfire" + (i + 1), 0.4 * i, 0, t * (i % 2 == 0 ? 6 : -7) + i);
			this.size("dfire" + (i + 1), s, s, s * 1.2);
		}
		let smoke = (t - DragonPet.ROAR - 2.35) / 1.3;
		let puff = smoke > 0 && smoke < 1 ? P.sin(Math.PI * Math.sqrt(smoke)) : 0;
		this.place("dsmoke", 0.4 * P.sin(smoke * 6), -3.2 * Math.max(0, smoke), -0.5);
		this.size("dsmoke", puff * (0.6 + 0.6 * smoke), puff * (0.6 + 0.6 * smoke), puff * (0.6 + 0.6 * smoke));
	}

	quiet() {
		return 1;
	}

	enjoy(much, rub, seconds) {
		// like a dog: pushes its cheek into the hand, wags
		this.more("dhead", -0.12 * much, -0.3 * much, (0.3 + 0.12 * rub) * much);
		this.more("dbody", 0, 0, 0.04 * rub * much);
		this.more("dearp", 0, 0.3 * much, -0.25 * much);
		this.more("dearm", 0, -0.1 * much, 0.25 * much);
		for (let i = 1; i <= 4; i++) {
			this.more("dtail" + i, 0, (0.16 * P.sin(seconds * 11 - i * 0.7) - 0.05) * much, 0);
		}
		this.shut("dlidp", much);
		this.shut("dlidm", much);
	}

	act(fire, flying, kick, seconds) {
		this.more("dhead", -0.2 * fire + 0.03 * P.sin(seconds * 47) * fire - 0.15 * flying, 0.12 * P.sin(seconds * 26) * kick, 0.12 * kick);
		this.more("djaw", 0.55 * fire + 0.2 * kick, 0, 0);
		// the foot leaves the arm to kick, and never goes down into it
		let lifted = Math.max(0, P.sin(seconds * 26)) * kick;
		this.more("dhind", 0.85 * flying - 0.3 * lifted, 0, 0);
		this.place("dhind", 0, -0.6 * lifted, 0);
		this.more("dfront", 0.7 * flying, 0, 0);
		this.more("dearp", 0, 0.3 * flying, -0.25 * flying);
		this.more("dearm", 0, -0.1 * flying, 0.25 * flying);
		for (let i = 1; i <= 4; i++) {
			this.more("dtail" + i, (i == 1 ? -0.7 : 0.1 * P.sin(seconds * 9 - i)) * flying, 0.12 * P.sin(seconds * 15 - i * 0.8) * kick + 0.14 * P.sin(seconds * 6 - i) * flying, 0);
		}
		for (let i = 0; i < 6; i++) {
			let kind = i % 3;
			let p = seconds * 1.9 + i / 6;
			p -= Math.floor(p);
			let s = fire * P.smooth(1 - Math.abs(p - 0.16 - 0.3 * kind) / 0.34) * (0.55 + 0.45 * p);
			this.place("dfire" + (i + 1), 0.5 * p * P.sin(seconds * 9 + i * 2.1), -0.6 * p * p, 0.3 - 5 * p);
			this.turn("dfire" + (i + 1), 0.4 * i, 0, seconds * (i % 2 == 0 ? 6 : -7) + i);
			this.size("dfire" + (i + 1), s, s, s * 1.2);
		}
	}

	flutter(outer, inner, beat) {
		for (let side = -1; side <= 1; side += 2) {
			let much = side < 0 ? inner : outer;
			this.more(side < 0 ? "dwingm" : "dwingp", 0, -side * 1.3 * much, side * (0.4 + 0.7 * beat) * much);
			this.more(side < 0 ? "dtipm" : "dtipp", 0, side * 2.9 * much, 0);
		}
	}
}

/* ---------------------------------------------------- hats, wings, the rest */
/** A Blockbench model with what moves it (the game's CustomModels). `cubes` may be only some of the model's. */
class Item {
  constructor(model, cubes = model.cubes) {
    this.root = new Part();
    this.moves = [];
    const { width: tw, height: th } = model, root = this.root;
    this.pet = null;
    const petCubes = cubes.filter(boneOf);
    if (petCubes.length) {
      this.pet = new { d: DragonPet, o: OwlPet, p: ParrotPet }[boneOf(petCubes[0])[0]](petCubes, tw, th);
      root.child(this.pet.shoulder);
      this.moves.push((t) => this.pet.animate(t));
    }
    const groups = {}, hinges = {}, wings = {};
    for (const c of cubes) {
      if (boneOf(c)) continue;
      const words = c.anim || [], hinge = [-c.origin[0], -c.origin[1], c.origin[2]], part = cubePart(c, tw, th);
      const joint = this.joint(words, c.from[0] + c.to[0]);
      if (joint) { hinges[joint] ||= hinge; (groups[joint] ||= []).push(part); continue; }
      if (words.includes('flap')) {
        const w = (wings[c.from[0] + c.to[0] < 0 ? 1 : -1] ||= { inner: [], tip: [] }), tip = words.includes('flaptip');
        w[tip ? 'tipHinge' : 'hinge'] ||= hinge;
        w[tip ? 'tip' : 'inner'].push(part);
        continue;
      }
      const key = words.filter((w) => w !== 'glow').join('_');
      if (!key) root.child(part); else (groups['~' + key] ||= []).push(part);
    }
    this.living(groups, hinges);
    for (const [side, w] of Object.entries(wings)) this.wing(+side, w);
    for (const [key, parts] of Object.entries(groups)) if (key[0] === '~') this.mover(key, parts);
  }

  joint(words, middle) {
    for (let i = 1; i <= 4; i++) if (words.includes('tail' + i)) return 'tail' + i;
    const side = middle < 0 ? 'A' : 'B';
    for (const w of ['ear', 'paw', 'haunch']) if (words.includes(w)) return w + side;
    return words.includes('blink') ? 'lid' : ['look', 'hop', 'flutterp', 'flutterm', 'breathe'].find((w) => words.includes(w)) || null;
  }

  living(g, hinges) {
    const j = (this.joints = {});
    const join = (name, more = []) => (j[name] = hinged(hinges[name] || [0, 0, 0], [...(g[name] || []), ...more]));
    const root = this.root, moves = this.moves;
    if (g.breathe) { const p = root.child(join('breathe')); moves.push((t) => { const b = Math.sin(t * 2.1); p.yScale = 1 + 0.05 * b; p.xScale = 1 + 0.02 * b; }); }
    if (g.hop) {
      const p = root.child(join('hop'));
      moves.push((t) => {
        const a = t % 2.2, up = a > 0.25 && a < 0.75 ? Math.sin(((a - 0.25) / 0.5) * Math.PI) : 0;
        const flat = a <= 0.25 ? Math.sin((a / 0.25) * Math.PI) : a >= 0.75 && a < 1.05 ? Math.sin(((a - 0.75) / 0.3) * Math.PI) : 0;
        p.y = p.first.y - 3 * up; p.yScale = 1 - 0.25 * flat + 0.12 * up; p.xScale = p.zScale = 1 + 0.18 * flat - 0.08 * up;
      });
    }
    for (const w of ['flutterp', 'flutterm']) if (g[w]) {
      const p = root.child(join(w)), side = w === 'flutterp' ? 1 : -1;
      moves.push((t) => { p.zRot = t % 3.5 < 0.9 ? side * 1.1 * Math.abs(Math.sin(t * 14)) : 0; });
    }
    const face = [];
    for (const ear of ['earA', 'earB']) if (g[ear]) {
      const p = join(ear), side = ear === 'earA' ? -1 : 1, every = ear === 'earA' ? 4.3 : 6.7;
      face.push(p);
      moves.push((t) => { const a = (t + side) % every; p.zRot = a >= 0 && a < 0.3 ? side * 0.4 * Math.sin((Math.PI * a) / 0.3) : 0; });
    }
    if (g.lid) {
      const lids = (this.lids = new Part());
      lids.kids.push(...g.lid);
      face.push(lids);
      moves.push((t) => { lids.z = t % 3.7 < 0.16 ? -0.12 : 0; });
    }
    if (g.look || face.length) {
      const p = root.child(join('look', face));
      const yaws = [0, 0.45, 0, 0, -0.4, -0.4, 0], tilts = [0, 0, 0, 0.18, 0, -0.1, 0];
      moves.push((t) => {
        const step = Math.floor(t / 2.4), f = smooth(((t / 2.4 - step) * 2.4) / 0.45), now = step % 7, before = (step + 6) % 7;
        p.xRot = 0; p.yRot = lerp(yaws[before], yaws[now], f); p.zRot = lerp(tilts[before], tilts[now], f); p.y = p.first.y;
      });
    }
    let next = null;
    for (let i = 4; i >= 1; i--) if (g['tail' + i]) {
      const p = join('tail' + i, next ? [next] : []), piece = i;
      next = p;
      moves.push((t) => {
        const a = t % 7, flick = piece >= 3 && a < 0.7 ? 0.45 * Math.sin((a / 0.7) * Math.PI * 3) : 0;
        p.xRot = p.yRot = p.zRot = 0;
        if (piece === 1) p.yRot = 0.3 * Math.sin(t * 1.7); else p.zRot = 0.28 * Math.sin(t * 1.7 - piece * 0.75) + flick;
      });
    }
    if (next) root.child(next);
    for (const leg of ['pawA', 'pawB', 'haunchA', 'haunchB']) if (g[leg]) root.child(join(leg));
    moves.push((t) => { for (const leg of ['pawA', 'pawB', 'haunchA', 'haunchB']) if (j[leg]) j[leg].xRot = j[leg].yRot = j[leg].zRot = 0; });
    if (j.pawA) moves.push((t) => this.inHands(t));
  }

  /** The cat while it is held; and, on the head, how it likes a stroke of the mouse. */
  inHands(t) {
    const j = this.joints;
    if (this.stroke > 0.01) {
      const m = this.stroke;
      if (j.look) { j.look.zRot += 0.2 * m * Math.sin(t * 5); j.look.xRot += 0.14 * m; }
      if (j.breathe) j.breathe.xScale += 0.03 * m * Math.sin(t * 9);
      for (const s of ['A', 'B']) if (j['ear' + s]) j['ear' + s].zRot += (s === 'A' ? 1 : -1) * -0.14 * m;
      if (this.lids && m > 0.4) this.lids.z = -0.12;
    }
    if (!this.feel) return;
    const [paws, hind, face, tail, purr, kick, fore, aside, flat, off] = this.feel;
    const held = (n, k, x, y, z) => { const p = j[n]; if (p) { p.xRot += (x - p.xRot) * k; p.yRot += (y - p.yRot) * k; p.zRot += (z - p.zRot) * k; } };
    for (const side of [-1, 1]) {
      const s = side < 0 ? 'B' : 'A', knead = purr * (0.5 + 0.5 * Math.sin(t * 4.2 + (side > 0 ? 0 : Math.PI)));
      held('paw' + s, paws, 1.25 - 0.6 * knead + 0.45 * kick * Math.sin(t * 11 + side * 1.5) + 0.4 * fore, -side * (0.4 - 0.25 * purr) + 0.3 * aside, 0);
      held('haunch' + s, hind, 1.75 + 0.1 * Math.sin(t * 1.7 + side * 0.5) + 0.5 * kick * Math.sin(t * 11 - side * 1.5) + fore, -side * 0.12 + aside, 0);
      held('ear' + s, face, 0, 0, side * (0.5 * kick - 0.14 * purr));
    }
    const rub = purr * Math.sin(t * 2.1);
    held('look', face, 1.3 - 0.2 * kick + 0.1 * purr + 0.08 * purr * Math.sin(t * 4.2) + 0.35 * fore, 0.3 * rub - 0.4 * aside, 0.24 * purr * Math.sin(t * 2.1 - 0.5) + 0.3 * kick * Math.sin(t * 5));
    held('tail1', tail, -0.25 + 0.8 * fore, 0.2 * Math.sin(t * 2.1) + 0.8 * aside, 0);
    held('tail2', tail, -1.05 + 0.6 * fore, 0, 0.2 * Math.sin(t * 2.1 - 0.6) - 0.5 * aside);
    held('tail3', tail, 0.2 + 0.6 * fore, 0, 0.3 * Math.sin(t * 2.1 - 1.3) - 0.5 * aside);
    held('tail4', tail, 0.5 + 0.5 * fore, 0, 0.45 * Math.sin(t * 2.1 - 2));
    if (j.tail1) j.tail1.zRot += off;
    if (j.breathe) { j.breathe.yScale = (j.breathe.yScale - 1) * (1 - 0.5 * purr) + 1 - 0.45 * flat; j.breathe.xScale = 1 + 0.05 * purr * Math.sin(t * 2.1) + 0.3 * flat; }
    if (j.look) j.look.y = j.look.first.y + 1.8 * flat;
    if (this.lids) this.lids.z = purr > 0.5 && t % 4.1 > 0.4 ? -0.12 : kick > 0.3 ? 0 : this.lids.z;
  }

  wing(side, w) {
    const tip = w.tipHinge ? hinged(w.tipHinge, w.tip) : null;
    const p = this.root.child(hinged(w.hinge || [0, 0, 0], tip ? [...w.inner, tip] : w.inner));
    const rad = Math.PI / 180, DOWN = 0.4;
    this.moves.push((t) => {
      const phase = t / 1.5, a = phase - Math.floor(phase);
      const stroke = a < DOWN ? Math.cos((Math.PI * a) / DOWN) : -Math.cos((Math.PI * (a - DOWN)) / (1 - DOWN));
      const bow = (x, down, up) => (x < DOWN ? down * Math.sin((Math.PI * x) / DOWN) : up * Math.sin((Math.PI * (x - DOWN)) / (1 - DOWN)));
      p.zRot = -side * rad * (8 + 30 * stroke);
      p.yRot = -side * rad * bow(a, -9, 20);
      if (tip) { const late = phase - 0.14 - Math.floor(phase - 0.14); tip.yRot = -side * rad * bow(late, -14, 38); }
    });
  }

  mover(key, parts) {
    const p = this.root.child(new Part());
    p.kids.push(...parts);
    this.moves.push((t) => {
      let y = key.includes('bob') ? Math.sin(t * 2.6 + (key.includes('bob2') ? Math.PI : 0)) * 0.7 : 0;
      for (let i = 1; i <= 3; i++) if (key.includes('rain' + i)) { const f = t * 1.1 + i / 3; y += 8 * (f - Math.floor(f)); }
      if (key.includes('buzz')) y += Math.sin(t * 38) * 0.45;
      p.y = y;
      p.yRot = key.includes('spin') ? t * 0.9 : 0;
    });
  }

  animate(t) { for (const m of this.moves) m(t); }
}

/* ------------------------------------------------------------------ emotes */
const PARTS = 10; // head, body, then upper and lower halves: right arm, left arm, right leg, left leg
const shorts = (b64) => { const s = atob(b64), b = new Uint8Array(s.length); for (let i = 0; i < s.length; i++) b[i] = s.charCodeAt(i); return new Int16Array(b.buffer); };
class Emote {
  constructor(o) {
    Object.assign(this, { id: o.id, fps: o.fps, frames: o.frames, loop: o.loop ?? -1, headScale: o.headScale, armThin: o.armThin, legThin: o.legThin, extra: !!o.extra, takes: o.hat ? o.takes : null, hearts: o.hearts || null });
    this.boxes = [o.boxes.upperArm, o.boxes.forearm, o.boxes.thigh, o.boxes.shin];
    this.data = this.track(o.data, PARTS);
    this.hat = this.takes ? this.track(o.hat, 1) : null;
    this.feels = o.feel ? Float32Array.from(shorts(o.feel), (v) => v / 4096) : null;
  }
  track(b64, parts) {
    const raw = shorts(b64);
    if (raw.length !== this.frames * parts * 7) throw new Error('broken emote ' + this.id);
    return Float32Array.from(raw, (v, i) => v / (i % 7 < 3 ? 256 : 32767));
  }
  get length() { return this.frames / this.fps; }
  frame(s) {
    let f = Math.max(0, s * this.fps);
    if (this.loop >= 0 && f >= this.frames) f = this.loop + ((f - this.loop) % (this.frames - this.loop));
    return Math.min(f, this.frames - 1);
  }
  sample(s, part, data = this.data, parts = PARTS) {
    const f = this.frame(s), a = Math.floor(f), b = Math.min(a + 1, this.frames - 1), k = f - a, pa = (a * parts + part) * 7, pb = (b * parts + part) * 7;
    const q = qmix([data[pa + 3], data[pa + 4], data[pa + 5], data[pa + 6]], [data[pb + 3], data[pb + 4], data[pb + 5], data[pb + 6]], k);
    return [lerp(data[pa], data[pb], k), lerp(data[pa + 1], data[pb + 1], k), lerp(data[pa + 2], data[pb + 2], k), ...q];
  }
  feel(s) {
    if (!this.feels) return null;
    const each = this.feels.length / this.frames, f = clamp(s * this.fps, 0, this.frames - 1), a = Math.floor(f), b = Math.min(a + 1, this.frames - 1);
    return Array.from({ length: each }, (_, i) => lerp(this.feels[a * each + i], this.feels[b * each + i], f - a));
  }
}

/** Where a pet is during an emote that was not made for it (the game's PetSpot, without the flight round a somersault's limbs). */
function petSpot(pose) {
  const body = pose.bones[1], q = body.slice(3), up = qrot(q, [0, 1, 0]);
  const side = qrot(q, [-1, 0, 0]), yaw = Math.atan2(side[2], -side[0]), lying = smooth((0.6 - up[1]) / 0.3);
  const on = qrot(q, [-6.6, 0, 1.2]), chest = qrot(q, [0, 7, -2]);
  // the highest of the upper arm, and of a hand that comes by, lifts it into the air
  let lift = 0;
  const feet = add(body, [lerp(on[0], chest[0], lying), lerp(on[1], chest[1], lying), lerp(on[2], chest[2], lying)]);
  for (const bone of [2, 3, 4, 5]) {
    const b = pose.bones[bone], ys = pose.boxes[bone % 2];
    for (let i = 0; i <= 4; i++) {
      const p = add(b, qrot(b.slice(3), [0, (ys[1] * i) / 4, 0]));
      const near = 1 - smooth((Math.hypot(p[0] - feet[0], p[2] - feet[2]) - 2.5) / 2.5);
      lift = Math.max(lift, near * clamp(feet[1] - p[1] + 2, 0, 14));
    }
  }
  const turn = qaxis(0, 1, 0, yaw), out = qrot(turn, [-6.6, 0, 0]);
  return { at: [feet[0] - out[0], Math.min(24, feet[1]) - lift, feet[2] - out[2], ...turn], air: smooth((lift - 2.5) / 2) };
}

/* ---------------------------------------------------------------- the body */
const REST = [[0, 0, 0], [0, 0, 0], [-6, 2, 0], [-6, 6, 0], [6, 2, 0], [6, 6, 0], [-2, 12, 0], [-2, 18, 0], [2, 12, 0], [2, 18, 0]];
const BOXES = [[-2, 4.8], [-0.25, 6], [-0.8, 6.3], [-0.7, 6]];
const standing = () => ({ bones: REST.map((r) => [...r, 0, 0, 0, 1]), boxes: BOXES.map((b) => [...b]), headScale: 1, armThin: 0.93, legThin: 0.96 });
function poseOf(e, s) {
  return { bones: Array.from({ length: PARTS }, (_, i) => e.sample(s, i)), boxes: e.boxes, headScale: e.headScale, armThin: e.armThin, legThin: e.legThin };
}
const mixBone = (a, b, k) => [lerp(a[0], b[0], k), lerp(a[1], b[1], k), lerp(a[2], b[2], k), ...qmix(a.slice(3), b.slice(3), k)];
function mixPose(a, b, k) {
  if (k >= 1) return b;
  const out = { bones: a.bones.map((v, i) => mixBone(v, b.bones[i], k)), boxes: a.boxes.map((v, i) => [lerp(v[0], b.boxes[i][0], k), lerp(v[1], b.boxes[i][1], k)]) };
  for (const n of ['headScale', 'armThin', 'legThin']) out[n] = lerp(a[n], b[n], k);
  // the lower halves stay on their joints while the upper ones swing
  for (const i of [3, 5, 7, 9]) {
    const u = out.bones[i - 1], far = lerp(Math.hypot(...sub(a.bones[i], a.bones[i - 1])), Math.hypot(...sub(b.bones[i], b.bones[i - 1])), k);
    const p = add(u, mul(unit(sub(out.bones[i], u)), far));
    out.bones[i][0] = p[0]; out.bones[i][1] = p[1]; out.bones[i][2] = p[2];
  }
  return out;
}

/** An arm or leg with a bend that has nothing open (the game's LimbMesh). */
function limb(out, place, pose, bone, part, x, w, thin, u, v, ou, ov, old, mirror) {
  const a = pose.bones[bone], b = pose.bones[bone + 1], qa = a.slice(3), da = qrot(qa, [0, 1, 0]), db = qrot(b.slice(3), [0, 1, 0]), qb = qmul(qbetween(da, db), qa);
  let n = add(da, db);
  n = unit(Math.hypot(...n) < 0.2 ? da : n);
  for (let layer = 0; layer < (old ? 1 : 2); layer++) {
    const grow = layer ? 0.2 : 0, lu = layer ? ou : u, lv = layer ? ov : v;
    const box = (o, q, t, y) => {
      const tx = x + (w - w * t) / 2;
      return [0, 1].map((i) => [0, 1].map((j) => [0, 1].map((k) => add(o, qrot(q, [i ? tx + w * t + grow : tx - grow, j ? y[1] + grow : y[0] - grow, (k ? 1 : -1) * (2 * t + grow)])))));
    };
    const corner = (o, q, along, t, i, k) => {
      const tx = x + (w - w * t) / 2, start = add(o, qrot(q, [i ? tx + w * t + grow : tx - grow, 0, (k ? 1 : -1) * (2 * t + grow)]));
      const middle = dot(sub(b, o), along);
      return add(start, mul(along, clamp(dot(sub(b, start), n) / Math.max(dot(along, n), 0.25), middle - 2.2, middle + 2.2)));
    };
    const upper = box(a, qa, 1, pose.boxes[part]), lower = box(b, qb, thin, pose.boxes[part + 1]);
    for (const i of [0, 1]) for (const k of [0, 1]) upper[i][1][k] = lower[i][0][k] = mul(add(corner(a, qa, da, 1, i, k), corner(b, qb, db, thin, i, k)), 0.5);
    const faces = (p, from, low) => {
      const face = (fu, fv, fw, fh, ...c) => out.face(c.map((p2) => at(place, p2)), mirror ? [(fu + fw) / 64, fv / out.th, fu / 64, (fv + fh) / out.th] : [fu / 64, fv / out.th, (fu + fw) / 64, (fv + fh) / out.th]);
      const d = 4, top = lv + d + from;
      face(lu + d, top, w, 6, p[0][0][0], p[0][1][0], p[1][1][0], p[1][0][0]);
      face(lu + d + w + d, top, w, 6, p[1][0][1], p[1][1][1], p[0][1][1], p[0][0][1]);
      face(mirror ? lu + d + w : lu, top, d, 6, p[0][0][1], p[0][1][1], p[0][1][0], p[0][0][0]);
      face(mirror ? lu : lu + d + w, top, d, 6, p[1][0][0], p[1][1][0], p[1][1][1], p[1][0][1]);
      if (low) face(lu + d + w, lv, w, d, p[0][1][0], p[0][1][1], p[1][1][1], p[1][1][0]);
      else face(lu + d, lv, w, d, p[0][0][1], p[0][0][0], p[1][0][0], p[1][0][1]);
    };
    faces(upper, 0, false);
    faces(lower, 6, true);
  }
}

/* ----------------------------------------------------------------- drawing */
const VERT = `attribute vec3 p; attribute vec2 uv; attribute vec3 n; uniform vec4 cam; uniform vec4 lens; varying vec2 vuv; varying float lit;
void main(){ vec3 w = vec3(p.x, 24.0 - p.y, -p.z); vec3 m = vec3(n.x, -n.y, -n.z);
  vec3 r = vec3(w.x*cam.x + w.z*cam.y, w.y - lens.w, w.z*cam.x - w.x*cam.y); vec3 k = vec3(m.x*cam.x + m.z*cam.y, m.y, m.z*cam.x - m.x*cam.y);
  r = vec3(r.x, r.y*cam.z - r.z*cam.w, r.y*cam.w + r.z*cam.z);
  float d = lens.z - r.z; gl_Position = vec4(r.x*lens.x, r.y*lens.y, 1.857143*d - 171.42857, d);
  lit = min(1.0, 0.5 + 0.42*max(0.0, dot(k, normalize(vec3(-0.35, 0.75, 0.75)))) + 0.3*max(0.0, dot(k, normalize(vec3(0.7, 0.45, 0.3))))); vuv = uv; }`;
const FRAG = `precision mediump float; uniform sampler2D t; uniform vec2 look; varying vec2 vuv; varying float lit;
void main(){ vec4 c = texture2D(t, vuv); c.a *= look.y; if (c.a < 0.02) discard; gl_FragColor = vec4(c.rgb * max(lit, look.x) * c.a, c.a); }`;

class Batch {
  constructor() { this.v = []; this.th = 64; }
  face(p, uv) {
    const n = unit(cross(sub(p[1], p[0]), sub(p[3], p[0])));
    // a hair inside the picture, or its edge would show a line of the neighbour
    const eu = (uv[2] - uv[0]) * 0.012, ev = (uv[3] - uv[1]) * 0.012, [a0, b0, a1, b1] = [uv[0] + eu, uv[1] + ev, uv[2] - eu, uv[3] - ev];
    const c = [[a0, b0], [a0, b1], [a1, b1], [a1, b0]];
    for (const i of [0, 1, 2, 0, 2, 3]) this.v.push(p[i][0], p[i][1], p[i][2], c[i][0], c[i][1], n[0], n[1], n[2]);
  }
}

const DANCES = ['california', 'ratdance', 'boat', 'zany', 'jersey', 'oldman', 'twerk'];
const HELLOS = ['wave', 'sixseven', 'bow', 'backflip'];
const PETTING = { 'x-owl': 'petowl', 'x-parrot': 'petparrot', 'x-babydragon': 'petdragon' };
const RIGGED = [['head', 0], ['body', 1], ['right_arm', 2], ['left_arm', 4], ['right_leg', 6], ['left_leg', 8]];
/** The bone a cube follows: below the elbow or the knee (a glove, a boot) it is the lower half of the limb. */
const limbOf = (c) => {
  const part = c.part || 'body', bone = RIGGED.find(([name]) => name === part)[1], middle = (c.from[1] + c.to[1]) / 2;
  return bone > 1 && middle < (bone < 6 ? -6 : -18) ? bone + 1 : bone;
};
const rigOf = (model) => Array.from({ length: 10 }, (_, bone) => ({ bone, cubes: model.cubes.filter((c) => limbOf(c) === bone) })).filter((r) => r.cubes.length).map((r) => ({ bone: r.bone, item: new Item(model, r.cubes) }));

return class Figure {
  /** `load(id)` fetches an emote. The canvas is drawn only while it can be seen. */
  constructor(canvas, load, still) {
    this.canvas = canvas;
    this.load = load;
    this.still = still; // the system asks for less motion
    const gl = (this.gl = canvas.getContext('webgl', { alpha: true, antialias: true, premultipliedAlpha: true, powerPreference: 'low-power' }));
    if (!gl) throw new Error('No WebGL');
    this.setup();
    canvas.addEventListener('webglcontextlost', (e) => { e.preventDefault(); this.lost = true; });
    canvas.addEventListener('webglcontextrestored', () => { this.lost = false; this.setup(); this.skinChanged = true; for (const w of Object.values(this.worn)) w.texture = this.texture(w.image); });
    this.worn = {};
    this.emotes = {};
    this.pose = standing();
    this.mood = 'idle';
    this.now = null; // the emote being shown: {e, t, once}
    this.yaw = this.turnTo = 0;
    this.head = [0, 0];
    this.touch = performance.now();
    this.hello = 0;
    this.stroke = 0;
    this.strokeTo = 0;
    this.birth = performance.now() / 1000;
    this.hearts = [];
    this.bind();
    const tick = (ms) => { this.frame(ms); requestAnimationFrame(tick); };
    requestAnimationFrame(tick);
  }

  setup() {
    const gl = this.gl, make = (type, src) => { const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s); if (!gl.getShaderParameter(s, gl.COMPILE_STATUS) && !gl.isContextLost()) throw new Error(gl.getShaderInfoLog(s)); return s; };
    const pr = (this.program = gl.createProgram());
    gl.attachShader(pr, make(gl.VERTEX_SHADER, VERT));
    gl.attachShader(pr, make(gl.FRAGMENT_SHADER, FRAG));
    gl.linkProgram(pr);
    gl.useProgram(pr);
    this.buffer = gl.createBuffer();
    gl.bindBuffer(gl.ARRAY_BUFFER, this.buffer);
    for (const [name, size, off] of [['p', 3, 0], ['uv', 2, 12], ['n', 3, 20]]) { const l = gl.getAttribLocation(pr, name); gl.enableVertexAttribArray(l); gl.vertexAttribPointer(l, size, gl.FLOAT, false, 32, off); }
    this.u = Object.fromEntries(['cam', 'lens', 'look', 't'].map((n) => [n, gl.getUniformLocation(pr, n)]));
    gl.enable(gl.DEPTH_TEST);
    gl.depthFunc(gl.LEQUAL);
    gl.enable(gl.BLEND);
    gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
    const draw = (w, paint) => { const c = document.createElement('canvas'); c.width = c.height = w; paint(c.getContext('2d')); return this.texture(c, true); };
    this.shadow = draw(64, (g) => { const r = g.createRadialGradient(32, 32, 0, 32, 32, 32); r.addColorStop(0, 'rgba(0,0,0,.62)'); r.addColorStop(0.55, 'rgba(0,0,0,.3)'); r.addColorStop(1, 'rgba(0,0,0,0)'); g.fillStyle = r; g.fillRect(0, 0, 64, 64); });
    this.heart = draw(8, (g) => {
      const rows = ['.##.##..', '#o####..', '#######.', '.#####..', '..###...', '...#....'];
      rows.forEach((row, y) => [...row].forEach((c, x) => { if (c !== '.') { g.fillStyle = c === 'o' ? '#ffb3bd' : '#ff3d55'; g.fillRect(x, y + 1, 1, 1); } }));
    });
  }

  texture(image, soft) {
    const gl = this.gl, t = gl.createTexture();
    gl.bindTexture(gl.TEXTURE_2D, t);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, image);
    for (const [k, v] of [[gl.TEXTURE_MIN_FILTER, soft ? gl.LINEAR : gl.NEAREST], [gl.TEXTURE_MAG_FILTER, soft === true && image.width > 8 ? gl.LINEAR : gl.NEAREST], [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE]]) gl.texParameteri(gl.TEXTURE_2D, k, v);
    return t;
  }

  /* ---- what it looks like ---- */
  setSkin(image, slim) { if (image) { this.skin = image; this.slim = slim; this.skinChanged = true; } }

  async setOutfit(outfit) {
    const worn = {};
    for (const [slot, o] of Object.entries(outfit)) {
      try {
        const image = new Image();
        image.src = o.picture;
        await image.decode();
        const w = { id: o.id, image, texture: this.texture(image), frames: o.frames, frameMs: o.frameMs, glow: false };
        if (o.model) {
          w.head = o.model.attach === 'head';
          w.glow = o.model.cubes.some((c) => (c.anim || []).includes('glow'));
          if (['extra', 'body', 'hands', 'feet'].includes(slot)) w.rig = rigOf(o.model);
          else w.item = new Item(o.model);
          w.pet = w.rig?.find((r) => r.item.pet)?.item.pet || null;
        }
        worn[slot] = w;
      } catch { /* a broken item is not worn */ }
    }
    for (const w of Object.values(this.worn)) this.gl.deleteTexture(w.texture);
    this.worn = worn;
  }

  /* ---- what it does ---- */
  async get(id) {
    if (this.emotes[id] === undefined) this.emotes[id] = this.load(id).then((o) => (o ? new Emote(o) : null)).catch(() => null);
    const e = await this.emotes[id];
    if (!e) delete this.emotes[id];
    return e;
  }

  /** Starts an emote, going over to it softly. `once`: back to standing when it is over. */
  async play(id, once = true) {
    const want = (this.want = {});
    const e = await this.get(id);
    if (this.want !== want) return false;
    if (e) this.show({ e, t: 0, once, id });
    return !!e;
  }

  show(next) { this.from = this.shown || this.pose; this.fromSpot = this.lastSpot; this.blend = 0; this.now = next; }

  stand() { this.want = null; if (this.now) this.show(null); }

  setMood(mood) {
    if (mood === this.mood) return;
    this.mood = mood;
    this.touch = performance.now();
    if (mood === 'dance' && !this.still) this.dance(); else this.stand();
  }

  dance() {
    this.bag = this.bag?.length ? this.bag : [...DANCES].sort(() => Math.random() - 0.5);
    this.play(this.bag.pop(), false);
  }

  poke(what) {
    this.touch = performance.now();
    if (this.mood !== 'idle' || (this.now && this.now.once && !/^(sit|lie)$/.test(this.now.id))) return;
    if (what === 'pet' && PETTING[this.worn.extra?.id]) return this.play(PETTING[this.worn.extra.id]);
    if (what === 'cat') return this.play('cat');
    return this.play(HELLOS[this.hello++ % HELLOS.length]);
  }

  /* ---- the mouse ---- */
  bind() {
    const c = this.canvas;
    addEventListener('pointermove', (e) => { this.mouse = [e.clientX, e.clientY]; if (this.drag) this.turnTo = this.drag.yaw + (e.clientX - this.drag.x) * 0.012; });
    document.addEventListener('mouseleave', () => { this.mouse = null; });
    c.addEventListener('pointermove', (e) => {
      const over = this.over(e);
      c.style.cursor = over ? 'pointer' : 'grab';
      this.strokeTo = !this.drag && (over === 'pet' || over === 'cat') ? 1 : 0;
      this.stroked = over;
      this.rub = clamp((this.rub || 0) + e.movementX * 0.05, -1, 1);
      if (over) this.touch = performance.now();
    });
    c.addEventListener('pointerleave', () => { this.strokeTo = 0; });
    c.addEventListener('pointerdown', (e) => { this.drag = { x: e.clientX, yaw: this.yaw, over: this.over(e) }; c.setPointerCapture(e.pointerId); });
    const up = (e) => {
      const d = this.drag;
      this.drag = null;
      this.release = performance.now();
      if (d && e.type === 'pointerup' && Math.abs(e.clientX - d.x) < 5 && d.over) this.poke(d.over);
    };
    c.addEventListener('pointerup', up);
    c.addEventListener('pointercancel', up);
  }

  /** What is under the mouse: 'pet', 'cat', 'body' or null. */
  over(e) {
    const r = this.canvas.getBoundingClientRect(), x = e.clientX - r.left, y = e.clientY - r.top;
    for (const [name, b] of [['pet', this.petBox], ['cat', this.catBox], ['body', this.bodyBox]]) if (b && x > b[0] && y > b[1] && x < b[2] && y < b[3]) return name;
    return null;
  }

  /** The box on the canvas around the corners of a batch, from its first `from` numbers on. */
  bounds(batch) {
    if (!batch || !batch.v.length) return null;
    const b = [1e9, 1e9, -1e9, -1e9], w = this.canvas.clientWidth, h = this.canvas.clientHeight, [c, s, pc, ps] = this.cam, l = this.lens;
    for (let i = 0; i < batch.v.length; i += 8) {
      const X = batch.v[i], Y = 24 - batch.v[i + 1] - l[3], Z = -batch.v[i + 2];
      const rx = X * c + Z * s, rz = Z * c - X * s, y = Y * pc - rz * ps, d = l[2] - (Y * ps + rz * pc);
      const px = ((rx * l[0]) / d + 1) * 0.5 * w, py = (1 - (y * l[1]) / d) * 0.5 * h;
      if (px < b[0]) b[0] = px; if (py < b[1]) b[1] = py; if (px > b[2]) b[2] = px; if (py > b[3]) b[3] = py;
    }
    return b;
  }

  /* ---- every frame ---- */
  idle(t) {
    const p = standing(), b = Math.sin(t * 1.9);
    const sway = Math.sin(t * 0.8), arm = (bone, side) => {
      const q = qeuler(0.05 * Math.sin(t * 1.3 + side), 0, side * (0.075 + 0.03 * b));
      p.bones[bone].splice(3, 4, ...q);
      const e = add(p.bones[bone], qrot(q, [0, 4, 0])), q2 = qmul(q, qaxis(1, 0, 0, -0.1 - 0.03 * b));
      p.bones[bone + 1] = [...e, ...q2];
    };
    arm(2, 1); arm(4, -1);
    p.bones[1].splice(3, 4, ...qaxis(0, 0, 1, 0.012 * sway));
    return p;
  }

  /** The game broke: both hands on the head, which shakes. */
  sorrow(t) {
    const p = standing(), shake = Math.sin(t * 5.2) * 0.32 * (0.6 + 0.4 * Math.sin(t * 0.9)), rock = 0.05 * Math.sin(t * 2.6);
    const lean = qaxis(1, 0, 0, 0.16 + rock);
    const hip = [0, 12, 0], up = (v) => add(hip, qrot(lean, sub(v, hip)));
    p.bones[1] = [...up([0, 0, 0]), ...lean];
    const head = qmul(lean, qeuler(0.28, shake, 0));
    p.bones[0] = [...up([0, 0, 0]), ...head];
    for (const [bone, side] of [[2, -1], [4, 1]]) {
      const shoulder = up([side * 6, 2, 0]), hand = add(up([0, 0, 0]), qrot(head, [side * 4.6, -6.6, -1.5]));
      // the elbow of an arm of 4 and 6 pixels that ends at the hand
      const d = sub(hand, shoulder), len = Math.min(9.6, Math.hypot(...d)), dir = unit(d), a = (16 - 36 + len * len) / (2 * len), out = Math.sqrt(Math.max(0, 16 - a * a));
      let pole = [side * 1, 0.15, -0.35];
      pole = unit(sub(pole, mul(dir, dot(pole, dir))));
      const elbow = add(shoulder, add(mul(dir, a), mul(pole, out)));
      p.bones[bone] = [...shoulder, ...qbetween([0, 1, 0], unit(sub(elbow, shoulder)))];
      p.bones[bone + 1] = [...elbow, ...qbetween([0, 1, 0], unit(sub(hand, elbow)))];
    }
    return p;
  }

  frame(ms) {
    const c = this.canvas;
    if (this.lost || !this.skin || document.hidden || !c.clientWidth || !c.closest('.page.active')) { this.last = ms; return; }
    // the game needs the computer more; and nobody needs 144 pictures a second of this
    const every = this.mood === 'playing' ? 66 : 15;
    if (ms - (this.last || 0) < every) return;
    const dt = Math.min(0.1, (ms - (this.last || ms)) / 1000);
    this.last = ms;
    const t = this.still ? 0.3 : ms / 1000 - this.birth + 0.4;
    this.step(dt, t, ms);
    this.render(t);
  }

  step(dt, t, ms) {
    let n = this.now;
    if (n) {
      n.t += dt;
      const over = n.e.loop >= 0 ? this.mood === 'dance' && n.t > Math.max(n.e.length, 11) : n.t > n.e.length - 0.3;
      if (over && !n.left) { n.left = true; if (this.mood === 'dance') this.dance(); else if (n.once) this.stand(); }
      n = this.now;
    }
    // nothing happens for a while: it sits down, later it lies down
    const bored = (performance.now() - this.touch) / 1000;
    if (this.mood === 'idle' && !this.still) {
      const id = n?.id;
      if (!n && bored > 40 && !this.waiting) { this.waiting = true; this.play('sit').finally(() => { this.waiting = false; if (!this.now) this.touch = performance.now(); }); }
      if (id === 'sit' && bored > 110) this.play('lie');
      if ((id === 'sit' || id === 'lie') && bored < 1 && n.t > 1.5) this.stand();
    }
    const base = n ? poseOf(n.e, n.t) : this.mood === 'crash' ? this.sorrow(t) : this.idle(t);
    this.look(base, n, dt);
    this.blend = Math.min(1, (this.blend ?? 1) + dt / 0.45);
    const k = smooth(this.blend);
    this.shown = this.from && k < 1 ? mixPose(this.from, base, k) : base;

    // it faces the player and comes back after being turned
    if (!this.drag && ms - (this.release || 0) > 2500) { this.turnTo -= 2 * Math.PI * Math.round(this.turnTo / (2 * Math.PI)); this.turnTo *= Math.exp(-dt * 3); }
    if (!this.drag && Math.abs(this.yaw - this.turnTo) > Math.PI) this.yaw = this.turnTo + ((this.yaw - this.turnTo) % (2 * Math.PI));
    this.yaw += (this.turnTo - this.yaw) * (1 - Math.exp(-dt * 14));
    this.stroke += (this.strokeTo - this.stroke) * (1 - Math.exp(-dt * 7));
    this.rub = (this.rub || 0) * Math.exp(-dt * 2);
  }

  /** The head follows the mouse, unless an emote needs it. */
  look(pose, n, dt) {
    let yaw = 0, pitch = 0;
    if (this.mouse && !this.still && !this.drag && this.mood !== 'crash') {
      const r = this.canvas.getBoundingClientRect();
      yaw = Math.atan2(this.mouse[0] - r.left - r.width / 2, 420);
      pitch = Math.atan2(this.mouse[1] - r.top - r.height * 0.3, 520);
    }
    const free = !n ? 1 : n.id === 'sit' ? 0.7 : 0, k = 1 - Math.exp(-dt * 6);
    this.head[0] += (clamp(yaw, -0.85, 0.85) * free - this.head[0]) * k;
    this.head[1] += (clamp(pitch, -0.45, 0.5) * free - this.head[1]) * k;
    const h = pose.bones[0], q = qmul(h.slice(3), qeuler(this.head[1], -this.head[0], 0));
    pose.bones[0] = [h[0], h[1], h[2], ...q];
  }

  render(t) {
    const gl = this.gl, c = this.canvas, ratio = Math.min(2, devicePixelRatio || 1), w = Math.round(c.clientWidth * ratio), hgt = Math.round(c.clientHeight * ratio);
    if (c.width !== w || c.height !== hgt) { c.width = w; c.height = hgt; }
    if (this.skinChanged) { if (this.skinTexture) gl.deleteTexture(this.skinTexture); this.skinTexture = this.texture(this.skin); this.skinChanged = false; }
    gl.viewport(0, 0, w, hgt);
    gl.clearColor(0, 0, 0, 0);
    gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
    const yaw = this.yaw + 0.3, tilt = 0.13, far = 120, zoom = Math.min(far / 22, (far / 17) * ((c.clientWidth - 140) / c.clientHeight));
    this.cam = [Math.cos(yaw), Math.sin(yaw), Math.cos(tilt), Math.sin(tilt)];
    this.lens = [(zoom * hgt) / w, zoom, far, 18.5];
    gl.uniform4fv(this.u.cam, this.cam);
    gl.uniform4fv(this.u.lens, this.lens);

    const pose = this.shown, old = this.skin.height * 2 === this.skin.width, th = old ? 32 : 64;
    // --- shadow ---
    const body = pose.bones[1], middle = add(body, qrot(body.slice(3), [0, 9, 0])), floor = 24.05, size = 9.5 + Math.abs(qrot(body.slice(3), [0, 1, 0])[2]) * 5;
    const sh = new Batch();
    sh.face([[middle[0] - size, floor, middle[2] - size], [middle[0] - size, floor, middle[2] + size], [middle[0] + size, floor, middle[2] + size], [middle[0] + size, floor, middle[2] - size]], [0, 0, 1, 1]);
    gl.depthMask(false);
    this.paint(sh, this.shadow, 1, clamp(1.15 - (24 - middle[1]) / 40, 0.3, 1));
    gl.depthMask(true);

    // --- the player ---
    const skin = new Batch();
    skin.th = th;
    const hs = [pose.headScale, pose.headScale, pose.headScale];
    const headPlace = inside(HERE, pose.bones[0], pose.bones[0].slice(3), hs), bodyPlace = inside(HERE, body, body.slice(3), [1, 1, 1]);
    const box = (place, u, v, bw, bh, bd, x, y, z, g) => { for (const f of boxFaces([x - g, y - g, z - g], [x + bw + g, y + bh + g, z + bd + g], u, v, bw, bh, bd, 64, th)) skin.face(f.at.map((p) => at(place, p)), f.uv); };
    box(bodyPlace, 16, 16, 8, 12, 4, -4, 0, -2, 0);
    if (!old) box(bodyPlace, 16, 32, 8, 12, 4, -4, 0, -2, 0.25);
    const aw = this.slim && !old ? 3 : 4;
    limb(skin, HERE, pose, 2, 0, aw === 3 ? -1 : -2, aw, pose.armThin, 40, 16, 40, 32, old, false);
    limb(skin, HERE, pose, 4, 0, -2, aw, pose.armThin, old ? 40 : 32, old ? 16 : 48, 48, 48, old, old);
    limb(skin, HERE, pose, 6, 2, -2, 4, pose.legThin, 0, 16, 0, 32, old, false);
    limb(skin, HERE, pose, 8, 2, -2, 4, pose.legThin, old ? 0 : 16, old ? 16 : 48, 0, 48, old, old);
    box(headPlace, 0, 0, 8, 8, 8, -4, -8, -4, 0);
    box(headPlace, 32, 0, 8, 8, 8, -4, -8, -4, 0.4);
    this.paint(skin, this.skinTexture);
    this.bodyBox = this.bounds(skin);

    // --- what is worn ---
    this.petBox = this.catBox = null;
    const n = this.now, soft = smooth(this.blend ?? 1);
    for (const [slot, o] of Object.entries(this.worn)) {
      const b = new Batch();
      if (slot === 'cape') { this.cape(b, o, bodyPlace, pose, t); this.paint(b, o.texture); continue; }
      if (o.item) {
        const held = n && n.e.takes === o.id;
        o.item.feel = held ? n.e.feel(n.t) : null;
        o.item.stroke = !n && this.stroked === 'cat' ? this.stroke : 0;
        o.item.animate(t);
        let spot = o.head ? pose.bones[0] : body;
        if (held) spot = mixBone(this.fromHat || spot, n.e.sample(n.t, 0, n.e.hat, 1), soft);
        else if (this.lastHat && soft < 1) spot = mixBone(this.lastHat, spot, soft);
        if (o.head) { if (held) { if (soft >= 1) this.fromHat = null; this.lastHat = spot; } else { this.fromHat = spot; if (soft >= 1) this.lastHat = null; } }
        o.item.root.draw(inside(HERE, spot, spot.slice(3), o.head ? hs : [1, 1, 1]), b);
        this.paint(b, o.texture, o.glow ? 1 : 0);
        if (o.id === 'm-cat') this.catBox = this.bounds(b);
        continue;
      }
      const flames = new Batch();
      for (const { bone, item } of o.rig || []) {
        let spot = pose.bones[bone];
        Pet.feel = null; Pet.headTurn = 0; Pet.armSwing = 0;
        if (item.pet) {
          if (n && n.e.extra) { if (n.e.takes === 'pet') { spot = n.e.sample(n.t, 0, n.e.hat, 1); Pet.feel = n.e.feel(n.t); } else spot = body; }
          else if (n || this.mood === 'crash') { const s = petSpot(pose); spot = s.at; Pet.feel = [Math.max(s.air, 0.001), 0, 0, s.air, 0, s.air, 0, 0, 0]; }
          else {
            Pet.headTurn = -this.head[0];
            if (this.stroked === 'pet' && this.stroke > 0.01) Pet.feel = [this.stroke, this.stroke, clamp(this.rub + 0.4 * Math.sin(t * 4), -1, 1), 0, 0, 0, 0, 0, 0];
          }
          if (this.fromSpot && soft < 1) spot = mixBone(this.fromSpot, spot, soft);
          this.lastSpot = spot;
        }
        item.animate(t);
        Pet.feel = null; Pet.headTurn = 0;
        const rest = item.pet ? [0, 0, 0] : REST[bone], place = inside(HERE, spot, spot.slice(3), [1, 1, 1]);
        const shift = { m: place.m, t: at(place, mul(rest, -1)) };
        if (item.pet instanceof DragonPet) {
          const fires = Object.entries(item.pet.pivots).filter(([k]) => k.startsWith('dfire')).map(([, p]) => p), lit = fires.map((p) => p.visible);
          fires.forEach((p) => { p.visible = false; });
          item.root.draw(shift, b);
          fires.forEach((p, i) => { p.visible = lit[i]; });
          this.flamesOnly(item.root, shift, flames, fires);
        } else item.root.draw(shift, b);
      }
      this.paint(b, o.texture, o.glow ? 1 : 0);
      if (flames.v.length) this.paint(flames, o.texture, 1);
      if (o.pet) this.petBox = this.bounds(b);
    }
    this.love(n, t);
  }

  /** Draws only what hangs on the given parts. */
  flamesOnly(part, place, out, wanted) {
    if (!part.visible) return;
    if (wanted.includes(part)) { part.draw(place, out); return; }
    const p = inside(place, [part.x, part.y, part.z], part.q || qeuler(part.xRot, part.yRot, part.zRot), [part.xScale, part.yScale, part.zScale]);
    for (const k of part.kids) this.flamesOnly(k, p, out, wanted);
  }

  cape(b, o, place, pose, t) {
    const dancing = this.now && !/^(sit|lie)$/.test(this.now.id), swing = 0.12 + 0.05 * Math.sin(t * 1.6) + (dancing ? 0.16 + 0.1 * Math.sin(t * 6) : 0);
    const p = inside(place, [0, 0, 2], qmul(qaxis(1, 0, 0, swing), qaxis(0, 1, 0, Math.PI)), [1, 1, 1]);
    const frame = o.frames > 1 ? Math.floor((performance.now() / o.frameMs) % o.frames) : 0;
    for (const f of boxFaces([-5, 0, -1], [5, 16, 0], 0, 0, 10, 16, 1, 64, 32 * o.frames)) b.face(f.at.map((v) => at(p, v)), [f.uv[0], f.uv[1] + frame / o.frames, f.uv[2], f.uv[3] + frame / o.frames]);
  }

  /** Hearts while an animal is stroked: during the emote where it says so, or under the mouse. */
  love(n, t) {
    const h = n && n.e.hearts, mine = h && n.t > h[0] && n.t < h[1];
    const box = this.stroke > 0.6 && !n ? this.stroked : null;
    if ((mine || box) && t - (this.lastHeart || 0) > (mine ? 0.28 : 0.45)) {
      this.lastHeart = t;
      const from = mine ? [h[2], h[3], h[4]] : box === 'cat' ? [0, -14, -3] : [-6.6, -7, -2];
      this.hearts.push({ t, at: add(from, [(Math.random() - 0.5) * 5, 0, (Math.random() - 0.5) * 2]) });
    }
    this.hearts = this.hearts.filter((p) => t - p.t < 1.1);
    if (!this.hearts.length) return;
    const b = new Batch(), [cs, sn] = this.cam;
    for (const p of this.hearts) {
      const a = (t - p.t) / 1.1, s = 1.5 * Math.min(1, a * 6) * (1 - 0.5 * a), c = [p.at[0], p.at[1] - 6 * a, p.at[2]], x = [cs * s, 0, -sn * s];
      b.face([[c[0] - x[0], c[1] - s, c[2] - x[2]], [c[0] - x[0], c[1] + s, c[2] - x[2]], [c[0] + x[0], c[1] + s, c[2] + x[2]], [c[0] + x[0], c[1] - s, c[2] + x[2]]], [0, 0, 1, 1]);
    }
    this.paint(b, this.heart, 1);
  }

  paint(batch, texture, bright = 0, alpha = 1) {
    if (!batch.v.length) return;
    const gl = this.gl;
    gl.bindTexture(gl.TEXTURE_2D, texture);
    gl.uniform2f(this.u.look, bright, alpha);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(batch.v), gl.DYNAMIC_DRAW);
    gl.drawArrays(gl.TRIANGLES, 0, batch.v.length / 8);
  }
};
})();
