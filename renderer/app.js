'use strict';
/* global api */

/* ------------------------------------------------------------------ utils */
const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];
function h(tag, props = {}, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(props || {})) {
    if (v === false || v == null) continue;
    if (k === 'class') el.className = v;
    else if (k === 'style') el.style.cssText = v;
    else if (k.startsWith('on')) el.addEventListener(k.slice(2).toLowerCase(), v);
    else if (k === 'html') el.innerHTML = v; // only ever static icon markup
    else el.setAttribute(k, v === true ? '' : v);
  }
  // A clickable card that is not a real button still has to work with the keyboard.
  if (props && props.onClick && !['button', 'a', 'input', 'select', 'textarea', 'label', 'summary'].includes(tag) && !el.hasAttribute('tabindex')) {
    el.setAttribute('tabindex', '0');
    if (!el.hasAttribute('role')) el.setAttribute('role', 'button');
    el.addEventListener('keydown', (e) => {
      if (e.target === el && (e.key === 'Enter' || e.key === ' ')) { e.preventDefault(); el.click(); }
    });
  }
  for (const kid of kids.flat()) if (kid != null && kid !== false) el.append(kid.nodeType ? kid : document.createTextNode(kid));
  return el;
}

// Loading placeholders: shapes that look like the content that is coming, with a soft shimmer.
function skeletons(n = 6, kind = 'list') {
  return h('div', { class: kind === 'grid' ? 'skel-grid' : 'skel-list', 'aria-busy': 'true', 'aria-label': 'Loading' },
    Array.from({ length: n }, (_, i) => h('div', { class: 'skel' + (kind === 'grid' ? ' tall' : ''), style: `--i:${i}` })));
}
const ICON = {
  heart: '<svg viewBox="0 0 24 24"><path d="M12 20s-7.5-4.6-7.5-10A4.2 4.2 0 0112 7.6 4.2 4.2 0 0119.5 10c0 5.4-7.5 10-7.5 10z"/></svg>',
  clock: '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/></svg>',
  cube: '<svg viewBox="0 0 24 24"><path d="M12 2.8l8 4.6v9.2l-8 4.6-8-4.6V7.4z"/><path d="M12 12l8-4.6M12 12L4 7.4M12 12v9.2"/></svg>',
  play: '<svg viewBox="0 0 24 24"><path d="M7 4.5v15l12-7.5z"/></svg>',
  stop: '<svg viewBox="0 0 24 24"><rect x="6" y="6" width="12" height="12" rx="2.5"/></svg>',
  left: '<svg viewBox="0 0 24 24"><path d="M15 5l-7 7 7 7"/></svg>',
  right: '<svg viewBox="0 0 24 24"><path d="M9 5l7 7-7 7"/></svg>',
  plus: '<svg viewBox="0 0 24 24"><path d="M12 5v14M5 12h14"/></svg>',
  edit: '<svg viewBox="0 0 24 24"><path d="M4 20h4L19 9l-4-4L4 16z"/></svg>',
  folder: '<svg viewBox="0 0 24 24"><path d="M3.5 7.5a2 2 0 012-2H10l2 2.5h6.5a2 2 0 012 2v7a2 2 0 01-2 2h-13a2 2 0 01-2-2z"/></svg>',
  trash: '<svg viewBox="0 0 24 24"><path d="M4 7h16M10 11v6M14 11v6M6 7l1 12a2 2 0 002 2h6a2 2 0 002-2l1-12M9 7V4h6v3"/></svg>',
  chevron: '<svg viewBox="0 0 24 24"><path d="M6 9l6 6 6-6"/></svg>',
  copy: '<svg viewBox="0 0 24 24"><rect x="8.5" y="8.5" width="11" height="11" rx="2.5"/><path d="M15.5 8.5v-2a2 2 0 00-2-2h-7a2 2 0 00-2 2v7a2 2 0 002 2h2"/></svg>',
  backup: '<svg viewBox="0 0 24 24"><path d="M4 7h16v3H4zM5.5 10v8a1.5 1.5 0 001.5 1.5h10a1.5 1.5 0 001.5-1.5v-8M10 14h4"/></svg>',
  mods: '<svg viewBox="0 0 24 24"><path d="M9 4a2 2 0 114 0v1h3a1 1 0 011 1v3h1a2 2 0 110 4h-1v3a1 1 0 01-1 1h-3v-1a2 2 0 10-4 0v1H6a1 1 0 01-1-1v-3H4a2 2 0 110-4h1V6a1 1 0 011-1h3z"/></svg>',
};
const LOADER_NAME = { vanilla: 'Vanilla', fabric: 'Fabric', forge: 'Forge', neoforge: 'NeoForge' };
Object.assign(ICON, {
  search: '<svg viewBox="0 0 24 24"><circle cx="10.5" cy="10.5" r="6"/><path d="M15 15l5 5"/></svg>',
  share: '<svg viewBox="0 0 24 24"><circle cx="6" cy="12" r="2.5"/><circle cx="18" cy="6" r="2.5"/><circle cx="18" cy="18" r="2.5"/><path d="M8.2 10.8l7.6-3.6M8.2 13.2l7.6 3.6"/></svg>',
  download: '<svg viewBox="0 0 24 24"><path d="M12 4v11M7 11l5 5 5-5M5 20h14"/></svg>',
  refresh: '<svg viewBox="0 0 24 24"><path d="M20 11a8 8 0 10-2.3 5.7M20 4v7h-7"/></svg>',
  close: '<svg viewBox="0 0 24 24"><path d="M6 6l12 12M18 6L6 18"/></svg>',
  check: '<svg viewBox="0 0 24 24"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>',
  warn: '<svg viewBox="0 0 24 24"><path d="M12 4l9 16H3z"/><path d="M12 10v4M12 17v.5"/></svg>',
});
const icon = (n) => h('span', { html: ICON[n], style: 'display:contents' });
const cleanErr = (e) => String(e && e.message ? e.message : e).replace(/^Error invoking remote method '[^']*': (Error: )?/, '');
const fmtBytes = (n) => (n > 1048576 ? (n / 1048576).toFixed(1) + ' MB/s' : Math.round(n / 1024) + ' KB/s');
const hueOf = (s) => { let x = 0; for (const c of s) x = (x * 31 + c.charCodeAt(0)) % 360; return x; };
// "2 h 15 m" for the time spent in the game; empty when there is none yet
function fmtPlay(ms) {
  if (!ms || ms < 60000) return '';
  const m = Math.floor(ms / 60000);
  if (m < 60) return m + ' m';
  const hrs = Math.floor(m / 60);
  return hrs < 100 ? hrs + ' h ' + String(m % 60).padStart(2, '0') + ' m' : hrs + ' h';
}

function ago(t) {
  if (!t) return 'Never played';
  const m = Math.floor((Date.now() - t) / 60000);
  if (m < 1) return 'Played just now';
  if (m < 60) return `Played ${m}m ago`;
  if (m < 1440) return `Played ${Math.floor(m / 60)}h ago`;
  return `Played ${Math.floor(m / 1440)}d ago`;
}

/* ------------------------------------------------------------------ state */
const S = { cfg: null, status: 'idle', versions: null, page: 'play', totalMem: 8192, hue: 150 };
const selected = () => S.cfg.profiles.find((p) => p.id === S.cfg.selected) || S.cfg.profiles[0] || null;
const verType = (p) => {
  if (p.version === 'latest') return 'latest';
  const v = S.versions && S.versions.versions.find((x) => x.id === p.version);
  return v ? (v.type === 'release' ? 'release' : v.type === 'snapshot' ? 'snapshot' : 'old') : '';
};
const verLabel = (p) => (p.version === 'latest' ? 'Latest release' + (S.versions ? ` (${S.versions.latest.release})` : '') : p.version) + (p.loader && p.loader !== 'vanilla' ? ' · ' + (p.roolClient ? 'Rool Client' : LOADER_NAME[p.loader]) : '');

function toast(msg, kind = 'info', ms = 4500) {
  const t = h('div', { class: 'toast ' + kind }, msg);
  $('#toasts').append(t);
  setTimeout(() => { t.classList.add('out'); setTimeout(() => t.remove(), 300); }, ms);
}

async function loadVersions() {
  if (S.versions) return S.versions;
  S.versions = await api.versions();
  return S.versions;
}

function setHue(hue) {
  S.hue = hue;
  document.documentElement.style.setProperty('--accent-h', hue);
}

/* ----------------------------------------------------------- ripple (all) */
document.addEventListener('pointerdown', (e) => {
  const b = e.target.closest('.btn, .play-btn');
  if (!b) return;
  const r = b.getBoundingClientRect();
  const size = Math.max(r.width, r.height) * 2;
  const rp = h('span', { class: 'ripple', style: `width:${size}px;height:${size}px;left:${e.clientX - r.left - size / 2}px;top:${e.clientY - r.top - size / 2}px` });
  b.append(rp);
  setTimeout(() => rp.remove(), 700);
});

/* ---------------------------------------------------------------- updates */
// A banner when a newer launcher is released on GitHub. One click downloads it, installs it and restarts the launcher.
async function checkForUpdates() {
  let info;
  try { info = await api.checkUpdates(); } catch { return; }
  const old = document.getElementById('update-banner');
  if (old && old.dataset.busy) return; // do not replace the banner while an update is installing
  if (old) old.remove();
  if (!info || !info.available) return;
  const label = h('span', {}, h('b', {}, 'Rool Launcher ' + info.latest + ' is available'), info.notes ? ' · ' + info.notes : '');
  const btn = h('button', { class: 'btn sm primary', onClick: install }, info.canInstall ? 'Update now' : 'Download');
  const banner = h('div', { id: 'update-banner', role: 'status' }, label, btn,
    h('button', { class: 'icon-btn', 'aria-label': 'Dismiss', onClick: () => { if (!banner.dataset.busy) banner.remove(); } }, icon('close')));
  async function install() {
    banner.dataset.busy = '1';
    btn.disabled = true;
    btn.textContent = info.canInstall ? 'Downloading…' : 'Opening…';
    const off = api.onUpdateProgress((pct) => { btn.textContent = pct >= 100 ? 'Installing…' : 'Downloading ' + pct + '%'; });
    try {
      await api.installUpdate(); // on success the launcher closes and the installer restarts it
      if (!info.canInstall) { delete banner.dataset.busy; btn.disabled = false; btn.textContent = 'Download'; }
    } catch (e) {
      delete banner.dataset.busy;
      btn.disabled = false;
      btn.textContent = 'Try again';
      toast(cleanErr(e), 'error', 7000);
    } finally { off(); }
  }
  document.getElementById('app').prepend(banner);
}
setInterval(checkForUpdates, 6 * 3600 * 1000);

/* A dropdown made of our own parts (the browser's own list cannot be styled). It has a .value and fires "change" like a select. */
function dropdown(options, value, label) {
  const root = h('div', { class: 'dd' });
  const btn = h('button', { type: 'button', class: 'input dd-btn', 'aria-haspopup': 'listbox', 'aria-expanded': 'false', 'aria-label': label || 'Choose' });
  const menu = h('div', { class: 'dd-menu', role: 'listbox' });
  let current = options.some(([v]) => v === value) ? value : options.length ? options[0][0] : '';
  let at = -1;
  const labelOf = (v) => (options.find(([k]) => k === v) || ['', ''])[1];
  const paint = () => {
    btn.replaceChildren(h('span', { class: 'dd-label' }, labelOf(current)), icon('chevron'));
    menu.replaceChildren(...options.map(([v, text], i) => h('div', { class: 'dd-opt' + (v === current ? ' on' : '') + (i === at ? ' hot' : ''), role: 'option', 'aria-selected': v === current ? 'true' : 'false',
      onMouseenter: () => { at = i; hot(); }, onClick: () => choose(v) }, h('span', {}, text), v === current ? icon('check') : null)));
  };
  const hot = () => [...menu.children].forEach((c, i) => c.classList.toggle('hot', i === at));
  const close = () => { root.classList.remove('open'); btn.setAttribute('aria-expanded', 'false'); document.removeEventListener('mousedown', outside, true); };
  const outside = (e) => { if (!root.contains(e.target)) close(); };
  const open = () => {
    at = Math.max(0, options.findIndex(([v]) => v === current)); paint();
    root.classList.add('open'); btn.setAttribute('aria-expanded', 'true');
    document.addEventListener('mousedown', outside, true);
  };
  const choose = (v) => { const changed = v !== current; current = v; close(); paint(); if (changed) root.dispatchEvent(new Event('change')); };
  btn.addEventListener('click', () => (root.classList.contains('open') ? close() : open()));
  btn.addEventListener('keydown', (e) => {
    const isOpen = root.classList.contains('open');
    if (e.key === 'Escape' && isOpen) { e.preventDefault(); e.stopPropagation(); close(); }
    else if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      if (!isOpen) return open();
      at = (at + (e.key === 'ArrowDown' ? 1 : options.length - 1)) % options.length; hot();
    } else if ((e.key === 'Enter' || e.key === ' ') && isOpen) { e.preventDefault(); if (at >= 0) choose(options[at][0]); }
  });
  btn.addEventListener('blur', () => setTimeout(() => { if (!root.contains(document.activeElement)) close(); }, 120));
  Object.defineProperty(root, 'value', { get: () => current });
  root.append(btn, menu);
  paint();
  return root;
}

/* -------------------------------------------------------------- navigation */
function go(page) {
  S.page = page;
  document.body.dataset.page = page;
  $$('#dock button[data-page]').forEach((b) => b.classList.toggle('active', b.dataset.page === page));
  $$('.page').forEach((p) => p.classList.toggle('active', p.id === 'page-' + page));
  if (page === 'settings') renderSettings();
  if (page === 'mods') renderMods();
  if (page === 'packs') renderPacks();
  if (page === 'library') renderLibrary();
  if (page === 'resources') renderResources('resourcepack');
  if (page === 'shaders') renderResources('shader');
}
$$('#dock button').forEach((b) => { b.title = b.textContent.trim(); });
$('#dock').addEventListener('click', (e) => {
  const b = e.target.closest('button');
  if (!b) return;
  if (b.dataset.page) go(b.dataset.page);
  else if (b.dataset.action === 'skins') openSkinModal();
});
$('#user-chip').addEventListener('click', () => go('settings'));
$('#user-chip').addEventListener('keydown', (e) => { if (e.key === 'Enter') go('settings'); });
$$('[data-win]').forEach((b) => b.addEventListener('click', () => api.win(b.dataset.win)));

function updateUser() {
  const n = S.cfg.username;
  $('#user-name').textContent = n;
  const a = $('#user-avatar');
  a.replaceChildren();
  a.classList.toggle('has-skin', !!S.skin);
  if (S.skin) { const c = h('canvas', { class: 'avatar-head' }); drawHead(c, S.skin); a.append(c); } else a.textContent = n[0].toUpperCase();
  a.style.setProperty('--h', hueOf(n));
}

/* ------------------------------------------------------------------- PLAY */
const PLAY = {};
const STEPS = ['Version', 'Java', 'Download', 'Launch'];
const STEP_OF = { version: 0, loader: 1, java: 1, files: 2, prepare: 3, launch: 3 };

function buildPlay() {
  const root = $('#page-play');
  PLAY.kicker = h('div', { class: 'kicker' }, h('i'), h('span', {}, 'Ready to play'));
  PLAY.title = h('h2');
  PLAY.chips = h('div', { class: 'chips' });
  PLAY.btn = h('button', { class: 'play-btn idle-glow', onClick: onPlay });
  PLAY.instBtn = h('button', { class: 'btn inst-btn', onClick: (e) => { e.stopPropagation(); PLAY.profiles.classList.toggle('open'); } });
  PLAY.skinBtn = h('button', { class: 'btn', title: 'Change the skin you will have in the game', onClick: openSkinModal });
  PLAY.joinBtn = h('button', { class: 'btn', style: 'display:none', onClick: () => { const sv = S.cfg.servers.find((x) => x.id === S.cfg.lastServer); if (sv) joinServer(sv); } });
  PLAY.worldBtn = h('button', { class: 'btn', style: 'display:none', onClick: continueWorld });
  PLAY.pLabel = h('b', {}, 'Starting');
  PLAY.pInfo = h('span');
  PLAY.bar = h('div', { class: 'bar' }, h('i'));
  PLAY.steps = h('div', { class: 'steps' }, STEPS.map((s) => h('div', {}, s)));
  PLAY.progress = h('div', { class: 'progress-wrap' },
    h('div', { class: 'progress-inner' },
      h('div', { class: 'progress-card' }, h('div', { class: 'progress-top' }, PLAY.pLabel, PLAY.pInfo), PLAY.bar, PLAY.steps)));
  PLAY.log = h('div', { id: 'console-body' });
  PLAY.console = h('div', { class: 'console' },
    h('div', { class: 'console-head', onClick: () => PLAY.console.classList.toggle('open') }, h('span', {}, 'Game log'), icon('chevron')),
    PLAY.log);
  PLAY.profiles = h('section', { class: 'profiles' });
  PLAY.servers = h('section', { class: 'servers' });
  PLAY.stage = h('div', { class: 'home-figure' });
  root.append(PLAY.stage, h('div', { class: 'home' },
    h('h1', { class: 'home-logo' }, 'ROOL'),
    h('div', { class: 'home-sub' }, PLAY.kicker, PLAY.title),
    PLAY.chips,
    PLAY.btn,
    h('div', { class: 'home-row' }, h('div', { class: 'inst-wrap' }, PLAY.instBtn, PLAY.profiles), PLAY.worldBtn, PLAY.joinBtn),
    PLAY.progress, PLAY.console), PLAY.servers);
  document.addEventListener('mousedown', (e) => { if (!PLAY.profiles.contains(e.target) && !PLAY.instBtn.contains(e.target)) PLAY.profiles.classList.remove('open'); });
  renderPlay(false);
  buildFigure();
}

/* The player's own character beside the play button: see figure.js. */
function buildFigure() {
  const on = S.cfg.character !== false;
  document.body.classList.toggle('no-figure', !on);
  if (!on || PLAY.figure) return;
  const canvas = h('canvas', { 'aria-label': 'Your character' });
  PLAY.stage.replaceChildren(canvas);
  try { PLAY.figure = new Figure(canvas, (id) => api.figureEmote(id), REDUCE_MOTION); } catch { document.body.classList.add('no-figure'); return; }
  figureSkin();
  figureOutfit();
}
function figureSkin() {
  const img = S.skin || S.defSkin;
  const pref = S.cfg.armModel || 'auto';
  if (PLAY.figure && img) PLAY.figure.setSkin(img, pref === 'auto' ? !!S.defSlim : pref === 'slim');
}
async function figureOutfit() {
  if (!PLAY.figure) return;
  const name = S.cfg.username;
  const outfit = await api.figureOutfit().catch(() => null);
  if (outfit && name === S.cfg.username) PLAY.figure.setOutfit(outfit);
}

