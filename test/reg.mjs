/* Regression: the window controls with a fake hand. Run at 1280x720 (hand-held) or with VR=1 (two eyes). */
import {at} from './hand.mjs';
import {ok, until, boot, fakeHand} from './check.mjs';
const OUT = process.env.OUT;
export default async ({ev, shot, sleep}) => {
  await boot(ev, {vr: !!process.env.VR});
  await fakeHand(ev);
  await ev(`window.Y = () => __vb.wm.get('yt'); 1`);
  const S = 78;
  const R = sel => ev(`(() => { const b = document.querySelector(${JSON.stringify(sel)}); if (!b) return null; const r = b.getBoundingClientRect(); return {x: r.x + r.width / 2, y: r.y + r.height / 2, l: r.left, t: r.top, w: r.width, h: r.height}; })()`);
  const feed = async (n, fn) => { for (let i = 0; i < n; i++) { await ev(fn(i)); await sleep(33); } };
  /* Keep doing it until the app has got there (a slow computer draws only a few frames a second), 6 s at most. */
  const hold = async (n, fn, done) => { await feed(n, fn); for (let i = 0; i < 180 && !await ev(done); i++) await feed(1, () => fn(n - 1)); return ev(done); };
  const drag = `__vb.input.state === 'drag'`, idle = `!__vb.input.active`, over = (x, y) => `Math.hypot(__vb.ptr.x - ${x}, __vb.ptr.y - ${y}) < 3 && !!__vb.hud.hot`;
  const away = () => feed(10, () => at(60, 360, 'point', S));

  // 1. point and hold on + : closer
  let b = await R('.win [data-act="win.bigger"]');
  await hold(20, () => at(b.x, b.y, 'point', S), `Y().dk < 1`);
  ok('hold on + brings it closer (dk ' + await ev(`(Y().dk || 1).toFixed(2)`) + ')', await ev(`Y().dk < 1`));
  await away();
  // 2. pinch the grab handle and move right
  b = await R('.win .grab');
  const y0 = await ev(`Y().y.t`);
  await until(ev, `Y().y.idle && Y().p.idle && Y().d.idle && Y().sc.idle && Y().dk === Y().dkv`, 6000); b = await R('.win .grab');
  await hold(6, () => at(b.x, b.y, 'point', S), over(b.x, b.y));
  await hold(6, () => at(b.x, b.y, 'pinch', S), drag);
  await hold(12, i => at(b.x + i * 12, b.y, 'pinch', S), `Math.abs(Y().y.t - ${y0}) > 0.05`);
  ok('dragging by the grab handle', await ev(drag));
  await hold(6, () => at(b.x + 140, b.y, 'point', S), idle);
  const y1 = await ev(`Y().y.t`);
  ok('window moved (' + (y0 - y1).toFixed(3) + ')', Math.abs(y1 - y0) > 0.05);
  await away();
  // 3. pinch the frame (left edge) and move (the frame is narrow: wait until the window has stopped gliding)
  await until(ev, `Y().y.idle && Y().p.idle && Y().d.idle && Y().sc.idle`, 6000); await sleep(200);
  b = await R('.win.framed:has(.ythome), .win.framed:has(.ytbox)');
  const fx = b.l + 6, fy = b.y;
  await hold(8, () => at(fx, fy, 'point', S), `!!document.querySelector('.win.aim')`);
  ok('frame shows the aim outline', await ev(`!!document.querySelector('.win.aim')`));
  await hold(6, () => at(fx, fy, 'pinch', S), `__vb.input.active`);
  await hold(14, i => at(fx - i * 8, fy, 'pinch', S), drag);
  ok('dragging by the frame', await ev(drag));
  await hold(6, () => at(fx - 110, fy, 'point', S), idle);
  await away();
  // (the drags can leave the window low, its bar off the bottom of the screen: bring it back in front first)
  await ev(`__vb.wm.focus(Y()); 1`); await sleep(1200);
  // 4. follow pin
  b = await R('.win .follow');
  await hold(20, () => at(b.x, b.y, 'point', S), `!!Y().sticky`);
  ok('pin -> following you', await ev(`!!Y().sticky && document.querySelector('.win .follow').classList.contains('sel')`));
  await away();
  if (OUT) await shot(OUT + 'reg_' + (process.env.VR ? 'vr' : 'hh') + '.png');
  // 5. open palm -> apps grid, fist closes it
  await hold(30, () => at(640, 420, 'open', S), `!!__vb.wm.get('home')`);
  ok('open palm opens the apps grid', await ev(`!!__vb.wm.get('home')`));
  await sleep(300);
  await hold(30, () => at(640, 420, 'fist', S), `!__vb.wm.get('home')`);
  await sleep(600);
  ok('fist closes it', await ev(`!__vb.wm.get('home')`));
  await away();
  await ev(`__vb.wm.focus(Y()); 1`); await sleep(1200);
  // 6. close with the X
  b = await R('.win .qx');
  await hold(20, () => at(b.x, b.y, 'point', S), `!Y()`);
  ok('X closes the window', await ev(`!Y()`));
  if (process.env.VR) console.log('twins', await ev(`document.querySelectorAll('#twins iframe, .twins iframe').length`));
};
