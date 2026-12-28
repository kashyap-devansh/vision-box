import * as THREE from 'three';
import {CSS3DObject} from 'three/addons/renderers/CSS3DRenderer.js';
import {h, clamp, store} from './util.js';
import {I} from './icons.js';

/* A tiling window manager in the room, in the spirit of Hyprland.
   Every window sits on a sphere around your head (yaw, pitch, distance).

   tile    windows of a workspace form one row (a "strip") at eye level, with gaps. Opening a window puts it
           where you look and the others slide aside. The strip is pinned to the room, or follows you.
   float   a free window you dragged off the strip. Pinned to the room, or follows you (sticky).
   widget  small things like the clock. On every workspace.
   ui      the bar, dock, launcher and keyboard. Always follow you, lazily.

   Every position, size and fade is driven by springs, so things glide instead of jumping. */

export const PX = 0.00142;         // metres per CSS pixel
const FAR = 1.25;                   // everything sits 25% further away than its nominal distance (and PX is bigger),
                                    // so windows look a little larger but further off, easier on the eyes
const MAIN_FAR = 1.55, MAIN_BIG = 1.6;
const FOLLOW_ZONE = 0.19;             // how far a window that follows you may drift (radians) before it comes back   // app windows: further away, drawn bigger so they stay readable
const isMain = w => w.kind === 'tile' || w.kind === 'float';
const D = 1.6;                      // distance to windows
export const TILE_H = 720;
// VR box: windows open at most 38° wide (your eye sees about 63° through the lenses, sharp only in the middle), a little
// below eye level, where eyes rest. [width, height] in window pixels; phone in hand they keep the size they ask for.
const VR_W = 940, VR_H = 600, DROP = 0.12;
const DOCK_P = -0.56;               // the dock: 32° below straight ahead, whichever way you look
const WIDTHS = [620, 800, 1000, 1240, 1520];
const GAP = 0.04;                   // radians between tiles
const SLIDE = 0.45;                 // how far a workspace slides when you switch
const ROW_P = 0;
/* Which way a direction (x, y, z; length 1) points: left / right. Straight up or down there's no such thing: the tiniest
   wobble there swings it all the way round, and everything that follows you with it. So close to it (within 14°) the last
   one is kept. */
export const yawOf = (x, y, z, last) => Math.abs(y) > 0.97 ? last : Math.atan2(-x, -z);
export const angDiff = (a, b) => Math.atan2(Math.sin(a - b), Math.cos(a - b));
const ORIGIN = new THREE.Vector3();

class Spring {
  constructor(v) { this.v = v; this.t = v; this.vel = 0; }
  snap(v) { this.v = this.t = v; this.vel = 0; }
  step(dt, k, c) { const a = -k * (this.v - this.t) - c * this.vel; this.vel += a * dt; this.v += this.vel * dt; }
  get idle() { return Math.abs(this.v - this.t) < 2e-4 && Math.abs(this.vel) < 2e-3; }
}

export class WM {
  constructor(scene, camera) {
    this.scene = scene;
    this.camera = camera;
    this.wins = new Map();
    this.yaw = 0; this.pitch = 0;
    this._f = new THREE.Vector3();
    this.seq = 0;
    this.cur = 0;
    this.ws = [0, 1, 2, 3].map(() => ({order: [], anchor: 0, pitch: ROW_P, follow: false, off: 0, total: 0, inited: false}));
    this.active = null;
    this.onChange = null;
    this.distK = 1;   // everything further away when the phone is held in hand (its view is a small window)
  }

  head() {
    const f = this._f.set(0, 0, -1).applyQuaternion(this.camera.quaternion);
    this.yaw = yawOf(f.x, f.y, f.z, this.yaw); this.pitch = Math.asin(clamp(f.y, -1, 1));
  }

