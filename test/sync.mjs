/* STR-01: the two eyes stay on the same video frame, and web pages can be shown to one eye only.
   Prints PASS / FAIL per check and exits non-zero if any fails. Needs YouTube (network); says SKIP without it.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/sync.mjs
   (&nohands: in headless Chromium hand tracking runs on the CPU, in software, and loads the machine so much that
   both players keep stalling; a phone decodes video and runs the model in hardware.) */
import {ok, skip, boot} from './check.mjs';

/* In headless Chromium YouTube's players drop to "unstarted" by themselves after ~40 s of play, with no error. So npm
   test runs this twice, each short enough: PART=push (knocked apart, back together) and PART=drift (steady drift, and
   the web page setting). Without PART it does both. */
const PART = process.env.PART;
export default async ({ev, sleep}) => {
  await boot(ev, {vr: true});

  await ev(`__vb.apps.playYT('aqz-KE-bpKQ'); 1`);   // Big Buck Bunny (Blender Foundation, CC BY)
  const both = `(y => y.same && !y.ad && (y.mState ?? (y.playing ? 1 : 0)) === 1 && y.tState === 1)(__vb.apps.yt)`;
  let same = false;
  for (let i = 0; i < 80 && !same; i++) { await sleep(500); same = await ev(`!!${both}`); }
  if (!same) { skip('STR-01 video sync: both players never got going (no network to YouTube?)'); }
  else {
    // left eye's time minus right eye's, each moving on only while it plays
    const drift = () => ev(`(() => { const y = __vb.apps.yt, now = performance.now();
      return (y.time + ((y.mState ?? (y.playing ? 1 : 0)) === 1 ? (now - y.at) / 1000 : 0)) - (y.tTime + (y.tState === 1 ? (now - y.tAt) / 1000 : 0)); })()`);
    await sleep(11000);   // past the start (the copy starts late and is caught up)
    const push = async off => {   // knock the right eye's player off by `off` s; time until both eyes are together again
      await ev(`(() => { const y = __vb.apps.yt, now = performance.now(), m = y.time + ((y.mState ?? (y.playing ? 1 : 0)) === 1 ? (now - y.at) / 1000 : 0);
        y.twin.contentWindow.postMessage(JSON.stringify({event: 'command', func: 'seekTo', args: [m + ${off}, true], id: 1, channel: 'widget'}), '*'); return 1; })()`);
      const t0 = Date.now(); let big = 0, okN = 0, done = -1;
      while (Date.now() - t0 < 6000) {
        await sleep(100);
        if (!(await ev(both))) { okN = 0; continue; }   // one of them is loading
        const d = Math.abs(await drift());
        if (Date.now() - t0 < 1500) big = Math.max(big, d);   // how far off it actually got (seeks land ±60 ms)
        okN = d < 0.08 && Date.now() - t0 > 700 ? okN + 1 : 0;
        if (okN >= 5 && done < 0) done = Date.now() - t0 - 400;
      }
      await sleep(3000);
      return {done, big: Math.round(big * 1000), end: Math.round(Math.abs(await drift()) * 1000)};
    };
    if (PART !== 'drift') for (const off of [0.15, -0.15, 1]) {
      const r = await push(off);
      ok(`STR-01 right eye pushed ${off > 0 ? 'ahead' : 'behind'} by ${Math.abs(off) * 1000} ms (got ${r.big} ms off): back together ${r.done >= 0 ? 'after ' + r.done + ' ms' : 'not within 6 s'}, ${r.end} ms apart 3 s later`, r.done >= 0 && r.done < 3500 && r.end < 80);
    }
    if (PART !== 'push') {
    // (not every reading has both playing; the skipped ones are listed)
    const ds = [], skipped = {};
    const st = `(y => [y.same ? 'same' : 'differ', y.ad ? 'ad' : '', 'left ' + y.mState, 'right ' + y.tState].filter(Boolean).join('/'))(__vb.apps.yt)`;
    for (let i = 0; i < 300 && ds.length < 100; i++) {
      if (await ev(both)) ds.push(Math.abs(await drift()) * 1000);
      else { const k = await ev(st); skipped[k] = (skipped[k] || 0) + 1; }
      await sleep(100);
    }
    if (Object.keys(skipped).length) console.log('  skipped readings (not both playing):', JSON.stringify(skipped));
    ds.sort((a, b) => a - b);
    const q = p => ds[Math.min(ds.length - 1, Math.floor(p * ds.length))].toFixed(0);
    ok(`STR-01 drift between the eyes while both play (${ds.length} readings): p50 ${q(0.5)} ms, p95 ${q(0.95)} ms`, ds.length >= 20 && +q(0.95) < 80);
    console.log('  sync log', await ev(`JSON.stringify(__vb.apps.yt.sync?.log || 'none')`));
    }
  }

  if (PART === 'push') return;
  // Web pages: left eye only when "Web pages in both eyes" is off
  await ev(`__vb.apps.openApp('browser'); 1`); await sleep(5500);
  const webTwins = () => ev(`[...document.querySelectorAll('#twins .twinbox iframe')].filter(f => !/youtube/.test(f.src)).length`);
  const on = await webTwins();
  await ev(`__vb.S.twinWeb = false; __vb.ctx.apply('twinWeb'); 1`); await sleep(1200);
  const off = await webTwins();
  await ev(`__vb.S.twinWeb = true; __vb.ctx.apply('twinWeb'); 1`); await sleep(5500);
  const on2 = await webTwins();
  ok(`STR-01 "Web pages in both eyes" off removes the right eye's copy (on ${on}, off ${off}, on again ${on2})`, on === 1 && off === 0 && on2 === 1);
};
