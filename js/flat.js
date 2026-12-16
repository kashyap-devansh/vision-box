import * as THREE from 'three';

/* Draws the room's HTML windows as flat 2D layers instead of 3D planes.

   three.js's CSS3DRenderer puts every window in one browser 3D scene (perspective + preserve-3d). Phones then have
   to depth-sort intersecting planes every frame, re-draw windows at new sizes as you turn, and keep huge layers in
   GPU memory: that is the flicker, and it eats the GPU the hand tracking also needs.

   Here every window still lives in the room (same three.js objects, same positions), but on screen it is a plain
   2D layer: moved to where its centre projects, sized by its distance, turned and squashed by how it faces you
   (one CSS `matrix()`). Turning your head only moves layers around; the browser never re-draws their contents
   for that, never sorts them in 3D (z-index decides what's in front), and nothing can poke through anything else.

   Each object's on-screen mapping is kept in `o.userData.aff` so other code can go from window pixels to screen
   pixels and back (air drawings on windows, the right-eye copies' holes, snapshots). */
const M = new THREE.Matrix4();

export class FlatRenderer {
  constructor() {
    this.domElement = document.createElement('div');
    this.domElement.className = 'flat';
    this.W = 1; this.H = 1;
  }

  setSize(w, h) { this.W = w; this.H = h; }

  render(scene, camera) {
    if (scene.matrixWorldAutoUpdate !== false) scene.updateMatrixWorld();
    camera.updateMatrixWorld();
    const f = this.H / 2 / Math.tan(camera.fov * Math.PI / 360);
    const now = performance.now();
    for (const o of scene.children) if (o.isCSS3DObject) this.place(o, camera, f, now);
  }

  /* Each window sits in a wrapper the size it appears on screen. The window inside is shrunk to fit with a plain
     scale (drawn at that size, sharp), and only the wrapper is a GPU layer, moved and turned by one matrix that
     no longer scales. Chrome keeps such layers at full size: a 1300 px window shown at a third of that took ~9x
     the graphics memory it needed (x the phone's 2-3x pixel density, squared); with a few big windows the phone
     ran out and kept throwing tiles away and re-drawing them, which is what flickered. */
  wrap(o) {
    const u = o.userData, el = o.element;
    const w = document.createElement('div');
    w.className = 'fw';
    w.appendChild(el);
    this.domElement.appendChild(w);
    u.wrap = w; u.W = el.offsetWidth; u.H = el.offsetHeight; u.s = 0;
    u.ro = new ResizeObserver(es => { for (const e of es) { const b = e.borderBoxSize?.[0]; u.W = b ? b.inlineSize : el.offsetWidth; u.H = b ? b.blockSize : el.offsetHeight; u.s = 0; } });
    u.ro.observe(el);
    o.addEventListener('removed', () => { u.ro.disconnect(); w.remove(); u.wrap = null; });
    return w;
  }

  place(o, camera, f, now) {
    const u = o.userData, el = o.element, a = u.aff || (u.aff = {on: false, tf: ''});
    const wr = u.wrap && el.parentNode === u.wrap ? u.wrap : this.wrap(o);
    if (el.style.zIndex !== wr.style.zIndex) wr.style.zIndex = el.style.zIndex;   // stacking is decided between wrappers
    M.multiplyMatrices(camera.matrixWorldInverse, o.matrixWorld);
    const e = M.elements, cx = e[12], cy = e[13], cz = e[14];
    const D = Math.hypot(cx, cy, cz);
    if (!o.visible || cz > -0.08 * D) {   // hidden, or level with / behind your head
      a.on = false;
      if (wr.style.display !== 'none') wr.style.display = 'none';
      return;
    }
    if (wr.style.display === 'none') wr.style.display = '';
    // Centre: true perspective. Size: by distance, so a window keeps its size as you turn your head.
    const k = f / D;
    a.sx = this.W / 2 + f * cx / -cz;
    a.sy = this.H / 2 - f * cy / -cz;
    // One window pixel to the right / down, in screen pixels (window +y is up in the room, down in CSS).
    a.a = e[0] * k; a.b = -e[1] * k; a.c = -e[4] * k; a.d = e[5] * k;
    a.on = true;
    // The size the window is drawn at, in steps of ~2% (re-drawn only when it really changes size or distance).
    const raw = Math.sqrt(Math.abs(a.a * a.d - a.b * a.c)) || 1;
    const sc = Math.exp(Math.round(Math.log(raw) * 50) / 50);
    if (sc !== u.s) {
      u.s = sc;
      el.style.zoom = sc;
      wr.style.width = (u.W * sc).toFixed(1) + 'px'; wr.style.height = (u.H * sc).toFixed(1) + 'px';
    }
    const tf = `translate(${a.sx.toFixed(1)}px,${a.sy.toFixed(1)}px) translate(-50%,-50%) matrix(${(a.a / sc).toFixed(5)},${(a.b / sc).toFixed(5)},${(a.c / sc).toFixed(5)},${(a.d / sc).toFixed(5)},0,0)`;
    if (tf !== a.tf) { a.tf = tf; wr.style.transform = tf; }
  }
}

/* Window pixels (three.js local units: from the centre, y up) <-> screen pixels, as last drawn. */
export function localToScreen(o, lx, ly) {
  const a = o.userData.aff;
  if (!a?.on) return null;
  return [a.sx + a.a * lx - a.c * ly, a.sy + a.b * lx - a.d * ly];
}
export function screenToLocal(o, x, y) {
  const a = o.userData.aff;
  if (!a?.on) return null;
  const dx = x - a.sx, dy = y - a.sy, det = a.a * a.d - a.b * a.c;
  if (Math.abs(det) < 1e-12) return null;
  const u = (a.d * dx - a.c * dy) / det, v = (-a.b * dx + a.a * dy) / det;   // CSS offset from the centre
  return [u, -v];
}