  /* o: {id, kind, w, h, html, cls, chrome, yaw, pitch, dist, scale, lazy, onClose} */
  open(o) {
    if (o.id && this.wins.has(o.id)) { const w = this.wins.get(o.id); this.focus(w); return w; }
    // Like SK Vision, windows float where you look (no tiling row). 'tile' still works if asked for.
    const kind = o.kind || 'float';
    const id = o.id || 'w' + (++this.seq);
    // Meta Quest's window: a solid dark rounded panel (the app fills it), and floating under it a separate pill
    // "control bar": follow, − / + on the left, the grab handle in the middle, close on the right. It's dim until
    // you point at the window. Small widgets get a bar with only − / +.
    const mini = o.chrome === 'mini', framed = o.chrome !== false;
    const sz = `<button data-act="win.smaller" aria-label="Smaller">${I.minus}</button><button data-act="win.bigger" aria-label="Bigger">${I.plus}</button>`;
    const pctl = mini ? `<div class="pctl qbar">${sz}</div>`
      : `<div class="pctl qbar"><button class="follow" data-act="win.follow" aria-label="Follow you or stay here"></button>${sz}`
        + `<div class="grab" data-grab aria-label="Move"></div><button class="qx" data-act="win.close" aria-label="Close">${I.x}</button></div>`;
    const foot = framed && !mini ? `<div class="abar"></div>` : '';
    let [pw, ph] = this.sizeOf(kind, o.w, o.h), wi = 2;
    // Each app remembers its size, distance and follow mode from last time (like SK Vision remembers its layout).
    const pr = (kind === 'tile' || kind === 'float') && o.id ? store.get('winPrefs', {})[o.id] : null;
    if (kind === 'tile') { wi = pr?.wi ?? nearestWidth(o.w); pw = WIDTHS[wi]; ph = TILE_H; }
    const el = h(`<div class="win k-${kind} ${framed ? 'framed' : ''} ${mini ? 'compact' : ''} ${o.modal ? 'modal' : ''} ${o.cls || ''}">${framed ? pctl : ''}<div class="panel" style="width:${pw}px;${ph ? `height:${ph}px` : ''}">${o.html || ''}</div>${foot}</div>`);
    const obj = new CSS3DObject(el);
    const dist = o.dist || D;
    const w = {id, el, body: el.querySelector('.panel'), abar: el.querySelector('.abar'), obj, kind, wi, pw, ph, ask: [o.w, o.h], s: pr?.s || o.scale || 1, dk: pr?.dk || 1, dkv: pr?.dk || 1, ws: kind === 'tile' || kind === 'float' ? this.cur : -1,
      sticky: !!o.follow || kind === 'ui', modal: !!o.modal, lazy: o.lazy ?? 0, onClose: o.onClose, oy: 0, op: 0, fy: 0, fp: 0, rel: 0,
      y: new Spring(this.yaw), p: new Spring(this.pitch), d: new Spring(dist), sc: new Spring(0.96), o: new Spring(0)};
    w.springs = [w.y, w.p, w.d, w.sc, w.o];
    el.__win = w;
    this.raise(w);
    this.scene.add(obj);
    this.wins.set(id, w);

    let yaw = this.yaw + (o.yaw || 0);
    const pitch = clamp(this.pitch + (o.pitch ?? (isMain({kind}) ? -this.drop : 0)), -1.2, 1.2);
    // Like Quest: a new window opens in front of you if there's room, otherwise in the nearest free spot beside the
    // windows already open, never on top of one.
    if ((kind === 'float' || kind === 'widget') && o.yaw == null && !o.modal) { yaw = this.freeYaw(w, yaw, pitch); o.yaw = angDiff(yaw, this.yaw); }
    if (kind === 'tile') {
      this.insertTile(w, yaw);
    } else {
      w.fy = yaw; w.fp = pitch;
      w.oy = o.yaw || 0; w.op = pitch - this.pitch;
    }
    this.targets();
    w.y.snap(w.y.t); w.p.snap(w.p.t);
    w.sc.t = 1; w.o.t = 1;
    w.sc.v = 0.96;   // (a small pop: windows are drawn once at about their final size, so they stay sharp)
    if (pr?.follow && !w.sticky) this.toggleFollow(w);
    this.updButtons(w);
    this.place(w);
    this.onChange?.();
    return w;
  }

