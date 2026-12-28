/* INT-03: in a VR box, Apps, snapshot and sound are in a dock low in front of you that turns with you, not stuck to
   your view. node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/dock.mjs */
import {ok, until, boot, fakeHand} from './check.mjs';
import {at} from './hand.mjs';
const D = Math.PI / 180;
export default async ({ev, sleep, shot}) => {
  await boot(ev, {vr: true}); await fakeHand(ev);
  const y0 = await ev(`__vb.head.yaw`);
  const look = (y, p) => ev(`__vb.head.yaw = ${y0 + y * D}; __vb.head.pitch = ${p * D}; 1`);
  const st = () => ev(`(() => { const w = __vb.wm.get('dock'), p = w.obj.position, e = __vb.eye(); return {yaw: (__vb.wm.yaw - w.y.v) * 180 / Math.PI, pitch: w.p.v * 180 / Math.PI, dist: p.length(), on: w.o.v > 0.9 && w.obj.visible}; })()`);
  await look(0, 0); await sleep(1200);
  let s = await st();
  ok(`INT-03 the dock is ${-s.pitch.toFixed(0)}° down, ${s.dist.toFixed(2)} m away`, s.on && s.pitch < -18 && s.pitch > -35 && Math.abs(s.dist - 1.6) < 0.02);
  ok('INT-03 nothing to press is stuck to the view', await ev(`![...document.querySelectorAll('#ui [data-act]')].some(b => b.offsetParent)`));
  const hits = () => ev(`(() => { const D = __vb.wm.get('dock').el.getBoundingClientRect(), out = [];
    for (const b of __vb.wm.get('yt').el.querySelectorAll('[data-act],[data-grab],[data-seek]')) { const q = b.getBoundingClientRect(), sc = b.closest('[data-scroll]')?.getBoundingClientRect(), r = {left: q.left, right: q.right, top: Math.max(q.top, sc?.top ?? -1e9), bottom: Math.min(q.bottom, sc?.bottom ?? 1e9)}; if (!q.width || r.bottom <= r.top) continue;
      if (r.left < D.right && r.right > D.left && r.top < D.bottom && r.bottom > D.top) out.push(b.dataset.act || 'grab/seek'); } return [...new Set(out)].join(', '); })()`);
  let h = await hits(); ok("INT-03 it doesn't cover YouTube's buttons" + (h && ` (${h})`), !h);
  await look(6, 0); await sleep(900); s = await st();
  ok(`INT-03 a small turn: it stays where it was in the room (${s.yaw.toFixed(1)}°)`, Math.abs(s.yaw - 6) < 1);
  await look(70, 0); await sleep(1800); s = await st();
  ok(`INT-03 a big turn: it comes along (${s.yaw.toFixed(1)}° off)`, Math.abs(s.yaw) < 3);
  await look(70, 60); await sleep(1800); const up = await st(); await look(70, 0); await sleep(1800); s = await st();
  ok(`INT-03 lying back (looking 60° up): it comes along (${up.pitch.toFixed(0)}°), and goes back down after (${s.pitch.toFixed(0)}°)`, up.pitch > 10 && s.pitch < -18);

  /* Reaching it: look down a little and point */
  await look(0, -18); await sleep(1800);
  if (process.env.OUT) await shot(process.env.OUT + 'dock.png');
  const cam = await ev(`(() => { const c = document.querySelector('#cam').getBoundingClientRect(), r = __vb.wm.get('dock').el.getBoundingClientRect(), e = __vb.eye(); return {in: r.top > c.top && r.bottom < c.bottom && r.left > e.eyeX && r.right < e.eyeX + e.EW, r: [r.left, r.top, r.right, r.bottom].map(Math.round), c: [c.top, c.bottom].map(Math.round), eye: e}; })()`);
  ok(`INT-03 looking 18° down, all of it is where the camera sees a fingertip (${cam.r[1]}-${cam.r[3]} in ${cam.c.join('-')})`, cam.in);
  const b = await ev(`(() => { const r = document.querySelector('.dock .apps').getBoundingClientRect(); return {x: r.x + r.width / 2, y: r.y + r.height / 2, h: r.height}; })()`);
  for (const t0 = Date.now(); Date.now() - t0 < 8000 && !await ev(`__vb.ring.on`);) { await ev(at(b.x, b.y, 'point', 78)); await sleep(33); }
  ok('INT-03 three buttons side by side', await ev(`(b => b.length === 3 && b.every((r, i) => !i || r.left > b[i - 1].right && Math.abs(r.top - b[0].top) < 2))([...document.querySelectorAll('.dock button')].map(b => b.getBoundingClientRect()))`));
  ok(`INT-03 point and hold on Apps (${Math.round(b.h)} px high) opens the apps`, await ev(`__vb.ring.on`));
  await ev(`__vb.onHands([], performance.now()); 1`); await sleep(700);
  ok('INT-03 the dock makes room for the apps grid', !(await st()).on);
  await ev(`__vb.ctx.hideRing(); 1`); ok('INT-03 and is back after it', await until(ev, `(w => w.o.v > 0.9 && w.obj.visible)(__vb.wm.get('dock'))`, 2000));
  await ev(`import('./js/util.js').then(u => u.toast('A message', 9000)); 1`); await sleep(500);
  const t = await ev(`(() => { const r = document.querySelector('#hudL .toast').getBoundingClientRect(), e = __vb.eye(); return (r.y + r.height / 2 - e.eyeY) / innerHeight; })()`);
  ok(`INT-03 messages: a little below the middle (${Math.round(t * 100)} % down)`, t > 0.52 && t < 0.72);
  await ev(`__vb.S.vr = false; __vb.ctx.apply('vr'); 1`); await sleep(900);
  ok('INT-03 phone in hand: buttons on the screen, no dock', !(await st()).on && await ev(`!!document.querySelector('#menuBtn').offsetParent`));
};