function renderPlay(animate = true) {
  const p = selected();
  if (!p) {
    PLAY.title.textContent = 'No profiles yet';
    PLAY.instBtn.replaceChildren(h('span', {}, 'Instances'), icon('chevron'));
    PLAY.chips.replaceChildren(h('div', { class: 'chip' }, 'Create a profile to start playing'));
    renderPlayButton();
    renderProfiles();
    return;
  }
  setHue(p.color);
  PLAY.instBtn.replaceChildren(h('span', {}, 'Instance: ' + p.name), icon('chevron'));
  PLAY.title.textContent = p.name;
  if (animate) { PLAY.title.classList.remove('swap'); void PLAY.title.offsetWidth; PLAY.title.classList.add('swap'); }
  PLAY.chips.replaceChildren(
    h('div', { class: 'chip' }, 'Version ', h('b', {}, verLabel(p))),
    h('div', { class: 'chip' }, h('b', {}, ago(p.lastPlayed))),
    h('div', { class: 'chip' }, h('b', {}, `${((p.ramMax || S.cfg.ramMax) / 1024).toFixed((p.ramMax || S.cfg.ramMax) % 1024 ? 1 : 0)} GB`), ' RAM'));
  renderPlayButton();
  renderProfiles();
}

function renderPlayButton() {
  const s = S.status;
  if (PLAY.skinBtn) PLAY.skinBtn.replaceChildren(icon('edit'), S.skin ? 'Change skin' : 'Choose skin');
  if (PLAY.joinBtn) {
    const last = S.cfg.servers.find((x) => x.id === S.cfg.lastServer);
    PLAY.joinBtn.style.display = last && selected() && S.status === 'idle' ? '' : 'none';
    if (last) { PLAY.joinBtn.title = 'Start the game and join ' + last.address; PLAY.joinBtn.replaceChildren(icon('play'), 'Join ' + last.name); }
  }
  showLastWorld();
  if (!selected()) {
    PLAY.btn.className = 'play-btn';
    PLAY.btn.replaceChildren(icon('plus'), 'Create profile');
    PLAY.kicker.lastChild.textContent = 'Get started';
    return;
  }
  PLAY.btn.className = 'play-btn' + (s === 'idle' ? ' idle-glow' : s === 'preparing' ? ' busy' : ' running');
  PLAY.btn.replaceChildren(icon(s === 'idle' ? 'play' : 'stop'), s === 'idle' ? 'Play' : s === 'preparing' ? 'Cancel' : 'Stop game');
  const label = s === 'idle' ? 'Ready to play' : s === 'preparing' ? 'Getting ready' : 'Playing';
  PLAY.kicker.lastChild.textContent = label;
}

// "Continue" starts the game straight in the world played last.
async function showLastWorld() {
  if (!PLAY.worldBtn) return;
  const p = selected();
  const world = p && S.status === 'idle' ? await api.lastWorld(p.id).catch(() => null) : null;
  if (selected() !== p) return; // another profile was picked meanwhile
  PLAY.world = world && S.status === 'idle' ? world : null;
  PLAY.worldBtn.style.display = PLAY.world ? '' : 'none';
  if (!PLAY.world) return;
  PLAY.worldBtn.title = 'Start the game in the world ' + world;
  PLAY.worldBtn.replaceChildren(icon('play'), h('span', { class: 'world-name' }, 'Continue ' + world));
}

async function continueWorld() {
  if (!selected() || !PLAY.world) return;
  try { PLAY.log.replaceChildren(); await api.playWorld(selected().id, PLAY.world); } catch (e) { toast(cleanErr(e), 'error', 6000); }
}

// Enter on the home screen starts the game.
document.addEventListener('keydown', (e) => {
  if (e.key === 'Enter' && !e.repeat && S.page === 'play' && S.status === 'idle' && document.activeElement === document.body && !document.querySelector('.scrim')) onPlay();
});

async function selectProfile(id) {
  if (S.status !== 'idle' || id === S.cfg.selected) return;
  S.cfg = await api.setConfig({ selected: id });
  renderPlay();
  if (S.cfg.bgMode === 'screenshot') Background.apply(S.cfg);
}

async function onPlay() {
  if (!selected()) return profileModal(null);
  try {
    if (S.status === 'preparing') return await api.cancel();
    if (S.status === 'running') return await api.kill();
    PLAY.log.replaceChildren();
    await api.play(selected().id);
  } catch (e) { toast(cleanErr(e), 'error', 6000); }
}

let xmlLevel = 'INFO';
function logLine(raw) {
  // Minecraft logs log4j XML to stdout: unwrap it into plain readable lines.
  let text = raw;
  const ev = /<log4j:Event [^>]*level="(\w+)"/.exec(raw);
  if (ev) { xmlLevel = ev[1]; return; }
  if (/^\s*<\/log4j:Event>/.test(raw)) return;
  const msg = /<log4j:Message><!\[CDATA\[([\s\S]*?)(\]\]>)?<\/log4j:Message>/.exec(raw);
  if (msg) text = `[${xmlLevel}] ${msg[1]}`;
  const cls = /\b(ERROR|FATAL)\b|Exception/.test(text) ? 'err' : /\bWARN\b/.test(text) ? 'warn' : text.startsWith('[launcher]') ? 'sys' : '';
  const near = PLAY.log.scrollHeight - PLAY.log.scrollTop - PLAY.log.clientHeight < 40;
  PLAY.log.append(h('div', { class: cls }, text));
  while (PLAY.log.childElementCount > 600) PLAY.log.firstChild.remove();
  if (near) PLAY.log.scrollTop = PLAY.log.scrollHeight;
}

function onProgress(p) {
  PLAY.progress.classList.add('show');
  PLAY.pLabel.textContent = p.label;
  const bits = [];
  if (p.pct >= 0) bits.push(Math.round(p.pct * 100) + '%');
  if (p.speed > 1024 && p.pct >= 0 && p.pct < 1) bits.push(fmtBytes(p.speed));
  if (p.files) bits.push(`${p.files[0]}/${p.files[1]} files`);
  PLAY.pInfo.textContent = bits.join('  ·  ');
  PLAY.bar.classList.toggle('indet', p.pct < 0);
  if (p.pct >= 0) PLAY.bar.firstChild.style.width = p.pct * 100 + '%';
  const idx = STEP_OF[p.phase] ?? 0;
  [...PLAY.steps.children].forEach((el, i) => { el.className = i < idx ? 'done' : i === idx ? 'now' : ''; });
}

function onStatus(s, info) {
  const was = S.status;
  S.status = s;
  if (PLAY.figure) {
    Background.rest(s === 'running');
    PLAY.figure.setMood({ preparing: 'dance', running: 'playing' }[s] || 'idle');
    if (s === 'idle' && was === 'running') figureOutfit(); // it may have been changed in the game
  }
  renderPlayButton();
  renderServers();
  if (s === 'running') setTimeout(() => S.status !== 'preparing' && PLAY.progress.classList.remove('show'), 600);
  if (s === 'idle') {
    PLAY.progress.classList.remove('show');
    PLAY.bar.firstChild.style.width = '0%';
    if (info && info.error) { toast(info.error, 'error', 9000); logLine('[launcher] ' + info.error); PLAY.console.classList.add('open'); }
    renderPlay(false);
  }
}

/* --------------------------------------------------------------- PROFILES */
let profilesShown = false;
S.packUpdates = {};
S.updatingPack = null;
function renderProfiles() {
  const first = !profilesShown;
  profilesShown = true;
  const cards = S.cfg.profiles.map((p, i) => {
    const t = verType(p);
    const upd = S.packUpdates[p.id];
    const updating = S.updatingPack && S.updatingPack.id === p.id;
    let footer;
    if (updating) {
      const bar = h('i', { style: `width:${Math.round(S.updatingPack.pct * 100)}%` });
      const label = h('span', {}, S.updatingPack.label);
      S.updatingPack.bar = bar; S.updatingPack.labelEl = label;
      footer = h('div', { class: 'card-progress', onClick: (e) => e.stopPropagation() }, h('div', { class: 'bar', style: 'height:6px' }, bar), label);
    } else {
      footer = h('div', { class: 'card-actions', onClick: (e) => e.stopPropagation() },
        h('button', { class: 'icon-btn', title: 'Edit', onClick: () => profileModal(p) }, icon('edit')),
        h('button', { class: 'icon-btn', title: 'Duplicate (keeps mods and settings, not worlds)', onClick: async () => { try { S.cfg = await api.duplicateProfile(p.id); renderPlay(false); toast('Profile duplicated'); } catch (e) { toast(cleanErr(e), 'error'); } } }, icon('copy')),
        h('button', { class: 'icon-btn', title: 'Share this profile', onClick: () => shareModal(p) }, icon('share')),
        h('button', { class: 'icon-btn', title: 'Open game folder', onClick: () => api.openFolder(p.id) }, icon('folder')),
        upd ? h('button', { class: 'icon-btn accent', title: `Update modpack to ${upd.latest}`, onClick: () => updatePack(p) }, icon('download')) : null,
        h('button', { class: 'icon-btn danger', title: 'Delete', onClick: () => confirmDelete(p) }, icon('trash')));
    }
    return h('div', { class: 'card' + (p.id === S.cfg.selected ? ' sel' : ''), style: `--h:${p.color};--i:${i}`, onClick: () => { selectProfile(p.id); PLAY.profiles.classList.remove('open'); $('#page-play').scrollTo({ top: 0, behavior: 'smooth' }); } },
      h('div', { class: 'card-art' }, icon('cube'), t ? h('div', { class: 'badge' }, t) : null, upd ? h('div', { class: 'badge upd', title: `${upd.current} → ${upd.latest}` }, 'Update') : null),
      h('div', { class: 'card-body' }, h('b', {}, p.name), h('span', {}, verLabel(p)), h('span', {}, ago(p.lastPlayed)), fmtPlay(p.playTime) ? h('span', { title: 'Total time in the game with this profile' }, fmtPlay(p.playTime) + ' played') : null),
      footer);
  });
  cards.push(h('div', { class: 'card new', style: `--i:${cards.length}`, onClick: () => profileModal(null) }, h('div', { class: 'plus' }, icon('plus')), h('b', {}, 'New instance')));
  PLAY.profiles.replaceChildren(
    h('div', { class: 'section-head' }, h('h3', {}, 'Instances'),
      h('button', { class: 'btn sm', style: 'margin-left:auto', onClick: importModal }, icon('download'), 'Import')),
    h('div', { class: 'grid' + (first ? ' stagger' : '') }, cards));
  renderServers();
  if (!S.versions) loadVersions().then(() => renderProfiles()).catch(() => {});
}

function openModal(content, onClose) {
  const scrim = h('div', { class: 'scrim' }, content);
  const before = document.activeElement;
  content.setAttribute('role', 'dialog');
  content.setAttribute('aria-modal', 'true');
  const close = () => {
    if (scrim.classList.contains('out')) return;
    scrim.classList.add('out');
    if (onClose) onClose();
    setTimeout(() => scrim.remove(), 200);
    document.removeEventListener('keydown', onKey);
    if (before && before.isConnected && before.focus) before.focus({ preventScroll: true });
  };
  const onKey = (e) => e.key === 'Escape' && close();
  document.addEventListener('keydown', onKey);
  scrim.addEventListener('pointerdown', (e) => e.target === scrim && close());
  $('#modal-root').append(scrim);
  // put the keyboard inside the dialog: the first field, else the first button
  setTimeout(() => {
    const first = content.querySelector('input, select, textarea') || content.querySelector('button:not(.close)');
    if (first && first.focus) first.focus({ preventScroll: true });
  }, 30);
  return close;
}

function confirmDelete(p) {
  let close;
  const m = h('div', { class: 'modal' },
    h('div', { class: 'modal-head' }, h('h3', {}, `Delete “${p.name}”?`)),
    h('div', { class: 'modal-body' }, h('p', { class: 'hint' }, 'The profile is removed from the launcher. Its game folder (worlds, screenshots) is kept on disk.')),
    h('div', { class: 'modal-foot' },
      h('button', { class: 'btn', onClick: () => close() }, 'Cancel'),
      h('button', { class: 'btn danger', onClick: async () => {
        try { S.cfg = await api.deleteProfile(p.id); close(); renderPlay(false); } catch (e) { toast(cleanErr(e), 'error'); }
      } }, 'Delete')));
  close = openModal(m);
}

function profileModal(existing) {
  const draft = existing ? { ...existing } : { name: '', version: 'latest', color: Math.floor(Math.random() * 12) * 30 };
  draft.loader = draft.loader || 'vanilla';
  // the sets of mods that come with Rool Client: new instances start from the defaults in Settings
  const BUNDLES = [
    ['performance', 'performanceBundle', 'Performance mods', 'Sodium, Lithium, FerriteCore, ImmediatelyFast, Entity Culling and more for FPS'],
    ['quality', 'qualityBundle', 'Quality of life', 'AppleSkin, Jade, Mouse Tweaks, Inventory Profiles Next, Xaero minimap and more'],
    ['visual', 'visualBundle', 'Visual mods', 'Wavey Capes, 3D Skin Layers, Item Physics, BetterGrass'],
    ['utility', 'utilityBundle', 'Utility mods', 'Gamma Utils, Scroll Tweaks, Effect Timer, Controlling, No Chat Reports'],
    ['crash', 'crashBundle', 'Crash tools', 'Not Enough Crashes, Debugify, spark'],
  ];
  draft.bundles = Object.fromEntries(BUNDLES.map(([k, g]) => [k, (draft.bundles || {})[k] ?? S.cfg[g] !== false]));
  const bundleBox = h('div', { class: 'field bundle-box' });
  const drawBundles = () => {
    bundleBox.style.display = draft.roolClient && draft.loader === 'fabric' ? '' : 'none';
    bundleBox.replaceChildren(h('label', {}, 'Mods that come with Rool Client', h('small', {}, 'Installed automatically. Switch off what you do not want.')),
      ...BUNDLES.map(([k, , title, text]) => {
        const t = h('div', { class: 'toggle' + (draft.bundles[k] ? ' on' : ''), role: 'switch' });
        t.addEventListener('click', () => { draft.bundles[k] = !draft.bundles[k]; t.classList.toggle('on', draft.bundles[k]); });
        return h('div', { class: 'bundle-row' }, h('div', {}, h('b', {}, title), h('span', {}, text)), t);
      }));
  };
  const clientOk = !!(S.clientInfo && S.clientInfo.available);
  const clientPattern = clientOk ? new RegExp(S.clientInfo.pattern) : null;
  const clientVersion = (v) => { const mcv = v === 'latest' ? (S.versions && S.versions.latest.release) : v; return mcv; };
  const clientSupports = (v) => { const mcv = clientVersion(v); return !!(clientPattern && mcv && clientPattern.test(mcv)); };
  // Called after the version changes: Rool Client only exists for some versions, otherwise the profile is plain Fabric.
  const drawClient = () => {
    if (draft.roolClient && !clientSupports(draft.version)) { draft.roolClient = false; drawLoader(); drawBundles(); }
  };
  const loaderSeg = h('div', { class: 'seg' });
  const loaderHint = h('span', { class: 'hint' });
  const drawLoader = () => {
    const opts = [...(clientOk ? [['rool', 'Rool Client']] : []), ['vanilla', 'Vanilla'], ['fabric', 'Fabric'], ['forge', 'Forge'], ['neoforge', 'NeoForge']];
    const cur = draft.roolClient && draft.loader === 'fabric' ? 'rool' : draft.loader;
    const i = Math.max(0, opts.findIndex(([v]) => v === cur));
    loaderSeg.replaceChildren(
      h('div', { class: 'pill', style: `width:calc((100% - 8px) / ${opts.length});transform:translateX(${i * 100}%)` }),
      ...opts.map(([v, label], j) => h('button', { class: j === i ? 'on' : '', onClick: () => {
        if (v === 'rool') {
          draft.loader = 'fabric'; draft.roolClient = true;
          if (!clientSupports(draft.version)) draft.version = '26.3';
          drawList();
        } else { draft.loader = v; draft.roolClient = false; }
        drawLoader(); drawBundles();
      } }, label)));
    loaderHint.textContent = {
      rool: 'Fabric with the Rool Client mod: zoom, toggle sprint and sneak, and an in-game menu (Right Shift).',
      vanilla: '',
      fabric: 'Lightweight mod loader. Needs Minecraft 1.14 or newer.',
      forge: 'Classic mod loader. First launch installs it, which can take a few minutes.',
      neoforge: 'Modern Forge fork. Needs Minecraft 1.20.2 or newer (releases only).',
    }[cur];
  };
  drawLoader(); drawBundles();

  const maxMem = Math.max(2048, Math.min(32768, Math.floor(S.totalMem / 256) * 256));
  const ramOn = h('div', { class: 'toggle' + (draft.ramMax ? ' on' : '') });
  const ramVal = h('span', { class: 'val' });
  const ram = h('input', { type: 'range', min: 1024, max: maxMem, step: 256, value: draft.ramMax || S.cfg.ramMax });
  const fmtMem = (v) => (v >= 1024 ? (v / 1024).toFixed(v % 1024 ? 2 : 0).replace(/\.?0+$/, '') + ' GB' : v + ' MB');
  const drawRam = () => {
    ramVal.textContent = draft.ramMax ? fmtMem(+ram.value) : `Global (${fmtMem(S.cfg.ramMax)})`;
    ram.style.setProperty('--p', ((ram.value - 1024) / (maxMem - 1024)) * 100 + '%');
    ram.disabled = !draft.ramMax;
    ram.style.opacity = draft.ramMax ? 1 : 0.4;
  };
  ramOn.addEventListener('click', () => { draft.ramMax = draft.ramMax ? undefined : +ram.value; ramOn.classList.toggle('on', !!draft.ramMax); drawRam(); });
  ram.addEventListener('input', () => { draft.ramMax = +ram.value; drawRam(); });
  const javaIn = h('input', { class: 'input', placeholder: 'Automatic', value: draft.javaPath || '', spellcheck: 'false' });
  javaIn.addEventListener('input', () => { draft.javaPath = javaIn.value.trim(); });
  const adv = h('div', { class: 'adv' },
    h('div', { class: 'switch-row' }, h('div', {}, h('b', {}, 'Custom memory'), h('span', {}, 'Only for this profile')), ramOn),
    h('div', { class: 'field' }, h('label', {}, 'Memory', ramVal), ram),
    h('div', { class: 'field' }, h('label', {}, 'Java executable', h('small', {}, 'empty = automatic')),
      h('div', { class: 'inline' }, javaIn, h('button', { class: 'btn', onClick: async () => { const f = await api.pickJava(); if (f) { javaIn.value = f; draft.javaPath = f; } } }, 'Browse'))));
  const advWrap = h('div', { class: 'adv-wrap' }, h('div', { class: 'adv-inner' }, adv));
  const advBtn = h('button', { class: 'adv-toggle', onClick: () => { advWrap.classList.toggle('open'); advBtn.classList.toggle('open'); } }, 'Advanced', icon('chevron'));
  drawRam();
  let filter = 'release';
  let query = '';
  let close;
  const name = h('input', { class: 'input', maxlength: 32, placeholder: 'Leave empty to use the version name', value: draft.name });
  const search = h('input', { class: 'input', placeholder: 'Search versions…' });
  const list = h('div', { class: 'vlist' });
  const hues = h('div', { class: 'hues' });
  const filters = h('div', { class: 'vfilters' });

  const drawHues = () => hues.replaceChildren(...Array.from({ length: 12 }, (_, i) => i * 30).map((hh) => h('button', { style: `--h:${hh}`, class: draft.color === hh ? 'on' : '', 'aria-label': 'Color ' + hh, onClick: () => { draft.color = hh; drawHues(); } })));
  const drawFilters = () => filters.replaceChildren(...[['release', 'Releases'], ['snapshot', 'Snapshots'], ['old', 'Old versions']].map(([k, label]) => h('button', { class: filter === k ? 'on' : '', onClick: () => { filter = k; drawFilters(); drawList(); } }, label)));
  const drawList = () => {
    if (!S.versions) { list.replaceChildren(h('div', { class: 'vempty' }, 'Loading versions…')); return; }
    const items = [];
    if (filter === 'release' && !query) items.push(h('button', { class: 'vitem' + (draft.version === 'latest' ? ' on' : ''), onClick: () => { draft.version = 'latest'; drawList(); drawClient(); } }, 'Latest release', h('span', {}, S.versions.latest.release)));
    const match = S.versions.versions.filter((v) => (filter === 'release' ? v.type === 'release' : filter === 'snapshot' ? v.type === 'snapshot' : v.type.startsWith('old')) && v.id.toLowerCase().includes(query));
    for (const v of match.slice(0, 250)) items.push(h('button', { class: 'vitem' + (draft.version === v.id ? ' on' : ''), onClick: () => { draft.version = v.id; drawList(); drawClient(); } }, v.id, h('span', {}, v.date.slice(0, 10))));
    list.replaceChildren(...(items.length ? items : [h('div', { class: 'vempty' }, 'No versions match')]));
  };
  search.addEventListener('input', () => { query = search.value.trim().toLowerCase(); drawList(); });
  drawHues(); drawFilters(); drawList();
  loadVersions().then(() => { drawList(); drawClient(); }).catch((e) => list.replaceChildren(h('div', { class: 'vempty' }, cleanErr(e))));

  const m = h('div', { class: 'modal' },
    h('div', { class: 'modal-head' }, h('h3', {}, existing ? 'Edit profile' : 'New profile')),
    h('div', { class: 'modal-body' },
      h('div', { class: 'field' }, h('label', {}, 'Name'), name),
      h('div', { class: 'field' }, h('label', {}, 'Color'), hues),
      h('div', { class: 'field' }, h('label', {}, 'Type'), loaderSeg, loaderHint),
      bundleBox,
      h('div', { class: 'field' }, h('label', {}, 'Minecraft version'), filters, search, list), advBtn, advWrap),
    h('div', { class: 'modal-foot' },
      h('button', { class: 'btn', onClick: () => close() }, 'Cancel'),
      h('button', { class: 'btn primary', onClick: async () => {
        try {
          S.cfg = await api.saveProfile({ id: existing && existing.id, name: name.value, version: draft.version, color: draft.color, loader: draft.loader, ramMax: draft.ramMax, javaPath: draft.javaPath, roolClient: draft.roolClient, bundles: draft.bundles });
          close(); renderPlay(false);
        } catch (e) { toast(cleanErr(e), 'error'); }
      } }, existing ? 'Save' : 'Create')));
  close = openModal(m);
  setTimeout(() => name.focus(), 120);
}

