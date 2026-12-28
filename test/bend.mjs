/* OPT-01, the trial lens correction. The camera shows a grid of dots; where they land on the screen is measured, then put
   through the lens (written out here again, on its own): the grid has to come out straight, and hands, windows and
   pointing on the same spots. node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands&lens=0.34,0.55,0" 915 412 test/bend.mjs */
import {ok, until, boot, fakeHand} from './check.mjs';
export default async ({ev, sleep, send, shot}) => {
  await send('Page.addScriptToEvaluateOnNewDocument', {source: `(() => { const c = document.createElement('canvas'), x = c.getContext('2d'); c.width = 1280; c.height = 720;
    setInterval(() => { x.fillStyle = '#000'; x.fillRect(0, 0, 1280, 720); x.fillStyle = '#fff'; for (let i = 1; i < 12; i++) for (let j = 1; j < 8; j++) { x.beginPath(); x.arc(i * 1280 / 12, j * 720 / 8, 9, 0, 7); x.fill(); } }, 40);
    MediaDevices.prototype.getUserMedia = async () => c.captureStream(30); })()`});
  await boot(ev, {vr: true}); await fakeHand(ev);
  ok('OPT-01 the bent picture is shown', await until(ev, `__vb.lens?.on && !__vb.lens.cv.hidden && __vb.lens.video.videoWidth === 1280`, 8000)); await sleep(1200);
  if (process.env.OUT) await shot(process.env.OUT + 'bend.png');
  /* Each dot: g = its place in the straight picture (px from the middle), p = where it's drawn (centre of its white) */
  const d = await ev(`(() => { const L = __vb.lens, c = document.createElement('canvas'), W = c.width = L.cv.width, H = c.height = L.cv.height, k = W / __vb.eye().EW, x = c.getContext('2d'); L.draw(); x.drawImage(L.cv, 0, 0); const px = x.getImageData(0, 0, W, H).data, out = [];
    for (let i = 1; i < 12; i++) for (let j = 1; j < 8; j++) { const g = __vb.onEye({x: i / 12, y: j / 8}), e = {i, j, gx: 0, gy: 0}; const cx = g.x * k, cy = g.y * k; if (cx < 12 || cy < 12 || cx > W - 12 || cy > H - 12) continue;
      let s = 0, sx = 0, sy = 0; for (let v = Math.round(cy) - 9; v <= cy + 9; v++) for (let u = Math.round(cx) - 9; u <= cx + 9; u++) { const b = px[(v * W + u) * 4]; s += b; sx += b * (u + 0.5); sy += b * (v + 0.5); }
      out.push({i, j, x: s ? sx / s / k : NaN, y: s ? sy / s / k : NaN, hx: g.x, hy: g.y}); }
    const {EW, EH} = __vb.eye(); return {out, EW, EH, f: __vb.focal()}; })()`);
  const lens = (x, y) => { const X = (x - d.EW / 2) / d.f, Y = (y - d.EH / 2) / d.f, r = X * X + Y * Y, k = 1 + 0.34 * r + 0.55 * r * r; return [X * k * d.f, Y * k * d.f]; };
  /* How far from straight: each row and column of dots against the line through them */
  const crooked = f => { let worst = 0; for (const [a, b] of [['j', 0], ['i', 1]]) for (let n = 1; n < 12; n++) { const l = d.out.filter(o => o[a] === n).map(f); if (l.length < 3) continue; const m = [0, 1].map(q => l.reduce((s, p) => s + p[q], 0) / l.length); for (const p of l) worst = Math.max(worst, Math.abs(p[1 - b] - m[1 - b])); } return worst; };
  const after = crooked(o => lens(o.x, o.y)), without = crooked(o => { const q = lens(o.x, o.y); return lens(q[0] + d.EW / 2, q[1] + d.EH / 2); });
  ok(`OPT-01 the grid through the lens: at most ${after.toFixed(2)} px from straight (${d.out.length} dots; without: ${without.toFixed(1)})`, d.out.length > 20 && after < 1 && without > 3);
  const hand = Math.max(...d.out.map(o => Math.hypot(o.x - o.hx, o.y - o.hy))); ok(`OPT-01 hands go where the picture has them (${hand.toFixed(2)} px off at most)`, hand < 1);
  // a window put where a dot near the edge is, in the room; and pointing at the dot
  const far = d.out.reduce((a, o) => Math.hypot(o.x - d.EW / 2, o.y - d.EH / 2) > Math.hypot(a.x - d.EW / 2, a.y - d.EH / 2) ? o : a);
  const [gx, gy] = lens(far.x, far.y);
  const w = await ev(`(async () => { const v = new __vb.camera.position.constructor(${gx} / ${d.f}, ${-gy} / ${d.f}, -1).normalize().applyQuaternion(__vb.camera.quaternion);
    const w = __vb.apps.openApp('clock') || __vb.wm.get('clock'); await new Promise(r => setTimeout(r, 600)); w.fy = w.y.t = w.y.v = Math.atan2(-v.x, -v.z); w.fp = w.p.t = w.p.v = Math.asin(v.y); w.dirty = true; await new Promise(r => setTimeout(r, 900));
    const a = w.obj.userData.aff; return {x: a.sx, y: a.sy, r: w.el.getBoundingClientRect().toJSON(), e: __vb.eye(), yaw: w.y.v, pitch: w.p.v, ray: __vb.ray(${far.x}, ${far.y})}; })()`);
  ok(`OPT-01 a window at the edge is on its spot (${Math.hypot(w.x - far.x, w.y - far.y).toFixed(2)} px off)`, Math.hypot(w.x - far.x, w.y - far.y) < 1.5);
  ok('OPT-01 pointing there finds the same place in the room', Math.hypot(w.ray.yaw - w.yaw, w.ray.pitch - w.pitch) < 0.005);
  // the graphics part of the browser is taken away: the plain picture, everything straight again
  await ev(`__vb.lens.gl.getExtension('WEBGL_lose_context').loseContext(); 1`); await sleep(500);
  ok('OPT-01 WebGL lost: the plain picture again', await ev(`__vb.lens.cv.hidden && !__vb.lens.on && Math.abs(__vb.onEye({x: 0.5, y: 0.5}).x - __vb.eye().EW / 2) < 0.01`));
};
