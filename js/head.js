import * as THREE from 'three';

/* Head tracking from the phone's gyroscope.
   Prefers the Generic Sensor API (RelativeOrientationSensor: gyro + accelerometer, no compass jumps),
   falls back to deviceorientation, and on a desktop uses arrow keys / right-drag. */

const FIX = new THREE.Quaternion().setFromAxisAngle(new THREE.Vector3(1, 0, 0), -Math.PI / 2); // sensor world (Z up) -> three (Y up)
const Q1 = new THREE.Quaternion(-Math.sqrt(0.5), 0, 0, Math.sqrt(0.5));
const ZEE = new THREE.Vector3(0, 0, 1);
/* Still or turning, from how far the head turned over the last ~100 ms (one sample's jitter doesn't count).
   Turning starts above START and ends below STOP (rad/s): the gap keeps it from flickering. */
const WIN = 100, START = 0.05, STOP = 0.02;

export class Head {
  constructor() {
    this.q = new THREE.Quaternion();
    this.src = 'none';
    this.yaw = 0; this.pitch = 0; // desktop look
    this._t = new THREE.Quaternion();
    this._e = new THREE.Euler();
    this._q0 = new THREE.Quaternion();
    this.hist = [];      // recent samples {t, q}, oldest first
    this.rate = 0;       // how fast the head turns (rad/s, over ~100 ms)
    this.moving = false;
    this.n = 0;          // motion-sensor readings so far
  }

  /* Call after every new orientation (t: the sample's time, performance.now() clock). */
  sample(t) {
    const h = this.hist;
    const s = h.length >= 16 ? h.shift() : {t: 0, q: new THREE.Quaternion()};   // reuse old entries
    s.t = t; s.q.copy(this.q); h.push(s);
    while (h.length > 2 && t - h[1].t >= WIN) h.shift();
    const o = h[0], span = (t - o.t) / 1000;
    if (span <= 0) return;
    this.rate = o.q.angleTo(this.q) / span;
    this.moving = this.moving ? this.rate > STOP : this.rate > START;
  }

  /* motionPerm: the answer to DeviceOrientationEvent.requestPermission(), asked by the caller inside the tap
     (iPhone: Safari only shows its prompt then, before anything is awaited). Without it, it's asked here, which
     works only if nothing has been awaited since a tap. */
  async start(motionPerm) {
    if ('RelativeOrientationSensor' in window) {
      try {
        if (navigator.permissions) {
          const r = await Promise.all(['accelerometer', 'gyroscope'].map(n =>
            navigator.permissions.query({name: n}).catch(() => ({state: 'granted'}))));
          if (r.some(x => x.state === 'denied')) throw new Error('sensor permission denied');
        }
        const s = new RelativeOrientationSensor({frequency: 60, referenceFrame: 'screen'});
        await new Promise((res, rej) => {
          const to = setTimeout(() => rej(new Error('no sensor readings')), 1500);
          s.addEventListener('reading', () => {
            const [x, y, z, w] = s.quaternion;
            this._t.set(x, y, z, w);
            this.q.multiplyQuaternions(FIX, this._t);
            this.n++;
            this.sample(s.timestamp ?? performance.now());
            if (this.src !== 'sensor') { this.src = 'sensor'; clearTimeout(to); res(); }
          });
          s.addEventListener('error', e => { clearTimeout(to); rej(e.error); });
          s.start();
        });
        this.sensor = s;
        return this.src;
      } catch (e) {
        console.warn('Orientation sensor unavailable:', e);
        try { this.sensor?.stop(); } catch {}
      }
    }

    const ask = typeof DeviceOrientationEvent !== 'undefined' && typeof DeviceOrientationEvent.requestPermission === 'function';
    if (motionPerm || ask) {
      const a = await (motionPerm || DeviceOrientationEvent.requestPermission().catch(() => 'denied'));
      if (a === 'denied') { this.denied = true; this.enableDesktop(); return this.src; }   // no motion readings will come
    }
    await new Promise(res => {
      const to = setTimeout(res, 1200);
      addEventListener('deviceorientation', e => {
        if (e.alpha == null) return;
        const d = Math.PI / 180;
        const o = ((screen.orientation && screen.orientation.angle) || window.orientation || 0) * d;
        this._e.set(e.beta * d, e.alpha * d, -e.gamma * d, 'YXZ');
        this.q.setFromEuler(this._e).multiply(Q1).multiply(this._q0.setFromAxisAngle(ZEE, -o));
        this.n++;
        this.sample(performance.now());
        if (this.src !== 'orientation') { this.src = 'orientation'; clearTimeout(to); res(); }
      });
    });
    if (this.src === 'none') this.enableDesktop();
    return this.src;
  }

  enableDesktop() {
    this.src = 'desktop';
    const p = new URLSearchParams(location.search);
    this.yaw = +p.get('yaw') || 0; this.pitch = +p.get('pitch') || 0;
    const keys = new Set();
    addEventListener('keydown', e => keys.add(e.key));
    addEventListener('keyup', e => keys.delete(e.key));
    this.keys = keys;
    let drag = null;
    addEventListener('contextmenu', e => e.preventDefault());
    addEventListener('pointerdown', e => { if (e.button === 2) drag = {x: e.clientX, y: e.clientY}; });
    addEventListener('pointermove', e => {
      if (!drag) return;
      this.yaw += (e.clientX - drag.x) * 0.004; this.pitch += (e.clientY - drag.y) * 0.004;
      drag = {x: e.clientX, y: e.clientY};
    });
    addEventListener('pointerup', e => { if (e.button === 2) drag = null; });
  }

  update(dt) {
    if (this.src !== 'desktop') return;
    const k = this.keys, s = 1.4 * dt;
    if (k.has('ArrowLeft')) this.yaw += s;
    if (k.has('ArrowRight')) this.yaw -= s;
    if (k.has('ArrowUp')) this.pitch += s;
    if (k.has('ArrowDown')) this.pitch -= s;
    this.pitch = Math.max(-1.4, Math.min(1.4, this.pitch));
    this._e.set(this.pitch, this.yaw, 0, 'YXZ');
    this.q.setFromEuler(this._e);
    this.sample(performance.now());
  }
}