/** An image that fades in when it has loaded, instead of popping in. */
function fadeIn(img) {
  img.classList.add('fade-img');
  const show = () => img.classList.add('in');
  img.addEventListener('load', show);
  if (img.complete && img.naturalWidth) show();
  return img;
}

/**
 * Lists are redrawn all the time (a new batch of results, one install, one click on a version). The cards that arrive in a
 * list that has been on screen for a while must not fade in again, or the whole list blinks: they get .nofade.
 */
(() => {
  const born = new WeakMap();
  const skip = '.skel-list, .skel-grid, .skel, .vempty, .empty';
  new MutationObserver((muts) => {
    const now = performance.now();
    for (const m of muts) {
      const real = [...m.addedNodes].filter((n) => n.nodeType === 1 && !n.matches(skip));
      if (!real.length) continue;
      const t = born.get(m.target);
      if (t === undefined) { born.set(m.target, now); continue; }
      if (now - t > 900) real.forEach((n) => { if (!n.dataset.fresh) n.classList.add('nofade'); });
    }
  }).observe(document.body, { childList: true, subtree: true });
})();

/**
 * Keeps the cards of a result list between redraws. A card is only built again when its state (the sig) changed, and the
 * list only touches the cards that differ, so a new batch of results or one install does not make every card blink.
 */
function reuseCards(store, entries) {
  const next = new Map();
  const els = entries.map((e) => {
    const old = store.get(e.key);
    const el = old && old.sig === e.sig ? old.el : e.make();
    next.set(e.key, { sig: e.sig, el });
    return el;
  });
  store.clear();
  next.forEach((v, k) => store.set(k, v));
  return els;
}
function reconcileList(list, els) {
  const cur = [...list.children];
  els.forEach((el, i) => {
    const c = cur[i];
    if (c === el) return;
    if (c) {
      if (c.classList.contains('bcard')) el.classList.add('nofade'); // a card that changes state must not fade in again
      c.replaceWith(el);
    } else { el.dataset.fresh = '1'; list.append(el); } // new at the end of the list: it may fade in
  });
  for (let i = els.length; i < cur.length; i++) cur[i].remove();
}

/** The end of a result list. When it scrolls near the screen the next batch loads by itself, so the list never ends. */
function endlessEnd(load) {
  const el = h('div', { class: 'bc-more bc-end' }, h('span', { class: 'spinner sm' }));
  let fired = false;
  requestAnimationFrame(() => {
    const root = el.closest('.page');
    if (!root || !el.isConnected) return;
    const io = new IntersectionObserver((entries) => {
      if (fired || !entries.some((e) => e.isIntersecting)) return;
      fired = true; io.disconnect(); load();
    }, { root, rootMargin: '0px 0px 700px 0px' });
    io.observe(el);
  });
  return el;
}

/* ------------------------------------------------------------------- MODS */
const MODS = { updates: {}, updating: new Set(), tab: 'browse', query: '', results: [], total: 0, installed: [], busy: new Set(), done: new Set(), ctx: null, timer: null, seq: 0, error: '' };

const fmtNum = (n) => (n >= 1e6 ? (n / 1e6).toFixed(1) + 'M' : n >= 1e3 ? Math.round(n / 1e3) + 'K' : String(n));
const modIcon = (url, name) =>
  url ? fadeIn(h('img', { class: 'mod-icon', src: url, alt: '', loading: 'lazy' })) : h('div', { class: 'mod-icon ph' }, (name || '?')[0].toUpperCase());

/** An installed mod or pack as a square card: icon, name, details and its switch, update and remove buttons. */
function installedCard(i, { iconEl, title, sub, note, on, toggleTitle, onToggle, onRemove, update }) {
  return h('div', { class: 'bcard icard' + (on ? '' : ' off'), style: `--i:${i % 8}` },
    h('div', { class: 'ic-top' }, iconEl, note ? h('em', { class: 'ic-note', title: note }, note) : null),
    h('div', { class: 'ic-text' }, h('b', { title }, title), h('span', { title: sub }, sub)),
    h('div', { class: 'ic-foot' },
      h('div', { class: 'toggle' + (on ? ' on' : ''), role: 'switch', title: toggleTitle, onClick: onToggle }),
      update || null,
      h('button', { class: 'icon-btn danger', title: 'Remove', onClick: onRemove }, icon('trash'))));
}

/** The same time, as short as can be (17h, 3d, 2mo), for a crowded card. */
const sinceShort = (t) => {
  if (!t) return '';
  const m = Math.max(1, Math.floor((Date.now() - t) / 60000));
  if (m < 60) return m + 'm';
  const hr = Math.floor(m / 60);
  if (hr < 24) return hr + 'h';
  const d = Math.floor(hr / 24);
  if (d < 30) return d + 'd';
  const mo = Math.floor(d / 30);
  return mo < 12 ? mo + 'mo' : Math.floor(mo / 12) + 'y';
};
const sinceMs = (t) => {
  if (!t) return '';
  const m = Math.max(1, Math.floor((Date.now() - t) / 60000));
  if (m < 60) return m + (m === 1 ? ' minute ago' : ' minutes ago');
  const hr = Math.floor(m / 60);
  if (hr < 24) return hr + (hr === 1 ? ' hour ago' : ' hours ago');
  const d = Math.floor(hr / 24);
  if (d < 30) return d + (d === 1 ? ' day ago' : ' days ago');
  const mo = Math.floor(d / 30);
  if (mo < 12) return mo + (mo === 1 ? ' month ago' : ' months ago');
  const y = Math.floor(mo / 12);
  return y + (y === 1 ? ' year ago' : ' years ago');
};
const tagName = (t) => ({ neoforge: 'NeoForge', 'client or server': 'Client or server' }[t.toLowerCase()] || t.charAt(0).toUpperCase() + t.slice(1).replace(/-/g, ' '));
/** A project from Modrinth as a card: banner, icon, name, text, tags, numbers and one action button. */
function browseCard(m, i, button) {
  return h('div', { class: 'bcard', style: `--i:${i % 8}` },
    h('div', { class: 'bc-banner' }, m.banner ? fadeIn(h('img', { src: m.banner, alt: '', loading: 'lazy', onError: (e) => e.currentTarget.remove() })) : null),
    h('div', { class: 'bc-body' },
      h('div', { class: 'bc-head' }, modIcon(m.icon, m.title), h('div', { class: 'bc-title' }, h('b', { title: m.title }, m.title), h('small', {}, 'by ' + m.author))),
      h('p', { class: 'bc-desc' }, m.description),
      h('div', { class: 'bc-tags' }, (m.tags || []).map((t) => h('span', { class: 'bc-tag' }, tagName(t)))),
      h('div', { class: 'bc-foot' },
        h('span', { title: 'Downloads' }, icon('download'), fmtNum(m.downloads)),
        h('span', { title: 'Followers' }, icon('heart'), fmtNum(m.follows || 0)),
        h('span', { class: 'bc-time', title: 'Last updated ' + sinceMs(m.updated) }, icon('clock'), sinceShort(m.updated)),
        button)));
}

/* ----------------------------------------------------------- RESOURCE PACKS AND SHADERS */
const RES = { kind: 'resourcepack', tab: 'installed', query: '', anyVersion: false, results: [], total: 0, state: null, busy: new Set(), done: new Set(), seq: 0, error: '', timer: null };
const KIND_LABEL = { resourcepack: 'Resource packs', shader: 'Shaders' };

async function renderResources(kind = 'resourcepack') {
  const root = $(kind === 'shader' ? '#page-shaders' : '#page-resources');
  if (RES.kind !== kind) { RES.kind = kind; RES.results = []; RES.total = 0; RES.done.clear(); RES.state = null; RES.query = ''; RES.tab = 'installed'; }
  const p = selected();
  if (!p) {
    root.replaceChildren(h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, kind === 'shader' ? 'Shaders' : 'Resource packs'))),
      emptyState('Create a profile first', 'Resource packs and shaders belong to a profile.', 'New profile', () => profileModal(null)));
    return;
  }
  const ctx = await api.modsContext(p.id);
  const picker = dropdown(S.cfg.profiles.map((x) => [x.id, x.name]), p.id, 'Profile');
  picker.addEventListener('change', async () => { S.cfg = await api.setConfig({ selected: picker.value }); renderPlay(false); RES.results = []; RES.done.clear(); renderResources(RES.kind); });
  const tabs = h('div', { class: 'seg', style: 'max-width:320px' });
  const search = h('input', { class: 'input', placeholder: 'Search Modrinth…', value: RES.query, spellcheck: 'false' });
  const anyBox = h('label', { class: 'check-inline', title: 'Many packs work on newer versions without being marked for them' }, h('input', { type: 'checkbox', checked: RES.anyVersion }), 'Show all versions');
  const notice = h('div', { class: 'res-notice' });
  const list = h('div', { class: 'mod-list' });
  const bar = h('div', { class: 'mods-bar' }, tabs, search, anyBox, h('button', { class: 'btn', onClick: () => api.resFolder(p.id, RES.kind) }, icon('folder'), 'Open folder'));
  root.replaceChildren(
    h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, kind === 'shader' ? 'Shaders' : 'Resource packs'), h('p', {}, KIND_LABEL[kind] + ' for ' + p.name + ' · Minecraft ' + ctx.mc + ' · from Modrinth')), picker),
    bar, notice, list);

  const drawTabs = () => {
    const n = RES.state ? RES.state.packs.length : 0;
    const opts = [['installed', 'Installed' + (n ? ' (' + n + ')' : '')], ['browse', 'Browse']];
    const i = opts.findIndex(([k]) => k === RES.tab);
    tabs.replaceChildren(h('div', { class: 'pill', style: 'width:calc((100% - 8px) / 2);transform:translateX(' + (i * 100) + '%)' }),
      ...opts.map(([k, label], j) => h('button', { class: j === i ? 'on' : '', onClick: () => { RES.tab = k; drawTabs(); drawList(); if (k === 'browse' && !RES.results.length) runSearch(); } }, label)));
    search.style.display = anyBox.style.display = RES.tab === 'browse' ? '' : 'none';
  };
  const drawNotice = () => {
    notice.replaceChildren();
    if (RES.kind !== 'shader' || !RES.state || RES.state.iris) return;
    const fabric = RES.state.loader === 'fabric';
    notice.append(h('div', { class: 'starter-card', style: 'margin-bottom:12px' },
      h('b', {}, 'Shaders need the Iris mod'),
      h('span', { class: 'hint' }, fabric ? 'Iris is the free mod that runs shader packs. One click installs it (with Sodium if needed).' : 'Iris runs on Fabric. Edit this profile and choose Fabric first.'),
      h('button', { class: 'btn sm primary', disabled: !fabric, onClick: async (e) => {
        e.currentTarget.disabled = true;
        try { await api.resIris(p.id); toast('Iris installed. Shaders are ready to use.', 'ok'); } catch (err) { toast(cleanErr(err), 'error', 8000); }
        load();
      } }, icon('download'), 'Install Iris')));
  };

  async function load() {
    list.replaceChildren(skeletons(4, 'list'));
    try { RES.state = await api.resState(p.id, RES.kind); RES.error = ''; } catch (e) { RES.error = cleanErr(e); }
    drawTabs(); drawNotice(); drawList();
  }

  const drawList = () => {
    if (RES.error) { list.replaceChildren(h('div', { class: 'vempty' }, RES.error)); return; }
    if (RES.tab === 'installed') {
      list.classList.remove('bgrid');
      const st = RES.state;
      if (!st || !st.packs.length) {
        list.replaceChildren(emptyState('No ' + KIND_LABEL[RES.kind].toLowerCase() + ' yet', 'Browse Modrinth to download one, or put a .zip into the folder.', 'Browse', () => { RES.tab = 'browse'; drawTabs(); drawList(); runSearch(); }));
        return;
      }
      list.classList.toggle('still', !!list.querySelector('.icard'));
      list.replaceChildren(...st.packs.map((pk, i) => {
        const on = st.active.includes(pk.file);
        return installedCard(i, {
          iconEl: pk.icon ? h('img', { class: 'mod-icon', src: pk.icon, alt: '' }) : h('div', { class: 'mod-icon' }, icon(RES.kind === 'shader' ? 'play' : 'folder')),
          title: pk.file.replace(/\.zip$/i, '').replace(/§./g, ''),
          sub: pk.folder ? 'Folder' : (pk.size / 1048576).toFixed(1) + ' MB',
          note: on ? 'In use' : null,
          on,
          toggleTitle: on ? 'Stop using' : 'Use in game',
          onToggle: async () => {
            try { await api.resUse(p.id, RES.kind, pk.file, !on); } catch (e) { toast(cleanErr(e), 'error'); }
            load();
          },
          onRemove: async () => { await api.resRemove(p.id, RES.kind, pk.file); toast('Removed ' + pk.file); load(); },
        });
      }));
      list.classList.add('bgrid');
      return;
    }
    if (!RES.results.length) { list.replaceChildren(h('div', { class: 'vempty' }, RES.query ? 'Nothing found. Try “Show all versions”.' : 'Nothing to show.')); return; }
    const cards = reuseCards(RES.cardStore || (RES.cardStore = new Map()), RES.results.map((m, i) => {
      const key = RES.kind + m.id;
      const done = RES.done.has(key);
      const busy = RES.busy.has(key);
      return { key, sig: `${done}|${busy}`, make: () => browseCard(m, i, h('button', { class: 'btn sm' + (done ? '' : ' primary'), disabled: busy || done, onClick: () => installPack(m, key) }, busy ? h('span', { class: 'spinner sm' }) : null, done ? 'Downloaded ✓' : busy ? 'Downloading' : 'Download')) };
    }));
    if (RES.results.length < RES.total) cards.push(endlessEnd(() => runSearch(true)));
    list.classList.remove('still');
    reconcileList(list, cards);
    list.classList.add('bgrid');
  };

  async function runSearch(more = false) {
    const seq = ++RES.seq;
    if (!more) { list.classList.remove('bgrid'); list.replaceChildren(skeletons(6, 'list')); }
    try {
      const r = await api.resSearch(p.id, RES.kind, RES.query, RES.anyVersion, more ? RES.results.length : 0);
      if (seq !== RES.seq) return;
      RES.results = more ? RES.results.concat(r.hits) : r.hits;
      RES.total = r.total;
      RES.error = '';
    } catch (e) { if (seq !== RES.seq) return; RES.error = cleanErr(e); }
    if (RES.tab === 'browse') drawList();
  }

  async function installPack(m, key) {
    RES.busy.add(key); drawList();
    try {
      const r = await api.resInstall(p.id, RES.kind, m.id);
      RES.done.add(key);
      toast(m.title + ' downloaded.' + (r.compatible ? '' : ' It is not marked for Minecraft ' + ctx.mc + '; it may still work.'), r.compatible ? 'ok' : 'info', r.compatible ? 4000 : 8000);
      RES.state = await api.resState(p.id, RES.kind); drawTabs();
    } catch (e) { toast(cleanErr(e), 'error', 8000); }
    RES.busy.delete(key); drawList();
  }

  search.addEventListener('input', () => { RES.query = search.value.trim(); clearTimeout(RES.timer); RES.timer = setTimeout(() => runSearch(), 350); });
  anyBox.querySelector('input').addEventListener('change', (e) => { RES.anyVersion = e.target.checked; runSearch(); });
  drawTabs();
  load();
}

