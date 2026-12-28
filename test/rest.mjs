/* PERF-01: the right eye's copy of a page or video rests while its window can't be seen, and is back when it can.
   Needs YouTube for the video part (SKIP without). node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/rest.mjs */
import {ok, skip, until, boot} from './check.mjs';
export default async ({ev, sleep}) => {
  await boot(ev, {vr: true});
  const web = `document.querySelector('#twins .twinbox iframe[data-src]:not([src*=youtube])')`;
  await ev(`__vb.apps.openApp('browser'); 1`);
  ok('PERF-01 web page: the right eye has its copy', await until(ev, `${web}?.src`, 8000));
  const y0 = await ev(`__vb.head.yaw`), look = d => ev(`__vb.head.yaw = ${y0} + ${d} * Math.PI / 180; 1`);
  const tw = `__vb.ctx.twins.map.get([...__vb.wm.wins.values()].find(w => w.id === 'web'))`;
  await look(-25); await sleep(2600);
  ok('PERF-01 still partly in view: kept', await ev(`!${tw}.rest`));
  await look(140);
  ok('PERF-01 looking away: at rest after 2 s', await until(ev, `${tw}.rest`, 5000) && await ev(`!!${web}`));
  await ev(`${tw}.awayT -= 18500; 1`);   // (20 s, without waiting for them)
  ok('PERF-01 ...and let go after 20 s, for good while you look away', await until(ev, `!${web}`, 4000) && (await sleep(1500), await ev(`!${web}`)));
  await look(0);
  ok('PERF-01 looking back: loaded again', await until(ev, `${web}?.src && !${tw}.rest`, 6000));
  await ev(`__vb.wm.close(__vb.wm.get('web')); __vb.apps.playYT('aqz-KE-bpKQ'); __vb.wm.focus(__vb.wm.get('yt')); 1`);
  const both = `(y => y.same && !y.ad && y.mState === 1 && y.tState === 1)(__vb.apps.yt)`;
  if (!await until(ev, both, 25000)) return skip('PERF-01 video: both players never got going (no network to YouTube?)');
  await sleep(1500); await look(150);
  ok('PERF-01 video, looking away: the copy pauses, the video you hear goes on', await until(ev, `__vb.apps.yt.tState === 2 && __vb.apps.yt.mState === 1`, 7000));
  await sleep(4000);
  ok('PERF-01 ...and stays paused', await ev(`__vb.apps.yt.tState === 2`));
  const t0 = Date.now(); await look(0);
  const back = await until(ev, `${both} && Math.abs((y => y.time - y.tTime + (y.tAt - y.at) / 1000)(__vb.apps.yt)) < 0.12`, 9000);
  ok(`PERF-01 looking back: together again after ${Date.now() - t0} ms`, back);
};
