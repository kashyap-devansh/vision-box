/* COMPAT-01: a browser without CSS reflections (Firefox) can't show the right eye: VR box is off there, with the reason.
   Chromium has them, so its answer to CSS.supports is changed before the page loads.
   node test/cdp.mjs "http://127.0.0.1:8000/?nohands" 915 412 test/compat.mjs     (the start screen: no ?test) */
import {ok, until} from './check.mjs';
const SEL = `document.querySelector('#mVr')`;
export default async ({ev, send}) => {
  const load = async () => { await ev(`window.__old = 1; localStorage.setItem('vb.settings5', JSON.stringify({vr: true})); location.reload(); 1`).catch(() => {}); return until(ev, `!window.__old && ${SEL}?.classList.length + document.querySelector('#mHand')?.classList.length > 0`, 10000); };
  await until(ev, `location.protocol.startsWith('http') && document.readyState === 'complete'`);
  await load();
  ok('COMPAT-01 with reflections: VR box can be picked', await ev(`!${SEL}.disabled && ${SEL}.classList.contains('sel') && !/Needs/.test(${SEL}.textContent)`));
  await send('Page.addScriptToEvaluateOnNewDocument', {source: `{ const s = CSS.supports.bind(CSS); CSS.supports = (...a) => /box-reflect/.test(a[0]) ? false : s(...a); }`});
  await load();
  ok('COMPAT-01 without: VR box is disabled and says why (' + await ev(`${SEL}.textContent`) + ')', await ev(`${SEL}.disabled && /Needs Chrome or Safari/.test(${SEL}.textContent) && document.querySelector('#mHand').classList.contains('sel')`));
  await ev(`document.querySelector('#go').click(); 1`);
  ok('COMPAT-01 without: starts in hand mode', await until(ev, `document.body.classList.contains('running') && document.body.classList.contains('handheld') && !document.body.classList.contains('vr')`));
};