async function renderMods() {
  const root = $('#page-mods');
  const p = selected();
  if (!p) {
    root.replaceChildren(
      h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, 'Mods'))),
      emptyState('Create a profile first', 'Mods are installed per profile.', 'New profile', () => profileModal(null)));
    return;
  }
  const ctx = await api.modsContext(p.id);
  MODS.ctx = ctx;
  const picker = dropdown(S.cfg.profiles.map((x) => [x.id, x.name]), p.id, 'Profile');
  picker.addEventListener('change', async () => { S.cfg = await api.setConfig({ selected: picker.value }); renderPlay(false); MODS.results = []; MODS.installed = []; MODS.updates = {}; MODS.done.clear(); renderMods(); });
  const head = h('div', { class: 'page-head' },
    h('div', {}, h('h1', {}, 'Mods'), h('p', {}, ctx.loader === 'vanilla' ? 'This profile has no mod loader.' : `${LOADER_NAME[ctx.loader]} · Minecraft ${ctx.mc} · from Modrinth`)),
    picker);
  if (ctx.loader === 'vanilla') {
    const switchToFabric = async () => {
      try {
        S.cfg = await api.saveProfile({ id: p.id, name: p.name, version: p.version, color: p.color, loader: 'fabric', ramMax: p.ramMax, javaPath: p.javaPath });
        renderPlay(false);
        toast('Switched to Fabric. Pick any mods.');
        renderMods();
      } catch (e) { toast(cleanErr(e), 'error', 7000); }
    };
    const es = emptyState('Vanilla profiles can’t use mods', 'Switch this profile to Fabric to install mods.', 'Switch to Fabric', switchToFabric);
    es.append(h('button', { class: 'btn', onClick: () => profileModal(p) }, 'Other loaders…'));
    root.replaceChildren(head, es);
    return;
  }

  const list = h('div', { class: 'mod-list' });
  const tabs = h('div', { class: 'seg', style: 'max-width:400px' });
  const search = h('input', { class: 'input', placeholder: `Search ${LOADER_NAME[ctx.loader]} mods…`, value: MODS.query, spellcheck: 'false' });
  const updAll = h('button', { class: 'btn primary', style: 'display:none', onClick: () => updateAll() });
  const bar = h('div', { class: 'mods-bar' }, tabs, search, updAll, ctx.loader === 'fabric' ? h('button', { class: 'btn', title: 'The launcher finds the mod that breaks the game', onClick: () => huntModal(p) }, 'Game breaks?') : null,
    h('button', { class: 'btn', onClick: () => api.modsFolder(p.id) }, icon('folder'), 'Open folder'));
  root.replaceChildren(head, bar, list);

  const drawTabs = () => {
    const nUpd = Object.keys(MODS.updates).length;
    updAll.style.display = nUpd && MODS.tab === 'installed' ? '' : 'none';
    updAll.textContent = `Update all (${nUpd})`;
    const opts = [['browse', 'Browse'], ['installed', `Installed${MODS.installed.length ? ` (${MODS.installed.length})` : ''}${nUpd ? ` · ${nUpd} update${nUpd === 1 ? '' : 's'}` : ''}`]];
    const i = opts.findIndex(([k]) => k === MODS.tab);
    tabs.replaceChildren(h('div', { class: 'pill', style: `width:calc((100% - 8px) / 2);transform:translateX(${i * 100}%)` }),
      ...opts.map(([k, label], j) => h('button', { class: j === i ? 'on' : '', onClick: () => { MODS.tab = k; drawTabs(); drawList(); if (k === 'installed') loadInstalled(); } }, label)));
    search.style.display = MODS.tab === 'browse' ? '' : 'none';
  };



  const loading = () => { list.classList.remove('bgrid'); list.replaceChildren(skeletons(6, 'list')); };
  const drawList = () => {
    if (MODS.error) { list.replaceChildren(h('div', { class: 'vempty' }, MODS.error)); return; }
    if (MODS.tab === 'installed') {
      list.classList.remove('bgrid');
      if (!MODS.installed.length) { list.replaceChildren(h('div', { class: 'vempty' }, 'No mods installed yet.')); return; }
      list.classList.toggle('still', !!list.querySelector('.icard')); // a redraw (after an update or a switch) must not replay the entrance animation
      list.replaceChildren(...MODS.installed.map((m, i) => installedCard(i, {
        iconEl: modIcon(m.icon, m.title || m.file),
        title: m.title || m.file.replace(/\.jar(\.disabled)?$/, ''),
        sub: `${m.file.replace(/\.disabled$/, '')} · ${(m.size / 1048576).toFixed(1)} MB`,
        note: MODS.updates[m.file] ? 'Update → ' + MODS.updates[m.file].version : null,
        on: m.enabled,
        toggleTitle: m.enabled ? 'Disable' : 'Enable',
        onToggle: async () => { await api.modsToggle(p.id, m.file); loadInstalled(); },
        onRemove: async () => { await api.modsRemove(p.id, m.file); toast(`Removed ${m.title || m.file}`); loadInstalled(); },
        update: MODS.updates[m.file] ? h('button', { class: 'btn sm primary', disabled: MODS.updating.has(m.file), onClick: () => updateMod(m.file) }, MODS.updating.has(m.file) ? h('span', { class: 'spinner sm' }) : null, 'Update') : null,
      })));
      list.classList.add('bgrid');
      return;
    }
    if (!MODS.results.length) { list.replaceChildren(h('div', { class: 'vempty' }, MODS.query ? 'No mods found for this version.' : 'Nothing to show.')); return; }
    const cards = reuseCards(MODS.cardStore || (MODS.cardStore = new Map()), MODS.results.map((m, i) => {
      const done = MODS.done.has(m.id);
      const busy = MODS.busy.has(m.id);
      return { key: m.id, sig: `${done}|${busy}`, make: () => browseCard(m, i, h('button', { class: 'btn sm' + (done ? '' : ' primary'), disabled: busy || done, onClick: () => installMod(m) }, busy ? h('span', { class: 'spinner sm' }) : null, done ? 'Installed ✓' : busy ? 'Installing' : 'Install')) };
    }));
    if (MODS.results.length < MODS.total) cards.push(endlessEnd(() => runSearch(true)));
    list.classList.remove('still');
    reconcileList(list, cards);
    list.classList.add('bgrid');
  };

  async function runSearch(more = false) {
    const seq = ++MODS.seq;
    if (!more) loading();
    try {
      const r = await api.modsSearch(p.id, MODS.query, more ? MODS.results.length : 0);
      if (seq !== MODS.seq) return;
      MODS.results = more ? MODS.results.concat(r.hits) : r.hits;
      MODS.total = r.total;
      MODS.error = '';
    } catch (e) { if (seq !== MODS.seq) return; MODS.error = cleanErr(e); }
    if (MODS.tab === 'browse') drawList();
  }
  async function installMod(m) {
    MODS.busy.add(m.id); drawList();
    try {
      const files = await api.modsInstall(p.id, m.id);
      MODS.done.add(m.id);
      toast(files.length > 1 ? `Installed ${m.title} and ${files.length - 1} required ${files.length === 2 ? 'dependency' : 'dependencies'}` : files.length ? `Installed ${m.title}` : `${m.title} is already installed`);
    } catch (e) { toast(cleanErr(e), 'error', 7000); }
    MODS.busy.delete(m.id);
    loadInstalled(true);
    if (MODS.tab === 'browse') drawList();
  }
  async function checkUpdates() {
    try { MODS.updates = Object.fromEntries((await api.modsUpdates(p.id)).map((u) => [u.file, u])); } catch { MODS.updates = {}; }
    drawTabs();
    if (MODS.tab === 'installed') drawList();
  }
  async function updateMod(file, more) {
    const u = MODS.updates[file];
    if (!u || MODS.updating.has(file)) return;
    MODS.updating.add(file); drawList();
    try { await api.modsUpdate(p.id, u); delete MODS.updates[file]; toast(`Updated to ${u.version}`); } catch (e) { toast(cleanErr(e), 'error', 7000); }
    MODS.updating.delete(file);
    if (more) drawList(); else await loadInstalled(true);
  }
  async function updateAll() {
    const queue = Object.keys(MODS.updates);
    const worker = async () => { for (let f = queue.shift(); f; f = queue.shift()) await updateMod(f, true); };
    await Promise.all([worker(), worker(), worker(), worker(), worker()]);
    await loadInstalled(true);
  }
  async function loadInstalled(silent) {
    try { MODS.installed = await api.modsList(p.id); } catch (e) { MODS.installed = []; if (!silent) toast(cleanErr(e), 'error'); }
    drawTabs();
    if (MODS.tab === 'installed') drawList();
  }

  search.addEventListener('input', () => { clearTimeout(MODS.timer); MODS.timer = setTimeout(() => { MODS.query = search.value.trim(); runSearch(); }, 350); });
  drawTabs();
  loadInstalled(true).then(checkUpdates);
  if (MODS.tab === 'browse') { if (MODS.results.length) drawList(); else runSearch(); } else { loading(); loadInstalled(); }
}

function emptyState(title, text, action, onClick) {
  return h('div', { class: 'empty' }, h('div', { class: 'empty-art' }, icon('mods')), h('h3', {}, title), h('p', {}, text), h('button', { class: 'btn primary', onClick }, action));
}

/* ----------------------------------------------------------------- SERVERS */
const PINGS = new Map(); // address -> { at, result }
function renderServers() {
  const sel = selected();
  const idle = S.status === 'idle';
  const rows = S.cfg.servers.map((s, i) => {
    const r = PINGS.get(s.address)?.result;
    const status = !r ? h('span', { class: 'ping wait' }, 'Checking…')
      : r.online ? h('span', { class: 'ping ok' }, `${r.players.online}/${r.players.max} online · ${r.latency} ms`, serverVersionChip(r, sel))
      : h('span', { class: 'ping bad' }, r.error || 'Offline');
    return h('div', { class: 'server-row', style: `--i:${i}` },
      r?.icon ? h('img', { class: 'mod-icon', src: r.icon, alt: '' }) : h('div', { class: 'mod-icon ph' }, s.name[0].toUpperCase()),
      h('div', { class: 'mod-main' }, h('b', {}, s.name, h('small', {}, ` ${s.address}`)), h('span', {}, r?.online ? (r.motd || '').replace(/\s*\n\s*/g, ' · ') : ' '), status),
      h('button', { class: 'btn sm primary', disabled: !sel || !idle, title: sel ? `Join with “${sel.name}”` : 'Create a profile first', onClick: () => joinServer(s) }, icon('play'), 'Join'),
      h('button', { class: 'icon-btn', title: 'Edit', onClick: () => serverModal(s) }, icon('edit')),
      h('button', { class: 'icon-btn danger', title: 'Remove', onClick: async () => { S.cfg = await api.deleteServer(s.id); renderServers(); } }, icon('trash')));
  });
  PLAY.servers.replaceChildren(
    h('div', { class: 'section-head' }, h('h3', {}, 'Servers'), h('span', {}, sel ? `Join with ${sel.name}` : 'Select a profile to join'),
      h('button', { class: 'icon-btn', style: 'margin-left:auto', title: 'Check the servers again', 'aria-label': 'Refresh servers', onClick: () => refreshServers(true) }, icon('refresh')),
      h('button', { class: 'btn sm', onClick: () => serverModal(null) }, icon('plus'), 'Add server')),
    rows.length ? h('div', { class: 'server-list' }, rows) : h('div', { class: 'vempty soft' }, 'No servers yet. Add one to see who is online and join in one click.'));
  for (const s of S.cfg.servers) {
    const c = PINGS.get(s.address);
    if (c && Date.now() - c.at < 30000) continue;
    PINGS.set(s.address, { at: Date.now(), result: c?.result });
    api.ping(s.address).then((result) => { PINGS.set(s.address, { at: Date.now(), result }); if (S.cfg.servers.some((x) => x.address === s.address)) renderServers(); });
  }
}

// The server's own version as a small chip, amber when it differs from the selected profile's.
function serverVersionChip(r, profile) {
  const server = /\d+\.\d+(?:\.\d+)?/.exec(r.version || '');
  if (!server) return null;
  const want = profile ? (profile.version === 'latest' ? S.versions && S.versions.latest.release : profile.version) : null;
  const differs = !!want && /^\d+\.\d+/.test(want) && server[0] !== want && !want.startsWith(server[0] + '.');
  return h('span', { class: 'ver-chip' + (differs ? ' warn' : ''), title: differs ? `This server runs ${server[0]}, but the selected profile is ${want}.` : 'The server\'s Minecraft version' }, ' · ' + server[0]);
}

// Asks every server again. Called by the button and every half minute while the Play page is open.
function refreshServers(force) {
  if (force) for (const s of S.cfg.servers) PINGS.delete(s.address);
  renderServers();
}
setInterval(() => { if (S.page === 'play' && document.visibilityState === 'visible') refreshServers(true); }, 30000);

async function joinServer(s) {
  try { PLAY.log.replaceChildren(); await api.join(s.id); } catch (e) { toast(cleanErr(e), 'error', 6000); }
}

function serverModal(existing) {
  let close;
  const name = h('input', { class: 'input', maxlength: 40, placeholder: 'My server', value: existing ? existing.name : '' });
  const addr = h('input', { class: 'input', placeholder: 'play.example.com or 1.2.3.4:25565', value: existing ? existing.address : '', spellcheck: 'false' });
  const save = async () => {
    if (!addr.value.trim()) { addr.classList.remove('bad'); void addr.offsetWidth; addr.classList.add('bad'); addr.focus(); return; }
    try { S.cfg = await api.saveServer({ id: existing && existing.id, name: name.value, address: addr.value }); close(); renderServers(); } catch (e) { toast(cleanErr(e), 'error'); }
  };
  addr.addEventListener('keydown', (e) => e.key === 'Enter' && save());
  const m = h('div', { class: 'modal' },
    h('div', { class: 'modal-head' }, h('h3', {}, existing ? 'Edit server' : 'Add server')),
    h('div', { class: 'modal-body' }, h('div', { class: 'field' }, h('label', {}, 'Address'), addr), h('div', { class: 'field' }, h('label', {}, 'Name', h('small', {}, 'optional')), name)),
    h('div', { class: 'modal-foot' }, h('button', { class: 'btn', onClick: () => close() }, 'Cancel'), h('button', { class: 'btn primary', onClick: save }, existing ? 'Save' : 'Add')));
  close = openModal(m);
  setTimeout(() => addr.focus(), 120);
}

/* -------------------------------------------------------------------- SKIN */
function loadSkin(url) {
  return new Promise((resolve) => {
    if (!url) { S.skin = null; resolve(); return; }
    const img = new Image();
    img.onload = () => { S.skin = img; resolve(); };
    img.onerror = () => { S.skin = null; resolve(); };
    img.src = url;
  });
}

function drawHead(canvas, img) {
  const k = img.width / 64;
  canvas.width = 32; canvas.height = 32;
  const c = canvas.getContext('2d');
  c.imageSmoothingEnabled = false;
  c.drawImage(img, 8 * k, 8 * k, 8 * k, 8 * k, 0, 0, 32, 32);
  c.drawImage(img, 40 * k, 8 * k, 8 * k, 8 * k, 0, 0, 32, 32);
}

/* ------------------------------------------------------------ 3D PLAYER MODEL */
const MODELS = new Set();
const REDUCE_MOTION = matchMedia('(prefers-reduced-motion: reduce)').matches;
const UV = { head: [0, 0], hat: [32, 0], body: [16, 16], jacket: [16, 32], rArm: [40, 16], rSleeve: [40, 32], lArm: [32, 48], lSleeve: [48, 48], rLeg: [0, 16], rPants: [0, 32], lLeg: [16, 48], lPants: [0, 48] };

/** A plain Steve-like skin used until the user picks their own. */
function makeDefaultSkin() {
  return new Promise((resolve) => {
    const c = document.createElement('canvas');
    c.width = 64; c.height = 64;
    const g = c.getContext('2d');
    const fill = (col, x, y, w, h) => { g.fillStyle = col; g.fillRect(x, y, w, h); };
    const SKIN = '#c98f6a', HAIR = '#4a3320', SHIRT = '#17a7b3', PANTS = '#3a3f9c', SHOE = '#5b5b5b';
    fill(SKIN, 0, 0, 32, 16);
    fill(HAIR, 8, 0, 8, 8); fill(HAIR, 0, 8, 32, 2); fill(HAIR, 24, 8, 8, 8);
    fill('#ffffff', 9, 12, 2, 1); fill('#ffffff', 13, 12, 2, 1); fill('#3b4cc0', 10, 12, 1, 1); fill('#3b4cc0', 13, 12, 1, 1);
    fill('#8a4f3a', 10, 14, 4, 1);
    fill(SHIRT, 16, 16, 24, 16);
    fill(SKIN, 40, 16, 16, 16); fill(SHIRT, 40, 20, 16, 4);
    fill(PANTS, 0, 16, 16, 16); fill(SHOE, 0, 29, 16, 3);
    fill(SKIN, 32, 48, 16, 16); fill(SHIRT, 32, 52, 16, 4);
    fill(PANTS, 16, 48, 16, 16); fill(SHOE, 16, 61, 16, 3);
    const img = new Image();
    img.onload = () => resolve(img);
    img.src = c.toDataURL();
  });
}

function faceRects(u, v, w, h, d) {
  return { top: [u + d, v, w, d], bottom: [u + d + w, v, w, d], right: [u, v + d, d, h], front: [u + d, v + d, w, h], left: [u + d + w, v + d, d, h], back: [u + 2 * d + w, v + d, w, h] };
}

function cropURL(img, rect, flip) {
  const k = img.width / 64;
  const [x, y, w, hgt] = rect;
  const c = document.createElement('canvas');
  c.width = Math.max(1, Math.round(w * k)); c.height = Math.max(1, Math.round(hgt * k));
  const g = c.getContext('2d');
  g.imageSmoothingEnabled = false;
  if (flip) { g.translate(c.width, 0); g.scale(-1, 1); }
  g.drawImage(img, x * k, y * k, w * k, hgt * k, 0, 0, c.width, c.height);
  return c.toDataURL();
}

const div = (cls, style) => h('div', { class: cls, style });

/** One textured cuboid centred on its own origin. grow inflates it (for the overlay layers). */
function makeBox(img, s, [uv, w, hgt, d, grow = 0, mirror = false]) {
  const r = faceRects(uv[0], uv[1], w, hgt, d);
  const src = mirror ? { ...r, left: r.right, right: r.left } : r;
  const W = (w + 2 * grow) * s, H = (hgt + 2 * grow) * s, D = (d + 2 * grow) * s;
  const face = (name, fw, fh, tf) => div('m-face', `width:${fw}px;height:${fh}px;left:${-fw / 2}px;top:${-fh / 2}px;transform:${tf};background-image:url(${cropURL(img, src[name], mirror)})`);
  const box = div('m-part');
  box.append(
    face('front', W, H, `translateZ(${D / 2}px)`),
    face('back', W, H, `rotateY(180deg) translateZ(${D / 2}px)`),
    face('right', D, H, `rotateY(-90deg) translateZ(${W / 2}px)`),
    face('left', D, H, `rotateY(90deg) translateZ(${W / 2}px)`),
    face('top', W, D, `rotateX(90deg) translateZ(${H / 2}px)`),
    face('bottom', W, D, `rotateX(-90deg) translateZ(${H / 2}px)`));
  return box;
}

