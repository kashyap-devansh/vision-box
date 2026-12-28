/* PERF-05: the phone can't keep up: quality goes down step by step and comes back. The rule on its own, with half an
   hour of made-up frames; then the steps in the app.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&gov" 915 412 test/governor.mjs     (needs the hand model) */
import {ok, until, boot} from './check.mjs';
export default async ({ev, sleep}) => {
  await boot(ev, {vr: true, glass: true, stats: true});
  /* A phone that heats up: a frame takes 11 ms of work with everything on; each step saves 1.5; from minute 5 to 20 heat
     makes all of it up to 2.2 times slower. A frame is shown on the next 16.7 ms tick it's ready for. */
  const soak = await ev(`import('./js/governor.js').then(({Governor, SLOW}) => { const run = steps => { const log = []; let t = 0, seed = 9, late = 0, n = 0, worst = 0; const rnd = () => (seed = seed * 16807 % 2147483647) / 2147483647;
    const g = new Governor(Array.from({length: steps}, (_, i) => ({name: 's' + i, can: () => true, on() {}, off() {}})), a => log.push([Math.round(t / 1000), a.length]));
    while (t < 1800e3) { const m = t / 60e3, heat = m < 5 || m > 22 ? 1 : m < 8 ? 1 + 1.2 * (m - 5) / 3 : m < 20 ? 2.2 : 2.2 - 1.2 * (m - 20) / 2;
      const work = (11 - 1.8 * g.active.length) * heat * (0.9 + 0.2 * rnd()), gap = Math.ceil(work / 16.7) * 16.7; t += gap; n++; if (gap > SLOW) late++; g.frame(gap); }
    return {log, late: late / n, end: g.active.length}; }; return {with: run(5), without: run(0)}; })`);
  ok(`PERF-05 30 minutes, hot from 5 to 20: ${(soak.with.late * 100).toFixed(1)} % late frames (${(soak.without.late * 100).toFixed(1)} % without), all quality back at the end (steps ${soak.with.log.map(l => l.join('s:')).join(' ')})`, soak.with.late < 0.05 && soak.without.late > 0.3 && soak.with.end === 0);
  ok(`PERF-05 it doesn't go up and down for ever: ${soak.with.log.length} changes`, soak.with.log.length <= 24);
  const calm = await ev(`import('./js/governor.js').then(({Governor}) => { let n = 0; const g = new Governor([{name: 'a', can: () => true, on() {}, off() {}}], () => n++);
    for (let i = 0; i < 20000; i++) g.frame(i % 300 === 0 ? 120 : i % 40 === 0 ? 33.4 : 16.7); for (let i = 0; i < 20; i++) { g.frame(5000); g.frame(60); } return n; })`);
  ok('PERF-05 a hiccup now and then, or coming back to the page, changes nothing', calm === 0);

  /* In the app (this browser is always slow): every step does its thing, and is undone */
  const st = () => ev(`({off: __vb.gov.active.map(s => s.name), glass: document.body.classList.contains('glass'), w: __vb.hands.inW, every: __vb.hands.every, web: document.querySelectorAll('#twins .twinbox iframe').length})`);
  await until(ev, `__vb.hands.ready && __vb.hands.on`, 40000);
  await ev(`__vb.gov.frame = () => {}; while (__vb.gov.active.length) __vb.gov.up(); __vb.S.glass = true; __vb.ctx.apply('glass'); __vb.apps.openApp('browser'); 1`);
  await until(ev, `document.querySelectorAll('#twins .twinbox iframe').length > 0`, 8000);
  const a = await st(); await ev(`for (let i = 0; i < 7; i++) __vb.gov.down(); 1`); await sleep(1200); const b = await st();
  ok(`PERF-05 all steps: ${b.off.join(' → ')}`, b.off.join() === 'glass,hand picture,web copies,hand rate,advice' && a.glass && !b.glass && b.w === 384 && b.every === 2 && a.web === 1 && b.web === 0);
  ok('PERF-05 shown in the chip (' + await ev(`document.querySelector('#chipT').textContent`) + ')', await ev(`/Lighter 5/.test(document.querySelector('#chipT').textContent)`));
  ok('PERF-05 hands are still read, from the smaller picture', await ev(`(t => new Promise(r => { const i = setInterval(() => { if (__vb.hands.lastT > t) { clearInterval(i); r(true); } }, 100); setTimeout(() => r(false), 6000); }))(performance.now())`));
  ok('PERF-05 the settings themselves are left alone', await ev(`__vb.S.glass && __vb.S.twinWeb && JSON.parse(localStorage.getItem('vb.settings5')).glass`));
  await ev(`for (let i = 0; i < 5; i++) __vb.gov.up(); 1`); await until(ev, `document.querySelectorAll('#twins .twinbox iframe').length > 0`, 8000); const c = await st();
  ok('PERF-05 and all of it comes back', !c.off.length && c.glass && c.w === 0 && c.every === 1 && c.web === 1);
  ok('PERF-05 the steps are in the measurements log', await ev(`JSON.parse(__vb.tele.json({})).notes.filter(n => n.step === 'slower').length >= 5`));
};
