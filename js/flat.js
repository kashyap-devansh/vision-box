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

  place(o, camera, f, now) {
    const el = o.element, a = o.userData.aff || (o.userData.aff = {on: false, tf: '', rs: 0, rsT: 0});
    if (el.parentNode !== this.domElement) this.domElement.appendChild(el);
    M.multiplyMatrices(camera.matrixWorldInverse, o.matrixWorld);
    const e = M.elements, cx = e[12], cy = e[13], cz = e[14];
    const D = Math.hypot(cx, cy, cz);
    if (!o.visible || cz > -0.08 * D) {   // hidden, or level with / behind your head
      a.on = false;
      if (el.style.display !== 'none') el.style.display = 'none';
      return;
    }
    if (el.style.display === 'none') el.style.display = '';
    // Centre: true perspective. Size: by distance, so a window keeps its size as you turn your head.
    const k = f / D;
    a.sx = this.W / 2 + f * cx / -cz;
    a.sy = this.H / 2 - f * cy / -cz;
    // One window pixel to the right / down, in screen pixels (window +y is up in the room, down in CSS).
    a.a = e[0] * k; a.b = -e[1] * k; a.c = -e[4] * k; a.d = e[5] * k;
    a.on = true;
    const tf = `translate(${a.sx.toFixed(1)}px,${a.sy.toFixed(1)}px) translate(-50%,-50%) matrix(${a.a.toFixed(5)},${a.b.toFixed(5)},${a.c.toFixed(5)},${a.d.toFixed(5)},0,0)`;
    if (tf !== a.tf) { a.tf = tf; el.style.transform = tf; }
    // Layers are drawn once at the size they have when they appear (will-change). When a window's size on screen
    // changes for good (bigger / smaller, closer / further), re-draw it once at the new size so it stays sharp.
    const s = Math.hypot(a.a, a.b);
    if (!a.rs) a.rs = s;
    if (Math.abs(s / a.rs - 1) > 0.08) {
      if (Math.abs(s - (a.last || s)) > s * 0.002) a.rsT = now;   // still changing
      else if (now - a.rsT > 250) {
        a.rs = s;
        el.style.willChange = 'auto';
        requestAnimationFrame(() => { el.style.willChange = ''; });
      }
    }
    a.last = s;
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