function renderModel(el, size) {
  if (size) el._s = size;
  // A model marked 'fit' (the big one on the Play page) grows with its box, so it does not look lost in a big window.
  const s = el._fit && el.clientHeight > 0 ? Math.max(el._s, Math.min(16, Math.round(el.clientHeight * 0.52 / 32))) : el._s;
  const img = S.skin || S.defSkin;
  if (!img) return;
  const legacy = img.height === img.width / 2;
  const pref = S.cfg.armModel || 'auto';
  const slim = pref === 'auto' ? S.defSlim : pref === 'slim';
  const aw = !legacy && slim ? 3 : 4;

  const still = (cx, cy, specs) => {
    const g = div('m-part', `transform:translate3d(${cx * s}px,${cy * s}px,0)`);
    specs.forEach((sp) => g.append(makeBox(img, s, sp)));
    return g;
  };
  const limb = (cx, jointY, specs, anim) => {
    const pos = div('m-part', `transform:translate3d(${cx * s}px,${jointY * s}px,0)`);
    const swing = div('m-part ' + anim);
    const holder = div('m-part', `transform:translateY(${6 * s}px)`);
    specs.forEach((sp) => holder.append(makeBox(img, s, sp)));
    swing.append(holder); pos.append(swing);
    return pos;
  };

  const armX = 4 + aw / 2;
  const rot = div('m-rot');
  rot.append(
    still(0, -12, [[UV.head, 8, 8, 8, 0], [UV.hat, 8, 8, 8, 0.5]]),
    still(0, -2, legacy ? [[UV.body, 8, 12, 4, 0]] : [[UV.body, 8, 12, 4, 0], [UV.jacket, 8, 12, 4, 0.25]]),
    limb(-armX, -8, legacy ? [[UV.rArm, aw, 12, 4, 0]] : [[UV.rArm, aw, 12, 4, 0], [UV.rSleeve, aw, 12, 4, 0.25]], 'swing-b'),
    limb(armX, -8, legacy ? [[UV.rArm, aw, 12, 4, 0, true]] : [[UV.lArm, aw, 12, 4, 0], [UV.lSleeve, aw, 12, 4, 0.25]], 'swing-a'),
    limb(-2, 4, legacy ? [[UV.rLeg, 4, 12, 4, 0]] : [[UV.rLeg, 4, 12, 4, 0], [UV.rPants, 4, 12, 4, 0.25]], 'swing-a'),
    limb(2, 4, legacy ? [[UV.rLeg, 4, 12, 4, 0, true]] : [[UV.lLeg, 4, 12, 4, 0], [UV.lPants, 4, 12, 4, 0.25]], 'swing-b'));
  el.replaceChildren(div('m-shadow'), h('div', { class: 'm-wrap', style: `perspective:${s * 70}px` }, rot));

  if (!el._bound) {
    el._bound = true;
    el.addEventListener('pointerdown', (e) => { el._drag = { x: e.clientX, a: el._ang }; el.setPointerCapture(e.pointerId); });
    el.addEventListener('pointermove', (e) => { if (el._drag) el._ang = el._drag.a + (e.clientX - el._drag.x) * 0.8; });
    const end = () => { el._drag = null; el._idleUntil = performance.now() + 2500; };
    el.addEventListener('pointerup', end);
    el.addEventListener('pointercancel', end);
  }
  if (el._ang === undefined) el._ang = 18;
  const tok = (el._tok = {});
  const tick = (now) => {
    if (el._tok !== tok || !el.isConnected) return;
    if (el.offsetParent === null) { setTimeout(() => requestAnimationFrame(tick), 300); return; }
    // Face the viewer with a slow sway; after being dragged, ease back to the front.
    if (!el._drag && now > (el._idleUntil || 0)) {
      const cur = ((el._ang % 360) + 540) % 360 - 180;
      const target = REDUCE_MOTION ? 0 : Math.sin(now / 1700) * 26;
      el._ang = cur + (target - cur) * 0.06;
    }
    rot.style.transform = `rotateX(-12deg) rotateY(${el._ang}deg)`;
    requestAnimationFrame(tick);
  };
  requestAnimationFrame(tick);
}

/** The real default character for this username, read from the game's own files. */
async function loadDefaultSkin() {
  try {
    const d = await api.skinDefault();
    await new Promise((res) => { const img = new Image(); img.onload = () => { S.defSkin = img; res(); }; img.onerror = res; img.src = d.url; });
    S.defSlim = d.slim;
    S.defName = d.name;
  } catch {
    if (!S.defSkin) { S.defSkin = await makeDefaultSkin(); S.defSlim = false; }
  }
  refreshModels();
}

function registerModel(el, size, fit) { el._fit = !!fit; MODELS.add(el); renderModel(el, size); }
let fitTimer = 0;
window.addEventListener('resize', () => { clearTimeout(fitTimer); fitTimer = setTimeout(() => { for (const el of MODELS) if (el._fit && el.isConnected) renderModel(el); }, 120); });
function refreshModels() {
  figureSkin();
  for (const el of MODELS) { if (!el.isConnected) MODELS.delete(el); else renderModel(el); }
}

function skinRow() {
  const view = h('div', { class: 'viewer' });
  const note = h('span', { class: 'hint' });
  const manage = h('button', { class: 'btn', onClick: openSkinModal }, icon('edit'), 'Manage skins');
  const arms = segmented([['auto', 'Arms: auto'], ['wide', 'Classic'], ['slim', 'Slim']], 'armModel');
  arms.addEventListener('click', () => setTimeout(refreshModels, 0));
  const name = activeSkinName();
  note.textContent = name
    ? `Wearing “${name}”. Skins you add are saved, so you can switch any time. Only you see it: servers show offline players as Steve or Alex.`
    : S.defName
      ? `Using the default character the game gives “${S.cfg.username}”: ${S.defName[0].toUpperCase() + S.defName.slice(1)}. Add a PNG skin to wear your own; it is saved for later.`
      : 'Loading your default character from the game files…';
  const row = h('div', { class: 'field' }, h('label', {}, 'Skin', h('small', {}, 'saved in your library')),
    h('div', { class: 'skin-row' }, view, h('div', { class: 'skin-actions' }, arms, h('div', { class: 'inline' }, manage), note)));
  registerModel(view, 6);
  return row;
}

/* ---------------------------------------------------------------- SKIN LIBRARY */
/** Front view of a skin (head, body, arms, legs, overlays), px screen pixels per skin pixel. */
function drawFront(canvas, img, px) {
  const k = img.width / 64;
  const legacy = img.height === img.width / 2;
  canvas.width = 16 * px; canvas.height = 32 * px;
  const c = canvas.getContext('2d');
  c.imageSmoothingEnabled = false;
  const part = (sx, sy, sw, sh, dx, dy, flip) => {
    c.save();
    if (flip) { c.translate((dx + sw) * px, 0); c.scale(-1, 1); c.drawImage(img, sx * k, sy * k, sw * k, sh * k, 0, dy * px, sw * px, sh * px); }
    else c.drawImage(img, sx * k, sy * k, sw * k, sh * k, dx * px, dy * px, sw * px, sh * px);
    c.restore();
  };
  part(20, 20, 8, 12, 4, 8); if (!legacy) part(20, 36, 8, 12, 4, 8);
  part(44, 20, 4, 12, 0, 8); if (!legacy) part(44, 36, 4, 12, 0, 8);
  if (legacy) part(44, 20, 4, 12, 12, 8, true); else { part(36, 52, 4, 12, 12, 8); part(52, 52, 4, 12, 12, 8); }
  part(4, 20, 4, 12, 4, 20); if (!legacy) part(4, 36, 4, 12, 4, 20);
  if (legacy) part(4, 20, 4, 12, 8, 20, true); else { part(20, 52, 4, 12, 8, 20); part(4, 52, 4, 12, 8, 20); }
  part(8, 8, 8, 8, 4, 0); part(40, 8, 8, 8, 4, 0);
}

function skinThumb(src) {
  const canvas = h('canvas', { class: 'skin-thumb' });
  const paint = (img) => drawFront(canvas, img, 4);
  if (src instanceof Image) paint(src);
  else { const img = new Image(); img.onload = () => paint(img); img.src = src; }
  return canvas;
}

const activeSkinName = () => (S.cfg.skins || []).find((s) => s.id === S.cfg.activeSkin)?.name || null;

/** Opens the skin library: every skin you add is kept, so switching is one click. */
async function openSkinModal() {
  let state;
  try { state = await api.skinsList(); } catch (e) { toast(cleanErr(e), 'error'); return; }
  let close;
  const grid = h('div', { class: 'skin-grid' });

  const apply = async (st) => {
    state = st;
    S.cfg.skins = st.skins.map(({ id, name }) => ({ id, name }));
    S.cfg.activeSkin = st.active;
    const cur = st.skins.find((s) => s.id === st.active);
    await loadSkin(cur ? cur.url : null);
    updateUser(); refreshModels(); renderPlayButton();
    if (S.page === 'settings') renderSettings();
  };
  const use = async (id, label) => {
    try { await apply(await api.skinsUse(id)); close(); toast(`Using ${label}. It shows in the game from your next launch.`); } catch (e) { toast(cleanErr(e), 'error'); }
  };

  const draw = () => {
    const cards = [];
    cards.push(h('div', { class: 'skin-card' + (!state.active ? ' on' : ''), onClick: () => use('', 'the default skin') },
      S.defSkin ? skinThumb(S.defSkin) : h('div', { class: 'skin-thumb' }),
      h('b', {}, 'Default'), h('span', {}, S.defName ? S.defName[0].toUpperCase() + S.defName.slice(1) : 'From the game'),
      !state.active ? h('em', { class: 'skin-badge' }, 'In use') : null));
    for (const s of state.skins) {
      const nameEl = h('b', {}, s.name);
      const rename = () => {
        const input = h('input', { class: 'input skin-rename', value: s.name, maxlength: 24 });
        const done = async (save) => {
          if (save && input.value.trim() && input.value.trim() !== s.name) { try { await apply(await api.skinsRename(s.id, input.value)); } catch (e) { toast(cleanErr(e), 'error'); } }
          draw();
        };
        input.addEventListener('keydown', (e) => { if (e.key === 'Enter') done(true); if (e.key === 'Escape') done(false); });
        input.addEventListener('blur', () => done(true));
        nameEl.replaceWith(input); input.focus(); input.select();
      };
      cards.push(h('div', { class: 'skin-card' + (state.active === s.id ? ' on' : ''), onClick: () => use(s.id, `“${s.name}”`) },
        skinThumb(s.url), nameEl, h('span', {}, 'Saved skin'),
        state.active === s.id ? h('em', { class: 'skin-badge' }, 'In use') : null,
        h('div', { class: 'skin-tools', onClick: (e) => e.stopPropagation() },
          h('button', { class: 'icon-btn', title: 'Rename', onClick: rename }, icon('edit')),
          h('button', { class: 'icon-btn danger', title: 'Delete', onClick: async () => { try { await apply(await api.skinsDelete(s.id)); draw(); toast(`Deleted “${s.name}”`); } catch (e) { toast(cleanErr(e), 'error'); } } }, icon('trash')))));
    }
    cards.push(h('div', { class: 'skin-card add', onClick: async () => {
      try {
        const before = state.skins.length;
        const st = await api.skinsAdd();
        if (st.errors && st.errors.length) toast(st.errors.join('\n'), 'error', 8000);
        await apply(st);
        if (st.skins.length > before) { close(); toast(`Added ${st.skins.length - before === 1 ? 'your skin' : st.skins.length - before + ' skins'} and selected it. It shows in the game from your next launch.`, 'info', 6000); }
        else draw();
      } catch (e) { toast(cleanErr(e), 'error'); }
    } }, h('div', { class: 'plus' }, icon('plus')), h('b', {}, 'Add skin'), h('span', {}, 'PNG, 64×64 or 64×32')));
    grid.replaceChildren(...cards);
  };
  draw();

  const m = h('div', { class: 'modal wide' },
    h('div', { class: 'modal-head' }, h('h3', {}, 'Your skins'), h('p', { class: 'hint', style: 'margin-top:4px' }, 'Skins you add are saved here. Click one to wear it.')),
    h('div', { class: 'modal-body' }, grid),
    h('div', { class: 'modal-foot' }, h('button', { class: 'btn', onClick: () => close() }, 'Close')));
  close = openModal(m);
}

/* ---------------------------------------------------------------- MODPACKS */
const PACKS = { query: '', results: [], total: 0, busy: null, ui: null, timer: null, seq: 0, error: '' };

function renderPacks() {
  const root = $('#page-packs');
  const search = h('input', { class: 'input', placeholder: 'Search modpacks…', value: PACKS.query, spellcheck: 'false' });
  const list = h('div', { class: 'mod-list' });
  root.replaceChildren(
    h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, 'Modpacks'), h('p', {}, 'One click installs a complete modded setup as a new profile. From Modrinth.'))),
    h('div', { class: 'mods-bar' }, search), list);

  const draw = () => {
    PACKS.ui = null;
    if (PACKS.error) { list.replaceChildren(h('div', { class: 'vempty' }, PACKS.error)); return; }
    if (!PACKS.results.length) { list.classList.remove('bgrid'); list.replaceChildren(h('div', { class: 'vempty' }, PACKS.seq ? 'No modpacks found.' : skeletons(6, 'list'))); return; }
    const cards = reuseCards(PACKS.cardStore || (PACKS.cardStore = new Map()), PACKS.results.map((m, i) => {
      const busy = PACKS.busy === m.id;
      const make = () => {
        let bar = null;
        let label = null;
        if (busy) {
          bar = h('i', { style: 'width:0%' });
          label = h('span', { class: 'ping wait' }, 'Starting…');
          PACKS.ui = { bar, label };
        }
        const card = browseCard(m, i, h('button', { class: 'btn sm primary', disabled: !!PACKS.busy, onClick: () => install(m) }, busy ? h('span', { class: 'spinner sm' }) : null, busy ? 'Installing' : 'Install'));
        if (busy) card.querySelector('.bc-body').append(h('div', { class: 'bar', style: 'height:6px' }, bar), label);
        return card;
      };
      return { key: m.id, sig: busy ? 'busy' + Math.random() : 'idle|' + !!PACKS.busy, make };
    }));
    if (PACKS.results.length < PACKS.total) cards.push(endlessEnd(() => { if (!PACKS.busy) run(true); }));
    list.classList.remove('still');
    reconcileList(list, cards);
    list.classList.add('bgrid');
  };

  async function run(more = false) {
    const seq = ++PACKS.seq;
    if (!more) { PACKS.results = []; draw(); }
    try {
      const r = await api.packSearch(PACKS.query, more ? PACKS.results.length : 0);
      if (seq !== PACKS.seq) return;
      PACKS.results = more ? PACKS.results.concat(r.hits) : r.hits;
      PACKS.total = r.total;
      PACKS.error = '';
    } catch (e) { if (seq !== PACKS.seq) return; PACKS.error = cleanErr(e); }
    if (S.page === 'packs') draw();
  }

  async function install(m) {
    if (PACKS.busy) return;
    PACKS.busy = m.id;
    draw();
    try {
      S.cfg = await api.packInstall(m.id);
      toast(`Installed ${m.title}. It's ready as a new profile.`, 'info', 6000);
      renderPlay(false);
      PACKS.busy = null;
      go('play');
      return;
    } catch (e) { toast(cleanErr(e), 'error', 9000); }
    PACKS.busy = null;
    if (S.page === 'packs') draw();
  }

  search.addEventListener('input', () => { clearTimeout(PACKS.timer); PACKS.timer = setTimeout(() => { PACKS.query = search.value.trim(); run(); }, 350); });
  if (PACKS.results.length) draw(); else run();
}

function onPackProgress({ pct, label }) {
  const n = Math.round(pct * 100);
  if (PACKS.ui) { PACKS.ui.bar.style.width = n + '%'; PACKS.ui.label.textContent = `${label} · ${n}%`; }
  if (S.updatingPack) {
    S.updatingPack.pct = pct; S.updatingPack.label = label;
    if (S.updatingPack.bar) { S.updatingPack.bar.style.width = n + '%'; S.updatingPack.labelEl.textContent = `${label} · ${n}%`; }
  }
  if (S.importUi) { S.importUi.bar.style.width = n + '%'; S.importUi.label.textContent = `${label} · ${n}%`; }
}

/* --------------------------------------------------------------- CONFIRM / SHARED */
function confirmBox(title, text, label, onConfirm) {
  let close;
  const go = h('button', { class: 'btn danger', onClick: async () => { go.disabled = true; try { await onConfirm(); } catch (e) { toast(cleanErr(e), 'error', 7000); } close(); } }, label);
  close = openModal(h('div', { class: 'modal' },
    h('div', { class: 'modal-head' }, h('h3', {}, title)),
    h('div', { class: 'modal-body' }, h('p', { class: 'hint' }, text)),
    h('div', { class: 'modal-foot' }, h('button', { class: 'btn', onClick: () => close() }, 'Cancel'), go)));
}

const fmtSize = (n) => (n >= 1073741824 ? (n / 1073741824).toFixed(1) + ' GB' : n >= 1048576 ? (n / 1048576).toFixed(1) + ' MB' : Math.max(1, Math.round(n / 1024)) + ' KB');
const fmtDate = (t) => new Date(t).toLocaleString([], { dateStyle: 'medium', timeStyle: 'short' });

/* -------------------------------------------------------------------- LIBRARY */
const LIB = { tab: 'shots' };