  savePref(w) {
    if (!(w.kind === 'tile' || w.kind === 'float') || !w.id || /^w\d+$/.test(w.id)) return;
    const all = store.get('winPrefs', {});
    all[w.id] = {wi: w.wi, s: +w.s.toFixed(3), dk: +(w.dk || 1).toFixed(3), follow: !!w.sticky};
    store.set('winPrefs', all);
  }

  /* Double-pinch (SK Vision): bring the window right in front of you, a bit closer; again sends it back. */
  toggleFront(w) {
    if (w.prev) {
      const p = w.prev; w.prev = null;
      w.dk = p.dk;
      if (p.tile) { w.sticky = false; this.insertTile(w, p.fy); }
      else { w.fy = p.fy; w.fp = p.fp; }
      this.updButtons(w); this.onChange?.();
      return false;
    }
    w.prev = {tile: w.kind === 'tile', fy: w.y.t, fp: w.p.t, dk: w.dk || 1};
    this.raise(w);
    if (w.kind === 'tile') { this.removeTile(w); w.kind = 'float'; }
    w.sticky = false;
    w.fy = this.yaw; w.fp = clamp(this.pitch, -0.4, 0.4);
    w.dk = Math.min(w.dk || 1, 0.75);
    this.setActive(w); this.updButtons(w); this.onChange?.();
    return true;
  }

  /* ---------- strip layout ---------- */
  /* How much of your view a window takes: [half width, half height] in radians (estimated before it's drawn). */
  halfAng(w) {
    const main = isMain(w), px = PX * w.s * (main ? MAIN_BIG : 1);
    const dist = (w.d.t || D) * (w.dk || 1) * this.distK * FAR * (main ? MAIN_FAR : 1);
    const W = (w.el.offsetWidth || (w.pw || 360) + 24), H = (w.el.offsetHeight || (w.ph || (w.pw || 360) * 0.6) + 24) + 110;   // + the control bar
    return [Math.atan(W * px / 2 / dist), Math.atan(H * px / 2 / dist)];
  }
  freeYaw(w, yaw0, pitch) {
    const [hw, hh] = this.halfAng(w), gap = 0.05;
    const others = [...this.wins.values()].filter(q => q !== w && !q.closing && q.kind !== 'ui' && (q.ws < 0 || w.ws < 0 || q.ws === w.ws));
    const free = y => others.every(q => {
      const [qw, qh] = this.halfAng(q);
      return Math.abs(angDiff(y, q.y.t)) >= hw + qw + gap || Math.abs(pitch - q.p.t) >= hh + qh + gap;
    });
    for (let i = 0; i <= 40; i++) {
      const off = Math.ceil(i / 2) * 0.04 * (i % 2 ? 1 : -1);   // 0, +0.04, -0.04, +0.08, … (right first, then left)
      if (free(yaw0 - off)) return yaw0 - off;
    }
    return yaw0;
  }
  angW(w) { return 2 * Math.atan(w.pw * w.s * PX * MAIN_BIG / 2 / (D * (w.dk || 1) * this.distK * FAR * MAIN_FAR)); }

  /* VR box: Apps, snapshot and sound, floating low in front of you. Stuck to the view they'd be at the lens's edge, where
     it's least sharp, and always in the way. */
  dock(show, html) {
    let w = this.wins.get('dock');
    if (!w) {
      if (!show) return;
      w = this.open({id: 'dock', kind: 'ui', cls: 'dock', chrome: false, w: 430, dist: 1.28, lazy: 0.3, html});
      w.dock = true; w.fy = this.yaw; w.fp = DOCK_P; w.y.snap(w.fy); w.p.snap(w.fp);
    }
    w.minimised = !show;
  }

