/* Regression: the window controls with a fake hand. Run at 1280x720 (hand-held) or with VR=1 (two eyes). */
import {at} from './hand.mjs';
const OUT = process.env.OUT || '/tmp/';
export default async ({ev, shot, sleep}) => {
  for (let i = 0; i < 50 && !(await ev('location.protocol').catch(() => '')).startsWith('http'); i++) await sleep(200);
  await sleep(500);
  await ev(`localStorage.clear(); localStorage.setItem('vb.settings5', JSON.stringify({vr: ${process.env.VR ? 'true' : 'false'}})); location.reload(); 1`);
  await sleep(7000);
  await ev(`__vb.hands.onResult = () => {}; __vb.setMirror(false); window.Y = () => __vb.wm.get('yt'); 1`);
  const S = 78;
  const R = sel => ev(`(() => { const b = document.querySelector(${JSON.stringify(sel)}); if (!b) return null; const r = b.getBoundingClientRect(); return {x: r.x + r.width / 2, y: r.y + r.height / 2, l: r.left, t: r.top, w: r.width, h: r.height}; })()`);
  const feed = async (n, fn) => { for (let i = 0; i < n; i++) { await ev(fn(i)); await sleep(33); } };
  const ok = (name, v) => console.log((v ? 'PASS ' : 'FAIL ') + name);
  const away = () => feed(10, () => at(60, 360, 'point', S));

  // 1. point and hold on + : closer
  let b = await R('.win [data-act="win.bigger"]');
  await feed(40, () => at(b.x, b.y, 'point', S));
  ok('hold on + brings it closer (dk ' + await ev(`(Y().dk || 1).toFixed(2)`) + ')', await ev(`Y().dk < 1`));
  await away();
  // 2. pinch the grab handle and move right
  b = await R('.win .grab');
  const y0 = await ev(`Y().y.t`);
  await feed(6, () => at(b.x, b.y, 'point', S));
  await feed(6, () => at(b.x, b.y, 'pinch', S));
  await feed(12, i => at(b.x + i * 12, b.y, 'pinch', S));
  ok('dragging by the grab handle', await ev(`!!__vb.drag`));
  await feed(6, () => at(b.x + 140, b.y, 'point', S));
  const y1 = await ev(`Y().y.t`);
  ok('window moved (' + (y0 - y1).toFixed(3) + ')', Math.abs(y1 - y0) > 0.05);
  await away();
  // 3. pinch the frame (left edge) and move
  b = await R('.win.framed:has(.ythome), .win.framed:has(.ytbox)');
  const fx = b.l + 6, fy = b.y;
  await feed(8, () => at(fx, fy, 'point', S));
  ok('frame shows the aim outline', await ev(`!!document.querySelector('.win.aim')`));
  await feed(6, () => at(fx, fy, 'pinch', S));
  await feed(14, i => at(fx - i * 8, fy, 'pinch', S));
  ok('dragging by the frame', await ev(`!!__vb.drag`));
  await feed(6, () => at(fx - 110, fy, 'point', S));
  await away();
  // (the drags can leave the window low, its bar off the bottom of the screen: bring it back in front first)
  await ev(`__vb.wm.focus(Y()); 1`); await sleep(1200);
  // 4. follow pin
  b = await R('.win .follow');
  await feed(40, () => at(b.x, b.y, 'point', S));
  ok('pin -> following you', await ev(`!!Y().sticky && document.querySelector('.win .follow').classList.contains('sel')`));
  await away();
  await shot(OUT + 'reg_' + (process.env.VR ? 'vr' : 'hh') + '.png');
  // 5. open palm -> apps grid, fist closes it
  await feed(30, () => at(640, 420, 'open', S));
  ok('open palm opens the apps grid', await ev(`!!__vb.wm.get('home')`));
  await sleep(300);
  await feed(30, () => at(640, 420, 'fist', S));
  await sleep(600);
  ok('fist closes it', await ev(`!__vb.wm.get('home')`));
  await away();
  await ev(`__vb.wm.focus(Y()); 1`); await sleep(1200);
  // 6. close with the X
  b = await R('.win .qx');
  await feed(40, () => at(b.x, b.y, 'point', S));
  await sleep(500);
  ok('X closes the window', await ev(`!Y()`));
  if (process.env.VR) console.log('twins', await ev(`document.querySelectorAll('#twins iframe, .twins iframe').length`));
};
