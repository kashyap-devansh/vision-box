import {CSS3DObject} from 'three/addons/renderers/CSS3DRenderer.js';
import * as THREE from 'three';
import {FlatRenderer} from './flat.js';

/* The right eye is a mirror copy of the left, but browsers can't mirror pages from other sites
   (YouTube, websites). For those, this draws a second copy of each embedded page in the right eye,
   at exactly the same spot. Everything else still comes from the mirror. */
/* A copy nobody sees costs as much as one you do: a video is downloaded and decoded a second time, a page runs a second
   time. So while its window is outside your view or faded back, the copy rests: a video after REST ms (paused), a web
   page after REST_WEB ms (let go; it loads again when you look back, so not for a short glance away). */
const NONE = [], PTS = [[0, 0], [0, 0], [0, 0], [0, 0]];   // (made once: these are needed for every window, every frame)
const REST = 2000, REST_WEB = 20000;
export class Twins {
  constructor(container) {
    this.container = container;
    this.scene = new THREE.Scene();
    this.renderer = new FlatRenderer();
    container.appendChild(this.renderer.domElement);
    this.map = new Map(); // window -> {root, obj, items: Map(box -> {box, f})}
    this.on = true;
    this.onRest = null;   // (window, resting) when a copy goes to rest, or is about to be seen again
    this.onFrame = null;  // (twinIframe, originalBox) when a twin page is created
  }

  setSize(w, h) { this.renderer.setSize(w, h); this.W = w; this.H = h; }

  setOn(on) {
    this.on = on;
    this.container.hidden = !on;
    if (!on) for (const w of [...this.map.keys()]) this.remove(w);
  }

  syncAll(wins) {
    for (const w of wins) this.sync(w);
    for (const w of [...this.map.keys()]) if (!wins.includes(w)) this.remove(w);
  }

  sync(w) {
    // noWeb: web pages are shown to the left eye only. Two copies of a page are two separate visits to the site
    // (their own ads, banners and moving parts), so the two eyes can see different things; one eye avoids that.
    const boxes = this.on ? [...w.el.querySelectorAll('[data-twin]')].filter(b => !(this.noWeb && b.classList.contains('webview'))) : [];
    let t = this.map.get(w);
    if (!boxes.length) { if (t) this.remove(w); return; }
    if (!t) {
      const root = document.createElement('div');
      root.className = 'twin';
      t = {root, obj: new CSS3DObject(root), items: new Map()};
      this.scene.add(t.obj);
      this.map.set(w, t);
    }
    t.root.style.width = w.el.offsetWidth + 'px';
    t.root.style.height = w.el.offsetHeight + 'px';
    const seen = new Set();
    for (const box of boxes) {
      const f = box.querySelector('iframe');
      if (!f) continue;
      seen.add(box);
      let it = t.items.get(box);
      if (!it) {
        it = {box: document.createElement('div'), f: document.createElement('iframe')};
        it.box.className = 'twinbox';
        for (const a of ['allow', 'sandbox', 'referrerpolicy']) if (f.hasAttribute(a)) it.f.setAttribute(a, f.getAttribute(a));
        it.f.tabIndex = -1;
        it.box.appendChild(it.f);
        t.root.appendChild(it.box);
        t.items.set(box, it);
      }
      let x = 0, y = 0;
      for (let e = box; e && e !== w.el; e = e.offsetParent) { x += e.offsetLeft; y += e.offsetTop; }
      // same rounded corners as the original (its own, or the panel's at the top)
      const own = getComputedStyle(box).borderTopLeftRadius;
      const top = box.offsetTop === 0 ? getComputedStyle(box.closest('.panel')).borderTopLeftRadius : '0';
      const rad = parseFloat(own) ? own : `${top} ${top} 0 0`;
      it.box.style.cssText = `left:${x}px;top:${y}px;width:${box.offsetWidth}px;height:${box.offsetHeight}px;border-radius:${rad}`;
      it.f.style.width = f.offsetWidth + 'px';
      it.f.style.height = f.offsetHeight + 'px';
      it.orig = f;
      const src = box.dataset.twinSrc || f.getAttribute('src');
      if (!f.__vbl) { f.__vbl = true; f.__src = f.src; f.addEventListener('load', () => { f.__ready = f.src; this.sync(w); }); }
      if (t.restWeb && box.classList.contains('webview')) continue;
      // Wait until the original has loaded (or 4 s), so the app the user opened gets the whole connection first.
      if (src && it.f.dataset.src !== src && f.__ready !== f.src && !box.dataset.twinSrc) {
        if (!f.__t0 || f.__src !== f.src) { f.__t0 = performance.now(); f.__src = f.src; }
        if (performance.now() - f.__t0 < 4000) continue;
      }
      if (src && it.f.dataset.src !== src) {
        it.f.dataset.src = src;
        it.f.src = src;
        this.onFrame?.(it.f, box);
      }
    }
    for (const [box, it] of t.items) if (!seen.has(box)) { it.box.remove(); t.items.delete(box); }
  }

