/* OPT-02: lining the picture up with the lenses. The crosses sit in the middle of each eye at any setting; every layer
   moves together; pointing, taps and the hand still land where they should; each headset keeps its own settings.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/lens.mjs */
import {ok, until, boot, fakeHand} from './check.mjs';
import {at} from './hand.mjs';
const OUT = process.env.OUT;
export default async ({ev, sleep, send, shot}) => {
  await boot(ev, {vr: true}); await fakeHand(ev);
  const box = sel => ev(`(() => { const r = document.querySelector(${JSON.stringify(sel)}).getBoundingClientRect(); return {x: r.x + r.width / 2, y: r.y + r.height / 2, t: r.top, l: r.left}; })()`);
  const tops = () => ev(`['#stage', '#wst', '#stage2', '#twins', '#hud', '#eye', '#space', '#eye2', '#handc', '#hudL', '#hudR'].map(s => Math.round(document.querySelector(s).getBoundingClientRect().top))`);
  await ev(`__vb.acts['cal.open'](); 1`); await sleep(400);
  const crosses = async what => {
    const [l, r] = [await box('#hudL .xhair'), await box('#hudR .xhair')], s = await ev(`({ipd: __vb.S.ipd, y: __vb.S.lensY, W: innerWidth, H: innerHeight})`);
    const want = [s.W / 2 - s.ipd * s.W / 2, s.W / 2 + s.ipd * s.W / 2, s.H / 2 - s.y * s.H];
    ok(`OPT-02 ${what}: a cross at ${l.x.toFixed(0)} and ${r.x.toFixed(0)}, ${l.y.toFixed(0)} px down (lenses at ${want.map(v => v.toFixed(0)).join(', ')})`, Math.abs(l.x - want[0]) <= 1.5 && Math.abs(r.x - want[1]) <= 1.5 && Math.abs(l.y - want[2]) <= 1 && l.y === r.y);
  };
  await crosses('as it starts');
  if (OUT) await shot(OUT + 'lens_0.png');
  const fit = await ev(`(() => { const b = document.querySelector('#calib').getBoundingClientRect(), e = __vb.eye(), m = [...document.querySelectorAll('.xhair .own')].map(x => x.getBoundingClientRect()), t = document.querySelector('.toast').getBoundingClientRect();
    return {inside: b.left >= e.eyeX && b.right <= e.eyeX + e.EW, bar: Math.round(b.top - m[1].bottom), msg: Math.round(m[0].top - t.bottom)}; })()`);
  ok(`OPT-02 the buttons fit in one eye and nothing covers the marks (${fit.bar} px above the buttons, ${fit.msg} px below the message)`, fit.inside && fit.bar >= 0 && fit.msg >= 0);
  // with the finger: hold on ↑ (it repeats), then on +
  const hold = async (sel, ms) => { const t0 = Date.now(); while (Date.now() - t0 < ms) { const b = await box(sel); await ev(at(b.x, b.y)); await sleep(33); } for (let i = 0; i < 6; i++) { await ev(at(100, 130)); await sleep(33); } };
  await hold('#calib [data-act="cal.y"][data-d="1"]', 3000);
  const y = await ev(`__vb.S.lensY`);
  ok(`OPT-02 holding a finger on ↑ moves the picture up, step by step (${(y * 100).toFixed(1)} %)`, y >= 0.015);
  await hold('#calib [data-act="cal.ipd"][data-d="1"]', 2000);
  ok(`OPT-02 holding on + widens the lens spacing (${await ev(`__vb.S.ipd`)})`, await ev(`__vb.S.ipd > 0.462`));
  await crosses('moved');
  // far off, so a layer left behind would show
  await ev(`__vb.S.ipd = 0.44; __vb.S.lensY = -0.1; __vb.acts['cal.y']({dataset: {d: 0}}); 1`); await sleep(300);
  await crosses('10 % down');
  const t = await tops();
  ok(`OPT-02 every layer moved by the same 41 px (${t.join(', ')})`, t.every(v => v === 41));
  if (OUT) await shot(OUT + 'lens_1.png');
  await hold('#calib [data-act="cal.done"]', 1300);
  ok('OPT-02 Done closes it, windows are back', await ev(`!document.body.classList.contains('calib') && document.querySelector('#calib').hidden && getComputedStyle(document.querySelector('#wst')).visibility === 'visible'`));

  /* Pointing with the picture moved */
  const b = await box('.win [data-act="win.bigger"]');
  // (cursor and highlight read at one moment, and stopping there: held any longer, the button would be clicked)
  let c;
  for (let i = 0; i < 40; i++) {
    c = await ev(`(() => { const r = document.querySelector('.cursor').getBoundingClientRect(); return {x: r.x + r.width / 2 - ${b.x}, y: r.y + r.height / 2 - ${b.y}, on: document.querySelector('.hover')?.dataset.act}; })()`);
    if (Math.hypot(c.x, c.y) < 1.5 && c.on === 'win.bigger') break;
    await ev(at(b.x, b.y)); await sleep(16);
  }
  ok(`OPT-02 the cursor is drawn on the fingertip (${c.x.toFixed(1)}, ${c.y.toFixed(1)} px off) and lights up the + under it (${c.on})`, Math.hypot(c.x, c.y) < 1.5 && c.on === 'win.bigger');
  await ev(`__vb.onHands([], performance.now()); 1`); await sleep(700);
  await ev(`__vb.head.pitch = -18 * Math.PI / 180; 1`); await sleep(1500);
  const m = await box('.dock [data-act="menu"]');
  for (const type of ['mousePressed', 'mouseReleased']) await send('Input.dispatchMouseEvent', {type, x: m.x, y: m.y, button: 'left', clickCount: 1});
  ok('OPT-02 a click lands on the button under it (Apps)', await until(ev, `__vb.ring.on`, 2000));
  await ev(`__vb.ctx.hideRing(); __vb.head.pitch = 0; 1`); await sleep(500);

  /* Headsets */
  const now = () => ev(`[__vb.S.viewer, __vb.S.ipd, __vb.S.lensY, __vb.S.world]`);
  await ev(`__vb.ctx.pickViewer(1); __vb.S.ipd = 0.5; __vb.S.lensY = 0.05; __vb.S.world = 0.7; __vb.ctx.saveS(); __vb.ctx.pickViewer(0); 1`);
  const one = await now(), top1 = (await tops())[0]; await ev(`__vb.ctx.pickViewer(1); 1`); const two = await now(), top2 = (await tops())[0];
  ok(`OPT-02 each headset keeps its own lens settings and world size (${one.join(', ')} / ${two.join(', ')})`, one.join() === '0,0.44,-0.1,0.6' && two.join() === '1,0.5,0.05,0.7' && top1 === 41 && top2 === -21);
  await ev(`window.__old = 1; location.reload(); 1`); await until(ev, `!window.__old && window.__vb?.wm.get('yt')`, 20000);
  ok(`OPT-02 kept after closing the app (${(await now()).join(', ')})`, (await now()).join() === two.join());
  await ev(`__vb.S.vr = false; __vb.ctx.apply('vr'); 1`);
  ok('OPT-02 in hand mode nothing is moved', (await tops()).every(v => v === 0));
};