  get drop() { return this.vr ? DROP : 0; }
  sizeOf(kind, w, h) { return this.vr && kind === 'float' && w > VR_W ? [VR_W, w > 1200 && h ? VR_H : h] : [w, h]; }
  /* VR box or phone in hand: open windows change to the size they'd open at there (unless you've resized them). */
  setVR(on) {
    if (on === !!this.vr) return;
    const was = [...this.wins.values()].map(w => [w, this.sizeOf(w.kind, ...w.ask)]);
    this.vr = on;
    for (const [w, [pw]] of was) {
      const [nw, nh] = this.sizeOf(w.kind, ...w.ask);
      if (w.pw !== pw || nw === pw) continue;
      w.pw = nw; w.ph = nh; w.body.style.width = nw + 'px'; if (nh) w.body.style.height = nh + 'px';
      w.dirty = true;
    }
  }

  setDistK(k) {
    if (k === this.distK) return;
    this.distK = k;
    for (const ws of this.ws) if (ws.order.length) this.layout(ws, null);
    for (const w of this.wins.values()) w.dirty = true;
  }

  // Put a tile into the current strip next to where you look, then slide the strip so it lands at `yaw`.
  insertTile(w, yaw) {
    const ws = this.ws[this.cur];
    const L = ws.order;
    let idx = L.length;
    if (L.length) {
      let best = 0, bd = Infinity;
      L.forEach((t, i) => { const d = Math.abs(angDiff(t.y.t, yaw)); if (d < bd) { bd = d; best = i; } });
      idx = angDiff(yaw, L[best].y.t) < 0 ? best + 1 : best;   // smaller yaw = further right
    }
    L.splice(idx, 0, w);
    w.kind = 'tile'; w.ws = this.cur;
    this.layout(ws, w, yaw);
  }

  removeTile(w) {
    const ws = this.ws[w.ws];
    if (!ws) return;
    const i = ws.order.indexOf(w);
    if (i < 0) return;
    ws.order.splice(i, 1);
    // Keep the neighbour you were looking at still; the rest closes the gap.
    const ref = this.nearestTile(ws, this.yaw);
    if (ref) this.layout(ws, ref, ref.y.t);
  }

  nearestTile(ws, yaw) {
    let best = null, bd = Infinity;
    for (const t of ws.order) { const d = Math.abs(angDiff(t.y.t, yaw)); if (d < bd) { bd = d; best = t; } }
    return best;
  }

  // Lay the strip out left to right. `ref` ends up centred at `refYaw`.
  layout(ws, ref, refYaw) {
    const L = ws.order;
    let acc = 0;
    const mid = [];
    for (const t of L) { const a = this.angW(t); mid.push(acc + a / 2); acc += a + GAP; }
    ws.total = Math.max(0, acc - GAP);
    L.forEach((t, i) => { t.rel = ws.total / 2 - mid[i]; });
    if (ref && L.includes(ref)) ws.anchor = refYaw - ref.rel;
    else if (!ws.inited) ws.anchor = this.yaw;
    ws.inited = true;
    if (ws.follow) ws.off = angDiff(ws.anchor, this.yaw);
  }

