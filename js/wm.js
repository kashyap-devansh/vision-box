import * as THREE from 'three';
import {CSS3DObject} from 'three/addons/renderers/CSS3DRenderer.js';
import {h, clamp} from './util.js';

const PX = 0.001; // metres per CSS pixel

export const ICONS = {
  close: '<svg viewBox="0 0 24 24"><path d="M7 7l10 10M17 7L7 17"/></svg>',
  pin: '<svg viewBox="0 0 24 24"><path d="M9 3h6l-1 6 4 4H6l4-4zM12 13v8"/></svg>',
  follow: '<svg viewBox="0 0 24 24"><circle cx="13" cy="4.5" r="2"/><path d="M11 21l2-6 3 3v4M13 15l-1-6-4 3M12 9l4 2 2 3"/></svg>',
  minus: '<svg viewBox="0 0 24 24"><path d="M6 12h12"/></svg>',
  plus: '<svg viewBox="0 0 24 24"><path d="M6 12h12M12 6v12"/></svg>',
  home: '<svg viewBox="0 0 24 24"><circle cx="7" cy="7" r="2.2"/><circle cx="17" cy="7" r="2.2"/><circle cx="7" cy="17" r="2.2"/><circle cx="17" cy="17" r="2.2"/></svg>',
};

const angDiff = (a, b) => Math.atan2(Math.sin(a - b), Math.cos(a - b));
const ORIGIN = new THREE.Vector3();
const _v = new THREE.Vector3();

/* All windows sit on a sphere around you, described by yaw/pitch/distance.
   pin:    yaw/pitch are fixed in the room.
   follow: yaw/pitch are offsets from where you look, eased so the window drifts after you. */
export class WM {
  constructor(scene, camera) {
    this.scene = scene;
    this.camera = camera;
    this.wins = new Map();
    this.yaw = 0; this.pitch = 0;
    this.centerYaw = 0;
    this._e = new THREE.Euler(0, 0, 0, 'YXZ');
    this.seq = 0;
  }

  head() {
    this._e.setFromQuaternion(this.camera.quaternion, 'YXZ');
    this.yaw = this._e.y; this.pitch = this._e.x;
  }

  open(o) {
    if (o.id && this.wins.has(o.id)) { const w = this.wins.get(o.id); this.bring(w); return w; }
    const id = o.id || 'w' + (++this.seq);
    const chrome = o.chrome === false ? '' : `<div class="chrome">
        <button class="cbtn" data-act="win.close">${ICONS.close}</button>
        <div class="grab" data-grab></div>
        <button class="cbtn mode" data-act="win.mode"></button>
        <button class="cbtn" data-act="win.smaller">${ICONS.minus}</button>
        <button class="cbtn" data-act="win.bigger">${ICONS.plus}</button>
      </div>`;
    const el = h(`<div class="win ${o.cls || ''}"><div class="panel" style="width:${o.w}px;height:${o.h}px">${o.html || ''}</div>${chrome}</div>`);
    const obj = new CSS3DObject(el);
    const w = {id, el, body: el.firstElementChild, obj, mode: o.mode || 'pin', s: o.scale || 1, dist: o.dist || 1.6,
      yaw: 0, pitch: 0, oy: 0, op: 0, onClose: o.onClose, fixed: !!o.fixed, pw: o.w, ph: o.h + (o.chrome === false ? 0 : 70)};
    el.__win = w;
    obj.scale.setScalar(PX * w.s);
    this.scene.add(obj);
    this.wins.set(id, w);

    let yaw = this.yaw + (o.yaw || 0);
    const pitch = clamp(this.pitch + (o.pitch || 0), -1.2, 1.2);
    if (o.yaw == null && !w.fixed) yaw = this.freeSpot(yaw, pitch, w);
    if (w.mode === 'follow') { w.oy = angDiff(yaw, this.yaw); w.op = pitch - this.pitch; }
    this.place(w, yaw, pitch);
    this.updMode(w);
    return w;
  }

