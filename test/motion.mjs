/* TRK-06: on iPhone, Safari only shows the motion-sensor prompt if DeviceOrientationEvent.requestPermission() is
   called inside the tap itself (before anything is awaited). Chromium has no such prompt, so the function is stood
   in for, and a real click on Allow, then Start, checks when it gets called. Prints PASS / FAIL, exits non-zero on a failure.
   node test/cdp.mjs "http://127.0.0.1:8000/" 915 412 test/motion.mjs        (the start screen: no ?test) */
import {ok} from './check.mjs';

const click = async (send, ev, sel) => {
  const r = await ev(`(() => { const e = document.querySelector(${JSON.stringify(sel)}); e.scrollIntoView({block: 'center'});
    const b = e.getBoundingClientRect(); return {x: b.x + b.width / 2, y: b.y + b.height / 2, hit: document.elementFromPoint(b.x + b.width / 2, b.y + b.height / 2) === e}; })()`);
  if (!r.hit) console.log('  (the button is covered at its centre: the click may miss)');
  for (const type of ['mousePressed', 'mouseReleased']) await send('Input.dispatchMouseEvent', {type, x: r.x, y: r.y, button: 'left', clickCount: 1});
};

export default async ({ev, sleep, send}) => {
  for (const [answer, btn] of [['granted', '#go'], ['denied', '#tourBtn']]) {
    for (let i = 0; i < 50 && !(await ev('location.protocol').catch(() => '')).startsWith('http'); i++) await sleep(200);
    // Stand-in for Safari's requestPermission: record whether it was called inside the tap's own task.
    const {identifier} = await send('Page.addScriptToEvaluateOnNewDocument', {source: `(() => {
      delete window.RelativeOrientationSensor;   // (Safari has none)
      window.__perm = []; let inTap = false;
      addEventListener('click', () => { inTap = true; setTimeout(() => { inTap = false; }, 0); }, true);
      DeviceOrientationEvent.requestPermission = () => { __perm.push(inTap); return Promise.resolve(${JSON.stringify(answer)}); };
      window.__toasts = []; addEventListener('DOMContentLoaded', () => { new MutationObserver(() => { const t = document.querySelector('.toast')?.textContent; if (t && __toasts.at(-1) !== t) __toasts.push(t); })
        .observe(document.body, {subtree: true, childList: true, characterData: true}); }); })()`});
    await ev(`localStorage.clear(); localStorage.setItem('vb.settings5', JSON.stringify({vr: true})); location.reload(); 1`);
    await sleep(2500);
    await click(send, ev, '#allow');
    await sleep(1200);
    ok(`TRK-06 ${answer}: said on the start screen (${await ev(`document.querySelector('#pMot').textContent`)})`, await ev(`document.querySelector('#pMot').className === '${answer === 'granted' ? 'ok' : 'no'}'`));
    await click(send, ev, btn);
    await sleep(4500);
    const perm = await ev(`JSON.stringify(__perm)`);
    ok(`TRK-06 ${btn}: motion permission asked once, inside the tap (calls: ${perm})`, perm === '[true]');
    const toasts = await ev(`JSON.stringify(__toasts)`);
    if (answer === 'denied') ok(`TRK-06 denied: you're told motion was refused, not "No motion sensor" (${toasts})`, /motion/i.test(toasts) && /allow|denied|refused/i.test(toasts) && !/No motion sensor/.test(toasts));
    else ok(`TRK-06 granted: no "refused" message (${toasts})`, !/refused|denied/i.test(toasts));
    await send('Page.removeScriptToEvaluateOnNewDocument', {identifier});
    await ev(`location.href = location.origin + location.pathname; 1`); await sleep(1500);
  }
};
