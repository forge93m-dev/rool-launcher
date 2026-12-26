/* Dances: what can be danced (data/emotes/<id>.json, no sound: players bring their own songs) and who is dancing right now. */
const fs = require('fs');
const path = require('path');

const MAX_MS = 60_000; // a dance nobody stopped (the game was closed) is forgotten after this
const LOOP_MS = 15 * 60_000; // sitting and lying go on much longer

module.exports = function emotes(dataDir) {
  const dir = path.join(dataDir, 'emotes');
  fs.mkdirSync(dir, { recursive: true });
  const dancing = new Map(); // lower-case name -> {name, id, since}

  const has = (id) => /^[a-z0-9_-]{1,32}$/.test(id) && fs.existsSync(path.join(dir, id + '.json'));

  function list() {
    const out = [];
    if (!fs.existsSync(dir)) return out; // a server without dances
    for (const f of fs.readdirSync(dir).sort()) {
      const id = f.slice(0, -5);
      if (!f.endsWith('.json') || !has(id)) continue;
      try {
        const e = JSON.parse(fs.readFileSync(path.join(dir, f), 'utf8'));
        if (e.draft || e.partOf) continue; // not shown to players yet, or only the friend's half of a dance for two
        out.push({ id, name: String(e.name || id), sound: false });
      } catch { /* a broken file is not offered */ }
    }
    return out;
  }

  const file = (id) => (has(id) ? fs.readFileSync(path.join(dir, id + '.json')) : null);

  const alive = (key) => {
    const d = dancing.get(key);
    return d && Date.now() - d.since <= d.max ? d : null;
  };

  /** Who has joined this player's dance for two, or null. */
  function partnerOf(key) {
    for (const [k, d] of dancing) if (d.with && d.with.toLowerCase() === key && alive(k)) return k;
    return null;
  }

  /** id null stops the dance. `host`: whose dance is joined, for two or the same one alongside; the friend then keeps the host's time. */
  function set(name, id, host) {
    const key = name.toLowerCase();
    if (id === null || id === undefined) {
      const partner = partnerOf(key);
      if (partner) dancing.delete(partner);
      dancing.delete(key);
      return true;
    }
    if (!has(id)) return false;
    let e = {};
    try { e = JSON.parse(fs.readFileSync(path.join(dir, id + '.json'), 'utf8')); } catch { /* broken: the short time */ }
    if (host) {
      const h = alive(host.toLowerCase());
      if (h && host.toLowerCase() !== key && h.id === id && !e.partOf && !e.partner && !e.draft) { // dancing along: the same dance in the same time
        const partner = partnerOf(key);
        if (partner) dancing.delete(partner);
        dancing.set(key, { name, id, since: h.since, max: h.max });
        return true;
      }
      const taken = partnerOf(host.toLowerCase());
      if (!h || host.toLowerCase() === key || h.with || e.partOf !== h.id || (taken && taken !== key)) return false;
      dancing.set(key, { name, id, since: h.since, max: h.max, with: h.name });
      return true;
    }
    if (e.partOf || e.draft) return false;
    const partner = partnerOf(key);
    if (partner) dancing.delete(partner);
    dancing.set(key, { name, id, since: Date.now(), max: e.loop !== undefined ? LOOP_MS : MAX_MS });
    return true;
  }

  /** {Name: {id, ms, with}} - ms is how long the dance has been going, so everyone sees the same moment of it. */
  function who(names) {
    const out = {};
    for (const n of names) {
      const d = dancing.get(n.toLowerCase());
      if (!d) continue;
      const ms = Date.now() - d.since;
      if (ms > d.max) dancing.delete(n.toLowerCase());
      else out[d.name] = d.with ? { id: d.id, ms, with: d.with } : { id: d.id, ms };
    }
    return out;
  }

  return { list, file, set, who };
};