  /* Find a nearby direction that doesn't overlap another window, so new windows scatter around you. */
  freeSpot(yaw, pitch, self) {
    const half = w => ({x: Math.atan(w.pw * w.s * PX / 2 / w.dist), y: Math.atan(w.ph * w.s * PX / 2 / w.dist)});
    const me = half(self);
    for (let i = 0; i < 17; i++) {
      const y = yaw + (i % 2 ? 1 : -1) * Math.ceil(i / 2) * 0.2;
      let ok = true;
      for (const w of this.wins.values()) {
        if (w === self || w.fixed) continue;
        const o = half(w);
        if (Math.abs(angDiff(w.yaw, y)) < me.x + o.x + 0.04 && Math.abs(w.pitch - pitch) < me.y + o.y + 0.04) { ok = false; break; }
      }
      if (ok) return y;
    }
    return yaw;
  }

  place(w, yaw, pitch) {
    w.yaw = yaw; w.pitch = pitch;
    const c = Math.cos(pitch);
    w.obj.position.set(-Math.sin(yaw) * c * w.dist, Math.sin(pitch) * w.dist, -Math.cos(yaw) * c * w.dist);
    w.obj.lookAt(ORIGIN);
  }

  angles(w) { return {yaw: w.yaw, pitch: w.pitch}; }

  update(dt) {
    const k = 1 - Math.exp(-dt * 4.5);
    for (const w of this.wins.values()) {
      if (w.mode !== 'follow' || w.dragging) continue;
      const ty = this.yaw + w.oy, tp = clamp(this.pitch + w.op, -1.3, 1.3);
      const dy = angDiff(ty, w.yaw), dp = tp - w.pitch;
      if (Math.abs(dy) < 1e-4 && Math.abs(dp) < 1e-4) continue;
      this.place(w, w.yaw + dy * k, w.pitch + dp * k);
    }
  }

  beginDrag(w, p, ray) {
    const r0 = ray(p.x, p.y);
    const dy = angDiff(w.yaw, r0.yaw), dp = w.pitch - r0.pitch;
    w.dragging = true;
    w.el.classList.add('dragging');
    return {
      move: p => {
        const r = ray(p.x, p.y);
        const yaw = r.yaw + dy, pitch = clamp(r.pitch + dp, -1.3, 1.3);
        if (w.mode === 'follow') { w.oy = angDiff(yaw, this.yaw); w.op = pitch - this.pitch; }
        this.place(w, yaw, pitch);
      },
      end: () => { w.dragging = false; w.el.classList.remove('dragging'); },
    };
  }

  setMode(w, mode) {
    w.mode = mode;
    if (mode === 'follow') { w.oy = angDiff(w.yaw, this.yaw); w.op = w.pitch - this.pitch; }
    this.updMode(w);
  }

  updMode(w) {
    const b = w.el.querySelector('.cbtn.mode');
    if (b) b.innerHTML = w.mode === 'pin' ? ICONS.pin : ICONS.follow;
  }

  resize(w, f) {
    w.s = clamp(w.s * f, 0.35, 3.2);
    w.obj.scale.setScalar(PX * w.s);
  }

  /* Put a window straight in front of you. */
  bring(w) {
    if (w.mode === 'follow') { w.oy = 0; w.op = clamp(w.op, -0.5, 0.3); }
    else this.place(w, this.yaw, clamp(this.pitch, -0.5, 0.5));
  }

  /* Rotate all pinned windows so the layout faces where you look now. */
  recenter() {
    const d = angDiff(this.yaw, this.centerYaw);
    this.centerYaw = this.yaw;
    for (const w of this.wins.values()) if (w.mode === 'pin') this.place(w, w.yaw + d, w.pitch);
  }

  close(w) {
    if (!w || w.fixed) return;
    this.scene.remove(w.obj);
    this.wins.delete(w.id);
    w.onClose?.(w);
  }

  get(id) { return this.wins.get(id); }
}
