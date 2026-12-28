/* TRK-05: looking (almost) straight up or down, left / right means nothing: the smallest wobble turns it all the way
   round. What follows you must not swing with it. node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/updown.mjs */
import {ok, boot} from './check.mjs';
export default async ({ev, sleep}) => {
  await boot(ev, {vr: true});
  /* The head goes from level to pitch p and back, over the top or not, with a wobble of a few tenths of a degree in the view itself. */
  const r = await ev(`import('three').then(async T => { const {WM} = await import('./js/wm.js'), cam = new T.PerspectiveCamera(), w = new WM(new T.Scene(), cam), D = Math.PI / 180, out = {};
    const e = new T.Euler(0, 0, 0, 'YXZ'), n = new T.Quaternion(), old = new T.Euler();
    for (const top of [60, 89.8, -89.8]) { let swing = 0, before = 0, seed = 3; const rnd = () => (seed = seed * 16807 % 2147483647) / 2147483647 - 0.5; w.yaw = 0;
      for (let i = 0; i <= 600; i++) { const p = top * Math.min(1, i / 200, (600 - i) / 200); e.set(p * D, 0.3, 0, 'YXZ'); cam.quaternion.setFromEuler(e).multiply(n.setFromEuler(new T.Euler(rnd() * D, rnd() * D, 0)));
        w.head(); old.setFromQuaternion(cam.quaternion, 'YXZ'); swing = Math.max(swing, Math.abs(Math.atan2(Math.sin(w.yaw - 0.3), Math.cos(w.yaw - 0.3))) / D); before = Math.max(before, Math.abs(Math.atan2(Math.sin(old.y - 0.3), Math.cos(old.y - 0.3))) / D); if (i === 0) swing = before = 0; }
      out[top] = {swing, before, end: Math.abs(w.yaw - 0.3) / D, pitch: w.pitch / D}; } return out; })`);
  for (const [p, x] of Object.entries(r)) ok(`TRK-05 looking ${p}° up and back: direction off by ${x.swing.toFixed(1)}° at most (before: ${x.before.toFixed(0)}°), right again after`, x.swing < 4 && x.end < 1.5 && Math.abs(x.pitch) < 2);
  // in the app: the dock and a window that follows you stay on their side while you look at the ceiling
  await ev(`__vb.wm.toggleFollow(__vb.wm.get('yt')); 1`); await sleep(500);
  const m = await ev(`(async () => { const h = __vb.head, y0 = h.yaw; let far = 0; for (let i = 0; i < 90; i++) { h.pitch = Math.min(1.4, i / 30); h.yaw = y0 + (h.pitch > 1.35 ? Math.sin(i) * 2 : 0); await new Promise(requestAnimationFrame); for (const id of ['yt', 'dock']) far = Math.max(far, Math.abs(__vb.wm.get(id).y.v - y0) * 57.3); } h.yaw = y0; h.pitch = 0; return far; })()`);
  ok(`TRK-05 in the app, looking at the ceiling: windows that follow you turn ${m.toFixed(1)}° at most`, m < 12);
};