  /* Work out where everything wants to be. */
  targets() {
    // While the app grid or the tutorial is open, everything else fades back so it reads clearly.
    let modal = false;
    for (const w of this.wins.values()) if (w.modal && !w.closing) { modal = true; break; }
    if (this.dim !== modal) { this.dim = modal; document.body.classList.toggle('modal', modal); }
    for (const w of this.wins.values()) {
      if (w.closing) continue;
      const hidden = w.ws >= 0 && w.ws !== this.cur;
      const slide = hidden ? (w.ws < this.cur ? SLIDE : -SLIDE) : 0;
      let ty, tp;
      if (w.kind === 'tile') {
        const ws = this.ws[w.ws];
        ty = ws.anchor + w.rel; tp = ws.pitch;
      } else if (w.sticky) {
        ty = w.fy; tp = w.fp;  // eased toward the head in update()
      } else { ty = w.fy; tp = w.fp; }
      w.y.t = w.y.v + angDiff(ty + slide, w.y.v);
      w.p.t = tp;
      const dimmed = this.dim && !w.modal && w.kind !== 'ui';
      w.o.t = hidden || w.minimised ? 0 : dimmed ? 0.1 : 1;
      // Pages and videos from other sites inside a faded window are hidden outright: they don't fade evenly in both
      // eyes of a VR box (the right eye has its own copy).
      if (!!w.dimmed !== dimmed) { w.dimmed = dimmed; w.el.classList.toggle('dimmed', dimmed); }
      if (!hidden && !w.obj.visible) w.obj.visible = true;
    }
  }

  /* All windows, also the ones fading out. The same array every time (it's asked for several times a frame): don't keep it. */
  shown() {
    const l = this._shown || (this._shown = []);
    l.length = 0;
    for (const w of this.wins.values()) l.push(w);
    for (const w of this.dying) l.push(w);
    return l;
  }

  update(dt) {
    /* Following you, the way headsets do it ("lazy follow"): the window holds still in the room while you look
       around a little (so it doesn't swim with every small head or phone movement), and once it's drifted
       out of its spot by more than a comfortable amount (~11° sideways, ~9° up/down) it glides back to where it
       sits in your view, keeps up while you keep turning, and settles again. One smooth glide, not a chase. */
    const ws = this.ws[this.cur];
    if (ws.follow) {
      const d = angDiff(this.yaw + ws.off, ws.anchor);
      if (!ws.chasing && Math.abs(d) > FOLLOW_ZONE) ws.chasing = true;
      if (ws.chasing) { ws.anchor += d * (1 - Math.exp(-dt * 7)); if (Math.abs(d) < 0.01) ws.chasing = false; }
    }
    for (const w of this.wins.values()) {
      if (!w.sticky || w.dragging) continue;
      // The dock turns with you but stays low in the room, so you look down to it and up again to your windows.
      // (Lying back, or bent far forward, it comes along: never more than 45° under or 20° above where you look.)
      const ty = this.yaw + w.oy, tp = w.dock ? clamp(DOCK_P, this.pitch - 0.8, this.pitch + 0.35) : clamp(this.pitch + w.op, -1.3, 1.3);
      const dy = angDiff(ty, w.fy), dp = tp - w.fp;
      const zone = w.lazy || FOLLOW_ZONE;
      if (!w.chasing && (Math.abs(dy) > zone || Math.abs(dp) > zone * 0.8)) w.chasing = true;
      if (!w.chasing) continue;
      w.fy = ty; w.fp = tp;   // the window's spring glides it there
      if (Math.abs(angDiff(w.y.v, ty)) < 0.012 && Math.abs(w.p.v - tp) < 0.012) w.chasing = false;
    }
    this.targets();

    // Springs: slightly under-damped, like Hyprland's default curve with its small overshoot.
    if (this.zDirty || this.wins.size + this.dying.size !== this.zN) { this.zN = this.wins.size + this.dying.size; this.sortZ(); }
    const steps = Math.max(1, Math.ceil(dt / (1 / 120))), h = dt / steps;
    for (const w of this.shown()) {
      // Held windows stick to the pointer (it is already smoothed): stiff and critically damped, no wobble.
      const fast = w.dragging || w.sticky;
      const K = w.dragging ? 700 : fast ? 150 : 150, C = w.dragging ? 53 : fast ? 25 : 21;   // following: ~0.3 s, no overshoot
      let moved = false;
      for (const s of w.springs) {
        if (s.idle) { if (s.v !== s.t) { s.v = s.t; moved = true; } continue; }
        for (let i = 0; i < steps; i++) s.step(h, s === w.o ? 320 : K, s === w.o ? 36 : C);
        moved = true;
      }
      // − / + (closer / further): glide to the new distance.
      if (w.dk && Math.abs(w.dk - (w.dkv || 1)) > 1e-3) { w.dkv = (w.dkv || 1) + (w.dk - (w.dkv || 1)) * (1 - Math.exp(-dt * 9)); w.dirty = true; this.zDirty = true; }
      else if (w.dk && w.dkv !== w.dk) { w.dkv = w.dk; w.dirty = true; }
      if (moved || w.dirty) { this.place(w); if (moved && !w.d.idle) this.zDirty = true; }
      if (w.o.v < 0.02 && w.o.t === 0) {
        if (w.closing) { this.scene.remove(w.obj); this.dying.delete(w); }
        else if (w.obj.visible) w.obj.visible = false;
      } else {
        // Behind you (more than ~100° away): don't draw it. Saves the phone's GPU; pages keep running.
        const see = w.kind === 'ui' || Math.abs(angDiff(w.y.v, this.yaw)) < 1.75;
        if (w.obj.visible !== see) w.obj.visible = see;
      }
    }
  }
  dying = new Set();

