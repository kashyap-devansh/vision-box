export const $ = (s, r = document) => r.querySelector(s);
export const $$ = (s, r = document) => [...r.querySelectorAll(s)];
export const clamp = (v, a, b) => Math.min(b, Math.max(a, v));

export function h(html) {
  const t = document.createElement('template');
  t.innerHTML = html.trim();
  return document.importNode(t.content.firstElementChild, true); // owned by this page, not the template
}

const ESC = {'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'};
export const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ESC[c]);

export function fmtTime(s) {
  s = Math.max(0, Math.floor(s || 0));
  const m = Math.floor(s / 60), x = s % 60;
  return m >= 60 ? `${Math.floor(m / 60)}:${String(m % 60).padStart(2, '0')}:${String(x).padStart(2, '0')}` : `${m}:${String(x).padStart(2, '0')}`;
}

/* A message in both eyes. prio 1 = important (motion refused, …): it stays up for its whole time, and ordinary
   messages that come meanwhile wait for it (only the latest), instead of replacing it before you could read it. */
let toastTimer = 0, toastPrio = 0, toastUntil = 0, queued = null;
export function toast(msg, ms = 2400, prio = 0) {
  if (prio < toastPrio && performance.now() < toastUntil) { queued = [msg, ms, prio]; return; }
  const all = document.querySelectorAll('.toast'); // one per eye
  for (const t of all) { t.textContent = msg; t.classList.add('show'); }
  clearTimeout(toastTimer);
  toastPrio = prio; toastUntil = performance.now() + ms;
  toastTimer = setTimeout(() => {
    all.forEach(t => t.classList.remove('show'));
    toastPrio = 0;
    if (queued) { const q = queued; queued = null; toast(...q); }
  }, ms);
}

export const store = {
  get(k, d) { try { const v = localStorage.getItem('vb.' + k); return v == null ? d : JSON.parse(v); } catch { return d; } },
  set(k, v) { try { localStorage.setItem('vb.' + k, JSON.stringify(v)); } catch {} },
};

/* One Euro filter: smooth when still, responsive when moving. Units: pixels, time in ms. */
export class OneEuro {
  constructor(minCutoff = 1.2, beta = 0.008, dCutoff = 1) {
    this.minCutoff = minCutoff; this.beta = beta; this.dCutoff = dCutoff; this.reset();
  }
  reset() { this.x = null; this.dx = 0; this.t = 0; }
  static alpha(cut, dt) { const r = 2 * Math.PI * cut * dt; return r / (r + 1); }
  filter(x, t) {
    if (this.x == null) { this.x = x; this.t = t; return x; }
    const dt = Math.max(1e-3, (t - this.t) / 1000);
    this.t = t;
    const dx = (x - this.x) / dt;
    this.dx += OneEuro.alpha(this.dCutoff, dt) * (dx - this.dx);
    const cut = this.minCutoff + this.beta * Math.abs(this.dx);
    this.x += OneEuro.alpha(cut, dt) * (x - this.x);
    return this.x;
  }
}

/* The fingertip cursor: smoothing at camera speed, movement at screen speed.
   push(): one camera result. A One Euro filter over both axes together: heavy while the finger rests (tracking wobbles
   a few pixels), next to none once it moves.
   at(): where to draw it now. Between two camera results it moves on at the finger's speed, for LEAD ms at most and
   never past `room` ms (how much newer the camera picture on screen is than the one this result came from), so it
   doesn't run ahead of the finger you see. The speed counts only as far as the last two steps agree: a sudden jump or
   a stop isn't carried on. */
const LEAD = 33;
const agree = (now, before) => now * before <= 0 ? 0 : Math.abs(now) < Math.abs(before) ? now * now / before : before;   // slowing down: expect it to go on slowing
export class TipFilter {
  constructor(minCutoff = 1, beta = 0.02, dCutoff = 3) { this.minCutoff = minCutoff; this.beta = beta; this.dCutoff = dCutoff; this.reset(); }
  reset() { this.on = false; this.x = this.y = this.dx = this.dy = this.sx = this.sy = this.vx = this.vy = 0; this.t = this.came = 0; }
  /* t: when the picture was taken; came: when its result arrived (both performance.now() clock) */
  push(x, y, t, came) {
    if (!this.on) { this.reset(); this.on = true; this.x = x; this.y = y; this.t = t; this.came = came; return; }
    const dt = Math.max(1e-3, (t - this.t) / 1000), kd = OneEuro.alpha(this.dCutoff, dt);
    this.dx += kd * ((x - this.x) / dt - this.dx); this.dy += kd * ((y - this.y) / dt - this.dy);
    const k = OneEuro.alpha(this.minCutoff + this.beta * Math.hypot(this.dx, this.dy), dt);
    const mx = k * (x - this.x), my = k * (y - this.y);
    this.x += mx; this.y += my;
    const sx = mx / dt, sy = my / dt;
    this.vx = agree(sx, this.sx); this.vy = agree(sy, this.sy);
    this.sx = sx; this.sy = sy; this.t = t; this.came = came;
  }
  at(now, room = Infinity) {
    const ms = clamp(Math.min(now - this.came, room), 0, LEAD), v = Math.hypot(this.vx, this.vy);
    const k = clamp((v - 40) / 80, 0, 1) * ms / 1000;   // (below 40 px/s it's wobble, not movement)
    return {x: this.x + this.vx * k, y: this.y + this.vy * k};
  }
}
