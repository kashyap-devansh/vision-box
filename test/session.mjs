/* Exit and coming back, a camera that stops by itself, and the measurements log.
   node test/cdp.mjs "http://127.0.0.1:8000/?test" 915 412 test/session.mjs     (needs the hand model: no &nohands) */
import {ok, until, boot} from './check.mjs';
export default async ({ev, sleep, send}) => {
  // headless Chromium gives no wake lock: a stand-in
  await send('Page.addScriptToEvaluateOnNewDocument', {source: `Object.defineProperty(navigator, 'wakeLock', {value: {request: async () => ({released: false, async release() { this.released = true; }})}});`});
  await boot(ev, {vr: true, stats: true});
  await ev(`window.__toasts = []; new MutationObserver(() => { const t = document.querySelector('.toast')?.textContent; if (t && __toasts.at(-1) !== t) __toasts.push(t); })
    .observe(document.body, {subtree: true, childList: true, characterData: true}); 1`);
  const live = `__vb.cam.stream?.getVideoTracks()[0]?.readyState === 'live'`, moving = async () => {
    const t = await ev(`document.querySelector('#cam').currentTime`); return until(ev, `document.querySelector('#cam').currentTime !== ${t}`, 4000);
  };
  ok('running: camera on and hands read', await until(ev, `${live} && __vb.hands.fps > 0`, 40000));

  /* Telemetry: a row every 10 s, the overlay shows it, the file has it */
  ok('Telemetry: a row after 10 s', await until(ev, `__vb.tele.log.rows.length > 0`, 14000));
  const row = await ev(`__vb.tele.log.rows[0]`);
  ok('Telemetry: the row has frame times, dropped and long frames, hands and motion ' + JSON.stringify(row), row.frames > 10 && row.p50 > 0 && row.p95 >= row.p50 && row.p99 >= row.p95
    && row.dropped >= 0 && Array.isArray(row.long) && row.hands.on && row.hands.fps > 0 && row.hands.lat > 0 && row.sensor === 0);
  ok('Telemetry: shown on the screen', await ev(`!document.querySelector('#stats').hidden && /dropped \\d+/.test(document.querySelector('#stats').textContent)`));
  const js = JSON.parse(await ev(`__vb.tele.json({vr: true})`));
  ok(`Telemetry: the file parses and has the rows (${js.rows.length})`, js.rows.length >= 1 && js.app === 'VisionBox' && js.screen.length === 3);
  const st = await ev(`import('./js/telemetry.js').then(m => m.frameStats([...Array(97).fill(1000 / 60), 50, 50, 100]))`);
  ok('Telemetry: 100 made-up frames at 60 Hz with gaps of 50, 50 and 100 ms = 9 dropped ' + JSON.stringify(st), st.hz === 60 && st.dropped === 9 && st.p50 === 16.7 && st.p99 === 100);
  const slow = await ev(`import('./js/telemetry.js').then(m => m.frameStats(Array(50).fill(1000 / 30), 60))`);
  ok(`Telemetry: a 60 Hz screen drawn at 30 a second counts as half dropped (${slow.hz} Hz, ${slow.dropped} of 100)`, slow.hz === 60 && slow.dropped === 50);

  /* PERF-07: nothing keeps running after Exit, and Start brings it back */
  ok('PERF-07 while running the screen is kept awake', await ev(`!!__vb.wake && !__vb.wake.released`));
  await ev(`window.__tr = __vb.cam.stream.getVideoTracks()[0]; window.__wk = __vb.wake; __vb.acts.exit(); 1`);
  await sleep(1500);
  const n0 = await ev(`(window.__n = 0, window.__or = __vb.hands.onResult, __vb.hands.onResult = (...a) => { __n++; __or(...a); }, 1)`);
  await sleep(1500);
  ok('PERF-07 after Exit the camera is off', await ev(`__tr.readyState === 'ended' && !__vb.cam.stream && !document.querySelector('#cam').srcObject`));
  ok('PERF-07 after Exit no hands are read (fps ' + await ev(`__vb.hands.fps`) + ')', n0 && await ev(`__vb.hands.fps === 0 && __n === 0 && !__vb.hands.on`));
  ok('PERF-07 after Exit the screen may sleep again', await ev(`!__vb.wake && __wk.released`));
  const go = await ev(`(() => { const e = document.querySelector('#go'); e.scrollIntoView({block: 'center'}); const b = e.getBoundingClientRect(); return {x: b.x + b.width / 2, y: b.y + b.height / 2}; })()`);
  for (const type of ['mousePressed', 'mouseReleased']) await send('Input.dispatchMouseEvent', {type, x: go.x, y: go.y, button: 'left', clickCount: 1});
  ok('PERF-07 Start again: camera, hands and wake lock come back', await until(ev, `${live} && __vb.wake && !__vb.wake.released && __n > 3 && __vb.hands.fps > 0`, 15000) && await moving());
  // Exit while the camera is still starting must not leave it on
  await ev(`(() => { const g = navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices); window.__late = null;
    navigator.mediaDevices.getUserMedia = async c => { const s = await g(c); await new Promise(r => setTimeout(r, 800)); __late = s; return s; };
    window.__gum = () => { navigator.mediaDevices.getUserMedia = g; }; __vb.ctx.apply('res'); setTimeout(() => __vb.acts.exit(), 200); return 1; })()`);
  await until(ev, `__late`, 5000); await sleep(500);
  ok('PERF-07 Exit while the camera is starting: it is let go', await ev(`__late.getTracks().every(t => t.readyState === 'ended') && !__vb.cam.stream`));
  await ev(`__gum(); document.querySelector('#go').click(); 1`);
  await until(ev, `${live} && !document.querySelector('#eye').classList.contains('nocam')`, 8000); await sleep(3200);

  /* ARCH-02: the phone takes the camera away (stop() fires no event by itself, so it's sent by hand) */
  const lose = () => ev(`(() => { const t = __vb.cam.stream.getVideoTracks()[0]; t.stop(); t.dispatchEvent(new Event('ended')); return 1; })()`);
  await lose(); await sleep(1200);
  ok('ARCH-02 camera lost: said so, no frozen picture (' + await ev(`document.querySelector('.toast').textContent + ' / ' + document.querySelector('#chipT').textContent`) + ')',
    await ev(`__vb.cam.lost && /camera stopped/i.test(document.querySelector('.toast').textContent) && /Camera stopped/.test(document.querySelector('#chipT').textContent) && document.querySelector('#eye').classList.contains('nocam')`));
  await ev(`document.dispatchEvent(new Event('visibilitychange')); 1`);   // back from the other app
  ok('ARCH-02 the page shown again: the picture resumes', await until(ev, `!__vb.cam.lost && ${live} && !document.querySelector('#eye').classList.contains('nocam')`, 6000) && await moving());
  await sleep(3200);
  await lose(); await sleep(300);
  for (const type of ['mousePressed', 'mouseReleased']) await send('Input.dispatchMouseEvent', {type, x: 250, y: 200, button: 'left', clickCount: 1});
  ok('ARCH-02 a tap brings it back too', await until(ev, `!__vb.cam.lost && ${live} && !document.querySelector('#eye').classList.contains('nocam')`, 6000) && await moving());
  // the browser's own page switch, camera fine: it isn't restarted for nothing
  await ev(`window.__s = __vb.cam.stream; document.dispatchEvent(new Event('visibilitychange')); 1`); await sleep(2500);
  ok('ARCH-02 page shown again with a working camera: left alone', await ev(`__vb.cam.stream === __s && ${live}`));
};