  /* Paint nearer windows on top. Browsers don't reliably depth-sort these 3D planes, and moving elements in the
     page would reload their iframes, so stacking order is set with z-index instead. Planes all face you, so
     sorting by distance is enough. */
  sortZ() {
    const dd = w => w.d.v * (w.dkv || 1) * (isMain(w) ? MAIN_FAR : 1);
    const all = [...this.wins.values(), ...this.dying].sort((a, b) => dd(b) - dd(a) || (a.z || 0) - (b.z || 0));
    all.forEach((w, i) => { const z = String(i + 1); if (w.el.style.zIndex !== z) w.el.style.zIndex = z; });
    this.zDirty = false;
  }

  place(w) {
    w.dirty = false;
    const main = isMain(w);
    const yaw = w.y.v, pitch = w.p.v, dist = w.d.v * (w.dkv || 1) * this.distK * FAR * (main ? MAIN_FAR : 1), c = Math.cos(pitch);
    w.obj.position.set(-Math.sin(yaw) * c * dist, Math.sin(pitch) * dist, -Math.cos(yaw) * c * dist);
    w.obj.lookAt(ORIGIN);
    w.obj.scale.setScalar(PX * w.s * w.sc.v * (main ? MAIN_BIG : 1));
    const o = clamp(w.o.v, 0, 1);
    const os = o > 0.995 ? '' : o.toFixed(3);
    if (w.el.style.opacity !== os) w.el.style.opacity = os;
  }

  // On top of windows at the same distance: the one you opened, grabbed or brought forward last.
  raise(w) { w.z = this.zseq = (this.zseq || 0) + 1; this.zDirty = true; }

  /* ---------- user actions ---------- */
  beginDrag(w, p, ray) {
    this.raise(w);
    const r0 = ray(p.x, p.y);
    const dy = angDiff(w.y.v, r0.yaw), dp = w.p.v - r0.pitch;
    const wasTile = w.kind === 'tile';
    if (wasTile) { this.removeTile(w); w.kind = 'float'; }
    w.fy = w.y.v; w.fp = w.p.v;
    w.dragging = true;
    w.el.classList.add('dragging');
    const d0 = w.d.t; w.d.t = d0 - 0.1;   // lift it toward you while you hold it
    return {
      move: p => {
        const r = ray(p.x, p.y);
        const yaw = r.yaw + dy, pitch = clamp(r.pitch + dp, -1.3, 1.3);
        if (w.sticky) { w.oy = angDiff(yaw, this.yaw); w.op = pitch - this.pitch; }
        w.fy = yaw; w.fp = pitch;
      },
      end: () => {
        w.dragging = false;
        w.el.classList.remove('dragging');
        w.d.t = d0;
        if (w.kind === 'float' && wasTile) { w.wi = nearestWidth(w.pw); }
        this.updButtons(w);
        this.onChange?.();
        return w.kind;
      },
    };
  }

