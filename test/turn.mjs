/* OPT-03: the turning check. The markers (and so the windows) stay on what the camera sees when its angle is set right,
   at any world size, and slide by a visible amount when it isn't.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/turn.mjs */
import {ok, boot, fakeHand} from './check.mjs';
import {at} from './hand.mjs';
export default async ({ev, sleep, shot}) => {
  await boot(ev, {vr: true}); await fakeHand(ev);
  const box = sel => ev(`(() => { const r = document.querySelector(${JSON.stringify(sel)}).getBoundingClientRect(); return {x: r.x + r.width / 2, y: r.y + r.height / 2}; })()`);
  await ev(`__vb.acts['cal.turn'](); 1`); await sleep(500);
  if (process.env.OUT) await shot(process.env.OUT + 'turn_0.png');
  const vis = () => ev(`[...document.querySelectorAll('.mark')].map(m => { const r = m.getBoundingClientRect(); return m.classList.contains('on') ? [r.x, r.y] : null; })`);
  const T = await ev(`Math.round(__vb.S.ipd * innerWidth)`);
  let m = await vis();
  ok(`OPT-03 two markers in each eye, at the same place in both (${m.map(p => p && p.map(Math.round).join(',')).join(' / ')})`, m.every(Boolean) && [0, 1].every(i => Math.abs(m[i + 2][0] - m[i][0] - T) < 0.6 && Math.abs(m[i + 2][1] - m[i][1]) < 0.6));

  /* A camera whose real angle is 74°: where it shows a thing 15° left, after the head has turned by \`a\` degrees, worked
     out from the picture alone. Compared with where the marker is drawn. */
  const slide = (fov, world, a) => ev(`(async () => {
    const S = __vb.S, y0 = window.__y0 ??= __vb.head.yaw, D = Math.PI / 180;
    S.fov = ${fov}; S.world = ${world}; __vb.ctx.apply('fov');
    __vb.head.yaw = y0; await new Promise(r => setTimeout(r, 700)); __vb.acts['cal.here']();
    __vb.head.yaw = y0 + ${a} * D; await new Promise(r => setTimeout(r, 700));
    const cam = document.querySelector('#cam').getBoundingClientRect(), r = document.querySelector('.mark').getBoundingClientRect();
    const thing = b => cam.x + cam.width / 2 - cam.width / 2 * Math.tan(b * D) / Math.tan(74 / 2 * D);
    // before turning the marker is put on the thing under it; the picture then moves by the thing's own path
    const f = __vb.focal(), before = cam.x + cam.width / 2 - f * Math.tan(15 * D), real = Math.atan((cam.x + cam.width / 2 - before) / (cam.width / 2) * Math.tan(74 / 2 * D)) / D;
    return r.x - thing(real - ${a}); })()`);
  const right = []; for (const [w, a] of [[0.6, 12], [0.6, -10], [0.45, 20], [0.8, 8]]) right.push(await slide(74, w, a));
  ok(`OPT-03 angle set right: the marker is still on it after turning, at any world size (${right.map(v => v.toFixed(1)).join(', ')} px off)`, right.every(v => Math.abs(v) < 1));
  const low = await slide(66, 0.6, 20), high = await slide(82, 0.6, 20);
  ok(`OPT-03 8° too small: it went too far (${low.toFixed(1)} px); 8° too big: not far enough (${high.toFixed(1)} px), as the message says`, low > 5 && high < -5);

  /* The buttons */
  await ev(`__vb.head.yaw = __y0; __vb.S.fov = 66; __vb.S.world = 0.6; __vb.ctx.apply('fov'); 1`); await sleep(500);
  const hold = async (sel, until) => { for (let i = 0; i < 90 && !await ev(until); i++) { const b = await box(sel); await ev(at(b.x, b.y)); await sleep(33); } const good = await ev(until); for (let i = 0; i < 8; i++) { await ev(at(120, 130)); await sleep(33); } return good; };
  ok('OPT-03 a finger on + raises the camera angle, step by step', await hold('[data-act="cal.fov"][data-d="1"]', `__vb.S.fov >= 68`));
  ok('OPT-03 Next goes to the world size', await hold('#calNext', `!document.querySelector('[data-step="world"]').hidden && document.querySelector('[data-step="angle"]').hidden`));
  ok('OPT-03 the markers are gone there', (await vis()).every(p => !p));
  ok('OPT-03 − makes the room smaller', await hold('[data-act="cal.world"][data-d="-1"]', `__vb.S.world <= 0.56`));
  await sleep(300);
  ok('OPT-03 Done closes it and it is saved, the world size with the headset', await hold('#calNext', `!document.body.classList.contains('calib')`) && await ev(`(s => s.fov >= 68 && s.viewers[0].world <= 0.56)(JSON.parse(localStorage.getItem('vb.settings5')))`));
};
