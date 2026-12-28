/* TRK-02: with "windows keep up with the camera picture", they're drawn for where the head was when that picture was
   taken, so a window stays on the same thing in the picture while you turn.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/camlock.mjs */
import {ok, until, boot, fakeSensors} from './check.mjs';
export default async ({ev, sleep, send}) => {
  await fakeSensors(send); await boot(ev, {vr: true});
  const r = await ev(`import('./js/head.js').then(async ({Head}) => { const T = await import('three'), h = new Head(), Y = new T.Vector3(0, 1, 0); h.src = 'sensor'; let worst = 0;
    for (let i = 0; i < 120; i++) { const t = i * 16.7; h.q.setFromAxisAngle(Y, t / 1000); h.sample(t); if (i > 30) for (const back of [0, 40, 95, 180, 270]) worst = Math.max(worst, Math.abs(2 * Math.asin(h.at(t - back).y) - (t - back) / 1000)); }
    return {worst: worst * 180 / Math.PI, n: h.past.length}; })`);
  ok(`TRK-02 where the head was up to 270 ms ago: ${r.worst.toFixed(3)}° off at most (${r.n} readings kept)`, r.worst < 0.05 && r.n < 24);
  ok('TRK-02 sensors and camera times are there', await until(ev, `__vb.head.src === 'sensor' && __vb.cam.t > 0`, 6000));
  // how far windows are from the thing they were on, in the picture that is on screen
  const off = () => ev(`new Promise(res => { const a = []; const yawOf = q => 2 * Math.atan2(q.y, q.w), t0 = performance.now();
    const f = () => { a.push(Math.abs(yawOf(__vb.camera.quaternion) - __truth(__vb.cam.t)) * 180 / Math.PI); if (performance.now() - t0 < 4000) requestAnimationFrame(f); else res({mean: a.reduce((x, y) => x + y) / a.length, max: Math.max(...a)}); }; requestAnimationFrame(f); })`);
  const head = await off(); await ev(`__vb.S.camLock = true; 1`); await sleep(300); const cam = await off();
  ok(`TRK-02 turning up to 40°/s, windows against the picture: ${cam.mean.toFixed(2)}° off (${head.mean.toFixed(2)}° when they follow the head)`, cam.mean < 0.25 && cam.mean < head.mean / 2);
  const s = await ev(`[...document.querySelectorAll('.x')].length + (__vb.tele.info().cam)`);
  ok(`TRK-02 the picture's age is measured (${s.toFixed(1)} ms)`, s >= 0 && s < 1000);
};
