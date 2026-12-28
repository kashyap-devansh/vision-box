/* TRK-04: the phone's direction creeps, and the windows with it: a fist held for a second, or two quick taps with the
   headset's button, puts them back in front. node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/recenter.mjs */
import {ok, until, boot, fakeHand} from './check.mjs';
import {install} from './hand.mjs';
export default async ({ev, sleep}) => {
  await boot(ev, {vr: true}); await fakeHand(ev); await ev(install);
  await ev(`__vb.apps.openApp('clock'); 1`); await sleep(500);
  const st = () => ev(`(() => { const y = __vb.wm.get('yt'), c = __vb.wm.get('clock'), D = 180 / Math.PI; return {off: (y.y.t - __vb.wm.yaw) * D, down: (y.p.t - __vb.wm.pitch) * D, gap: (c.y.t - y.y.t) * D}; })()`);
  const drift = d => ev(`__vb.head.yaw += ${d} * Math.PI / 180; 1`).then(() => sleep(700));
  const hold = (pose, ms, move = 0) => ev(`(async () => { const t0 = performance.now(); let i = 0; while (performance.now() - t0 < ${ms}) { __at(230 + ${move} * i++, 250, '${pose}'); await new Promise(r => setTimeout(r, 33)); } __vb.onHands([], performance.now()); return 1; })()`);
  const a = await st(); await drift(25);
  let s = await st(); ok(`TRK-04 drifted: the window is ${s.off.toFixed(0)}° off`, Math.abs(s.off + 25) < 1);
  await hold('fist', 600); s = await st(); ok('TRK-04 a short fist changes nothing', Math.abs(s.off + 25) < 1); await sleep(700);
  await hold('fist', 1700, 8); s = await st(); ok('TRK-04 nor a fist that moves', Math.abs(s.off + 25) < 1); await sleep(700);
  await hold('fist', 2600); s = await st();
  ok(`TRK-04 held still for a second: in front again (${s.off.toFixed(1)}°, ${(-s.down).toFixed(1)}° down), the clock still beside it (${s.gap.toFixed(1)}°, was ${a.gap.toFixed(1)}°)`, Math.abs(s.off) < 0.5 && s.down < -5 && s.down > -9 && Math.abs(s.gap - a.gap) < 0.1);
  await sleep(3300);   // (the layout is saved every 3 s)
  ok('TRK-04 the saved layout still has it straight ahead', await ev(`Math.abs(JSON.parse(localStorage.getItem('vb.layout')).find(e => e.k === 'youtube').y) < 0.02`));

  await drift(-30); await ev(`__vb.apps.openHome(); 1`); await sleep(500); await hold('fist', 2200); s = await st();
  ok('TRK-04 the fist that closes your apps only does that', await ev(`!__vb.ring.on`) && Math.abs(s.off - 30) < 1);
  // the headset's button: a touch on the screen
  const tap = (n = 1) => ev(`(async () => { for (let i = 0; i < ${n}; i++) { for (const t of ['pointerdown', 'pointerup']) document.querySelector('#stage').dispatchEvent(new PointerEvent(t, {bubbles: true, cancelable: true, pointerType: 'touch', clientX: 457, clientY: 200})); await new Promise(r => setTimeout(r, 120)); } return 1; })()`);
  await tap(); await sleep(700); s = await st(); ok('TRK-04 one tap: nothing', Math.abs(s.off - 30) < 1);
  await tap(2); await sleep(300); s = await st();
  ok(`TRK-04 two quick taps: in front again (${s.off.toFixed(1)}°)`, Math.abs(s.off) < 0.5);
};