async function renderLibrary() {
  const root = $('#page-library');
  const p = selected();
  if (!p) {
    root.replaceChildren(h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, 'Library'))),
      emptyState('Create a profile first', 'Screenshots, worlds and backups belong to a profile.', 'New profile', () => profileModal(null)));
    return;
  }
  const picker = dropdown(S.cfg.profiles.map((x) => [x.id, x.name]), p.id, 'Profile');
  picker.addEventListener('change', async () => { S.cfg = await api.setConfig({ selected: picker.value }); renderPlay(false); renderLibrary(); });
  const tabs = h('div', { class: 'seg', style: 'max-width:380px' });
  const actions = h('div', { class: 'lib-actions' });
  const body = h('div', { class: 'lib-body' });
  root.replaceChildren(
    h('div', { class: 'page-head' }, h('div', {}, h('h1', {}, 'Library'), h('p', {}, 'Screenshots, worlds and backups for this profile.')), picker),
    h('div', { class: 'mods-bar' }, tabs, actions), body);

  const TABS = [['shots', 'Screenshots'], ['worlds', 'Worlds'], ['backups', 'Backups']];
  const drawTabs = () => {
    const i = TABS.findIndex(([k]) => k === LIB.tab);
    tabs.replaceChildren(h('div', { class: 'pill', style: `width:calc((100% - 8px) / 3);transform:translateX(${i * 100}%)` }),
      ...TABS.map(([k, label], j) => h('button', { class: j === i ? 'on' : '', onClick: () => { LIB.tab = k; drawTabs(); show(); } }, label)));
  };
  const spinner = () => body.replaceChildren(skeletons(LIB.tab === 'shots' ? 8 : 5, LIB.tab === 'shots' ? 'grid' : 'list'));
  const fail = (e) => body.replaceChildren(h('div', { class: 'vempty' }, cleanErr(e)));
  const show = () => ({ shots: showShots, worlds: showWorlds, backups: showBackups })[LIB.tab]();

  async function showShots() {
    actions.replaceChildren(h('button', { class: 'btn', onClick: () => api.libFolder(p.id, 'screenshots') }, icon('folder'), 'Open folder'));
    spinner();
    let shots;
    try { shots = await api.libShots(p.id); } catch (e) { fail(e); return; }
    if (LIB.tab !== 'shots') return;
    if (!shots.length) { body.replaceChildren(h('div', { class: 'vempty' }, 'No screenshots yet. Press F2 in the game to take one.')); return; }
    const io = new IntersectionObserver((entries) => {
      for (const e of entries) {
        if (!e.isIntersecting) continue;
        io.unobserve(e.target);
        api.libThumb(p.id, e.target._shot.file, 420).then((url) => { if (url) e.target.style.backgroundImage = `url(${url})`; e.target.classList.add('loaded'); }).catch(() => {});
      }
    }, { root: root, rootMargin: '300px' });
    const els = shots.map((s, i) => { const el = h('div', { class: 'shot', style: `--i:${Math.min(i, 14)}`, onClick: () => openShot(p, shots, i, showShots) }, h('span', {}, fmtDate(s.mtime))); el._shot = s; return el; });
    body.replaceChildren(h('div', { class: 'shot-grid' }, els));
    els.forEach((el) => io.observe(el));
  }

  async function showWorlds() {
    actions.replaceChildren(
      h('button', { class: 'btn', onClick: async () => { try { toast('Backing up all worlds…'); toast('Saved ' + (await api.libWorldBackup(p.id, null))); } catch (e) { toast(cleanErr(e), 'error', 6000); } } }, icon('backup'), 'Back up all'),
      h('button', { class: 'btn', onClick: () => api.libFolder(p.id, 'saves') }, icon('folder'), 'Open folder'));
    spinner();
    let worlds;
    try { worlds = await api.libWorlds(p.id); } catch (e) { fail(e); return; }
    if (LIB.tab !== 'worlds') return;
    if (!worlds.length) { body.replaceChildren(h('div', { class: 'vempty' }, 'No worlds yet. Create one in the game and it shows up here.')); return; }
    body.replaceChildren(h('div', { class: 'server-list' }, worlds.map((w, i) => h('div', { class: 'server-row', style: `--i:${Math.min(i, 12)}` },
      w.icon ? h('img', { class: 'mod-icon', src: w.icon, alt: '' }) : h('div', { class: 'mod-icon ph' }, w.name[0].toUpperCase()),
      h('div', { class: 'mod-main' }, h('b', {}, w.name), h('span', {}, `${fmtSize(w.size)} · last played ${ago(w.mtime).replace('Played ', '')}`)),
      h('button', { class: 'btn sm', onClick: async () => { try { toast('Backing up…'); toast('Saved ' + (await api.libWorldBackup(p.id, w.name))); } catch (e) { toast(cleanErr(e), 'error', 6000); } } }, icon('backup'), 'Back up'),
      h('button', { class: 'icon-btn', title: 'Open folder', onClick: () => api.libWorldOpen(p.id, w.name) }, icon('folder')),
      h('button', { class: 'icon-btn danger', title: 'Delete world', onClick: () => confirmBox(`Delete “${w.name}”?`, 'The world and everything in it is removed from this computer. Back it up first if you might want it again. This cannot be undone.', 'Delete world', async () => { await api.libWorldDelete(p.id, w.name); toast(`Deleted “${w.name}”`); showWorlds(); }) }, icon('trash'))))));
  }

  async function showBackups() {
    actions.replaceChildren();
    spinner();
    let backups;
    try { backups = await api.libBackups(p.id); } catch (e) { fail(e); return; }
    if (LIB.tab !== 'backups') return;
    if (!backups.length) { body.replaceChildren(h('div', { class: 'vempty' }, 'No backups yet. Back up a world from the Worlds tab.')); return; }
    body.replaceChildren(h('div', { class: 'server-list' }, backups.map((b, i) => h('div', { class: 'server-row', style: `--i:${Math.min(i, 12)}` },
      h('div', { class: 'mod-icon ph' }, icon('backup')),
      h('div', { class: 'mod-main' }, h('b', {}, b.name), h('span', {}, `${fmtDate(b.mtime)} · ${fmtSize(b.size)}`)),
      h('button', { class: 'btn sm primary', title: 'Adds the world back next to your other worlds. Nothing is overwritten.', onClick: async () => {
        try { const names = await api.libBackupRestore(p.id, b.file); toast(`Restored as “${names.join('”, “')}”`, 'info', 6000); LIB.tab = 'worlds'; drawTabs(); show(); } catch (e) { toast(cleanErr(e), 'error', 7000); }
      } }, 'Restore'),
      h('button', { class: 'icon-btn', title: 'Show in folder', onClick: () => api.libBackupReveal(p.id, b.file) }, icon('folder')),
      h('button', { class: 'icon-btn danger', title: 'Delete backup', onClick: () => confirmBox('Delete this backup?', `${b.name} (${fmtDate(b.mtime)}) will be removed.`, 'Delete backup', async () => { await api.libBackupDelete(p.id, b.file); showBackups(); }) }, icon('trash'))))));
  }

  drawTabs();
  show();
}

function openShot(p, shots, start, refresh) {
  let i = start;
  let close;
  const img = h('img', { class: 'lb-img', alt: '' });
  const cap = h('span', { class: 'hint' });
  const load = async () => {
    const s = shots[i];
    cap.textContent = `${s.file} · ${fmtDate(s.mtime)} · ${fmtSize(s.size)}  (${i + 1}/${shots.length})`;
    img.classList.remove('in');
    const url = await api.libThumb(p.id, s.file, 1500).catch(() => null);
    if (url && shots[i] === s) { img.src = url; img.classList.add('in'); }
  };
  const step = (d) => { i = (i + d + shots.length) % shots.length; load(); };
  const act = (fn) => async () => { try { await fn(shots[i]); } catch (e) { toast(cleanErr(e), 'error'); } };
  const m = h('div', { class: 'modal lightbox' },
    h('div', { class: 'lb-stage' }, h('button', { class: 'icon-btn lb-nav', onClick: () => step(-1) }, icon('left')), img, h('button', { class: 'icon-btn lb-nav', onClick: () => step(1) }, icon('right'))),
    h('div', { class: 'lb-foot' }, cap,
      h('div', { class: 'inline' },
        h('button', { class: 'btn sm', onClick: act(async (s) => { await api.libShotCopy(p.id, s.file); toast('Copied to clipboard'); }) }, icon('copy'), 'Copy'),
        h('button', { class: 'btn sm', onClick: act((s) => api.libShotOpen(p.id, s.file)) }, 'Open'),
        h('button', { class: 'btn sm danger', onClick: act(async (s) => {
          await api.libShotDelete(p.id, s.file);
          shots.splice(i, 1);
          refresh();
          if (!shots.length) { close(); return; }
          i = Math.min(i, shots.length - 1); load();
        }) }, icon('trash'), 'Delete'),
        h('button', { class: 'btn sm', onClick: () => close() }, 'Close'))));
  close = openModal(m);
  const onKey = (e) => {
    if (!m.isConnected) { document.removeEventListener('keydown', onKey); return; }
    if (e.key === 'ArrowLeft') step(-1);
    if (e.key === 'ArrowRight') step(1);
  };
  document.addEventListener('keydown', onKey);
  load();
}

/* ---------------------------------------------------------------- CRASH HELPER */
function openCrashModal(r) {
  let close;
  const fixes = h('div', { class: 'crash-fixes' });
  const doneIds = new Set();
  const drawFixes = () => fixes.replaceChildren(...r.fixes.map((f, idx) => {
    const done = doneIds.has(idx);
    return h('button', { class: 'btn' + (idx === 0 && !done ? ' primary' : ''), disabled: done, onClick: async () => {
      try {
        if (f.kind === 'open-report') { await api.crashOpen(r.reportFile); return; }
        if (f.kind === 'open-mods') { S.cfg = await api.setConfig({ selected: r.profileId }); renderPlay(false); close(); go('mods'); return; }
        const res = await api.crashFix(r.profileId, f);
        S.cfg = res.config; renderPlay(false);
        doneIds.add(idx); drawFixes();
        toast(res.message);
      } catch (e) { toast(cleanErr(e), 'error', 7000); }
    } }, done ? '✓ ' + f.label : f.label);
  }));
  drawFixes();
  const copy = h('button', { class: 'btn', onClick: async () => { try { await navigator.clipboard.writeText(`${r.title}\n${r.summary}\n\n${r.details}`); toast('Copied. Paste it when asking for help.'); } catch { toast('Could not copy', 'error'); } } }, icon('copy'), 'Copy details');
  const p = S.cfg.profiles.find((x) => x.id === r.profileId);
  const search = p && p.loader === 'fabric' && !r.fixes.some((f) => ['more-memory', 'less-memory', 'auto-java', 'clear-jvm'].includes(f.kind))
    ? h('div', { class: 'field hunt-offer' }, h('div', {}, h('b', {}, 'Not sure which mod it is?'), h('span', { class: 'hint' }, 'The launcher can find it by itself: it starts the game a few times with part of the mods.')),
      h('button', { class: 'btn', onClick: () => { close(); huntModal(p, { world: r.inWorld, suspects: r.fixes.filter((f) => f.kind === 'disable-mod').map((f) => f.modId) }); } }, icon('search'), 'Find the broken mod')) : null;
  if (PLAY.figure) PLAY.figure.setMood('crash');
  const again = h('button', { class: 'btn primary', onClick: async () => { close(); if (S.cfg.selected !== r.profileId) { S.cfg = await api.setConfig({ selected: r.profileId }); renderPlay(false); } onPlay(); } }, icon('play'), 'Try again');
  close = openModal(h('div', { class: 'modal wide' },
    h('div', { class: 'modal-head crash-head' }, h('div', { class: 'crash-ico' }, icon('warn')), h('div', {}, h('h3', {}, r.title), h('p', { class: 'hint', style: 'margin-top:4px' }, r.summary))),
    h('div', { class: 'modal-body' },
      r.fixes.length ? h('div', { class: 'field' }, h('label', {}, 'Suggested fixes'), fixes) : null, search,
      h('div', { class: 'field' }, h('label', {}, 'What the game said', h('small', {}, `exit code ${r.exitCode}`)), h('pre', { class: 'crash-details' }, r.details))),
    h('div', { class: 'modal-foot' }, copy, h('button', { class: 'btn', onClick: () => close() }, 'Close'), again)), calmDown);
}
/** The character gets over a crash a little after its dialog was closed. */
function calmDown() {
  setTimeout(() => { if (PLAY.figure && PLAY.figure.mood === 'crash' && !$('.scrim:not(.out)')) PLAY.figure.setMood('idle'); }, 5000);
}

/* ------------------------------------------------------------------ the Rool account */
const NAME_TEXT = {
  mine: 'This nickname is yours. Nobody else can change how it looks in Rool.',
  taken: 'This nickname belongs to another player. You can still play with it, but you cannot change its cosmetics. Pick another one, or enter your recovery code if it is yours.',
  limit: 'You already own 3 nicknames. Give one up to make this one yours.',
  reserved: 'Pick your own nickname to make it yours.',
  offline: 'The Rool server does not answer. Your nickname will be checked later.',
  old: 'Nicknames are not protected yet: the Rool server has to be updated first.',
  clock: 'The Rool server did not accept this computer. Check its date and time.',
  locked: 'The account on this computer cannot be opened. Enter your recovery code to get your nickname back.',
};
const nameState = (a) => (a.locked ? 'locked' : a.state);

/** What the settings show about the nickname. */
function accountRows() {
  const box = h('div', { class: 'acc' }, h('p', { class: 'hint' }, 'Checking your nickname…'));
  const paint = (a) => {
    S.account = a;
    const state = nameState(a);
    const others = a.names.filter((n) => n.toLowerCase() !== a.name.toLowerCase());
    box.replaceChildren(...[
      h('div', { class: 'acc-state ' + (state === 'mine' ? 'ok' : state === 'taken' || state === 'locked' ? 'bad' : '') }, icon(state === 'mine' ? 'check' : 'warn'),
        h('div', {}, h('b', {}, state === 'mine' ? a.name + ' is yours' : state === 'taken' ? a.name + ' is taken' : a.name), h('span', { class: 'hint' }, NAME_TEXT[state] || ''))),
      a.locked || (!a.names.length && a.state !== 'offline') ? null : setRow('Recovery code', a.saved ? 'Brings your nickname back on a new computer' : 'You have not saved it yet. Without it a lost nickname cannot be brought back', h('button', { class: 'btn' + (a.saved ? '' : ' primary'), onClick: () => codeModal(false) }, 'Show')),
      setRow('Have a code?', 'Use it on a new computer or after Windows was reinstalled', h('button', { class: 'btn', onClick: restoreModal }, 'Enter code')),
      ...others.map((n) => setRow('You also own ' + n, 'A name you give up can be taken by anybody', h('button', { class: 'btn', onClick: () => releaseModal(n) }, 'Give up')))].filter(Boolean));
  };
  if (S.account) paint(S.account);
  api.account().then(paint).catch(() => {});
  S.paintAccount = (a) => { if (box.isConnected) paint(a); };
  return box;
}

async function codeModal(first) {
  const code = await api.accountCode();
  if (!code || $('.scrim:not(.out)')) return;
  const done = async () => { await api.accountSaved(); if (S.account) { S.account.saved = true; if (S.paintAccount) S.paintAccount(S.account); } };
  const close = openModal(h('div', { class: 'modal' },
    h('div', { class: 'modal-head' }, h('h3', {}, first ? S.cfg.username + ' is now yours' : 'Recovery code')),
    h('div', { class: 'modal-body' },
      h('p', { class: 'hint' }, first ? 'Nobody else can use this nickname in Rool. Save this code: it brings the nickname back on a new computer or after Windows was reinstalled.' : 'It brings your nickname back on a new computer or after Windows was reinstalled.'),
      h('div', { class: 'acc-code' }, code),
      h('p', { class: 'hint' }, 'Do not show it to anybody. Whoever has the code owns the nickname.')),
    h('div', { class: 'modal-foot' },
      h('button', { class: 'btn', onClick: () => close() }, first ? 'Later' : 'Close'),
      h('button', { class: 'btn', onClick: async () => { await api.accountCopy(); await done(); toast('Copied. Put it somewhere safe.', 'ok'); } }, icon('copy'), 'Copy'),
      h('button', { class: 'btn primary', onClick: async () => { try { if (await api.accountSave()) { await done(); toast('Recovery code saved', 'ok'); close(); } } catch (e) { toast(cleanErr(e), 'error'); } } }, 'Save to a file'))));
}

function restoreModal() {
  const input = h('input', { class: 'input acc-input', placeholder: 'XXXX-XXXX-XXXX-XXXX-XXXX-XXXX-XXXX', spellcheck: 'false', maxlength: 60 });
  const bad = h('p', { class: 'hint acc-bad' });
  const go2 = h('button', { class: 'btn primary', onClick: async () => {
    go2.disabled = true;
    try {
      const a = await api.accountRestore(input.value);
      S.account = a;
      if (S.paintAccount) S.paintAccount(a);
      close();
      const names = a.names || [];
      if (names.length && !names.some((n) => n.toLowerCase() === S.cfg.username.toLowerCase())) toast('Your nicknames: ' + names.join(', ') + '. Type one above to use it.', 'ok', 8000);
      else toast(a.state === 'mine' ? S.cfg.username + ' is yours again' : 'The code was accepted', 'ok');
    } catch (e) { bad.textContent = cleanErr(e); go2.disabled = false; }
  } }, 'Bring it back');
  input.addEventListener('keydown', (e) => { if (e.key === 'Enter') go2.click(); });
  const own = S.account && !S.account.locked && (S.account.names || []).length;
  const close = openModal(h('div', { class: 'modal' },
    h('div', { class: 'modal-head' }, h('h3', {}, 'Enter your recovery code')),
    h('div', { class: 'modal-body' }, input, bad,
      own ? h('p', { class: 'hint' }, `This replaces the account that is here now (${S.account.names.join(', ')}). Save its own code first if you want to keep it.`) : null),
    h('div', { class: 'modal-foot' }, h('button', { class: 'btn', onClick: () => close() }, 'Cancel'), go2)));
}

function releaseModal(name) {
  const close = openModal(h('div', { class: 'modal' },
    h('div', { class: 'modal-head' }, h('h3', {}, `Give up ${name}?`)),
    h('div', { class: 'modal-body' }, h('p', { class: 'hint' }, 'Its cosmetics are removed and anybody can take the name.')),
    h('div', { class: 'modal-foot' }, h('button', { class: 'btn', onClick: () => close() }, 'Keep it'), h('button', { class: 'btn danger', onClick: async () => {
      const a = await api.accountRelease(name);
      close();
      if (a.state !== 'free') toast('The server did not answer. Try again later.', 'error');
      if (S.paintAccount) api.account().then(S.paintAccount);
    } }, 'Give up'))));
}

/** The answer of the server about the nickname, whenever it changes. */
function onAccount(a) {
  const before = S.account;
  S.account = a;
  if (S.paintAccount) S.paintAccount(a);
  const state = nameState(a);
  if (state === 'mine' && !a.saved && !localStorage.getItem('codeShown')) { localStorage.setItem('codeShown', '1'); setTimeout(() => codeModal(true), 900); }
  else if ((state === 'taken' || state === 'locked' || state === 'limit') && !(before && before.name === a.name && nameState(before) === state)) toast(NAME_TEXT[state], 'error', 9000);
}

