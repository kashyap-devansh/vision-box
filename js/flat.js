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
   pixels and back (air drawings on windows, the right-eye copies' holes, snapshots).

   Depth in a VR box (`stereo`), the way a headset does it: each eye sees the room from its own position, so a
   window's picture in the right eye sits a little to the left of where it is in the left eye: more the nearer it
   is (focal length x eye distance / depth, in pixels). That shift (binocular disparity) is what makes your eyes
   see how far away something is; without it, closer just looks bigger. Each window gets its own right-eye copy
   at its own shift with two CSS reflections (a mirror image of a mirror image is a straight copy), like the whole
   eye used to be copied, so it costs no extra drawing: the GPU shows the same layer twice. */
const M = new THREE.Matrix4();
/* When a window is re-drawn at a new size (the expensive part: all its text and pictures again). While its size is
   changing the picture it already has is just scaled; it's drawn afresh once the size has held still (within 0.2%)
   for SETTLE ms, or on the way if the picture gets more than FAR times too small or too big (blurry, or wasteful). */
const SETTLE = 100, FAR = 1.25;

/* The shift between the eyes, kept comfortable. Your eyes can't focus nearer than the lenses make the screen look, so
   the more they have to turn in for something, the more it strains them. The shift levels off towards `cap` px: nearer
   still looks nearer, but nothing goes past it. */
export const soften = (px, cap) => cap ? cap * (1 - Math.exp(-px / cap)) : px;

export class FlatRenderer {
  constructor() {
    this.domElement = document.createElement('div');
    this.domElement.className = 'flat';
    this.W = 1; this.H = 1;
    this.stereo = null;   // {T: eye centre to eye centre (px), ipd: eye distance in metres (0 = no depth), cap: largest shift, as tan of an angle}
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
    // outer (fso) > inner (fsi, clips to the eye) > wrapper > window. The two reflections live on fso and fsi.
    const so = document.createElement('div'), si = document.createElement('div');
    so.className = 'fso'; si.className = 'fsi';
    si.appendChild(w); so.appendChild(si);
    this.domElement.appendChild(so);
    u.wrap = w; u.outer = so; u.inner = si; u.W = el.offsetWidth; u.H = el.offsetHeight; u.s = 0; u.dis = 0; u.ow = u.g = u.eW = -1;
    u.ro = new ResizeObserver(es => { for (const e of es) { const b = e.borderBoxSize?.[0]; u.W = b ? b.inlineSize : el.offsetWidth; u.H = b ? b.blockSize : el.offsetHeight; u.fit = true; } });
    u.ro.observe(el);
    o.addEventListener('removed', () => { u.ro.disconnect(); so.remove(); u.wrap = null; });
    return w;
  }

  place(o, camera, f, now) {
    const u = o.userData, el = o.element, a = u.aff || (u.aff = {on: false, tf: ''});
    const wr = u.wrap && el.parentNode === u.wrap ? u.wrap : this.wrap(o), ow = u.outer;
    if (el.style.zIndex !== ow.style.zIndex) ow.style.zIndex = el.style.zIndex;   // stacking is decided between wrappers
    M.multiplyMatrices(camera.matrixWorldInverse, o.matrixWorld);
    const e = M.elements, cx = e[12], cy = e[13], cz = e[14];
    const D = Math.hypot(cx, cy, cz);
    if (!o.visible || cz > -0.08 * D) {   // hidden, or level with / behind your head
      a.on = false;
      if (ow.style.display !== 'none') ow.style.display = 'none';
      return;
    }
    if (ow.style.display === 'none') ow.style.display = '';
    this.depth(u, -cz, f);
    // Centre: true perspective. Size: by distance, so a window keeps its size as you turn your head.
    const k = f / D;
    a.sx = this.W / 2 + f * cx / -cz + (u.dx || 0);
    a.sy = this.H / 2 - f * cy / -cz;
    let sq = 1;   // ?lens: where the bent camera picture has this spot, and how much smaller things are there
    if (this.lens?.on) { sq = this.lens.shrink(a.sx - (u.dx || 0), a.sy); a.sx = this.W / 2 + (a.sx - (u.dx || 0) - this.W / 2) * sq + (u.dx || 0); a.sy = this.H / 2 + (a.sy - this.H / 2) * sq; }
    // One window pixel to the right / down, in screen pixels (window +y is up in the room, down in CSS).
    a.a = e[0] * k * sq; a.b = -e[1] * k * sq; a.c = -e[4] * k * sq; a.d = e[5] * k * sq;
    a.on = true;
    // The size the window is drawn at: its size seen straight on. (Off to the side it looks narrower; the matrix does
    // that. If this followed it too, every window would be re-drawn as you turn your head.)
    const raw = Math.hypot(e[0], e[1], e[2]) * k || 1;
    if (!u.s0 || Math.abs(raw / u.s0 - 1) > 0.002) { u.s0 = raw; u.sT = now; }   // still changing
    const off = u.s ? Math.max(raw / u.s, u.s / raw) : Infinity;
    if (off > FAR || (off > 1.01 && now - u.sT > SETTLE)) {
      u.s = +raw.toFixed(4); u.fit = true;
      el.style.zoom = u.s;
    }
    const sc = u.s;
    if (u.fit) {   // drawn at a new size, or its contents changed size
      u.fit = false;
      wr.style.width = (u.W * sc).toFixed(1) + 'px'; wr.style.height = (u.H * sc).toFixed(1) + 'px';
    }
    const tf = `translate(${a.sx.toFixed(1)}px,${a.sy.toFixed(1)}px) translate(-50%,-50%) matrix(${(a.a / sc).toFixed(5)},${(a.b / sc).toFixed(5)},${(a.c / sc).toFixed(5)},${(a.d / sc).toFixed(5)},0,0)`;
    if (tf !== a.tf) { a.tf = tf; wr.style.transform = tf; }
  }
}

FlatRenderer.prototype.depth = function (u, z, f) {
  const st = this.stereo;
  const dis = st?.ipd ? Math.round(soften(f * st.ipd / Math.max(z, 0.2), f * (st.cap || 0))) : 0;
  u.dis = dis;
  // Right-eye copy at T - dis. The inner mirror image lands G px right of the eye (off both eyes); the outer
  // element reaches to the second mirror line and reflects at its own edge (Chrome only draws the copy of a copy
  // that way, like #stage), placed so the mirrored mirror image lands at T - dis: 2*g2 - G = T - dis.
  let ow = 0, g = 0;
  if (st) {
    const s = st.T - dis;
    g = Math.round(st.T + this.W + 40);
    if ((s + g) % 2) g++;
    ow = this.W + (s + g) / 2;
  }
  if (ow !== u.ow || g !== u.g || this.W !== u.eW) {
    u.ow = ow; u.g = g; u.eW = this.W;
    u.outer.style.width = ow ? ow + 'px' : '';
    u.outer.style.right = ow ? 'auto' : '';
    u.outer.style.webkitBoxReflect = ow ? 'right 0px' : '';
    u.inner.style.width = ow ? this.W + 'px' : '';
    u.inner.style.right = ow ? 'auto' : '';
    u.inner.style.webkitBoxReflect = g ? `right ${g}px` : '';
  }
};

/* Window pixels (three.js local units: from the centre, y up) <-> screen pixels, as last drawn. */
export function localToScreen(o, lx, ly, out = [0, 0]) {   // out: filled in and returned (pass your own when asking every frame)
  const a = o.userData.aff;
  if (!a?.on) return null;
  out[0] = a.sx + a.a * lx - a.c * ly; out[1] = a.sy + a.b * lx - a.d * ly;
  return out;
}
export function screenToLocal(o, x, y) {
  const a = o.userData.aff;
  if (!a?.on) return null;
  const dx = x - a.sx, dy = y - a.sy, det = a.a * a.d - a.b * a.c;
  if (Math.abs(det) < 1e-12) return null;
  const u = (a.d * dx - a.c * dy) / det, v = (-a.b * dx + a.a * dy) / det;   // CSS offset from the centre
  return [u, -v];
}
