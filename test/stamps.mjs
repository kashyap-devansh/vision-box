/* HND-03: hand results carry the time the camera took the picture, not the time the page got round to it.
   node test/cdp.mjs "http://127.0.0.1:8000/?test" 915 412 test/stamps.mjs     (needs the hand model: no &nohands) */
import {ok, until, boot} from './check.mjs';
export default async ({ev, sleep}) => {
  await boot(ev, {vr: true});
  ok('HND-03 hands are being read', await until(ev, `__vb.hands.ready && __vb.hands.lastT`, 40000));

  /* The times themselves: a camera giving a picture every 33.3 ms, the page called 5 to 45 ms later, unevenly */
  const r = await ev(`(() => { const {Hands} = __vb.hands.constructor.name === 'Hands' ? {Hands: __vb.hands.constructor} : {}; const h = new Hands(null, () => {}), a = [], b = [], up = [];
    let seed = 3; const rnd = () => (seed = seed * 16807 % 2147483647) / 2147483647;
    for (let i = 1; i < 200; i++) { const c = 1000 + i * 100 / 3, now = c + 5 + 40 * rnd(); a.push(h.stamp(now, {captureTime: c})); b.push(now); }
    const off = x => Math.max(...x.slice(1).map((t, i) => Math.abs(t - x[i] - 100 / 3)));
    const g = new Hands(null, () => {});   // nothing, nonsense, repeated and older times
    for (const [n, m] of [[1000, undefined], [1033, {}], [1066, {captureTime: 1040}], [1070, {captureTime: 1040}], [1100, {captureTime: 5}], [1133, {captureTime: 9e9}], [1166, {captureTime: 1090}], [1200, {captureTime: 1180}]]) up.push(g.stamp(n, m));
    return {taken: off(a), called: off(b), up}; })()`);
  ok(`HND-03 gaps match the camera's 33.3 ms to within ${r.taken.toFixed(3)} ms (timed by the callback: ${r.called.toFixed(1)} ms off)`, r.taken < 0.01 && r.called > 10);
  ok(`HND-03 missing, wrong and repeated times: always later than the one before, never in the future (${r.up.map(t => +t.toFixed(1)).join(', ')})`, r.up.every((t, i) => !i || t > r.up[i - 1]) && r.up[0] === 1000 && r.up[2] === 1040 && r.up[5] === 1133 && r.up[7] === 1180);

  /* The running app: every result's time is the capture time of a real camera frame */
  const l = await ev(`new Promise(res => { const v = document.querySelector('#cam'), caps = [], ts = [], or = __vb.hands.onResult; let none = 0;
    const f = (now, m) => { m.captureTime ? caps.push(m.captureTime) : none++; v.requestVideoFrameCallback(f); }; v.requestVideoFrameCallback(f);
    __vb.hands.onResult = (list, t) => { ts.push(t); or(list, t); };
    setTimeout(() => { __vb.hands.onResult = or; const mine = ts.slice(3); res({none, frames: caps.length, n: mine.length, off: mine.map(t => Math.min(...caps.map(c => Math.abs(c - t)))), lat: __vb.hands.lat}); }, 8000); })`);
  if (l.frames) ok(`HND-03 in the app: ${l.n} results, each stamped with its camera frame's own time (${Math.max(...l.off).toFixed(2)} ms off at most, ${l.frames} frames; ${l.lat.toFixed(0)} ms from picture to result)`, l.n > 5 && Math.max(...l.off) < 0.2);
  else ok(`HND-03 in the app: this browser gives no capture time, results still come (${l.n})`, l.n > 5);
};
