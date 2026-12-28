/* UX-01: how big windows open in a VR box, where, and how big their text is, measured from what's drawn.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/sizes.mjs */
import {ok, boot} from './check.mjs';
export default async ({ev, sleep, shot}) => {
  await boot(ev, {vr: true}); await sleep(1500);
  // angles of a rectangle on the screen, as seen by the eye (through the picture's own focal length)
  const ang = () => ev(`(() => { const r = [...__vb.wm.wins.values()].find(w => w.kind === 'float').body.getBoundingClientRect(), e = __vb.eye(), f = __vb.focal(), d = 180 / Math.PI, x = e.eyeX + e.EW / 2, y = e.eyeY + innerHeight / 2, A = v => Math.atan(v / f) * d;
    return {w: A(r.right - x) - A(r.left - x), mid: -A(r.y + r.height / 2 - y), low: -A(r.bottom - y)}; })()`);
  const text = sel => ev(`(() => { const e = document.querySelector('${sel}'); return e ? Math.atan(parseFloat(getComputedStyle(e).fontSize) * 0.00142 * 1.6 / 3.1) * 180 / Math.PI : 0; })()`);
  let a = await ang(); const t = await text('.vcard .ti') || await text('.sub');
  ok(`UX-01 YouTube: ${a.w.toFixed(1)}° wide, middle ${(-a.mid).toFixed(1)}° below eye level`, a.w > 36 && a.w < 40 && a.mid < -5.5 && a.mid > -10);
  ok(`UX-01 its text: ${t.toFixed(2)}°`, t >= 1);
  if (process.env.OUT) await shot(process.env.OUT + 'sizes_home.png');
  await ev(`__vb.apps.playYT('aqz-KE-bpKQ'); 1`); await sleep(2500);
  const v = await ev(`(() => { const r = document.querySelector('.ytbox').getBoundingClientRect(); return r.width / r.height; })()`);
  ok(`UX-01 a video fills it (${v.toFixed(2)}, a video is 1.78)`, Math.abs(v - 16 / 9) < 0.12);
  if (process.env.OUT) await shot(process.env.OUT + 'sizes_play.png');
  const q = await ev(`(() => { const a = [...__vb.wm.get('yt').el.querySelectorAll('.abar button, .qbar button')].map(b => b.getBoundingClientRect().bottom), d = __vb.wm.get('dock').el.getBoundingClientRect(); return {gap: d.top - Math.max(...a)}; })()`);
  ok(`UX-01 its buttons end above the dock (${q.gap.toFixed(0)} px between)`, q.gap > 0);
  const row = await ev(`(() => { const b = [...__vb.wm.get('yt').el.querySelectorAll('.abar button')].map(b => b.getBoundingClientRect()), p = __vb.wm.get('yt').el.getBoundingClientRect(), c = document.querySelector('#cam').getBoundingClientRect(); return {n: b.length, one: b.every(r => r.top < b[0].bottom && r.bottom > b[0].top), fit: b[0].left > p.left && b.at(-1).right < p.right, cam: Math.max(...b.map(r => r.y + r.height / 2)) < c.bottom - 4}; })()`);
  ok(`UX-01 its ${row.n} player buttons: one row, inside the window, their middles where the camera sees a fingertip`, row.n > 4 && row.one && row.fit && row.cam);
  for (const id of ['browser', 'photos', 'stocks', 'settings']) { await ev(`for (const w of [...__vb.wm.wins.values()]) if (w.kind !== 'ui') __vb.wm.close(w); __vb.apps.openApp('${id}'); 1`); await sleep(1300);
    a = await ang(); ok(`UX-01 ${id}: ${a.w.toFixed(1)}° wide, middle ${(-a.mid).toFixed(1)}° down`, a.w < 40 && a.mid < -5.5 && a.mid > -10); }
  await ev(`__vb.apps.openApp('youtube'); __vb.S.vr = false; __vb.ctx.apply('vr'); 1`); await sleep(900);
  const px = () => ev(`__vb.wm.get('yt').body.offsetWidth`), h = await px(); await ev(`__vb.S.vr = true; __vb.ctx.apply('vr'); 1`); await sleep(600);
  ok(`UX-01 phone in hand it keeps its big size, and back again (${h} px, ${await px()} px)`, h === 1240 && await px() === 940);
};