/* --------------------------------------------------- the search for the broken mod */
function huntModal(p, { world = false, suspects = [] } = {}) {
  const body = h('div', { class: 'modal-body' });
  const foot = h('div', { class: 'modal-foot' });
  let running = false;
  let when = world ? 'world' : 'start';
  const off = api.onHunt((s) => {
    if (!running) return;
    if (!s.starts) { step.textContent = s.label; return; }
    step.textContent = `Start ${s.starts} of about ${s.about}`;
    bar.firstChild.style.width = Math.min(96, (100 * (s.starts - 0.5)) / s.about) + '%';
    note.textContent = s.on === s.all ? 'Trying it with all the mods' : s.on === 0 ? 'Trying it without any mods' : `Trying it with ${s.on} of ${s.all} mods` + (s.left > 1 && s.left < s.all ? `. ${s.left} are still suspects` : '');
  });
  const step = h('b', {}, 'Getting ready');
  const note = h('span', { class: 'hint' });
  const bar = h('div', { class: 'bar' }, h('i'));
  const close = openModal(h('div', { class: 'modal' },
    h('div', { class: 'modal-head' }, h('h3', {}, 'Find the broken mod')), body, foot), () => { off(); if (running) api.huntStop(); calmDown(); });
  const closeBtn = (text = 'Close') => h('button', { class: 'btn', onClick: () => close() }, text);

  function ask() {
    const seg = h('div', { class: 'seg' });
    const draw = () => seg.replaceChildren(h('div', { class: 'pill', style: `width:calc((100% - 8px) / 2);transform:translateX(${when === 'world' ? 100 : 0}%)` }),
      ...[['start', 'When it starts'], ['world', 'When a world opens']].map(([k, label]) => h('button', { class: when === k ? 'on' : '', onClick: () => { when = k; draw(); } }, label)));
    draw();
    body.replaceChildren(
      h('div', { class: 'field' }, h('label', {}, 'When does the game break?'), seg),
      h('p', { class: 'hint' }, 'The game will open and close by itself several times, in a small silent window. It usually takes a few minutes. Leave the window alone until it is done.'),
      h('p', { class: 'hint' }, 'Everything happens in a copy of ' + p.name + '. Your mods, settings and worlds stay as they are.'));
    foot.replaceChildren(closeBtn('Cancel'), h('button', { class: 'btn primary', onClick: start }, 'Start'));
  }

  async function start() {
    running = true;
    bar.firstChild.style.width = '0%';
    note.textContent = '';
    body.replaceChildren(h('div', { class: 'progress-top' }, step), bar, note);
    foot.replaceChildren(closeBtn('Stop'));
    try {
      const r = await api.huntStart({ profileId: p.id, world: when === 'world', suspects });
      running = false;
      if (r) done(r);
    } catch (e) {
      running = false;
      say('The search stopped', cleanErr(e), h('button', { class: 'btn primary', onClick: start }, 'Try again'));
    }
  }

  const say = (title, text, ...buttons) => {
    body.replaceChildren(h('div', { class: 'hunt-result' }, h('b', {}, title), h('span', { class: 'hint' }, text)));
    foot.replaceChildren(closeBtn(), ...buttons);
  };

  function done(r) {
    const mods = h('button', { class: 'btn primary', onClick: async () => { S.cfg = await api.setConfig({ selected: p.id }); renderPlay(false); close(); go('mods'); } }, 'Open mods');
    if (r.kind === 'fine') return say('The game works', when === 'world' ? 'It opened the world with all the mods on. The trouble may come only later in the game, or by chance.' : 'It started with all the mods on. If it breaks when a world opens, run the search again and choose that.', h('button', { class: 'btn', onClick: ask }, 'Search again'));
    if (r.kind === 'mismatch') return say('Your mods do not fit together', 'One of them asks for a mod that is missing or has the wrong version. Updating all mods usually helps.', mods);
    if (r.kind === 'not-mods') return say('It is not a mod', 'The game breaks without any mods too. Try updating your graphics driver, or automatic Java in Settings.');
    const chosen = r.culprits.map((g) => g[0]);
    const rows = r.culprits.map((g, i) => h('div', { class: 'hunt-mod' },
      g.length > 1
        ? h('div', {}, h('b', {}, `${g[0].name} and ${g[1].name}`), h('span', { class: 'hint' }, 'Each works alone, but not together. One of them has to go:'))
        : h('div', {}, h('b', {}, g[0].name), h('span', { class: 'hint' }, g[0].file)),
      g.length > 1 ? dropdownFor(g, (m) => { chosen[i] = m; drawAlso(); }) : null));
    const also = h('p', { class: 'hint' });
    const drawAlso = () => {
      const names = [...new Set(chosen.flatMap((m) => m.also.map((x) => x.name)))];
      also.textContent = names.length ? `Goes off too, because it cannot work without it: ${names.join(', ')}.` : '';
    };
    drawAlso();
    const many = r.culprits.length > 1;
    body.replaceChildren(
      h('div', { class: 'hunt-result' }, h('b', {}, many ? 'Found the broken mods' : 'Found it'), h('span', { class: 'hint' }, r.sure ? (many ? 'Without them the game works.' : r.culprits[0].length > 1 ? 'These two break the game.' : 'Without it the game works.') : 'There is more trouble than these. Turn them off and search again.')),
      ...rows, also);
    foot.replaceChildren(closeBtn('Leave it on'), h('button', { class: 'btn primary', onClick: async () => {
      try {
        await api.huntOff(p.id, [...new Set(chosen.flatMap((m) => [m.file, ...m.also.map((x) => x.file)]))]);
        toast(`Turned off ${chosen.map((m) => m.name).join(', ')}. You can turn it on again in Mods.`, 'ok', 6000);
        close();
        if (S.page === 'mods') renderMods();
      } catch (e) { toast(cleanErr(e), 'error', 7000); }
    } }, 'Turn off'));
  }
  function dropdownFor(group, pick) {
    const d = dropdown(group.map((m, i) => [String(i), m.name]), '0', 'Mod to turn off');
    d.addEventListener('change', () => pick(group[+d.value]));
    return d;
  }
  ask();
}

/* ----------------------------------------------------------------- SHARING */
function shareModal(p) {
  let close;
  const note = h('p', { class: 'hint' }, 'Friends get the same Minecraft version, mod loader and mods, downloaded from Modrinth. Your worlds, skins and settings stay private.');
  const copy = h('button', { class: 'btn primary', onClick: async () => {
    try {
      const r = await api.shareCode(p.id);
      await navigator.clipboard.writeText(r.code);
      toast(r.pack ? 'Share code copied. It points to the exact modpack version.' : `Share code copied. ${r.mods} mod${r.mods === 1 ? '' : 's'} included${r.skipped ? `; ${r.skipped} not on Modrinth can’t be shared` : ''}.`, 'info', 6500);
      close();
    } catch (e) { toast(cleanErr(e), 'error', 7000); }
  } }, icon('copy'), 'Copy share code');
  const save = h('button', { class: 'btn', onClick: async () => {
    try { const f = await api.shareSave(p.id); if (f) { toast('Saved the profile file'); close(); } } catch (e) { toast(cleanErr(e), 'error', 7000); }
  } }, icon('download'), 'Save as file…');
  // a full copy as a zip: pick what goes in
  const ZIP_PARTS = [['mods', 'Mods', true], ['config', 'Settings and servers', true], ['resourcepacks', 'Resource packs', true], ['shaderpacks', 'Shaders', true], ['saves', 'Worlds', false]];
  const chosen = new Set(ZIP_PARTS.filter(([, , on]) => on).map(([k]) => k));
  const rows = h('div', { class: 'zip-parts' });
  const drawRows = (sizes) => rows.replaceChildren(...ZIP_PARTS.map(([k, label]) => {
    const size = sizes ? sizes[k] : null;
    if (size === 0) chosen.delete(k); // nothing there to put in
    const box = h('input', { type: 'checkbox', checked: chosen.has(k), disabled: size === 0 });
    box.addEventListener('change', () => (box.checked ? chosen.add(k) : chosen.delete(k)));
    return h('label', { class: 'check-inline zip-row' }, box, label, h('small', {}, size == null ? '' : size ? fmtSize(size) : 'empty'));
  }));
  drawRows(null);
  api.zipSizes(p.id).then(drawRows).catch(() => {});
  const exportZip = h('button', { class: 'btn', onClick: async (e) => {
    const b = e.currentTarget;
    b.disabled = true;
    try {
      const r = await api.zipExport(p.id, [...chosen]);
      if (r) { toast('Saved ' + r.files + ' files (' + fmtSize(r.bytes) + ') to a zip', 'ok', 6000); close(); }
    } catch (err) { toast(cleanErr(err), 'error', 8000); }
    b.disabled = false;
  } }, icon('download'), 'Export as .zip…');
  close = openModal(h('div', { class: 'modal' },
    h('div', { class: 'modal-head' }, h('h3', {}, 'Share “' + p.name + '”')),
    h('div', { class: 'modal-body' }, note, h('div', { class: 'inline' }, copy, save),
      h('div', { class: 'field', style: 'margin-top:14px' }, h('label', {}, 'Full copy as a zip', h('small', {}, 'Everything chosen below, files included. Open it again with Import.')), rows, h('div', { class: 'inline' }, exportZip))),
    h('div', { class: 'modal-foot' }, h('button', { class: 'btn', onClick: () => close() }, 'Close'))));
}

function importModal() {
  let close;
  let busy = false;
  const text = h('textarea', { class: 'input', rows: 5, placeholder: 'Paste a share code here (it starts with rool1:)', spellcheck: 'false', style: 'resize:vertical;min-height:110px' });
  const bar = h('i', { style: 'width:0%' });
  const label = h('span', { class: 'ping wait' }, '');
  const prog = h('div', { class: 'import-prog', style: 'display:none' }, h('div', { class: 'bar', style: 'height:6px' }, bar), label);
  const file = h('button', { class: 'btn', onClick: async () => { try { const t = await api.shareOpenFile(); if (t) text.value = t; } catch (e) { toast(cleanErr(e), 'error'); } } }, icon('folder'), 'Open file…');
  const otherBtn = h('button', { class: 'btn', onClick: () => { if (!busy) { close(); foreignModal(); } } }, icon('folder'), 'From another launcher…');
  const zipBtn = h('button', { class: 'btn', onClick: async () => {
    if (busy) return;
    busy = true; zipBtn.disabled = true; go.disabled = true; file.disabled = true;
    prog.style.display = ''; label.textContent = 'Working…';
    S.importUi = { bar, label };
    const reset = () => { S.importUi = null; busy = false; zipBtn.disabled = false; go.disabled = false; file.disabled = false; prog.style.display = 'none'; };
    try {
      const r = await api.zipImport();
      if (!r) { reset(); return; }
      if (r.kind === 'confirm') { S.importUi = null; close(); zipConfirmModal(r); return; }
      S.importUi = null; S.cfg = r.config; renderPlay(false); close();
      toast('“' + r.name + '” imported as a new profile' + (r.files ? ' with ' + r.files + ' files' : '') + '.', 'ok', 7000);
    } catch (e) { reset(); toast(cleanErr(e), 'error', 9000); }
  } }, icon('download'), 'Import .zip…');
  const addBtn = h('button', { class: 'btn', title: 'Put the files of a zip into the profile you have selected', onClick: async () => {
    if (busy || !selected()) return;
    try {
      const r = await api.zipAdd(selected().id);
      if (r) { close(); toast('Added ' + r.files + ' files to ' + r.name + (r.skipped ? ' (' + r.skipped + ' skipped)' : '') + '.', 'ok', 7000); }
    } catch (e) { toast(cleanErr(e), 'error', 9000); }
  } }, icon('plus'), 'Add a zip to this profile…');
  const go = h('button', { class: 'btn primary', onClick: async () => {
    if (busy) return;
    if (!text.value.trim()) { text.classList.remove('bad'); void text.offsetWidth; text.classList.add('bad'); return; }
    busy = true; go.disabled = true; file.disabled = true; text.disabled = true;
    prog.style.display = ''; label.textContent = 'Starting…';
    S.importUi = { bar, label };
    try {
      const r = await api.shareImport(text.value);
      S.cfg = r.config; renderPlay(false);
      S.importUi = null; close();
      toast(r.failed ? `Imported. ${r.failed} mod${r.failed === 1 ? '' : 's'} could not be downloaded.` : 'Profile imported and ready to play.', r.failed ? 'error' : 'info', 7000);
    } catch (e) { S.importUi = null; busy = false; go.disabled = false; file.disabled = false; text.disabled = false; prog.style.display = 'none'; toast(cleanErr(e), 'error', 8000); }
  } }, icon('download'), 'Import');
  close = openModal(h('div', { class: 'modal' },
    h('div', { class: 'modal-head' }, h('h3', {}, 'Import a profile')),
    h('div', { class: 'modal-body' }, h('p', { class: 'hint' }, 'Paste a share code from a friend, or open a .roolprofile file. Mods are downloaded from Modrinth.'), text, h('div', { class: 'grid2' }, file, zipBtn, otherBtn, addBtn), h('p', { class: 'hint' }, 'Import .zip makes a new profile from a zip: one made here, a Modrinth modpack (.mrpack), or an export from another launcher such as Prism, CurseForge or Vortex. The last button puts a zip into the profile you already have.'), prog),
    h('div', { class: 'modal-foot' }, h('button', { class: 'btn', onClick: () => { if (!busy) close(); } }, 'Cancel'), go)));
  setTimeout(() => text.focus(), 120);
}

/* A zip from another launcher: show what was found and let the person correct it before the profile is made. */
function zipConfirmModal(r) {
  let close;
  let busy = false;
  const m = r.meta || {};
  const name = h('input', { class: 'input', value: m.name || '', maxlength: 32, placeholder: 'Profile name', spellcheck: 'false' });
  const mc = h('input', { class: 'input', value: m.mc || '', placeholder: 'Minecraft version, for example 26.3', spellcheck: 'false' });
  const loader = dropdown(LOADER_CHOICES, m.loader || 'vanilla', 'Mod loader');
  const bar = h('i', { style: 'width:0%' });
  const label = h('span', { class: 'ping wait' }, '');
  const prog = h('div', { class: 'import-prog', style: 'display:none' }, h('div', { class: 'bar', style: 'height:6px' }, bar), label);
  const go = h('button', { class: 'btn primary', onClick: async () => {
    if (busy) return;
    if (!mc.value.trim()) { mc.classList.remove('bad'); void mc.offsetWidth; mc.classList.add('bad'); return; }
    busy = true; go.disabled = true; prog.style.display = ''; label.textContent = 'Copying files…';
    S.importUi = { bar, label };
    try {
      const x = await api.zipImportAs({ file: r.file, name: name.value.trim(), mc: mc.value.trim(), loader: loader.value, lv: m.lv, ramMb: m.ramMb });
      S.importUi = null; S.cfg = x.config; renderPlay(false); close();
      toast('“' + x.name + '” imported with ' + x.files + ' files' + (x.listedMods ? '. The ' + x.listedMods + ' mods CurseForge lists are not in the zip.' : '.'), x.listedMods ? 'info' : 'ok', 9000);
    } catch (e) { S.importUi = null; busy = false; go.disabled = false; prog.style.display = 'none'; toast(cleanErr(e), 'error', 9000); }
  } }, icon('download'), 'Create profile');
  close = openModal(h('div', { class: 'modal' },
    h('div', { class: 'modal-head' }, h('h3', {}, 'Import from ' + r.from)),
    h('div', { class: 'modal-body' },
      h('p', { class: 'hint' }, 'This zip becomes a new profile. Check what the launcher found and correct it if needed.'),
      h('div', { class: 'field' }, h('label', {}, 'Name'), name),
      h('div', { class: 'field' }, h('label', {}, 'Minecraft version', h('small', {}, m.mc ? 'found in the zip' : 'not in the zip: type it')), mc),
      h('div', { class: 'field' }, h('label', {}, 'Mod loader'), loader),
      r.listedMods ? h('p', { class: 'hint' }, 'This is a CurseForge pack: it lists ' + r.listedMods + ' mods that CurseForge hosts, which the launcher can not download. Only the files inside the zip come along. The Modrinth version of the pack (.mrpack) installs completely.') : null,
      prog),
    h('div', { class: 'modal-foot' }, h('button', { class: 'btn', onClick: () => { if (!busy) close(); } }, 'Cancel'), go)));
  setTimeout(() => name.focus(), 120);
}

/* ------------------------------------------------- PROFILES FROM OTHER LAUNCHERS */
const FOREIGN_PARTS = [['mods', 'Mods'], ['config', 'Settings and servers'], ['resourcepacks', 'Resource packs'], ['shaderpacks', 'Shaders'], ['saves', 'Worlds']];
const LOADER_CHOICES = [['vanilla', 'Vanilla'], ['fabric', 'Fabric'], ['forge', 'Forge'], ['neoforge', 'NeoForge']];

function foreignModal() {
  let close;
  let busy = false;
  const rows = [];
  const parts = new Set(FOREIGN_PARTS.map(([k]) => k));
  const list = h('div', { class: 'foreign-list' });
  const info = h('p', { class: 'hint' }, 'Looking for profiles from other launchers…');
  const bar = h('i', { style: 'width:0%' });
  const label = h('span', { class: 'ping wait' }, '');
  const prog = h('div', { class: 'import-prog', style: 'display:none' }, h('div', { class: 'bar', style: 'height:6px' }, bar), label);
  const partBoxes = h('div', { class: 'foreign-parts' }, FOREIGN_PARTS.map(([k, name]) => {
    const box = h('input', { type: 'checkbox', checked: true });
    box.addEventListener('change', () => { if (box.checked) parts.add(k); else parts.delete(k); drawTotal(); });
    return h('label', { class: 'check-inline' }, box, name);
  }));
  const total = h('span', { class: 'hint' });
  const go = h('button', { class: 'btn primary', disabled: true, onClick: async () => {
    const chosen = rows.filter((r) => r.on);
    if (busy || !chosen.length) return;
    busy = true; go.disabled = true; prog.style.display = ''; label.textContent = 'Starting…';
    S.importUi = { bar, label };
    try {
      const r = await api.foreignImport(chosen.map((x) => ({ game: x.f.game, name: x.name.value.trim() || x.f.name, mc: x.mc.value.trim() || 'latest', loader: x.loader.value, lv: x.f.lv, ramMb: x.f.ramMb, parts: [...parts] })));
      S.importUi = null; S.cfg = r.config; renderPlay(false); close();
      toast(r.imported + ' profile' + (r.imported === 1 ? '' : 's') + ' imported' + (r.problems.length ? '. Problems: ' + r.problems.join('; ') : '.'), r.problems.length ? 'error' : 'ok', 8000);
    } catch (e) { S.importUi = null; busy = false; go.disabled = false; prog.style.display = 'none'; toast(cleanErr(e), 'error', 9000); }
  } }, icon('download'), 'Import');
  const drawTotal = () => {
    const bytes = rows.filter((r) => r.on).reduce((a, r) => a + [...parts].reduce((b, k) => b + (r.f.sizes[k] || 0), 0), 0);
    total.textContent = rows.some((r) => r.on) ? 'About ' + fmtSize(bytes) + ' will be copied. Your original files are not changed.' : '';
    go.disabled = busy || !rows.some((r) => r.on);
  };
  const show = (items) => {
    for (const f of items) if (!rows.some((r) => r.f.dir === f.dir)) {
      const check = h('input', { type: 'checkbox' });
      const name = h('input', { class: 'input sm', value: f.name, maxlength: 32, spellcheck: 'false' });
      const mc = h('input', { class: 'input sm', value: f.mc || '', placeholder: 'version, e.g. 26.3', spellcheck: 'false', style: 'max-width:150px' });
      const loader = dropdown(LOADER_CHOICES, f.loader || 'vanilla', 'Mod loader');
      const row = { f, name, mc, loader, on: false };
      check.addEventListener('change', () => { row.on = check.checked; drawTotal(); });
      rows.push(row);
      const sz = FOREIGN_PARTS.map(([k, n]) => (f.sizes[k] ? n.split(' ')[0] + ' ' + fmtSize(f.sizes[k]) : '')).filter(Boolean).join(' · ');
      list.append(h('div', { class: 'foreign-row' },
        h('label', { class: 'check-inline' }, check, h('b', {}, f.launcher), h('small', {}, ' ' + f.dir.split(/[\\/]/).slice(-2).join('/'))),
        h('div', { class: 'foreign-fields' }, name, mc, loader), h('small', { class: 'hint' }, sz || 'nothing to copy')));
    }
    info.textContent = rows.length ? 'Tick the profiles to bring in. Check the version and loader, then press Import.' : 'No profiles found here. Use “Pick a folder…” and choose an instance, or the folder that holds your instances.';
    drawTotal();
  };
  const pick = h('button', { class: 'btn', onClick: async () => {
    try { const r = await api.foreignBrowse(); if (r) show(r.items.length ? r.items : []); if (r && !r.items.length) toast('No instances found in that folder', 'info', 6000); } catch (e) { toast(cleanErr(e), 'error', 8000); }
  } }, icon('folder'), 'Pick a folder…');
  close = openModal(h('div', { class: 'modal', style: 'width:min(680px,calc(100vw - 48px))' },
    h('div', { class: 'modal-head' }, h('h3', {}, 'Import from another launcher')),
    h('div', { class: 'modal-body' }, info, h('div', { class: 'inline' }, pick), list,
      h('div', { class: 'field' }, h('label', {}, 'What to copy'), partBoxes, total), prog),
    h('div', { class: 'modal-foot' }, h('button', { class: 'btn', onClick: () => { if (!busy) close(); } }, 'Cancel'), go)));
  api.foreignKnown().then(show).catch(() => show([]));
}

