/* PERF-02: working out what the cursor is on costs no extra style / layout passes (the browser does one per frame by
   itself), also while a window glides; and it still finds the right button.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/pointing.mjs */
import {ok, boot, fakeHand} from './check.mjs';
import {install} from './hand.mjs';
export default async ({ev, sleep, send}) => {
  await boot(ev, {vr: true});
  await fakeHand(ev); await ev(install);
  await ev(`__vb.apps.openApp('clock'); 1`); await sleep(5000);
  await send('Performance.enable');
  const met = async () => Object.fromEntries((await send('Performance.getMetrics')).metrics.map(m => [m.name, m.value]));
  const sweep = async (name, extra = '', fades = false) => {
    const a = await met();
    // the finger circles over the window's buttons for 4 s; elementFromPoint calls are counted
    const r = await ev(`new Promise(res => {
      const e0 = document.elementFromPoint.bind(document), t0 = performance.now(); let n = 0, asks = 0, most = 0, now = 0, on = new Set();
      document.elementFromPoint = (x, y) => { asks++; now++; return e0(x, y); };
      const step = () => {
        const t = (performance.now() - t0) / 1000; n++; most = Math.max(most, now); now = 0;
        ${extra}
        __at(250 + 120 * Math.cos(t * 2.4), 205 + 85 * Math.sin(t * 3.1));
        const h = document.querySelector('.hover'); if (h) on.add(h);
        if (t < 4) requestAnimationFrame(step); else { delete document.elementFromPoint; res({n, asks, most, on: on.size}); }
      };
      requestAnimationFrame(step); })`);
    const b = await met(), per = k => (b[k] - a[k]) / r.n;
    const s = per('RecalcStyleCount'), l = per('LayoutCount');
    if (fades) { console.log(`  ${name}: ${s.toFixed(2)} style and ${l.toFixed(2)} layout passes a frame`); return; }
    // One a frame is the browser's own. The app's once-a-second jobs (status chip, right-eye copies) add a few however
    // many frames there are, so what's over is counted per second, not per frame: a slow computer draws fewer frames.
    const more = k => Math.max(0, b[k] - a[k] - r.n) / 4;
    ok(`PERF-02 ${name}: ${s.toFixed(2)} style and ${l.toFixed(2)} layout passes a frame over ${r.n} frames, ${more('RecalcStyleCount').toFixed(1)} and ${more('LayoutCount').toFixed(1)} a second more than one a frame (want under 2.5)`, more('RecalcStyleCount') < 2.5 && more('LayoutCount') < 2.5);
    ok(`PERF-02 ${name}: at most ${r.most} questions to the page in a frame (want 5 or fewer), ${r.on} things highlighted on the way`, r.most <= 5 && r.on > 3);
    console.log(`  a frame: scripts ${(per('ScriptDuration') * 1000).toFixed(2)}, style ${(per('RecalcStyleDuration') * 1000).toFixed(2)}, layout ${(per('LayoutDuration') * 1000).toFixed(2)} ms over ${r.n} frames`);
  };
  // The short fades of a button lighting up cost a pass of their own (the browser moves them on before the frame starts,
  // whoever asks first pays for it): counted without them, and printed with them.
  await sweep('cursor moving, with the hover fades', '', true);
  await ev(`(() => { const s = document.createElement('style'); s.id = 'nofade'; s.textContent = '*,*::before,*::after{transition:none!important}'; document.head.append(s); return 1; })()`);
  await sleep(300);
  await sweep('cursor moving');
  await sweep('cursor moving, window gliding', `if (n % 25 === 1) __vb.wm.nudgeDist(__vb.wm.get('yt'), n % 50 === 1 ? -1 : 1);`);

  await ev(`document.querySelector('#nofade').remove(); 1`);

  /* Easier-to-hit buttons still work: beside a small button the button is chosen; on another window it isn't. */
  await ev(`__vb.wm.close(__vb.wm.get('clock')); __vb.wm.get('yt').dk = 1; __vb.wm.focus(__vb.wm.get('yt')); 1`); await sleep(1500);
  const at = async (x, y) => { 
    for (let i = 0; i < 60; i++) {   // until the cursor (it glides) has arrived, then a little longer; not so long that holding still clicks
      await ev(`__at(${x}, ${y}); 1`); await sleep(33);
      if (await ev(`Math.hypot(__vb.eye().eyeX + __vb.ptr.x - ${x}, __vb.ptr.y - ${y}) < 1.5`)) break;
    }
    await sleep(150); await ev(`__at(${x}, ${y}); 1`); await sleep(100);
    return ev(`document.querySelector('.hover')?.dataset.act || ''`); };
  const plus = await ev(`(() => { const r = document.querySelector('.win [data-act="win.bigger"]').getBoundingClientRect(); return {x: r.x + r.width / 2, y: r.y + r.height / 2, b: r.bottom}; })()`);
  const away = () => at(60, 300);
  await away();
  let g = await at(plus.x, plus.y); ok(`PERF-02 on the + button: chosen (${g || 'nothing'})`, g === 'win.bigger'); await away();
  g = await at(plus.x, plus.b + 14); ok(`PERF-02 14 px below the + button: still chosen (${g || 'nothing'})`, g === 'win.bigger'); await away();
  g = await at(plus.x, plus.b + 34); ok(`PERF-02 34 px below it: not chosen (${g || 'nothing'})`, g !== 'win.bigger'); await away();
  // the + button covered by a panel in front of it: never chosen through the panel
  await ev(`(() => { const d = document.createElement('div'); d.id = 'cover'; d.style.cssText = 'position:absolute;left:${plus.x - 60}px;top:${plus.y - 40}px;width:120px;height:90px;margin-left:-' + __vb.eye().eyeX + 'px;background:#333'; document.querySelector('#ui').append(d); return 1; })()`);
  g = await at(plus.x, plus.b + 8); ok(`PERF-02 a button covered by a panel isn't chosen through it (${g || 'nothing'})`, g !== 'win.bigger');
};
