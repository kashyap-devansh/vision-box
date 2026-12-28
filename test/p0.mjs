/* Checks for the P0 fixes in FIXES.md (INT-01, TRK-01, ARCH-01; the video sync of STR-01 is test/sync.mjs).
   Prints PASS / FAIL per check and exits non-zero if any fails.
   VR box:  node test/cdp.mjs "http://127.0.0.1:8000/?test" 915 412 test/p0.mjs
   Needs hand tracking to load (no &nohands): the worker check kills the hand worker and waits for it to come back. */
import {ok, boot} from './check.mjs';

export default async ({ev, sleep}) => {
  await boot(ev, {vr: true});

  /* INT-01: in a VR box every on-screen button is inside the camera picture (the only place a fingertip can be). */
  const outside = () => ev(`(() => {
    const c = document.querySelector('#cam').getBoundingClientRect(), bad = [];
    for (const b of document.querySelectorAll('#ui [data-act]')) {
      const r = b.getBoundingClientRect();
      if (!r.width || !b.offsetParent) continue;   // hidden
      const sc = b.closest('[data-scroll]')?.getBoundingClientRect();
      if (sc && (r.bottom <= sc.top || r.top >= sc.bottom)) continue;   // scrolled out of view (scroll it to reach it)
      const top = sc ? Math.max(r.top, sc.top) : r.top, bot = sc ? Math.min(r.bottom, sc.bottom) : r.bottom;   // the part you see
      if (top < c.top - 0.5 || bot > c.bottom + 0.5) bad.push((b.id || b.dataset.act) + ' ' + Math.round(r.top) + '-' + Math.round(r.bottom));
    }
    for (const s of ['#menu', '.dbar']) {   // the panels themselves (the menu's list scrolls inside it)
      const e = document.querySelector('#ui ' + s), r = e?.getBoundingClientRect();
      if (r?.width && e.offsetParent && (r.top < c.top - 0.5 || r.bottom > c.bottom + 0.5)) bad.push(s + ' ' + Math.round(r.top) + '-' + Math.round(r.bottom));
    }
    return 'cam ' + Math.round(c.top) + '-' + Math.round(c.bottom) + (bad.length ? ' outside: ' + bad.join(', ') : '');
  })()`);
  let r = await outside();
  ok('INT-01 HUD buttons inside the camera picture (' + r + ')', !r.includes('outside'));
  await ev(`__vb.ctx.toggleMenu(true); 1`); await sleep(400);
  r = await outside();
  ok('INT-01 menu inside the camera picture (' + r + ')', !r.includes('outside'));
  await ev(`__vb.ctx.toggleMenu(false); __vb.ctx.setMode('draw'); 1`); await sleep(400);
  r = await outside();
  ok('INT-01 drawing bar inside the camera picture (' + r + ')', !r.includes('outside'));
  await ev(`__vb.ctx.setMode('ui'); 1`); await sleep(300);
  // and at a smaller world size, where the picture is smaller still
  await ev(`__vb.S.world = 0.45; __vb.ctx.apply('world'); 1`); await sleep(400);
  r = await outside();
  ok('INT-01 buttons follow the picture at 45% world size (' + r + ')', !r.includes('outside'));
  await ev(`__vb.S.world = 0.6; __vb.ctx.apply('world'); 1`); await sleep(300);

  // ...without covering the buttons of the window in front of you (YouTube's home, then a playing video)
  const covers = () => ev(`(() => {
    const hud = [...document.querySelectorAll('#ui > [data-act], .dock [data-act]')].filter(b => b.offsetParent).map(b => [b.id || b.dataset.act, b.getBoundingClientRect()]), out = [];
    for (const b of __vb.wm.get('yt').el.querySelectorAll('[data-act],[data-grab],[data-seek]')) {
      const q = b.getBoundingClientRect(), sc = b.closest('[data-scroll]')?.getBoundingClientRect(); if (!q.width) continue;
      const r = {left: q.left, right: q.right, top: Math.max(q.top, sc?.top ?? -1e9), bottom: Math.min(q.bottom, sc?.bottom ?? 1e9)};   // (the part you see)
      if (r.bottom <= r.top) continue;
      for (const [id, h] of hud) if (r.left < h.right && r.right > h.left && r.top < h.bottom && r.bottom > h.top) out.push(id + ' covers ' + (b.dataset.act || 'grab/seek'));
    }
    return out.join(', ');
  })()`);
  r = await covers();
  ok("INT-01 buttons don't cover YouTube home" + (r ? ' (' + r + ')' : ''), !r);
  await ev(`__vb.apps.playYT('dQw4w9WgXcQ'); 1`); await sleep(2500);
  r = await covers();
  ok("INT-01 buttons don't cover a playing video" + (r ? ' (' + r + ')' : ''), !r);

  // End to end: a fingertip (only where the camera can see it) points at Apps and holds still: the apps grid opens.
  const {at} = await import('./hand.mjs');
  // (in the dock, so look down a little)
  await ev(`__vb.head.pitch = -18 * Math.PI / 180; 1`); await sleep(1500);
  const b = await ev(`(() => { const r = document.querySelector('.dock [data-act="menu"]').getBoundingClientRect(); return {x: r.x + r.width / 2, y: r.y + r.height / 2}; })()`);
  const lm = await ev(`__vb.toLm(${b.x} - __vb.eye().eyeX, ${b.y})`);
  ok(`INT-01 Apps button is where a camera can see a fingertip (norm ${lm.x.toFixed(2)}, ${lm.y.toFixed(2)})`, lm.x >= 0 && lm.x <= 1 && lm.y >= 0 && lm.y <= 1);
  await ev(`__vb.hands.onResult = () => {}; __vb.setMirror(false); 1`);
  // (held until it opens, 8 s at most: on a slow computer drawing few frames a second, the hold takes longer to fill)
  for (const t0 = Date.now(); Date.now() - t0 < 8000 && !await ev(`__vb.ring.on`);) { await ev(at(b.x, b.y, 'point', 78)); await sleep(33); }
  ok('INT-01 point and hold on Apps opens the apps grid', await ev(`__vb.ring.on`));
  await ev(`__vb.ctx.hideRing(); __vb.onHands([], performance.now()); __vb.head.pitch = 0; 1`); await sleep(600);

  /* TRK-01: turning at a steady 30°/s, the view keeps up with the motion sensor (no smoothing lag); held still with
     tiny sensor jitter, the picture doesn't move at all. (Headless has no motion sensor: the desktop look controls
     stand in for it, through the same code path into the camera.) */
  const src = await ev(`__vb.head.src`);
  const turn = await ev(`new Promise(res => {
    const h = __vb.head, cam = __vb.camera, lag = [];
    let last = performance.now(), n = 0;
    const step = now => {
      const dt = (now - last) / 1000; last = now;
      if (n > 20) lag.push(cam.quaternion.angleTo(h.q) * 180 / Math.PI);   // after the main loop drew this frame
      h.yaw += 30 * Math.PI / 180 * dt;                                    // next frame's head
      if (++n < 140) requestAnimationFrame(step); else res(lag);
    };
    requestAnimationFrame(step);
  })`);
  const mean = turn.reduce((a, b) => a + b, 0) / turn.length, max = Math.max(...turn), p95 = turn.toSorted((a, b) => a - b)[Math.floor(turn.length * 0.95)];   // (one frame after a stall of the computer may be off)
  ok(`TRK-01 view keeps up with a 30°/s head turn (${src}; lag mean ${mean.toFixed(3)}°, p95 ${p95.toFixed(3)}°, max ${max.toFixed(3)}° over ${turn.length} frames)`, mean < 0.05 && p95 < 0.1);
  await sleep(600);   // settle
  const still = await ev(`new Promise(res => {
    const h = __vb.head, cam = __vb.camera, y0 = h.yaw, q0 = cam.quaternion.clone();
    let n = 0, moved = 0;
    const step = () => {
      h.yaw = y0 + (Math.random() - 0.5) * 0.06 * Math.PI / 180;   // ±0.03° of jitter
      moved = Math.max(moved, cam.quaternion.angleTo(q0) * 180 / Math.PI);
      if (++n < 90) requestAnimationFrame(step); else { h.yaw = y0; res(moved); }
    };
    requestAnimationFrame(step);
  })`);
  ok(`TRK-01 still phone with ±0.03° jitter: picture doesn't move (max ${still.toFixed(4)}°)`, still < 0.001);

  /* ARCH-01: the hand worker dies (killed the way a crash or out-of-memory would: no error, no message): tracking
     notices, restarts, and camera frames are answered again. Then a model that fails on every frame is restarted. */
  for (let i = 0; i < 60 && !(await ev(`__vb.hands.ready && __vb.hands.mode === 'worker' && !!__vb.hands.lastT`)); i++) await sleep(500);
  const st0 = await ev(`JSON.stringify({ready: __vb.hands.ready, mode: __vb.hands.mode, delegate: __vb.hands.delegate})`);
  ok('ARCH-01 hand tracking running in the worker (' + st0 + ')', await ev(`__vb.hands.ready && __vb.hands.mode === 'worker'`));
  await ev(`window.__st = []; const f = __vb.hands.onStatus; __vb.hands.onStatus = s => { __st.push([s, Math.round(performance.now())]); f(s); }; 1`);
  const t0 = await ev(`(window.__kill = performance.now(), __vb.hands.wk.terminate(), Math.round(__kill))`);
  let back = 0;
  for (let i = 0; i < 80; i++) {
    await sleep(250);
    if (await ev(`__vb.hands.ready && __vb.hands.lastT > __kill + 100`)) { back = await ev(`Math.round(__vb.hands.lastT - __kill)`); break; }
  }
  const sts = await ev(`JSON.stringify(__st.map(([s, t]) => s + '@' + (t - Math.round(__kill)) + 'ms'))`);
  ok(`ARCH-01 killed worker: restarted and answering again after ${back || 'never'} ms (${sts})`, back > 0 && back < 20000);
  ok('ARCH-01 chip said so while restarting', await ev(`__st.some(s => s[0] === 'restarting')`));
  // a model that fails on every frame
  await ev(`__st.length = 0; for (let i = 0; i < 30; i++) __vb.hands.got([], performance.now(), 0, 'test failure'); 1`);
  await sleep(300);
  ok('ARCH-01 30 failed frames in a row start a restart', await ev(`__st.some(s => s[0] === 'restarting')`));
  for (let i = 0; i < 80 && !(await ev(`__vb.hands.ready`)); i++) await sleep(250);
  ok('ARCH-01 ...and it comes back (' + await ev(`__vb.hands.mode + ', ' + (__vb.hands.status || 'ok')`) + ')', await ev(`__vb.hands.ready && __vb.hands.status === ''`));
};
