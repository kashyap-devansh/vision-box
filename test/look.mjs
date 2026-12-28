/* Screenshots of the window look, plus pointing at the + of the control bar. OUT env: where to save. */
import {at} from './hand.mjs';
import {ok, boot, fakeHand} from './check.mjs';
const OUT = process.env.OUT;
export default async ({ev, shot, sleep}) => {
  await boot(ev, {vr: false});
  await fakeHand(ev);
  if (OUT) await shot(OUT + 'q_home.png');
  await ev(`__vb.apps.playYT('aqz-KE-bpKQ', {title: 'Big Buck Bunny'}); 1`); await sleep(4000);
  const r = JSON.parse(await ev(`(() => { const b = document.querySelector('.win [data-act="win.bigger"]').getBoundingClientRect(); return JSON.stringify({x: b.x + b.width / 2, y: b.y + b.height / 2, w: b.width}); })()`));
  ok(`+ button is on the screen (${r.x.toFixed(0)}, ${r.y.toFixed(0)}, ${r.w.toFixed(0)} px wide)`, r.w > 20 && r.x > 0 && r.x < 1280 && r.y > 0 && r.y < 720);
  for (let i = 0; i < 10; i++) { await ev(at(r.x, r.y, 'point', 78)); await sleep(30); }
  const hov = await ev(`document.querySelector('.hover')?.dataset.act || null`), pt = await ev(`__vb.hand.ray.pointing`);
  ok(`pointing at + highlights it (${hov}, pointing ${pt})`, hov === 'win.bigger' && pt === true);
  if (OUT) await shot(OUT + 'q_player.png');
  await ev(`__vb.apps.openApp('weather'); __vb.apps.openApp('clock'); 1`); await sleep(2000);
  if (OUT) await shot(OUT + 'q_widgets.png');
};
