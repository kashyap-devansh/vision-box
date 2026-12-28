/* HND-01: pointing doesn't count as a pinch, pinching does; and the recorder that measures it on real hands, run with
   a made-up hand that does what it's told. Real hands: test/pinch-eval.mjs.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/pinch.mjs */
import {ok, until, boot, fakeHand} from './check.mjs';
import {install} from './hand.mjs';
export default async ({ev, sleep}) => {
  await boot(ev, {vr: true}); await fakeHand(ev); await ev(install);
  /* __hand(gap, apart, t): a pointing hand, 21 points in the picture and in metres. gap: thumb tip to index tip in
     metres, all of it in depth (they overlap in the picture) or, with apart, seen side-on. */
  await ev(`(() => { window.__hand = (gap, apart) => {
    const w = Array.from({length: 21}, (_, i) => ({x: (i % 4) * .01, y: -.02 * Math.floor(i / 4), z: 0}));
    w[0] = {x: 0, y: .09, z: 0}; w[9] = {x: 0, y: 0, z: 0}; w[8] = {x: 0, y: -.08, z: 0}; w[7] = {x: 0, y: -.055, z: 0}; w[5] = {x: 0, y: 0, z: 0};
    w[4] = apart ? {x: gap, y: -.08, z: 0} : {x: .002, y: -.08, z: gap};
    return {w, p: w.map(q => ({x: q.x * 900 + 400, y: q.y * 900 + 300}))}; };
    window.__run = async (steps, which, noise = 0) => { const m = await import('./js/pinch.js'), g = new m.PinchGate(m[which]), out = []; let t = 5000, s = 5; const r = () => ((s = s * 16807 % 2147483647) / 2147483647 - .5) * 2 * noise;
      for (const [gap, apart, n] of steps) for (let i = 0; i < n; i++) { t += 33.3; const h = __hand(gap + r(), apart), e = g.step(h.p, h.w, t); if (e) out.push([e, Math.round(t - 5000)]); }
      return out; }; return 1; })()`);
  const run = (steps, which, noise) => ev(`__run(${JSON.stringify(steps)}, ${JSON.stringify(which)}, ${noise || 0})`);
  const say = r => r.map(e => e.join('@')).join(', ') || 'nothing';
  const over = [[.06, false, 30]];
  const o = await run(over, 'OLD'), n = await run(over, 'RULE');
  ok(`HND-01 tips overlap in the picture but are 6 cm apart: ${say(n)} (before: ${say(o)})`, n.length === 0 && o.length > 0);
  let r = await run([[.07, true, 10], [.015, true, 10], [.07, true, 10]], 'RULE');
  ok(`HND-01 a real pinch: closes and opens once, two camera results after it happens (${say(r)})`, r.length === 2 && r[0][0] === 'down' && r[0][1] <= 12 * 33.4 && r[1][0] === 'up' && r[1][1] <= 22 * 33.4);
  r = await run([[.07, false, 10], [.015, false, 10], [.07, false, 10]], 'RULE');
  ok(`HND-01 a pinch pointing away from you, overlapping all along: opens again too (${say(r)})`, r.length === 2);
  const bounce = [[.07, true, 5], [.015, true, 8], [.06, true, 2], [.02, true, 2], [.07, true, 10]];
  r = await run(bounce, 'RULE'); const ob = await run(bounce, 'OLD');
  ok(`HND-01 fingers bounce while opening: one pinch (${say(r)}; before: ${ob.filter(e => e[0] === 'down').length})`, r.filter(e => e[0] === 'down').length === 1 && ob.filter(e => e[0] === 'down').length === 2);
  r = await run([[.07, true, 5], [.015, true, 6], [.07, true, 6], [.015, true, 6], [.07, true, 6]], 'RULE');
  ok(`HND-01 a quick double pinch (0.2 s between) is still two (${say(r)})`, r.filter(e => e[0] === 'down').length === 2);
  r = await run([[.07, true, 5], [.038, true, 60]], 'RULE', .007);
  ok(`HND-01 thumb held near the finger (3.8 cm, ±0.7 of noise): nothing (${say(r)})`, r.length === 0);

  /* The recorder, five times as fast */
  await ev(`window.__saved = []; URL.createObjectURL = (o => b => { b.text().then(t => __saved.push(t)); return o(b); })(URL.createObjectURL.bind(URL)); HTMLAnchorElement.prototype.click = () => {}; 1`);
  // (a camera result every 16 ms whatever the drawing speed: on a busy computer, drawn frames are too few for pinches this fast)
  await ev(`window.__cue = 0; (function go() { const c = __vb.rec.cur?.cues.at(-1)?.kind; const h = __hand(c === 'pinch' ? .015 : .07, true);
    if (__vb.rec.on || !__cue++) setTimeout(go, 16);
    __vb.onHands([{lms: h.p.map(p => ({x: p.x / 1280, y: p.y / 720, z: 0})), world: h.w, handed: 'Right'}], performance.now()); })(); __vb.rec.start([1280, 720], 5); 1`);
  await sleep(4000);
  ok('HND-01 recording: the cue is on the screen and the hand clicks nothing (' + await ev(`document.querySelector('.toast').textContent`) + ')', await ev(`__vb.rec.on && document.querySelector('.toast').classList.contains('show') && !__vb.hand.vis`));
  ok('HND-01 recording: finishes and saves a file', await until(ev, `__saved.length === 1`, 50000));
  const s = await ev(`import('./js/pinch.js').then(m => { const rec = JSON.parse(__saved[0]), s = m.score(rec), n = m.score({...rec, frames: rec.frames.map(f => ({...f, w: f.w && f.w.map((v, i) => i === 12 ? .07 : v)}))}); return {s, r: m.rates(s), n, kb: Math.round(__saved[0].length / 1024), frames: rec.frames.length}; })`);
  ok(`HND-01 scoring a hand that did as told: ${s.s.hit} of ${s.s.cues} pinches, ${s.s.wrong} by mistake (${s.frames} camera results, ${s.kb} KB)`, s.s.cues === 40 && s.r.precision >= .97 && s.r.recall >= .95);
  ok(`HND-01 ...and one that never pinched: ${s.n.hit} of ${s.n.cues}`, s.n.cues === 40 && s.n.hit === 0);
  await ev(`__vb.rec.start([1280, 720]); 1`); await sleep(300); await ev(`__vb.acts.exit(); 1`);
  ok('HND-01 Exit stops a recording', await ev(`!__vb.rec.on && __saved.length === 1 && !document.querySelector('#saveRec').hidden`));
};