  remove(w) {
    const t = this.map.get(w);
    if (!t) return;
    this.scene.remove(t.obj);
    t.root.remove();
    this.map.delete(w);
  }

  /* Out of view: not drawn, or all of it more than a sixth of the view outside (so a copy wakes before you see it). */
  away(w) {
    const a = w.obj.userData.aff, u = w.obj.userData;
    if (w.dimmed || !w.obj.visible || !a?.on) return true;
    const hw = (Math.abs(a.a) * u.W + Math.abs(a.c) * u.H) / 2, hh = (Math.abs(a.b) * u.W + Math.abs(a.d) * u.H) / 2, m = this.W / 6;
    return a.sx + hw < -m || a.sx - hw > this.W + m || a.sy + hh < -m || a.sy - hh > this.H + m;
  }
  rest(w, t) {
    const now = performance.now();
    if (!this.away(w)) {
      t.awayT = 0;
      if (t.rest) { t.rest = false; this.onRest?.(w, false); }
      if (t.restWeb) { t.restWeb = false; this.sync(w); }
      return;
    }
    t.awayT ||= now;
    if (!t.rest && now - t.awayT > REST) { t.rest = true; this.onRest?.(w, true); }
    if (!t.restWeb && now - t.awayT > REST_WEB) {
      t.restWeb = true;
      for (const [box, it] of t.items) if (box.classList.contains('webview')) { it.f.removeAttribute('src'); delete it.f.dataset.src; }
    }
  }

  get hasWeb() { return this.on && [...this.map.values()].some(t => [...t.items.keys()].some(b => b.classList.contains('webview'))); }
  get count() { return this.map.size; }

  /* Every frame: follow the original window and its scroll position.
     The copies are drawn above the right eye, so anything that sits in FRONT of a page (another window, buttons,
     the apps grid) would be covered in the right eye only, and the two eyes would disagree (that looks like
     flicker in VR). So each copy gets holes cut where nearer things overlap it. Windows are flat layers on
     screen (js/flat.js), so this is plain 2D: a nearer window's corners go to the screen, then into this
     window's own pixels. The on-screen controls (`scr`: outlines in eye pixels, [[x, y], ...]) are always in
     front, so they get holes too, shaped like them. */
  render(camera, all = [], scr = NONE) {
    this.scr = scr;
    if (!this.on || !this.map.size) return;
    for (const [w, t] of this.map) {
      t.obj.position.copy(w.obj.position);
      t.obj.quaternion.copy(w.obj.quaternion);
      t.obj.scale.copy(w.obj.scale);
      t.obj.visible = w.obj.visible;
      this.rest(w, t);
      t.obj.userData.dx = -(w.obj.userData.dis || 0);   // the right eye sees it this much further left (its depth)
      if (t.root.style.zIndex !== w.el.style.zIndex) t.root.style.zIndex = w.el.style.zIndex;
      if (t.root.style.opacity !== w.el.style.opacity) t.root.style.opacity = w.el.style.opacity;
      const vis = w.dimmed ? 'hidden' : '';
      if (t.root.style.visibility !== vis) t.root.style.visibility = vis;
      for (const it of t.items.values()) {
        const tr = it.orig?.style.transform || '';
        if (it.f.style.transform !== tr) it.f.style.transform = tr;
      }
      const clip = t.obj.visible && !this.noHoles ? this.holes(w, all) : '';
      if (t.clip !== clip) { t.clip = clip; t.root.style.clipPath = clip; }
    }
    this.renderer.render(this.scene, camera);
  }

