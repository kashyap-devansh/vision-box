/* PERF-03: a window is re-drawn (its zoom changed) only once a glide has ended, not at every step of it, and not at
   all when you turn your head; meanwhile it still has the right size on screen.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/redraw.mjs */
import {ok, boot} from './check.mjs';
export default async ({ev, sleep}) => {
  await boot(ev, {vr: true});
  await ev(`__vb.apps.openApp('clock'); 1`); await sleep(2500);
  await ev(`window.__run = (ms, start, each) => new Promise(res => {
    const w = __vb.wm.get('yt'), el = w.el, u = w.obj.userData, t0 = performance.now(), z = []; let last = el.style.zoom, sizes = 0, off = 0;
    const want = () => __vb.focal() / w.obj.position.length() * w.obj.scale.x * u.W;      // true width on screen, seen straight on
    start?.(w);
    let p = want();
    const f = () => {
      const t = performance.now() - t0; each?.(t / 1000, w);
      if (el.style.zoom !== last) { last = el.style.zoom; z.push(Math.round(t)); }
      const a = u.aff, wd = want(); if (Math.abs(wd - p) > 0.01) { p = wd; sizes = Math.round(t); }
      if (!each) off = Math.max(off, Math.abs(Math.hypot(a.a, a.b) * u.W / wd - 1));
      if (t < ms) requestAnimationFrame(f);
      else res({z, end: sizes, off, sharp: +el.style.zoom * u.W / wd - 1});
    };
    requestAnimationFrame(f); })`);
  const show = r => `${r.z.length} re-draws${r.z.length ? ' at ' + r.z.join(', ') + ' ms' : ''}; size settled at ${r.end} ms`;
  for (const [n, d] of [['+', -1], ['−', 1]]) {
    const r = await ev(`__run(2500, w => __vb.wm.nudgeDist(w, ${d}))`);
    ok(`PERF-03 ${n}: one re-draw, as the glide ends (${show(r)})`, r.z.length === 1 && r.z[0] > r.end * 0.5);
    ok(`PERF-03 ${n}: right size all the way (off by ${(r.off * 100).toFixed(1)}% at most), drawn at its exact size after (${(r.sharp * 100).toFixed(1)}%)`, r.off < 0.03 && Math.abs(r.sharp) < 0.011);
  }
  const far = await ev(`__run(3500, w => { for (let i = 0; i < 4; i++) __vb.wm.nudgeDist(w, -1); })`);
  ok(`PERF-03 four steps closer at once: re-drawn only as it gets far from the drawn size (${show(far)})`, far.z.length >= 2 && far.z.length <= 5 && Math.abs(far.sharp) < 0.011);
  const turn = await ev(`(() => { const y0 = __vb.head.yaw; return __run(4000, null, t => { __vb.head.yaw = y0 + Math.sin(t * Math.PI / 2) * 0.6; }); })()`);
  ok(`PERF-03 turning your head 35° each way: nothing re-drawn (${show(turn)})`, turn.z.length === 0);
};