  toggleFloat(w) {
    if (w.kind === 'tile') {
      this.removeTile(w);
      w.kind = 'float'; w.fy = w.y.t; w.fp = w.p.t + 0.08;
      w.d.t = D - 0.12;   // lift it a little toward you
    } else if (w.kind === 'float') {
      w.sticky = false; w.d.t = D;
      if (w.s !== 1) { w.s = 1; w.dirty = true; }
      this.insertTile(w, w.y.v);
    }
    this.updButtons(w);
    this.onChange?.();
  }

  toggleFollow(w) {
    // "Following you": the window moves with your head and keeps its place in your view.
    // "Stays here": it stays in that spot in the room. A tiled window leaves the row to follow you.
    if (w.kind === 'tile') {
      this.removeTile(w);
      w.kind = 'float';
      w.fy = w.y.t; w.fp = w.p.t;
      w.sticky = false;
    }
    w.sticky = !w.sticky;
    if (w.sticky) {
      // It keeps its place in your view; if it was off to the side (out of view), it comes in front of you.
      w.fy = w.y.v; w.fp = w.p.v; w.oy = angDiff(w.fy, this.yaw); w.op = w.fp - this.pitch;
      if (Math.abs(w.oy) > 0.45) w.oy = 0;
      if (Math.abs(w.op) > 0.35) w.op = 0;
      w.chasing = true;
    }
    this.updButtons(w);
    this.savePref(w);
    return w.sticky;
  }

  following(w) { return w.kind === 'tile' ? this.ws[w.ws].follow : !!w.sticky; }

  updButtons(w) {
    const f = w.el.querySelector('.follow');
    if (f) { const on = this.following(w); f.innerHTML = on ? I['locate-fixed'] : I.pin; f.classList.toggle('sel', on); }
    w.el.classList.toggle('k-tile', w.kind === 'tile');
    w.el.classList.toggle('k-float', w.kind === 'float');
  }

  grow(w, dir) {
    if (w.kind === 'tile') {
      const wi = clamp(w.wi + dir, 0, WIDTHS.length - 1);
      if (wi === w.wi) return;
      w.wi = wi; w.pw = WIDTHS[wi];
      w.body.style.width = w.pw + 'px';
      this.layout(this.ws[w.ws], w, w.y.t);
    } else if (w.kind === 'float' && w.pw) {
      // − / + change the window's real size: more room for what's in it, text stays the same size. (Zooming
      // everything up looks exactly like the window coming closer; − / + do that.) Not on a button now.
      const pw = clamp(Math.round(w.pw * (dir > 0 ? 1.15 : 1 / 1.15)), 420, 2600);
      if (pw === w.pw) return;
      const r = pw / w.pw;
      w.pw = pw; w.body.style.width = pw + 'px';
      if (w.ph) { w.ph = Math.round(w.ph * r); w.body.style.height = w.ph + 'px'; }
      w.__box = null;
    } else {
      w.s = clamp(w.s * (dir > 0 ? 1.15 : 1 / 1.15), 0.4, 2.6);
      w.dirty = true;
    }
    this.savePref(w);
    this.onChange?.();
  }

  /* Closer (-1) / further (+1). Returns the new distance factor. */
  nudgeDist(w, dir) {
    w.dk = clamp((w.dk || 1) * (dir > 0 ? 1.22 : 0.82), 0.45, 2.5);   // SK Vision's steps: Bigger x0.82, Smaller x1.22
    if (Math.abs(w.dk - 1) < 0.02) w.dk = 1;
    if (w.kind === 'tile') this.layout(this.ws[w.ws], w, w.y.t);
    this.savePref(w);
    this.onChange?.();
    return w.dk;
  }

