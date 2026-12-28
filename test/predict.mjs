/* TRK-03: the view is moved on to when a frame is seen. Two parts: head tracking on its own with made-up readings and
   clock (a 60 Hz sensor, a 120 Hz screen), compared with where the head really is; and the whole app with stand-ins for
   the phone's sensors.  node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/predict.mjs */
import {ok, until, boot} from './check.mjs';
export default async ({ev, sleep, send}) => {
  // Stand-ins: the head swings 40° each way, read 60 times a second, whatever rate is asked for.
  await send('Page.addScriptToEvaluateOnNewDocument', {source: `(() => {
    window.__asked = {};
    const yaw = t => 0.7 * Math.sin(t / 1000), rate = t => 0.7 * Math.cos(t / 1000);
    window.__truth = yaw;
    const make = (name, read) => class extends EventTarget {
      constructor(o) { super(); __asked[name] = o; }
      start() { this.iv = setInterval(() => { const t = performance.now() - 4; this.timestamp = t; read(this, t); this.dispatchEvent(new Event('reading')); }, 1000 / 60); }
      stop() { clearInterval(this.iv); } };
    // the app turns the sensor's world (z up) into its own (y up): a turn about its z axis, of a phone held upright
    window.RelativeOrientationSensor = make('orientation', (s, t) => { const a = Math.SQRT1_2, c = Math.cos(yaw(t) / 2), d = Math.sin(yaw(t) / 2); s.quaternion = [a * c, a * d, a * d, a * c]; });
    window.Gyroscope = make('gyro', (s, t) => { s.x = 0; s.y = rate(t); s.z = 0; });
    const q = navigator.permissions.query.bind(navigator.permissions);
    navigator.permissions.query = d => /gyro|accel/.test(d.name) ? Promise.resolve({state: 'granted'}) : q(d); })()`});
  await boot(ev, {vr: true});

  const sim = o => ev(`(async o => {
    const {Head} = await import('./js/head.js'), T = await import('three'), Y = new T.Vector3(0, 1, 0), X = new T.Vector3(1, 0, 0), D = 180 / Math.PI;
    const tilt = new T.Quaternion().setFromAxisAngle(X, 0.3);   // looking a little up, so the turn isn't about the screen's own axis
    const motion = {steady: t => t * 1.05, swing: t => 0.6 * Math.sin(t * 5), stop: t => Math.min(t, 1) * 1.75, still: t => 0}[o.motion];
    const at = t => new T.Quaternion().setFromAxisAngle(Y, motion(t / 1000)).multiply(tilt);
    let seed = 7; const rnd = () => (seed = seed * 16807 % 2147483647) / 2147483647 - 0.5;
    const h = new Head(); h.src = 'sensor';
    const err = [], raw = [], step = [], rawStep = []; let next = 0, pv = null, pr = null;
    for (let f = 0; f < 240; f++) {                                       // 2 s at 120 Hz
      const now = f * 1000 / 120;
      for (; next + 3 <= now; next += 1000 / 60) {                        // a reading arrives 3 ms after it was taken
        h.q.copy(at(next)).multiply(new T.Quaternion().setFromAxisAngle(Y, rnd() * (o.noise || 0) / D)).normalize();
        if (o.gyro) { const e = 0.5, d = at(next - e).invert().multiply(at(next + e)); h.gyro.w.set(d.x, d.y, d.z).multiplyScalar(2 / (2 * e / 1000)); h.gyro.t = next; }
        h.sample(next);
      }
      const seen = now + 1000 / 120, v = h.predict(seen).clone(), r = h.q.clone(), truth = at(seen);
      if (f > 30) { err.push(v.angleTo(truth) * D); raw.push(r.angleTo(truth) * D); step.push(v.angleTo(pv) * D); rawStep.push(r.angleTo(pr) * D); }
      pv = v; pr = r;
    }
    const mean = a => a.reduce((x, y) => x + y, 0) / a.length, sd = a => { const m = mean(a); return Math.sqrt(mean(a.map(x => (x - m) ** 2))); };
    return {err: mean(err), max: Math.max(...err), raw: mean(raw), judder: sd(step), rawJudder: sd(rawStep), end: err.at(-1), moved: Math.max(...step)};
  })(${JSON.stringify(o)})`);
  for (const gyro of [true, false]) {
    const g = gyro ? 'with the gyroscope' : 'orientation only';
    let r = await sim({motion: 'steady', gyro});
    ok(`TRK-03 steady 60°/s turn, ${g}: ${r.err.toFixed(3)}° from where the head is (${r.raw.toFixed(3)}° without prediction)`, r.err < 0.1 && r.raw > 0.7);
    ok(`TRK-03 ...and even steps: uneven by ${r.judder.toFixed(3)}° a frame (${r.rawJudder.toFixed(3)}° without: a 60 Hz sensor moves the view only every other frame)`, r.judder < 0.05 && r.rawJudder > 0.3);
    r = await sim({motion: 'swing', gyro});
    ok(`TRK-03 fast swings, ${g}: ${r.err.toFixed(3)}° off (${r.raw.toFixed(3)}° without)`, r.err < r.raw * (gyro ? 0.25 : 0.5));
    r = await sim({motion: 'stop', gyro});
    ok(`TRK-03 100°/s and a dead stop, ${g}: overshoots by ${r.max.toFixed(2)}° at most, then exactly right (${r.end.toFixed(3)}°)`, r.max < 100 * 0.025 + 0.1 && r.end < 0.001);
  }
  const s = await sim({motion: 'still', gyro: false, noise: 0.06});
  ok(`TRK-03 held still with ±0.03° of sensor noise: no prediction on top (steps ${s.moved.toFixed(3)}° at most)`, s.moved <= 0.0601);

  /* The whole app, on the stand-in sensors */
  ok('TRK-03 in the app: 120 Hz asked for, orientation and gyroscope both read', await until(ev, `__vb.head.src === 'sensor' && __asked.orientation.frequency === 120 && __asked.gyro.frequency === 120 && __asked.gyro.referenceFrame === 'screen' && performance.now() - __vb.head.gyro.t < 100`, 5000));
  const live = await ev(`new Promise(res => { const n0 = __vb.head.n, t0 = performance.now(), p = [], r = []; const yawOf = q => 2 * Math.atan2(q.y, q.w);
    const f = now => { const T = now + 12; p.push(Math.abs(yawOf(__vb.camera.quaternion) - __truth(T))); r.push(Math.abs(yawOf(__vb.head.q) - __truth(T)));
      if (now - t0 < 4000) requestAnimationFrame(f); else res({hz: (__vb.head.n - n0) / (performance.now() - t0) * 1000, p: p.reduce((a, b) => a + b) / p.length * 180 / Math.PI, r: r.reduce((a, b) => a + b) / r.length * 180 / Math.PI}); };
    requestAnimationFrame(f); })`);
  ok(`TRK-03 in the app: the view is ${live.p.toFixed(2)}° from the head 12 ms after the frame starts (newest reading: ${live.r.toFixed(2)}°), at ${live.hz.toFixed(0)} readings/s`, live.p < live.r && live.hz > 20);
};
