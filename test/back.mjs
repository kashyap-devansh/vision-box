/* COMPAT-04: Android's Back opens the menu instead of leaving, and full screen that ended can be brought back.
   node test/cdp.mjs "http://127.0.0.1:8000/?nohands" 915 412 test/back.mjs     (the start screen, real clicks) */
import {ok, until} from './check.mjs';
export default async ({ev, sleep, send}) => {
  await until(ev, `location.protocol.startsWith('http') && document.readyState === 'complete'`);
  await ev(`localStorage.setItem('vb.settings5', '{"vr":true,"hands":false}'); location.href = location.pathname + '?test&nohands&second'; 1`); await sleep(1500);
  await until(ev, `/second/.test(location.search) && window.__vb?.wm.get('yt')`, 15000); await sleep(1500);
  await ev(`__vb.acts.exit(); 1`); await sleep(500);   // (with ?test it starts by itself; this is about the real Start button)
  const click = async sel => { const r = await ev(`(() => { const e = document.querySelector('${sel}'); e.scrollIntoView({block: 'center'}); const b = e.getBoundingClientRect(); return {x: b.x + b.width / 2, y: b.y + b.height / 2}; })()`);
    for (const type of ['mousePressed', 'mouseReleased']) await send('Input.dispatchMouseEvent', {type, ...r, button: 'left', clickCount: 1}); };
  const back = async () => { const h = await send('Page.getNavigationHistory'); await send('Page.navigateToHistoryEntry', {entryId: h.entries[h.currentIndex - 1].id}); await sleep(900); };
  const run = `document.body.classList.contains('running')`, menu = `!document.querySelector('#menu').hidden`;
  await click('#go'); await until(ev, `${run} && document.querySelector('.ythome')`, 10000); await sleep(800);
  ok('COMPAT-04 Start: full screen', await ev(`!!document.fullscreenElement && document.querySelector('#fs').hidden`));
  await back(); ok('COMPAT-04 Back: the menu opens, still in the app', await ev(`${run} && ${menu} && /second/.test(location.search)`));
  await ev(`__vb.ctx.toggleMenu(false); 1`); await sleep(200);
  await back(); ok('COMPAT-04 Back again after closing it: opens again', await ev(`${run} && ${menu}`));
  await ev(`document.exitFullscreen(); 1`); await sleep(600);
  ok('COMPAT-04 full screen ended: a button to return', await ev(`document.querySelector('#fs').getBoundingClientRect().height > 40 && document.elementFromPoint(457, document.querySelector('#fs').getBoundingClientRect().y + 20).id === 'fs'`));
  await click('#fs'); ok('COMPAT-04 a tap on it returns, and it goes away', await until(ev, `document.fullscreenElement && document.querySelector('#fs').hidden`, 3000));
  await back(); ok('COMPAT-04 Back with the menu open: the start screen', await ev(`!${run} && !document.querySelector('#start').hidden && document.querySelector('#fs').hidden && /second/.test(location.search)`));
  await back(); ok('COMPAT-04 from the start screen Back leaves as usual', !await ev(`/second/.test(location.search)`));
};
