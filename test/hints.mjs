/* Light hints: covering the camera says so within 3 s; and the click sounds: heard, soft and short. The camera is
   a drawing the test controls. node test/cdp.mjs "http://127.0.0.1:8000/?test" 915 412 test/hints.mjs   (needs the hand model) */
import {ok, until, boot} from './check.mjs';
export default async ({ev, sleep, send}) => {
  await send('Page.addScriptToEvaluateOnNewDocument', {source: `(() => { window.__cam = 'room';
    const c = document.createElement('canvas'), x = c.getContext('2d'); c.width = 640; c.height = 360; let n = 0;
    setInterval(() => { n++; const L = {room: [150, 60], dark: [26, 18], covered: [4, 2], night: [10, 2]}[__cam]; for (let i = 0; i < 16; i++) { const v = L[0] + (i % 3 - 1) * L[1] + (n % 2); x.fillStyle = 'rgb(' + [v, v, v].map(Math.round) + ')'; x.fillRect((i % 4) * 160, (i >> 2) * 90, 160, 90); } }, 33);
    MediaDevices.prototype.getUserMedia = async () => c.captureStream(30);
    window.__toasts = []; addEventListener('DOMContentLoaded', () => new MutationObserver(() => { const t = document.querySelector('.toast')?.textContent; if (t && __toasts.at(-1)?.[0] !== t) __toasts.push([t, performance.now()]); }).observe(document.body, {subtree: true, childList: true, characterData: true})); })()`});
  await boot(ev, {vr: true});
  ok('hands are read', await until(ev, `__vb.hands.fps > 0`, 40000)); await sleep(4000);
  const said = re => ev(`__toasts.filter(t => ${re}.test(t[0])).map(t => t[1])`), COV = '/sees nothing/', DARK = '/More light/';
  ok('Hints: a normal room: none', !(await said(COV)).length && !(await said(DARK)).length);
  let t0 = await ev(`(__cam = 'covered', performance.now())`);
  await until(ev, `__toasts.some(t => ${COV}.test(t[0]))`, 6000); let a = await said(COV);
  ok(`Hints: camera covered: said after ${a.length ? ((a[0] - t0) / 1000).toFixed(1) : '-'} s (want under 3)`, a.length === 1 && a[0] - t0 < 3000);
  await sleep(2500); await ev(`__cam = 'room'; 1`); await sleep(1500); await ev(`__cam = 'covered'; 1`); await sleep(2500);
  ok('Hints: not said again right away', (await said(COV)).length === 1);
  await ev(`__cam = 'dark'; 1`); const d = await until(ev, `__toasts.some(t => ${DARK}.test(t[0]))`, 9000);
  ok('Hints: a dark room: more light', d);
  const s = await ev(`import('./js/sound.js').then(async m => { const o = {}; for (const k of ['click', 'grab']) { const c = new OfflineAudioContext(1, 22050, 44100); m.tick(c, 0.1, k); const d = (await c.startRendering()).getChannelData(0); let peak = 0, first = -1, last = 0; d.forEach((v, i) => { v = Math.abs(v); if (v > peak) peak = v; if (v > 0.002) { if (first < 0) first = i; last = i; } }); o[k] = {peak: +peak.toFixed(3), ms: Math.round((last - first) / 44.1)}; } return o; })`);
  ok(`Sounds: soft and short (click ${s.click.peak} loud, ${s.click.ms} ms; grab ${s.grab.peak}, ${s.grab.ms} ms)`, Object.values(s).every(x => x.peak > 0.03 && x.peak < 0.12 && x.ms > 10 && x.ms < 90));
  // in the app: one click, one sound; none when switched off
  await ev(`window.__osc = 0; { const c = BaseAudioContext.prototype.createOscillator; BaseAudioContext.prototype.createOscillator = function () { __osc++; return c.call(this); }; } import('./js/sound.js').then(m => m.wake()); 1`); await sleep(300);
  const click = async () => { const b = await ev(`(r => ({x: r.x + r.width / 2, y: r.y + r.height / 2}))(__vb.wm.get('yt').el.querySelector('[data-act="win.bigger"]').getBoundingClientRect())`); for (const type of ['mousePressed', 'mouseReleased']) await send('Input.dispatchMouseEvent', {type, x: b.x, y: b.y, button: 'left', clickCount: 1}); await sleep(900); return ev(`__osc`); };
  const one = await click(); await ev(`__vb.S.sounds = false; 1`); const two = await click();
  ok(`Sounds: one per click (${one}), none when switched off (${two - one})`, one === 1 && two === 1);
};
