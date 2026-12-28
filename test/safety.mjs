/* UX-02: the safety notice is there, and cinema mode never hides the room.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/safety.mjs */
import {ok, until, boot, fakeHand} from './check.mjs';
import {at} from './hand.mjs';
export default async ({ev, sleep, shot}) => {
  await boot(ev, {vr: true}); await fakeHand(ev);
  const cam = () => ev(`getComputedStyle(document.querySelector('#cam')).filter`), bright = f => f === 'none' ? 1 : +f.match(/brightness\(([\d.]+)/)?.[1];
  await ev(`document.body.classList.add('cinema'); 1`); await sleep(1000);
  const f = await cam(); ok(`UX-02 cinema mode: the room at ${Math.round(bright(f) * 100)} % brightness (want 30 or more)`, bright(f) >= 0.3 && bright(f) < 1);
  for (let i = 0; i < 12; i++) { await ev(at(200, 250, 'open')); await sleep(33); }
  ok('UX-02 a hand up: shown as it is', await until(ev, `getComputedStyle(document.querySelector('#cam')).filter === 'none'`, 1500));
  await ev(`__vb.onHands([], performance.now()); 1`); await sleep(3000);
  ok('UX-02 hand gone: dimmed again', bright(await cam()) < 1);
  await ev(`document.body.classList.remove('cinema'); __vb.apps.openTour(); 1`); await sleep(1500);
  if (process.env.OUT) await shot(process.env.OUT + 'safe_tour.png');
  ok('UX-02 the tutorial starts with it, and it fits', await ev(`(() => { const e = document.querySelector('.tour .safe'), r = e?.getBoundingClientRect(), b = document.querySelector('.tour .tbtns').getBoundingClientRect(), h = [...document.querySelectorAll('.tour .hint')].at(-1).getBoundingClientRect(); return /seated/.test(e.textContent) && r.height > 0 && h.bottom <= b.top + 1; })()`));
  await ev(`__vb.acts.exit(); 1`); await sleep(500);
  if (process.env.OUT) await shot(process.env.OUT + 'safe_start.png');
  ok('UX-02 on the start screen, above the Start button', await ev(`(() => { const e = document.querySelector('#start .safe'), r = e.getBoundingClientRect(); return r.height > 20 && r.width > 200 && r.bottom < document.querySelector('#go').getBoundingClientRect().top; })()`));
};
