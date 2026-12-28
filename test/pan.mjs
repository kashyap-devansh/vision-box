/* Turning your head (30°/s, both ways, windows open) never blocks the page: no long tasks (over 50 ms), and the
   page's own work (scripts, style, layout, paint) fits in a 60 Hz frame with room to spare. The gaps between frames
   are printed but not checked: headless Chromium puts the picture together in software, so they say how fast the
   computer is, not how the app does.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/pan.mjs */
import {ok, boot} from './check.mjs';
export default async ({ev, sleep, send}) => {
  await boot(ev, {vr: true});
  await ev(`__vb.apps.openApp('clock'); __vb.apps.openApp('weather'); 1`);
  await sleep(4000);   // opened, loaded and settled
  await send('Performance.enable', {timeDomain: 'threadTicks'}).catch(() => send('Performance.enable'));
  const met = async () => Object.fromEntries((await send('Performance.getMetrics')).metrics.map(m => [m.name, m.value]));
  const a = await met();
  const r = await ev(`new Promise(res => {
    const h = __vb.head, long = [], gaps = [], y0 = h.yaw;
    const po = new PerformanceObserver(l => long.push(...l.getEntries().map(e => Math.round(e.duration)))); po.observe({entryTypes: ['longtask']});
    let t0 = 0, last = 0;
    const step = now => {
      if (!t0) t0 = now; else gaps.push(now - last);
      last = now;
      const t = (now - t0) / 1000;
      h.yaw = y0 + (t < 2 ? t : t < 6 ? 4 - t : t - 8) * 30 * Math.PI / 180;   // 60° left, 120° right, back
      if (t < 8) requestAnimationFrame(step);
      else setTimeout(() => { po.disconnect(); gaps.sort((a, b) => a - b); res({long, n: gaps.length, moved: Math.abs(__vb.camera.quaternion.angleTo(h.q)), p50: gaps[gaps.length >> 1], p95: gaps[Math.floor(gaps.length * 0.95)], max: gaps.at(-1)}); }, 200);
    };
    requestAnimationFrame(step);
  })`);
  ok(`ARCH-05 no long tasks in an 8 s pan (${r.long.length ? r.long.join(', ') + ' ms' : 'none'})`, r.long.length === 0);
  const b = await met(), per = k => (b[k] - a[k]) * 1000 / r.n;
  ok(`ARCH-05 page work per frame ${per('TaskDuration').toFixed(1)} ms (scripts ${per('ScriptDuration').toFixed(1)}, style ${per('RecalcStyleDuration').toFixed(1)}, layout ${per('LayoutDuration').toFixed(1)}; want under 10)`, r.n >= 20 && per('TaskDuration') < 10);
  ok(`ARCH-05 the view followed the pan to its end (${(r.moved * 180 / Math.PI).toFixed(2)}° off)`, r.moved < 0.01);
  console.log(`  frame gaps: p50 ${r.p50.toFixed(1)}, p95 ${r.p95.toFixed(1)}, max ${r.max.toFixed(1)} ms over ${r.n} frames`);
};
