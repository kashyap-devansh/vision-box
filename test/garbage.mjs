/* PERF-06: how much memory the app's own code uses up per frame (all of it has to be cleaned up again, and that is a
   pause): turning the head, four windows, one of them over a web page, and an air drawing of 600 points.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/garbage.mjs */
import {ok, boot} from './check.mjs';
export default async ({ev, sleep, send}) => {
  await boot(ev, {vr: true});
  await ev(`__vb.apps.openApp('clock'); __vb.apps.openApp('weather'); __vb.apps.openApp('maps'); 1`);
  await ev(`(() => { const V = __vb.camera.position.constructor, w = __vb.wm, m = w.get('maps'), c = w.get('clock'); for (const k of ['y', 'p']) c[k].t = c[k].v = m[k].v; c.fy = m.y.v; c.fp = m.p.v; c.d.t = c.d.v = m.d.v * 0.6; c.dirty = true; w.zDirty = true;
    __vb.strokes.push({c: '#0ff', pts: Array.from({length: 600}, (_, i) => new V(Math.sin(i / 40) * 0.4, Math.cos(i / 25) * 0.3, -1.2))}); return 1; })()`);
  await sleep(3000);
  await send('HeapProfiler.enable');
  await send('HeapProfiler.startSampling', {samplingInterval: 256, includeObjectsCollectedByMajorGC: true, includeObjectsCollectedByMinorGC: true});
  const n = await ev(`new Promise(res => { const h = __vb.head, y0 = h.yaw, t0 = performance.now(); let n = 0;
    const f = () => { n++; h.yaw = y0 + Math.sin((performance.now() - t0) / 900) * 0.3; performance.now() - t0 < 8000 ? requestAnimationFrame(f) : res(n); }; f(); })`);
  const {profile} = await send('HeapProfiler.stopSampling'), by = {};
  const walk = x => { const c = x.callFrame, file = c.url.split('/').pop(); if (/\/js\/[\w-]+\.js$/.test(c.url)) { const k = `${c.functionName || '(inner)'} ${file}:${c.lineNumber + 1}`; by[k] = (by[k] || 0) + x.selfSize; } x.children.forEach(walk); }; walk(profile.head);
  const all = Object.values(by).reduce((a, b) => a + b, 0) / n;
  for (const [k, v] of Object.entries(by).sort((a, b) => b[1] - a[1]).slice(0, 8)) console.log(`  ${(v / n).toFixed(0).padStart(6)} bytes a frame  ${k}`);
  ok(`PERF-06 the app's own code uses up ${(all / 1024).toFixed(1)} KB a frame (${n} frames; before: 192, want under 60)`, n > 15 && all < 60 * 1024);
  // and the drawing is still there, the same in both eyes
  const [l, r] = await ev(`(() => { const c = [...document.querySelectorAll('canvas')].find(c => c.width > 800 && c.getContext('2d')), x = c.getContext('2d'), n = (a, b) => { const d = x.getImageData(a, 0, b - a, c.height).data; let k = 0; for (let i = 3; i < d.length; i += 4) if (d[i] > 100) k++; return k; }; return [n(0, c.width >> 1), n(c.width >> 1, c.width)]; })()`);
  ok(`PERF-06 the drawing is in both eyes (${l} and ${r} px)`, l > 1000 && Math.abs(l - r) < l * 0.1);
};
