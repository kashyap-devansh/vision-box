/* VR box depth: how far each window is shifted between the eyes (disparity) at its distance, and that it follows
   the distance and the "3D depth" setting. Screenshots of both eyes too.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/stereo.mjs */
import {ok, boot} from './check.mjs';
const OUT = process.env.OUT;
export default async ({ev, shot, sleep}) => {
  await boot(ev, {vr: true});
  await ev(`__vb.apps.openApp('clock'); __vb.apps.openApp('weather'); 1`);
  await sleep(2500);
  // Where the right-eye copy really lands, worked out from the two reflections (see js/flat.js), next to the shift wanted.
  const info = async () => Object.fromEntries((await ev(`[...__vb.wm.wins.values()].map(w => { const u = w.obj.userData, px = s => +(s.match(/-?[\\d.]+px/) || [NaN])[0].replace('px', '');
    return {id: w.id, m: +w.obj.position.length().toFixed(2), dis: u.dis, shift: 2 * (parseFloat(u.outer.style.width) - __vb.eye().EW) - px(u.inner.style.webkitBoxReflect)}; })`)).map(w => [w.id, w]));
  const T = await ev(`Math.round(__vb.S.ipd * innerWidth)`), eyeX = await ev(`__vb.eye().eyeX`);
  const hud = async () => eyeX + T - await ev(`parseFloat(getComputedStyle(document.querySelector('#hudR')).left)`);
  const is = (what, w, m, dis) => {
    ok(`ARCH-05 ${what}: shifted ${w?.dis} px at ${w?.m} m (want ${dis} px at ${m} m)`, w?.dis === dis && Math.abs(w.m - m) < 0.02);
    ok(`ARCH-05 ${what}: the right-eye copy is drawn at that shift (${T - w?.shift} px)`, T - w?.shift === dis);
  };
  let w = await info();
  is('YouTube', w.yt, 3.1, 7); is('clock', w.clock, 1.81, 15); is('weather', w.weather, 1.81, 15);
  let c = await hud();
  ok(`ARCH-05 on-screen controls shifted ${c} px (want 19, nearer than every window)`, c === 19);
  if (OUT) await shot(OUT + 'st_1.png');
  // + three times on YouTube: closer -> bigger shift
  await ev(`for (let i = 0; i < 3; i++) __vb.wm.nudgeDist(__vb.wm.get('yt'), -1); 1`);
  await sleep(2500);
  w = await info();
  is('YouTube after 3x closer', w.yt, 1.71, 12); is('clock, unmoved', w.clock, 1.81, 15);
  if (OUT) await shot(OUT + 'st_2.png');
  // 3D depth off: no shift anywhere
  await ev(`__vb.S.depth = 0; __vb.ctx.apply('depth'); 1`); await sleep(1000);
  w = await info(); c = await hud();
  ok(`ARCH-05 3D depth off: no shift (${Object.values(w).map(x => x.id + ' ' + x.dis).join(', ')}, controls ${c})`, c === 0 && Object.values(w).every(x => x.dis === 0));
};
