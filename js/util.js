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
