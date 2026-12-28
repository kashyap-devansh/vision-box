/* INT-02: in a VR box a website can only be read, and the app says so; phone in hand it's a browser.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/reader.mjs */
import {ok, boot, fakeHand} from './check.mjs';
import {at} from './hand.mjs';
export default async ({ev, sleep, shot}) => {
  await boot(ev, {vr: true}); await fakeHand(ev);
  const label = async () => { await ev(`__vb.apps.openHome(); 1`); await sleep(300); const t = await ev(`document.querySelector('.app[data-app="browser"] .lbl').textContent`); await ev(`__vb.ctx.hideRing(); 1`); return t; };
  const vis = s => ev(`(r => r.width > 0 && r.height > 0)(__vb.wm.get('web').el.querySelector('${s}').getBoundingClientRect())`);
  ok('INT-02 VR box: called Reader', await label() === 'Reader');
  await ev(`for (const w of [...__vb.wm.wins.values()]) if (w.kind !== 'ui') __vb.wm.close(w); __vb.apps.openApp('browser'); 1`); await sleep(1800);
  if (process.env.OUT) await shot(process.env.OUT + 'reader.png');
  ok('INT-02 it says what works, and the splash says Reader too', await vis('.tip .vronly') && await ev(`/read and scroll/.test(__vb.wm.get('web').el.querySelector('.tip').textContent) && __vb.wm.get('web').el.querySelector('.sname').textContent === 'Reader'`));
  ok('INT-02 the tip is under the page, not over it (the right eye would not see it)', await ev(`(w => w.querySelector('.tip').getBoundingClientRect().top >= w.querySelector('.webview').getBoundingClientRect().bottom - 0.5)(__vb.wm.get('web').el)`));
  ok('INT-02 the top bar fits in one row', await ev(`(b => b.length === 6 && b.every(r => Math.abs(r.top + r.height / 2 - b[0].top - b[0].height / 2) < 3 && r.width > 8))([...__vb.wm.get('web').el.querySelectorAll('.tbar button')].map(b => b.getBoundingClientRect()))`));
  const before = await ev(`+__vb.wm.get('web').body.querySelector('.webview').dataset.sy || 0`);
  await ev(`__vb.acts['web.down'](__vb.wm.get('web').el.querySelector('[data-act="web.down"]')); 1`);
  ok('INT-02 and it does scroll', await ev(`+__vb.wm.get('web').body.querySelector('.webview').dataset.sy`) > before);
  const b = await ev(`(r => ({x: r.x + r.width / 2, y: r.y + r.height / 2}))(__vb.wm.get('web').el.querySelector('[data-act="web.hand"]').getBoundingClientRect())`);
  for (const t0 = Date.now(); Date.now() - t0 < 8000 && await ev(`__vb.S.vr`);) { await ev(at(b.x, b.y)); await sleep(33); }
  await sleep(900);
  ok('INT-02 Open in hand mode: over there, with the page still open', await ev(`!__vb.S.vr && document.body.classList.contains('handheld') && !!__vb.wm.get('web')`) && !await vis('.tip .vronly') && !await vis('[data-act="web.hand"]'));
  ok('INT-02 phone in hand: called Browser', await label() === 'Browser');
};
