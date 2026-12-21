/* Screenshots of the window look, plus pointing at the + of the control bar. OUT env: where to save. */
import {at} from './hand.mjs';
const OUT = process.env.OUT || '/tmp/';
export default async ({ev, shot, sleep}) => {
  for (let i = 0; i < 50 && !(await ev('location.protocol').catch(() => '')).startsWith('http'); i++) await sleep(200);
  await sleep(500);
  await ev(`localStorage.clear(); localStorage.setItem('vb.settings5', JSON.stringify({vr: false})); location.reload(); 1`);
  await sleep(7000);
  await ev(`__vb.hands.onResult = () => {}; __vb.setMirror(false); 1`);
  await shot(OUT + 'q_home.png');
  await ev(`__vb.apps.playYT('aqz-KE-bpKQ', {title: 'Big Buck Bunny'}); 1`); await sleep(4000);
  const r = JSON.parse(await ev(`(() => { const b = document.querySelector('.win [data-act="win.bigger"]').getBoundingClientRect(); return JSON.stringify({x: b.x + b.width / 2, y: b.y + b.height / 2, w: b.width}); })()`));
  console.log('+ button on screen', r);
  for (let i = 0; i < 10; i++) { await ev(at(r.x, r.y, 'point', 78)); await sleep(30); }
  console.log('hover:', await ev(`document.querySelector('.hover')?.dataset.act || null`), 'pointing:', await ev(`__vb.hand.ray.pointing`));
  await shot(OUT + 'q_player.png');
  await ev(`__vb.apps.openApp('weather'); __vb.apps.openApp('clock'); 1`); await sleep(2000);
  await shot(OUT + 'q_widgets.png');
};
