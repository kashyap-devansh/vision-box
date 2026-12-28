/* HND-05: with both hands in view, the cursor stays on the hand you chose, also when the labels or the order flicker.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/hands2.mjs */
import {ok, boot, fakeHand} from './check.mjs';
import {install} from './hand.mjs';
export default async ({ev, sleep}) => {
  await boot(ev, {vr: true}); await fakeHand(ev); await ev(install);
  // both(n, [[x, label, pose], …] or a function of the frame): n camera results; returns where the cursor was after each
  await ev(`(() => { const real = __vb.onHands; window.__hand = (x, lab, pose) => { let got; __vb.onHands = l => { got = l[0]; }; __at(x, 220, pose || 'point', 60); __vb.onHands = real; return {...got, handed: lab}; };
    window.__both = async (n, src) => { const f = eval(src), out = []; for (let i = 0; i < n; i++) { real(f(i).map(h => __hand(...h)), performance.now()); await new Promise(r => setTimeout(r, 33)); out.push(__vb.ptr.x + __vb.eye().eyeX); } return out; }; return 1; })()`);
  const both = (n, f) => ev(`__both(${n}, ${JSON.stringify(f)})`), gone = async () => { await both(3, '() => []'); await sleep(700); };
  // which label means the right hand here (the setting "Swap left / right" and a mirrored camera turn them round)
  const R = 'Right', L = 'Left';
  const near = (a, x) => a.every(v => Math.abs(v - x) < 12), last = (a, k = 8) => a.slice(-k);
  let p = await both(20, `() => [[150, '${L}'], [340, '${R}']]`);
  ok(`HND-05 right hand chosen, both appear: on the right one (${p.at(-1).toFixed(0)}, want 340)`, near(last(p), 340)); await gone();
  p = await both(20, `() => [[340, '${R}'], [150, '${L}']]`); ok('HND-05 whatever order they come in', near(last(p), 340));
  p = await both(24, `i => i % 2 ? [[340, '${R}'], [150, '${L}']] : [[150, '${L}'], [340, '${R}']]`); ok('HND-05 also when the order keeps changing', near(p, 340));
  p = await both(24, `i => i % 6 < 3 ? [[340, '${L}'], [150, '${R}']] : [[340, '${R}'], [150, '${L}']]`); ok('HND-05 labels swapped for 0.1 s at a time: it stays', near(p, 340));
  p = await both(24, `() => [[150, '${R}'], [340, '${R}']]`); ok('HND-05 both labelled the same: it stays', near(p, 340)); await gone();
  p = await both(15, `() => [[150, '${L}']]`); ok('HND-05 only the other hand in view: that one points', near(last(p), 150));
  p = await both(20, `() => [[150, '${L}'], [340, '${R}']]`); ok('HND-05 the chosen hand joins: over to it', near(last(p), 340)); await gone();
  await both(15, `() => [[150, '${L}']]`); await both(10, `() => [[150, '${L}', 'pinch']]`);
  p = await both(20, `() => [[150, '${L}', 'pinch'], [340, '${R}']]`); ok('HND-05 ...but not in the middle of a pinch', near(last(p), 150)); await gone();
  await ev(`__vb.S.mainHand = 'L'; 1`); p = await both(20, `() => [[340, '${R}'], [150, '${L}']]`); ok('HND-05 left hand chosen: on the left one', near(last(p), 150));
};
