'use strict';
/* The background of the whole window: a drawn pixel landscape that follows the time of day, the newest screenshot of the
   selected profile, or a picture or video the player picked. */
const Background = (() => {
  const canvas = document.getElementById('bg');
  const ctx = canvas.getContext('2d');
  const media = document.getElementById('bg-media');
  const reduce = matchMedia('(prefers-reduced-motion: reduce)').matches;
  const CELL = 24;
  let mode = 'landscape';
  let shown = ''; // what the media layer holds now, so it is not reloaded for nothing
  let timer = 0;

  // sky (top, middle, bottom), far, middle and near hills, at the hours they are reached
  const LOOKS = [
    [0, '#141c4a', '#2f3f80', '#7a64a6', '#454a80', '#2b3262', '#191f44'],
    [5.5, '#1b1f52', '#6b4a86', '#e58a7c', '#453a6a', '#2c2a52', '#181a35'],
    [8, '#3f7fd6', '#86bdf0', '#d8eefc', '#6f8fbd', '#4a7a5a', '#2f5a3a'],
    [17, '#3c6fc4', '#8fb6e6', '#f2e0c4', '#6a7fae', '#47705a', '#2c5238'],
    [19.5, '#2b2d6e', '#e0758a', '#ffc27a', '#5b4a78', '#3b3560', '#1f2440'],
    [22, '#181f50', '#39418a', '#96699f', '#4a4880', '#303262', '#1c2044'],
    [24, '#141c4a', '#2f3f80', '#7a64a6', '#454a80', '#2b3262', '#191f44'],
  ];
  const rgb = (hex) => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16));
  const mix = (a, b, t) => { const x = rgb(a), y = rgb(b); return `rgb(${x.map((v, i) => Math.round(v + (y[i] - v) * t)).join(',')})`; };
  function palette(hour) {
    let i = 0;
    while (i < LOOKS.length - 2 && hour >= LOOKS[i + 1][0]) i++;
    const a = LOOKS[i], b = LOOKS[i + 1];
    const t = (hour - a[0]) / (b[0] - a[0]);
    return a.slice(1).map((c, j) => mix(c, b[j + 1], t));
  }

  // the same seed always gives the same hills, so they do not jump when the window changes size
  function random(seed) { return () => (seed = (seed * 16807) % 2147483647) / 2147483647; }
  function hills(seed, base, spread, color, w, h) {
    const next = random(seed);
    let y = 0;
    ctx.fillStyle = color;
    for (let x = 0; x < w; x += CELL) {
      const r = next();
      y = Math.max(-spread, Math.min(spread, y + (r < 0.28 ? -CELL : r > 0.72 ? CELL : 0)));
      const top = Math.round((h * base + y) / CELL) * CELL;
      ctx.fillRect(x, top, CELL, h - top);
    }
  }
  const sky = random(2024);
  const stars = Array.from({ length: 110 }, () => [sky(), sky() * 0.6, sky()]);
  const clouds = Array.from({ length: 6 }, (_, i) => ({ x: (i + sky()) / 6, y: 0.08 + sky() * 0.28, w: 4 + Math.floor(sky() * 5), v: 0.25 + sky() * 0.5 }));

  function draw() {
    const w = canvas.width = innerWidth;
    const h = canvas.height = innerHeight;
    const now = new Date();
    const hour = now.getHours() + now.getMinutes() / 60;
    const [top, mid, low, far, middle, near] = palette(hour);
    const fade = ctx.createLinearGradient(0, 0, 0, h * 0.85);
    fade.addColorStop(0, top); fade.addColorStop(0.6, mid); fade.addColorStop(1, low);
    ctx.fillStyle = fade;
    ctx.fillRect(0, 0, w, h);
    const night = hour < 6 ? 1 : hour > 20.5 ? Math.min(1, (hour - 20.5) / 1.5) : 0;
    const t = reduce ? 0 : performance.now() / 1000;
    if (night) {
      for (const [x, y, p] of stars) {
        ctx.fillStyle = `rgba(255,255,255,${night * (0.35 + 0.4 * Math.abs(Math.sin(t * 0.6 + p * 6)))})`;
        ctx.fillRect(Math.round(x * w), Math.round(y * h), 2, 2);
      }
    }
    // a square sun by day and a square moon by night, on an arc across the sky
    const day = hour >= 6 && hour < 20;
    const way = day ? (hour - 6) / 14 : ((hour + 4) % 24) / 10;
    const sx = w * (0.1 + 0.8 * way), sy = h * (0.55 - 0.42 * Math.sin(Math.PI * way));
    ctx.fillStyle = day ? '#ffe3a8' : '#dfe6ff';
    ctx.fillRect(sx - 24, sy - 24, 48, 48);
    ctx.fillStyle = `rgba(255,255,255,${night ? 0.08 : 0.55})`;
    for (const c of clouds) {
      const x = ((c.x * w + t * c.v * 8) % (w + 320)) - 260;
      const y = Math.round((c.y * h) / CELL) * CELL;
      ctx.fillRect(x, y, c.w * CELL, CELL);
      ctx.fillRect(x + CELL, y - CELL, (c.w - 3) * CELL, CELL);
    }
    hills(1234, 0.66, CELL * 4, far, w, h);
    hills(4321, 0.76, CELL * 3, middle, w, h);
    hills(777, 0.87, CELL * 2, near, w, h);
  }

  const animate = () => {
    clearInterval(timer);
    timer = 0;
    if (mode !== 'landscape' || document.hidden) return;
    draw();
    // a few pictures a second are enough for slow clouds and cost next to nothing
    if (!reduce) timer = setInterval(draw, 100);
  };
  document.addEventListener('visibilitychange', () => {
    animate();
    runVideo();
  });
  // a video costs graphics power, so it stands still while nobody sees it and while the game runs
  let resting = false;
  function runVideo() {
    const v = media.querySelector('video');
    if (v) { if (document.hidden || resting) v.pause(); else v.play().catch(() => {}); }
  }
  const rest = (on) => { resting = on; runVideo(); };
  addEventListener('resize', () => { if (mode === 'landscape') draw(); });

  function landscape() {
    mode = 'landscape';
    shown = '';
    media.replaceChildren();
    canvas.hidden = false;
    animate();
  }
  function showMedia(url, video) {
    if (shown === url) return;
    shown = url;
    mode = 'media';
    animate();
    const el = document.createElement(video ? 'video' : 'img');
    if (video) Object.assign(el, { muted: true, loop: true, autoplay: true, playsInline: true });
    else el.alt = '';
    el.addEventListener(video ? 'loadeddata' : 'load', () => { canvas.hidden = true; el.classList.add('in'); if (video) runVideo(); }, { once: true });
    el.addEventListener('error', () => {
      if (shown !== url) return; // another one was picked meanwhile
      landscape();
      toast('This background cannot be shown. The landscape is used instead.', 'error');
    }, { once: true });
    el.src = url;
    media.replaceChildren(el);
  }

  /** Shows what the settings ask for; the drawn landscape when that is not there. */
  async function apply(cfg) {
    try {
      if (cfg.bgMode === 'screenshot' && cfg.selected) {
        const shots = await api.libShots(cfg.selected);
        if (shots.length) return showMedia(await api.libThumb(cfg.selected, shots[0].file, 1600), false);
      }
      if (cfg.bgMode === 'file') {
        const file = await api.bgFile();
        if (file) return showMedia(file.url, file.video);
      }
    } catch { /* the landscape is always there */ }
    landscape();
  }
  return { apply, rest };
})();