/* ---------------------------------------------------------- MODPACK UPDATES */
async function updatePack(p) {
  if (S.updatingPack) return;
  if (S.status !== 'idle') { toast('Close the game before updating a modpack', 'error'); return; }
  S.updatingPack = { id: p.id, pct: 0, label: 'Starting…' };
  renderProfiles();
  try { S.cfg = await api.packUpdate(p.id); delete S.packUpdates[p.id]; toast(`${p.name} is up to date`, 'info', 5000); } catch (e) { toast(cleanErr(e), 'error', 9000); }
  S.updatingPack = null;
  renderPlay(false);
}

async function checkPackUpdates() {
  for (const p of S.cfg.profiles) {
    if (!p.loader || p.loader === 'vanilla') continue;
    try { const r = await api.packCheck(p.id); if (r && r.available) S.packUpdates[p.id] = r; } catch { /* offline: skip */ }
  }
  renderProfiles();
}

/* --------------------------------------------------------------- SETTINGS */
let saveTimer;
let savedEl;
function queueSave(patch) {
  clearTimeout(saveTimer);
  saveTimer = setTimeout(async () => {
    try {
      S.cfg = await api.setConfig(patch);
      updateUser(); renderPlay(false);
      if ('username' in patch) loadDefaultSkin();
      if ('character' in patch) buildFigure();
      if ('armModel' in patch) figureSkin();
      savedEl.classList.add('show');
      setTimeout(() => savedEl.classList.remove('show'), 1400);
    } catch (e) { toast(cleanErr(e), 'error'); }
  }, 350);
}
const pending = {};
const save = (k, v) => { pending[k] = v; queueSave({ ...pending }); setTimeout(() => delete pending[k], 400); };

function slider(label, key, min, max, step, onChange) {
  const val = h('span', { class: 'val' });
  const input = h('input', { type: 'range', min, max, step, value: S.cfg[key] });
  const fmt = (v) => (v >= 1024 ? (v / 1024).toFixed(v % 1024 ? 2 : 0).replace(/\.?0+$/, '') + ' GB' : v + ' MB');
  const paint = () => { val.textContent = fmt(+input.value); input.style.setProperty('--p', ((input.value - min) / (max - min)) * 100 + '%'); };
  input.addEventListener('input', () => { paint(); onChange(+input.value); });
  paint();
  return { el: h('div', { class: 'field' }, h('label', {}, label, val), input), input, paint };
}

function toggle(title, sub, key) {
  const t = h('div', { class: 'toggle' + (S.cfg[key] ? ' on' : ''), role: 'switch' });
  const row = h('div', { class: 'switch-row', style: 'cursor:pointer', onClick: () => { S.cfg[key] = !S.cfg[key]; t.classList.toggle('on', S.cfg[key]); save(key, S.cfg[key]); } }, h('div', {}, h('b', {}, title), h('span', {}, sub)), t);
  return row;
}

function segmented(options, key) {
  const pill = h('div', { class: 'pill' });
  const seg = h('div', { class: 'seg' }, pill);
  const place = () => {
    const i = options.findIndex(([v]) => v === S.cfg[key]);
    pill.style.width = `calc((100% - 8px) / ${options.length})`;
    pill.style.transform = `translateX(${Math.max(0, i) * 100}%)`;
    $$('button', seg).forEach((b, j) => b.classList.toggle('on', j === i));
  };
  options.forEach(([v, label]) => seg.append(h('button', { onClick: () => { S.cfg[key] = v; place(); save(key, v); } }, label)));
  seg.paint = place;
  place();
  return seg;
}

// Total time in the game and which profile is played most, from the play time the launcher keeps per profile.
function playStats() {
  const played = S.cfg.profiles.filter((p) => p.playTime).sort((x, y) => y.playTime - x.playTime);
  const total = played.reduce((n, p) => n + p.playTime, 0);
  const rows = played.length
    ? [h('p', { class: 'hint' }, 'In total you have played ' + (fmtPlay(total) || 'less than a minute') + '.'),
       ...played.slice(0, 5).map((p) => h('div', { class: 'field' }, h('label', {}, p.name, h('small', {}, fmtPlay(p.playTime) || 'less than a minute'))))]
    : [h('p', { class: 'hint' }, 'Play a profile and its time shows up here.')];
  return h('div', { class: 'set-stats' }, h('b', {}, 'Your time in Minecraft'), ...rows);
}

function backgroundSettings() {
  S.cfg.bgMode = S.cfg.bgMode || 'landscape';
  const MODES = [['landscape', 'Landscape', 'Drawn, follows the time of day'], ['screenshot', 'My screenshot', 'The newest one of the selected profile'], ['file', 'Picture or video', 'Your own file']];
  const tiles = MODES.map(([mode, title, about]) => h('button', { class: 'bg-tile', onClick: () => choose(mode) },
    h('span', { class: 'bg-pic ' + mode }), h('b', {}, title), h('small', {}, about)));
  const paint = () => tiles.forEach((tile, i) => {
    const on = MODES[i][0] === S.cfg.bgMode;
    tile.classList.toggle('on', on);
    tile.setAttribute('aria-pressed', on ? 'true' : 'false');
  });
  // small previews of what each choice would show, when there is something to show
  const preview = async () => {
    const pic = (i) => tiles[i].querySelector('.bg-pic');
    try {
      const shots = S.cfg.selected ? await api.libShots(S.cfg.selected) : [];
      if (shots.length) pic(1).style.backgroundImage = `url(${await api.libThumb(S.cfg.selected, shots[0].file, 420)})`;
    } catch { /* the plain tile stays */ }
    try {
      const file = await api.bgFile();
      paintWalls();
      if (!file) return;
      tiles[2].querySelector('small').textContent = walls.find((w) => w.on)?.title || S.cfg.bgFile.split(/[\\/]/).pop();
      const el = h(file.video ? 'video' : 'img', { src: file.url });
      if (file.video) el.muted = true;
      pic(2).replaceChildren(el);
    } catch { /* the plain tile stays */ }
  };
  const pick = async () => {
    const cfg = await api.bgPick();
    if (!cfg) return;
    S.cfg = cfg;
    walls = await api.bgWallpapers().catch(() => []);
    drawWalls();
    paint();
    preview();
    Background.apply(S.cfg);
  };
  const choose = async (mode) => {
    if (mode === 'file' && !S.cfg.bgFile) return pick();
    S.cfg = await api.setConfig({ bgMode: mode });
    paint();
    paintWalls();
    Background.apply(S.cfg);
  };
  // videos from Wallpaper Engine, when Steam has any
  const FEW = 6;
  let walls = [], all = false, wallTiles = [];
  const wallBox = h('div', { class: 'walls', hidden: true });
  const isOn = (w) => S.cfg.bgMode === 'file' && w.on;
  function paintWalls() {
    wallTiles.forEach(([w, tile]) => { tile.classList.toggle('on', isOn(w)); tile.setAttribute('aria-pressed', isOn(w) ? 'true' : 'false'); });
  }
  const wallTile = (w) => {
    // previews are often moving pictures: a still one is drawn, and it moves only under the mouse
    const still = h('canvas', { width: 320, height: 200 });
    const pic = h('span', { class: 'bg-pic' }, still);
    if (w.preview) {
      const img = new Image();
      img.onload = () => {
        const k = Math.max(320 / img.width, 200 / img.height);
        still.getContext('2d').drawImage(img, (320 - img.width * k) / 2, (200 - img.height * k) / 2, img.width * k, img.height * k);
      };
      img.src = w.preview;
    }
    const tile = h('button', { class: 'bg-tile wall', title: w.title, onClick: async () => {
      try {
        S.cfg = await api.bgWallpaper(w.id);
      } catch (e) { return toast(cleanErr(e), 'error'); }
      walls.forEach((x) => { x.on = x === w; });
      paint();
      preview();
      Background.apply(S.cfg);
    } }, pic, h('small', {}, w.title));
    if (/\.gif$/i.test(w.preview)) {
      tile.addEventListener('pointerenter', () => pic.replaceChildren(h('img', { src: w.preview, alt: '' })));
      tile.addEventListener('pointerleave', () => pic.replaceChildren(still));
    }
    return tile;
  };
  function drawWalls() {
    const few = walls.slice(0, FEW), chosen = walls.find(isOn);
    if (chosen && !few.includes(chosen)) few[FEW - 1] = chosen; // the one in use is always in sight
    wallTiles = (all ? walls : few).map((w) => [w, wallTile(w)]);
    const more = walls.length > FEW ? h('button', { class: 'btn', onClick: () => { all = !all; drawWalls(); } }, all ? 'Show less' : 'Show all ' + walls.length) : null;
    wallBox.replaceChildren(setRow('Wallpaper Engine', 'Video wallpapers you have in Steam', ...(more ? [more] : [])), h('div', { class: 'wall-grid' }, wallTiles.map((x) => x[1])));
    wallBox.hidden = !walls.length;
    paintWalls();
  }
  api.bgWallpapers().then((list) => { walls = list; drawWalls(); }).catch(() => { /* no list then */ });
  paint();
  preview();
  return [h('div', { class: 'bg-tiles' }, tiles),
    setRow('Picture or video', 'PNG, JPG, GIF, WEBP, MP4 or WEBM, for example a live wallpaper', h('button', { class: 'btn', onClick: pick }, 'Choose file')), wallBox];
}

// One line of the settings: what it is on the left, the control on the right.
function setRow(title, about, ...controls) {
  return h('div', { class: 'set-row' }, h('div', { class: 'set-text' }, h('b', {}, title), about ? h('span', {}, about) : null), h('div', { class: 'set-ctl' }, controls));
}

function renderSettings() {
  const root = $('#page-settings');
  savedEl = h('span', { class: 'saved' }, '✓ Saved');
  // The nickname is saved with the Save button (or Enter), not on every key press.
  const name = h('input', { class: 'input', value: S.cfg.username, maxlength: 16, spellcheck: 'false' });
  const saveName = h('button', { class: 'btn primary', disabled: true }, 'Save');
  const checkName = () => {
    const ok = /^[A-Za-z0-9_]{3,16}$/.test(name.value);
    name.classList.toggle('bad', !ok && name.value !== '');
    saveName.disabled = !ok || name.value === S.cfg.username;
    return ok;
  };
  name.addEventListener('input', checkName);
  name.addEventListener('keydown', (e) => { if (e.key === 'Enter' && !saveName.disabled) saveName.click(); });
  saveName.addEventListener('click', async () => {
    if (!checkName()) return;
    saveName.disabled = true;
    try {
      S.cfg = await api.setConfig({ username: name.value });
      updateUser(); renderPlay(false); loadDefaultSkin();
      toast('Nickname saved: ' + name.value, 'ok');
    } catch (e) { toast(cleanErr(e), 'error'); }
    checkName();
  });

  const maxMem = Math.max(2048, Math.min(32768, Math.floor(S.totalMem / 256) * 256));
  const ramMax = slider('Maximum memory', 'ramMax', 1024, maxMem, 256, (v) => { S.cfg.ramMax = v; if (v < ramMin.input.value) { ramMin.input.value = v; ramMin.paint(); save('ramMin', v); } save('ramMax', v); });
  const ramMin = slider('Initial memory', 'ramMin', 256, maxMem, 256, (v) => { S.cfg.ramMin = v; if (v > ramMax.input.value) { ramMax.input.value = v; ramMax.paint(); save('ramMax', v); } save('ramMin', v); });

  const autoOn = S.cfg.ramAuto !== false;
  const autoNow = h('small', {}, '');
  const autoRow = h('div', { class: 'switch-row', style: 'cursor:pointer' }, h('div', {}, h('b', {}, 'Choose memory automatically'), h('span', {}, 'Uses about half of your computer’s memory, but no more than what is free when the game starts (between 2 and 8 GB). A profile can still set its own.'), autoNow), h('div', { class: 'toggle' + (autoOn ? ' on' : ''), role: 'switch' }));
  const paintAuto = () => {
    const on = S.cfg.ramAuto !== false;
    autoRow.querySelector('.toggle').classList.toggle('on', on);
    ramMax.el.style.display = ramMin.el.style.display = on ? 'none' : '';
    api.ramAuto().then((mb) => { autoNow.textContent = on ? 'Right now: ' + (mb / 1024).toFixed(mb % 1024 ? 1 : 0) + ' GB' : ''; });
  };
  autoRow.addEventListener('click', () => { S.cfg.ramAuto = S.cfg.ramAuto === false; save('ramAuto', S.cfg.ramAuto); paintAuto(); });
  paintAuto();

  const java = h('input', { class: 'input', placeholder: 'Automatic', value: S.cfg.javaPath, spellcheck: 'false' });
  java.addEventListener('input', () => save('javaPath', java.value.trim()));
  const jvm = h('input', { class: 'input', placeholder: 'e.g. -XX:+UseG1GC', value: S.cfg.jvmArgs, spellcheck: 'false' });
  jvm.addEventListener('input', () => save('jvmArgs', jvm.value));

  const SECTIONS = [
    ['account', 'Account', 'Your name and your look', () => [
      setRow('Username', '3–16 letters, numbers, underscores', name, saveName), accountRows(), skinRow()]],
    ['background', 'Background', 'What the launcher window shows', backgroundSettings],
    ['memory', 'Memory', 'How much the game may use', () => [autoRow, ramMax.el, ramMin.el]],
    ['java', 'Java', 'Only if you need something special', () => [
      setRow('Java executable', 'Leave empty: the right Java is downloaded for you', java,
        h('button', { class: 'btn', onClick: async () => { const f = await api.pickJava(); if (f) { java.value = f; save('javaPath', f); } } }, 'Browse'),
        h('button', { class: 'btn', onClick: () => { java.value = ''; save('javaPath', ''); } }, 'Auto')),
      setRow('Extra JVM arguments', '', jvm)]],
    ['launcher', 'Launcher', 'Behaviour and your play time', () => [
      setRow('When the game starts', '', segmented([['minimize', 'Minimize launcher'], ['keep', 'Keep open']], 'onLaunch')),
      toggle('Your character on the home page', 'It dances while the game gets ready. Click it, or stroke your pet', 'character'), playStats()]],
  ];
  const head = h('h2');
  const about = h('p');
  const body = h('div', { class: 'set-body' });
  const tabs = SECTIONS.map(([id, label]) => h('button', { onClick: () => open(id) }, label));
  function open(id) {
    const [key, label, text, build] = SECTIONS.find((s) => s[0] === id) || SECTIONS[0];
    S.setTab = key;
    tabs.forEach((b, i) => b.classList.toggle('on', SECTIONS[i][0] === key));
    head.textContent = label;
    about.textContent = text;
    body.replaceChildren(...build());
    body.scrollTop = 0;
  }
  root.replaceChildren(h('div', { class: 'set-window' },
    h('aside', { class: 'set-tabs' }, h('h1', {}, 'Settings'), tabs, savedEl),
    h('div', { class: 'set-main' }, h('header', {}, head, about), body)));
  open(S.setTab);
}

/* ------------------------------------------------------------------- init */
(async function init() {
  const info = await api.init();
  S.cfg = info.config;
  S.totalMem = info.totalMem;
  S.clientInfo = await api.clientInfo().catch(() => ({ available: false, pattern: '^$' }));
  await loadSkin(await api.skinGet());
  if (info.platform === 'darwin') document.body.classList.add('mac');
  updateUser();
  buildPlay();
  Background.apply(S.cfg);
  go('play');
  api.onProgress(onProgress);
  api.onLog(logLine);
  api.onStatus(onStatus);
  api.onPackProgress(onPackProgress);
  api.onCrash(openCrashModal);
  api.onNotice((msg) => toast(msg, 'ok'));
  api.onAccount(onAccount);
  if (S.cfg.username !== 'Player') api.account().catch(() => {});
  checkForUpdates();
  api.onConfig((c) => { const renamed = c.username !== S.cfg.username; S.cfg = c; renderPlay(false); if (renamed) figureOutfit(); });
  loadVersions().then(() => renderPlay(false)).catch(() => {});
  loadDefaultSkin();
  checkPackUpdates();
  addEventListener('resize', () => go(S.page));
})();

/* ------------------------------------------------------------- DRAG AND DROP */
// Drop .jar mods onto the launcher to add them to the selected profile, or .mrpack files to make a new profile.
(() => {
  const veil = h('div', { id: 'drop-veil' }, h('div', {}, h('b', {}, 'Drop to install'), h('span', {}, '.jar mods go into the selected profile, .mrpack modpacks become a new profile')));
  document.body.append(veil);
  let depth = 0;
  const hasFiles = (e) => e.dataTransfer && Array.from(e.dataTransfer.types || []).includes('Files');
  window.addEventListener('dragenter', (e) => { if (hasFiles(e)) { depth++; veil.classList.add('on'); } });
  window.addEventListener('dragleave', (e) => { if (hasFiles(e) && --depth <= 0) { depth = 0; veil.classList.remove('on'); } });
  window.addEventListener('dragover', (e) => { if (hasFiles(e)) e.preventDefault(); });
  window.addEventListener('drop', async (e) => {
    if (!hasFiles(e)) return;
    e.preventDefault();
    depth = 0;
    veil.classList.remove('on');
    const paths = Array.from(e.dataTransfer.files).map((f) => api.pathForFile(f)).filter(Boolean);
    if (!paths.length) return;
    try {
      const r = await api.dropInstall(paths, S.cfg.selected);
      S.cfg = r.config;
      if (r.done.length) toast(r.done.length === 1 ? `Installed ${r.done[0]}` : `Installed ${r.done.length} files`, 'ok');
      for (const p of r.problems) toast(p, 'error', 7000);
      renderPlay(false);
      if (S.page === 'mods') renderMods();
    } catch (err) { toast(cleanErr(err), 'error'); }
  });
})();
