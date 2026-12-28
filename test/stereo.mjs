/* VR box depth: how far each window is shifted between the eyes (disparity) at its distance, and that it follows
   the distance and the "3D depth" setting. Screenshots of both eyes too.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/stereo.mjs */
import {ok, until, boot, fakeHand} from './check.mjs';
import {at} from './hand.mjs';
const OUT = process.env.OUT;
export default async ({ev, shot, sleep}) => {
  await boot(ev, {vr: true});
  // every window has stopped gliding (on a slow computer that takes longer), and been drawn there
  const still = async () => { await sleep(300); await until(ev, `[...__vb.wm.wins.values()].every(w => w.springs.every(s => s.idle) && w.dk === w.dkv)`, 12000); await sleep(400); };
  await ev(`__vb.apps.openApp('clock'); __vb.apps.openApp('weather'); 1`);
  await still();
  // Where the right-eye copy really lands, worked out from the two reflections (see js/flat.js), next to the shift wanted.
  const info = async () => Object.fromEntries((await ev(`[...__vb.wm.wins.values()].map(w => { const u = w.obj.userData, px = s => +(s.match(/-?[\\d.]+px/) || [NaN])[0].replace('px', '');
    return {id: w.id, m: +w.obj.position.length().toFixed(2), dis: u.dis, shift: 2 * (parseFloat(u.outer.style.width) - __vb.eye().EW) - px(u.inner.style.webkitBoxReflect)}; })`)).map(w => [w.id, w]));
  const T = await ev(`Math.round(__vb.S.ipd * innerWidth)`), eyeX = await ev(`__vb.eye().eyeX`);
  const hud = async () => eyeX + T - await ev(`parseFloat(getComputedStyle(document.querySelector('#hudR')).left)`);
  const is = (what, w, m, dis) => {
    ok(`ARCH-05 ${what}: shifted ${w?.dis} px at ${w?.m} m (want ${dis} px at ${m} m)`, w?.dis === dis && Math.abs(w.m - m) < 0.02);
    ok(`ARCH-05 ${what}: the right-eye copy is drawn at that shift (${T - w?.shift} px)`, T - w?.shift === dis);
  };
  // the shift wanted for something m metres away: what two eyes 63 mm apart would see, levelling off at 1 degree
  const f = await ev(`__vb.focal()`), deg = Math.tan(Math.PI / 180) * f;
  const want = (m, k = 1) => Math.round(deg * k * (1 - Math.exp(-f * 0.063 * k / m / (deg * k))));
  let w = await info();
  is('YouTube', w.yt, 3.1, want(3.1)); is('clock', w.clock, 1.81, want(1.81)); is('weather', w.weather, 1.81, want(1.81));
  ok(`ARCH-05 nearer looks nearer (${w.yt.dis} px, then ${w.clock.dis} px)`, w.clock.dis > w.yt.dis);
  let c = await hud();
  ok(`OPT-06 on-screen controls shifted ${c} px: 1 degree is ${deg.toFixed(1)} px`, c === Math.round(deg));
  if (OUT) await shot(OUT + 'st_1.png');
  // + as far as it goes on YouTube: closer -> bigger shift, never more than 1 degree
  await ev(`for (let i = 0; i < 3; i++) __vb.wm.nudgeDist(__vb.wm.get('yt'), -1); 1`);
  await still();
  w = await info();
  is('YouTube after 3x closer', w.yt, 1.71, want(1.71)); is('clock, unmoved', w.clock, 1.81, want(1.81));
  if (OUT) await shot(OUT + 'st_2.png');
  await ev(`for (let i = 0; i < 12; i++) __vb.wm.nudgeDist(__vb.wm.get('yt'), -1); 1`); await still(); w = await info();
  ok(`OPT-06 as close as it goes (${w.yt.m} m): ${w.yt.dis} px, not past the controls`, w.yt.dis <= c && w.yt.dis >= want(1.81));
  await ev(`__vb.S.depth = 2; __vb.ctx.apply('depth'); 1`); await sleep(1000); w = await info(); const c2 = await hud();
  ok(`OPT-06 Exaggerated: up to 2 degrees (${Object.values(w).map(x => x.id + ' ' + x.dis).join(', ')}, controls ${c2})`, Math.abs(w.clock.dis - want(1.81, 2)) <= 1 && w.clock.dis > want(1.81) && c2 === Math.round(2 * deg) && Object.values(w).every(x => x.dis <= c2));
  // OPT-05: the cursor over a window: as far away as the window, or (a setting) as your finger in the camera picture
  await fakeHand(ev); const cur = async () => { const b = await ev(`(r => ({x: r.x + r.width / 2, y: r.y + r.height / 2}))(__vb.wm.get('yt').el.getBoundingClientRect())`); for (let i = 0; i < 8; i++) { await ev(at(b.x, b.y)); await sleep(40); }
    return ev(`(() => { const [l, r] = ['#hudL', '#hudR'].map(s => document.querySelector(s + ' .cursor').getBoundingClientRect().x); return Math.round(l + ${T} - r); })()`); };
  const c1 = await cur(); await ev(`__vb.S.curAt = 'hand'; 1`); const c3 = await cur(); await ev(`__vb.S.curAt = 'window'; __vb.onHands([], performance.now()); 1`);
  ok(`OPT-05 the cursor is shifted like the window it's on (${c1} px, the window ${w.yt.dis}), or, set to the finger, not at all (${c3} px)`, c1 === w.yt.dis && c3 === 0);
  // 3D depth off: no shift anywhere
  await ev(`__vb.S.depth = 0; __vb.ctx.apply('depth'); 1`); await sleep(1000);
  w = await info(); c = await hud();
  ok(`ARCH-05 3D depth off: no shift (${Object.values(w).map(x => x.id + ' ' + x.dis).join(', ')}, controls ${c})`, c === 0 && Object.values(w).every(x => x.dis === 0));
};
