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
/* Prediction: a frame is seen a little after the newest sensor reading (up to one reading's age plus one screen
   refresh). While you turn, the view is moved on by how fast you're turning for that long, AHEAD ms at most: further
   than that a guess does more harm than good when you stop. It fades in between START and FULL (rad/s), so the slow
   end, where a sensor's noise is most of the signal, isn't shaken by it. */
const PAST = 300;   // ms of history kept for at()
const AHEAD = 25, FULL = 0.2, HZ = 120;

export class Head {
  constructor() {
    this.q = new THREE.Quaternion();
    this.src = 'none';
    this.yaw = 0; this.pitch = 0; // desktop look
    this._t = new THREE.Quaternion();
    this._e = new THREE.Euler();
    this._q0 = new THREE.Quaternion();
    this.hist = [];      // recent samples {t, q}, oldest first
    this.past = [];      // the last 300 ms, for at()
    this.movedAt = -1e9; // when the head last turned
    this.rate = 0;       // how fast the head turns (rad/s, over ~100 ms)
    this.moving = false;
    this.view = new THREE.Quaternion();   // where to look for the frame being drawn: see predict()
    this.gyro = {w: new THREE.Vector3(), t: -1e9};   // newest gyroscope reading (rad/s, in the screen's own axes)
    this._w = new THREE.Vector3();
    this._d = new THREE.Quaternion();
    this.n = 0;          // motion-sensor readings so far
    this.onLate = null;  // the first reading came after we'd said there's no motion sensor
  }

  /* Call after every new orientation (t: the sample's time, performance.now() clock). */
  sample(t) {
    const h = this.hist;
    const s = h.length >= 16 ? h.shift() : {t: 0, q: new THREE.Quaternion()};   // reuse old entries
    s.t = t; s.q.copy(this.q); h.push(s);
    const p = this.past, old = p.length > 2 && t - p[1].t > PAST ? p.shift() : {t: 0, q: new THREE.Quaternion()};
    old.t = t; old.q.copy(this.q); p.push(old);
    while (h.length > 2 && t - h[1].t >= WIN) h.shift();
    const o = h[0], span = (t - o.t) / 1000;
    if (span <= 0) return;
    this.rate = o.q.angleTo(this.q) / span;
    this.moving = this.moving ? this.rate > STOP : this.rate > START;
    if (this.moving) this.movedAt = t;
  }

  /* Where the head was looking at time t (up to 300 ms ago), between the two readings around it. */
  at(t) {
    const p = this.past, v = this.view;
    let i = p.length - 1;
    if (i < 0 || t >= p[i].t) return v.copy(this.q);
    while (i > 0 && p[i - 1].t > t) i--;
    if (i === 0) return v.copy(p[0].q);
    const a = p[i - 1], b = p[i];
    return v.slerpQuaternions(a.q, b.q, (t - a.t) / Math.max(0.001, b.t - a.t));
  }

  /* How fast the head turns right now, around the screen's own axes (rad/s): the gyroscope says so itself; without it,
     from the readings of the last ~35 ms. */
  turn(out) {
    const h = this.hist, b = h[h.length - 1];
    if (Math.abs(b.t - this.gyro.t) < 50) return out.copy(this.gyro.w);
    let i = h.length - 1;
    while (i > 0 && b.t - h[i].t < 30) i--;
    const a = h[i], span = (b.t - a.t) / 1000;
    if (span <= 0) return out.set(0, 0, 0);
    const d = this._d.copy(a.q).invert().multiply(b.q), s = d.w < 0 ? -1 : 1, l = Math.hypot(d.x, d.y, d.z);
    const ang = 2 * Math.atan2(l, d.w * s);
    return l < 1e-9 ? out.set(0, 0, 0) : out.set(d.x, d.y, d.z).multiplyScalar(s * ang / l / span);
  }

  /* The view for a frame that will be seen at `seen` (performance.now() clock). The newest reading as it is, unless
     you're turning. */
  predict(seen) {
    const v = this.view.copy(this.q), h = this.hist;
    if (!this.moving || this.src === 'desktop' || h.length < 2) return v;
    const age = seen - h[h.length - 1].t;
    if (age <= 0 || age > 250) return v;   // (over 250: the sensor has gone quiet)
    const w = this.turn(this._w), rate = w.length();
    const k = Math.min(1, Math.max(0, (rate - START) / (FULL - START))), ang = rate * k * Math.min(age, AHEAD) / 1000;
    return ang < 1e-6 ? v : v.multiply(this._d.setFromAxisAngle(w.multiplyScalar(1 / rate), ang)).normalize();
  }

  startGyro() {
    try {
      const g = new Gyroscope({frequency: HZ, referenceFrame: 'screen'});
      g.addEventListener('reading', () => { this.gyro.w.set(g.x, g.y, g.z); this.gyro.t = g.timestamp ?? performance.now(); });
      g.addEventListener('error', () => { this.gyro.t = -1e9; });   // turn() then goes by the orientation readings
      g.start();
    } catch {}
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
        const s = new RelativeOrientationSensor({frequency: HZ, referenceFrame: 'screen'});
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
        this.startGyro();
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
      const to = setTimeout(res, 1200);   // (still listening after that: some phones take longer)
      addEventListener('deviceorientation', e => {
        if (e.alpha == null) return;
        const d = Math.PI / 180;
        const o = ((screen.orientation && screen.orientation.angle) || window.orientation || 0) * d;
        this._e.set(e.beta * d, e.alpha * d, -e.gamma * d, 'YXZ');
        this.q.setFromEuler(this._e).multiply(Q1).multiply(this._q0.setFromAxisAngle(ZEE, -o));
        this.n++;
        this.sample(e.timeStamp || performance.now());
        if (this.src !== 'orientation') {
          const late = this.src === 'desktop';   // it had been given up on: the arrow keys and right-drag are off again
          this.src = 'orientation'; clearTimeout(to); res();
          if (late) this.onLate?.();
        }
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
      if (!drag || this.src !== 'desktop') return;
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
