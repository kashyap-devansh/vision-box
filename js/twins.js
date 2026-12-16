import {CSS3DRenderer, CSS3DObject} from 'three/addons/renderers/CSS3DRenderer.js';
import * as THREE from 'three';

/* The right eye is a mirror copy of the left, but browsers can't mirror pages from other sites
   (YouTube, websites). For those, this draws a second copy of each embedded page in the right eye,
   at exactly the same spot. Everything else still comes from the mirror. */
export class Twins {
  constructor(container) {
    this.container = container;
    this.scene = new THREE.Scene();
    this.renderer = new CSS3DRenderer();
    container.appendChild(this.renderer.domElement);
    this.map = new Map(); // window -> {root, obj, items: Map(box -> {box, f})}
    this.on = true;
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
    const boxes = this.on ? [...w.el.querySelectorAll('[data-twin]')] : [];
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

  get count() { return this.map.size; }

  /* Every frame: follow the original window and its scroll position.
     The copies are drawn above the right eye, so anything that sits in FRONT of a page (another window, the dock,
     the launcher, window buttons) would be covered in the right eye only, and the two eyes would disagree (that
     looks like flicker in VR). So each copy gets holes cut where nearer windows overlap it, worked out in 3D:
     every corner of the nearer window is projected from the eye onto the page's plane. The on-screen controls
     (`scr`: outlines in eye pixels, [[x, y], ...]: each ring button, the menu, buttons) are always in front, so they
     get holes too, shaped like them (a square hole around a round button would show the right eye's black
     placeholder in the corners, where the left eye shows the page). */
  render(camera, all = [], scr = []) {
    this.scr = scr;
    if (!this.on || !this.map.size) return;
    camera.updateMatrixWorld();
    this.camera = camera;
    const eye = new THREE.Vector3().setFromMatrixPosition(camera.matrixWorld);
    for (const [w, t] of this.map) {
      t.obj.position.copy(w.obj.position);
      t.obj.quaternion.copy(w.obj.quaternion);
      t.obj.scale.copy(w.obj.scale);
      t.obj.visible = w.obj.visible;
      if (t.root.style.zIndex !== w.el.style.zIndex) t.root.style.zIndex = w.el.style.zIndex;
      if (t.root.style.opacity !== w.el.style.opacity) t.root.style.opacity = w.el.style.opacity;
      const vis = w.dimmed ? 'hidden' : '';
      if (t.root.style.visibility !== vis) t.root.style.visibility = vis;
      for (const it of t.items.values()) {
        const tr = it.orig?.style.transform || '';
        if (it.f.style.transform !== tr) it.f.style.transform = tr;
      }
      const clip = t.obj.visible && !this.noHoles ? this.holes(w, all, eye) : "";
      if (t.clip !== clip) { t.clip = clip; t.root.style.clipPath = clip; }
    }
    this.scene.scale.setScalar(this.unit || 1);   // pixel scale, see main.js cssRender
    this.renderer.render(this.scene, camera);
  }

  // Window sizes, read from the page at most twice a second (reading them every frame forces layout).
  box(w) {
    const now = performance.now(), c = w.__box;
    if (c && now - c.t < 500) return c;
    const W = w.el.offsetWidth, H = w.el.offsetHeight, pc = w.el.querySelector(':scope > .pctl');
    const parts = [[0, 0, W, H]];   // the whole glass frame
    if (pc?.offsetWidth) parts.push([pc.offsetLeft, pc.offsetTop, pc.offsetLeft + pc.offsetWidth, pc.offsetTop + pc.offsetHeight]);   // − / + above it
    return (w.__box = {t: now, W, H, parts});
  }

  holes(w, all, eye) {
    const z = +w.el.style.zIndex || 0, {W, H} = this.box(w);
    w.obj.updateMatrixWorld();
    const inv = this._inv ||= new THREE.Matrix4(), n = this._n ||= new THREE.Vector3(), o = this._o ||= new THREE.Vector3();
    inv.copy(w.obj.matrixWorld).invert();
    n.set(0, 0, 1).transformDirection(w.obj.matrixWorld);
    o.setFromMatrixPosition(w.obj.matrixWorld);
    const v = this._v ||= new THREE.Vector3(), d = this._d ||= new THREE.Vector3();
    let path = '';
    for (const q of all) {
      if (q === w || !q.obj.visible || (+q.el.style.zIndex || 0) <= z || (q.o && q.o.v < 0.05)) continue;
      q.obj.updateMatrixWorld();
      const {W: qW, H: qH, parts} = this.box(q);
      for (const [x0, y0, x1, y1] of parts) {
        const pts = [];
        for (const [px, py] of [[x0, y0], [x1, y0], [x1, y1], [x0, y1]]) {
          v.set(px - qW / 2, qH / 2 - py, 0).applyMatrix4(q.obj.matrixWorld);     // corner in the room
          d.copy(v).sub(eye);
          const den = d.dot(n); if (Math.abs(den) < 1e-9) { pts.length = 0; break; }
          const k = o.clone().sub(eye).dot(n) / den; if (k <= 0) { pts.length = 0; break; }
          v.copy(eye).addScaledVector(d, k).applyMatrix4(inv);                     // on the page, in its pixels
          pts.push([v.x + W / 2, H / 2 - v.y]);
        }
        path += this.quad(pts, W, H);
      }
    }
    // On-screen controls: cast a ray from the eye through each corner and see where it meets the page.
    const cam = this.camera;
    for (const poly of this.scr || []) {
      const pts = [];
      for (const [sx, sy] of poly) {
        d.set(sx / this.W * 2 - 1, 1 - sy / this.H * 2, 0.5).unproject(cam).sub(eye);
        const den = d.dot(n); if (Math.abs(den) < 1e-9) { pts.length = 0; break; }
        const k = o.clone().sub(eye).dot(n) / den; if (k <= 0) { pts.length = 0; break; }
        v.copy(eye).addScaledVector(d, k).applyMatrix4(inv);
        pts.push([v.x + W / 2, H / 2 - v.y]);
      }
      path += this.quad(pts, W, H);
    }
    return path ? `path(evenodd, "M-9999 -9999H${W + 9999}V${H + 9999}H-9999Z${path}")` : '';
  }

  quad(pts, W, H) {
    if (pts.length < 3) return '';
    if (pts.every(p => p[0] < 0) || pts.every(p => p[0] > W) || pts.every(p => p[1] < 0) || pts.every(p => p[1] > H)) return '';
    return 'M' + pts.map(p => p[0].toFixed(0) + ' ' + p[1].toFixed(0)).join('L') + 'Z';
  }
}