  /* Window sizes, read from the page at most twice a second, at the start of a frame (reading them after something
     on the page was changed forces layout). */
  measure(wins, now) { if (this.on && this.map.size) for (const w of wins) if (!w.__box || now - w.__box.t > 500) this.read(w, now); }
  box(w) { return w.__box || this.read(w, performance.now()); }
  read(w, now) {
    const W = w.el.offsetWidth, H = w.el.offsetHeight, pc = w.el.querySelector(':scope > .pctl');
    const parts = [[0, 0, W, H]];   // the whole glass frame
    if (pc?.offsetWidth) parts.push([pc.offsetLeft, pc.offsetTop, pc.offsetLeft + pc.offsetWidth, pc.offsetTop + pc.offsetHeight]);   // − / + above it
    return (w.__box = {t: now, W, H, parts});
  }

  holes(w, all) {
    const A = w.obj.userData.aff;
    if (!A?.on) return '';
    const z = +w.el.style.zIndex || 0, {W, H} = this.box(w);
    const det = A.a * A.d - A.b * A.c;
    if (Math.abs(det) < 1e-12) return '';
    // screen point -> this window's CSS pixels (from its top left)
    const toLocal = (x, y) => { const dx = x - A.sx, dy = y - A.sy; return [(A.d * dx - A.c * dy) / det + W / 2, (-A.b * dx + A.a * dy) / det + H / 2]; };
    let path = '';
    for (const q of all) {
      const Q = q.obj.userData.aff, sh = (w.obj.userData.dis || 0) - (q.obj.userData.dis || 0);   // depth difference
      if (q === w || !Q?.on || !q.obj.visible || (+q.el.style.zIndex || 0) <= z || (q.o && q.o.v < 0.05)) continue;
      const {W: qW, H: qH, parts} = this.box(q);
      for (const [x0, y0, x1, y1] of parts) {
        for (let i = 0; i < 4; i++) {   // its corners, clockwise from the top left
          const u = (i === 0 || i === 3 ? x0 : x1) - qW / 2, v = (i < 2 ? y0 : y1) - qH / 2;
          const dx = Q.sx + sh + Q.a * u + Q.c * v - A.sx, dy = Q.sy + Q.b * u + Q.d * v - A.sy;
          PTS[i][0] = (A.d * dx - A.c * dy) / det + W / 2; PTS[i][1] = (-A.b * dx + A.a * dy) / det + H / 2;
        }
        path += this.quad(PTS, W, H);
      }
    }
    for (const poly of this.scr || []) path += this.quad(poly.map(([sx, sy]) => toLocal(sx, sy)), W, H);
    return path ? `path(evenodd, "M-9999 -9999H${W + 9999}V${H + 9999}H-9999Z${path}")` : '';
  }

  quad(pts, W, H) {
    if (pts.length < 3) return '';
    if (pts.every(p => p[0] < 0) || pts.every(p => p[0] > W) || pts.every(p => p[1] < 0) || pts.every(p => p[1] > H)) return '';
    return 'M' + pts.map(p => p[0].toFixed(0) + ' ' + p[1].toFixed(0)).join('L') + 'Z';
  }
}
