/* HND-02: the fingertip cursor keeps up with the finger. The filter on its own, with made-up camera results (30 a
   second) and a 120 Hz screen, next to the two layers of smoothing it replaced; then a jump in the whole app.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/cursor.mjs */
import {ok, boot, fakeHand} from './check.mjs';
import {at} from './hand.mjs';
export default async ({ev, sleep}) => {
  await boot(ev, {vr: true}); await fakeHand(ev);
  const sim = (path, noise = 0) => ev(`(async () => {
    const {TipFilter} = await import('./js/util.js'), path = ${path}, noise = ${noise};
    let seed = 11; const rnd = () => ((seed = seed * 16807 % 2147483647) / 2147483647 - 0.5) * 2 * noise;
    // what it was before: a blend per camera result, then a glide per drawn frame
    const old = {on: false, ex: 0, ey: 0, gx: 0, gy: 0,
      push(x, y) { if (!this.on) { this.on = true; this.ex = this.gx = x; this.ey = this.gy = y; return; } const k = Math.min(1, 0.22 + Math.hypot(x - this.ex, y - this.ey) / 26); this.ex += (x - this.ex) * k; this.ey += (y - this.ey) * k; },
      at(dt) { const k = 1 - Math.exp(-dt * (24 + Math.min(40, Math.hypot(this.ex - this.gx, this.ey - this.gy) * 0.25))); this.gx += (this.ex - this.gx) * k; this.gy += (this.ey - this.gy) * k; return {x: this.gx, y: this.gy}; }};
    const f = new TipFilter(), out = []; let n = 0;
    for (let i = 0; i < 240; i++) {   // 2 s
      const now = i * 1000 / 120;
      while (n * 1000 / 30 <= now + 1e-6) { const t = n * 1000 / 30, p = path(t); const x = p + rnd(), y = 200 + rnd(); f.push(x, y, t, t); old.push(x, y); n++; }   // (results at once: the camera's own delay left out)
      const a = f.at(now), b = old.at(1 / 120); out.push({t: now, want: path(now), a: a.x, b: b.x, ay: a.y, by: b.y});
    }
    return out; })()`);
  const rise = (o, k) => o.find(p => p.t >= 1000 - 1e-6 && p[k] >= 190)?.t - 1000;

  let o = await sim(`t => t < 1000 - 1e-6 ? 100 : 200`);
  const over = Math.max(...o.map(p => p.a)) - 200;
  ok(`HND-02 a 100 px jump: 90 % of the way after ${rise(o, 'a').toFixed(0)} ms (before: ${rise(o, 'b').toFixed(0)} ms; want under 60), ${over.toFixed(1)} px past it at most`, rise(o, 'a') < 60 && over < 5);

  const lag = (o, k) => { const q = o.filter(p => p.t > 700 && p.t < 1700); return q.reduce((s, p) => s + p.want - p[k], 0) / q.length; };
  o = await sim(`t => 100 + t * 0.4`);
  ok(`HND-02 finger moving at 400 px/s: ${lag(o, 'a').toFixed(1)} px behind (before: ${lag(o, 'b').toFixed(1)}), never ahead`, Math.abs(lag(o, 'a')) < lag(o, 'b') / 3 && Math.max(...o.map(p => p.a - p.want)) < 2);
  const steps = k => { const q = o.filter(p => p.t > 700).map(p => p[k]), d = q.slice(1).map((x, i) => x - q[i]); return [Math.min(...d), Math.max(...d)]; };
  const s = steps('a');
  ok(`HND-02 ...moving on every drawn frame, evenly (${s[0].toFixed(1)} to ${s[1].toFixed(1)} px a frame; even would be 3.3)`, s[0] > 2 && s[1] < 5);

  o = await sim(`t => 100 + Math.min(t, 1000) * 0.6`);
  const past = Math.max(...o.map(p => p.a)) - 700, end = o.at(-1).a - 700;
  ok(`HND-02 a stop from 600 px/s: ${past.toFixed(1)} px past it for a moment (one camera frame of travel is 20), then on it (${end.toFixed(2)})`, past < 21 && Math.abs(end) < 0.5);

  o = await sim(`t => 300`, 2);
  const rms = k => { const q = o.filter(p => p.t > 300); return Math.sqrt(q.reduce((s, p) => s + (p[k] - 300) ** 2, 0) / q.length); };
  ok(`HND-02 finger resting, tracking off by up to 2 px: cursor wobbles ${rms('a').toFixed(2)} px (before: ${rms('b').toFixed(2)})`, rms('a') < 0.75);

  const room = await ev(`import('./js/util.js').then(({TipFilter}) => { const f = new TipFilter(); for (let i = 0; i < 30; i++) f.push(i * 14, 0, i * 33.3, i * 33.3); const t = 29 * 33.3; return [f.at(t + 30, 0).x - f.x, f.at(t + 30, 15).x - f.x, f.at(t + 30).x - f.x, f.at(t + 500).x - f.x]; })`);
  ok(`HND-02 never past the finger in the picture, never more than 33 ms ahead (${room.map(x => x.toFixed(1)).join(', ')} px)`, room[0] === 0 && room[1] > 5 && room[1] < 6.5 && room[2] < 13 && room[3] < 14.2);

  // The whole app: on the fingertip, before and after a jump
  const go = async (x, y) => { for (let i = 0; i < 12; i++) { await ev(at(x, y)); await sleep(33); } await sleep(60); return ev(`Math.hypot(__vb.eye().eyeX + __vb.ptr.x - ${x}, __vb.ptr.y - ${y})`); };
  const a = await go(120, 200), b = await go(320, 240);
  ok(`HND-02 in the app: the cursor sits on the fingertip (${a.toFixed(1)} px off, after a jump ${b.toFixed(1)})`, a < 1.5 && b < 1.5);
};
