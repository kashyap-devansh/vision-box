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

  setSize(w, h) { this.renderer.setSize(w, h); }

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
      const r = getComputedStyle(box.closest('.panel'));
      const top = box.offsetTop === 0 ? r.borderTopLeftRadius : '0';
      it.box.style.cssText = `left:${x}px;top:${y}px;width:${box.offsetWidth}px;height:${box.offsetHeight}px;border-radius:${top} ${top} 0 0`;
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

  /* Every frame: follow the original window and its scroll position. */
  // hide: true while something sits in front of everything (launcher, keyboard): the copies are always drawn
  // above the right eye, so they would cover it.
  render(camera, hide = false) {
    if (!this.on || !this.map.size) return;
    for (const [w, t] of this.map) {
      t.obj.position.copy(w.obj.position);
      t.obj.quaternion.copy(w.obj.quaternion);
      t.obj.scale.copy(w.obj.scale);
      t.obj.visible = w.obj.visible && !hide;
      if (t.root.style.zIndex !== w.el.style.zIndex) t.root.style.zIndex = w.el.style.zIndex;
      if (t.root.style.opacity !== w.el.style.opacity) t.root.style.opacity = w.el.style.opacity;
      for (const it of t.items.values()) {
        const tr = it.orig?.style.transform || '';
        if (it.f.style.transform !== tr) it.f.style.transform = tr;
      }
    }
    this.renderer.render(this.scene, camera);
  }
}