  /* Continuous size (two-hand resize). Returns the size it settled on. */
  scaleTo(w, sc) {
    sc = clamp(sc, 0.4, 2.6);
    if (Math.abs(sc - w.s) < 0.003) return w.s;
    w.s = sc; w.dirty = true;
    if (w.kind === 'tile') this.layout(this.ws[w.ws], w, w.y.t);
    return sc;
  }

  setSize(w, pw, ph) {
    w.pw = pw; w.ph = ph;
    w.body.style.width = pw + 'px'; w.body.style.height = ph + 'px';
    if (w.kind === 'tile') this.layout(this.ws[w.ws], w, w.y.t);
  }

  /* Show a window: switch to its workspace and slide the strip so it is in front of you. */
  focus(w) {
    if (!w || w.closing) return;
    this.raise(w);
    if (w.ws >= 0 && w.ws !== this.cur) this.setWs(w.ws);
    if (w.kind === 'tile') this.layout(this.ws[w.ws], w, this.yaw);
    else if (!w.sticky) { w.fy = this.yaw; w.fp = clamp(this.pitch, -0.4, 0.4) - (isMain(w) ? this.drop : 0); }
    else { w.oy = 0; }
    this.setActive(w);
  }

  setActive(w) {
    if (w === this.active || (w && (w.kind === 'ui' || w.kind === 'widget'))) return;
    this.active?.el.classList.remove('active');
    this.active = w;
    w?.el.classList.add('active');
    this.zDirty = true;
  }

  setWs(n) {
    if (n === this.cur || n < 0 || n >= this.ws.length) return;
    const ws = this.ws[n];
    // A workspace you haven't visited yet opens in front of you.
    if (!ws.order.length) ws.anchor = this.yaw;
    else if (ws.follow) ws.anchor = this.yaw + ws.off;
    this.cur = n;
    // Windows of the new workspace slide in from the side they were parked on; targets() does the rest.
    this.setActive(null);
    this.onChange?.();
  }

  /* Bring all here (SK Vision): turn the whole layout so YouTube (or the window you used last) is in front of you,
     keeping how the windows sit around each other. Windows that follow you are already with you. */
  recenter() {
    const list = [...this.wins.values()].filter(w => w.kind !== 'ui' && !w.sticky && !w.closing);
    if (!list.length) return 0;
    const ref = this.get('yt') && list.includes(this.get('yt')) ? this.get('yt') : list.includes(this.active) ? this.active : list[0];
    const d = angDiff(this.yaw, ref.y.t), dp = clamp(this.pitch, -0.4, 0.4) - (isMain(ref) ? this.drop : 0) - ref.p.t;
    for (const w of list) {
      if (w.kind === 'tile') continue;
      w.fy += d; w.fp = clamp(w.fp + dp, -1.2, 1.2);
    }
    for (const ws of this.ws) if (ws.order.length) ws.anchor += d;
    return d;
  }

  close(w) {
    if (!w || w.closing || !this.wins.has(w.id)) return;
    this.wins.delete(w.id);
    if (w.kind === 'tile') this.removeTile(w);
    if (this.active === w) this.setActive(null);
    w.closing = true;
    w.o.t = 0; w.sc.t = 0.88;
    w.el.style.pointerEvents = 'none';
    this.dying.add(w);
    w.onClose?.(w);
    this.onChange?.();
  }

  get(id) { return this.wins.get(id); }
  count(n) { let c = 0; for (const w of this.wins.values()) if (w.ws === n) c++; return c; }
}

function nearestWidth(px) {
  let b = 0;
  WIDTHS.forEach((v, i) => { if (Math.abs(v - px) < Math.abs(WIDTHS[b] - px)) b = i; });
  return b;
}
