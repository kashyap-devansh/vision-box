/* ARCH-03: the fallback that reads hands on the main thread (?handsmain) uses the site's own copy of MediaPipe: it works
   with every other site cut off. node test/cdp.mjs "http://127.0.0.1:8000/?test&handsmain" 915 412 test/offline.mjs */
import {ok, until, boot} from './check.mjs';
export default async ({ev, send}) => {
  await send('Network.enable'); await send('Network.setBlockedURLs', {urls: ['https://*']});
  await boot(ev, {vr: true});
  ok('ARCH-03 other sites are cut off', await ev(`fetch('https://cdn.jsdelivr.net/npm/@mediapipe/tasks-vision@0.10.14/package.json').then(() => false, () => true)`));
  const up = await until(ev, `__vb.hands.ready && __vb.hands.fps > 0`, 60000);
  ok(`ARCH-03 hands are read on the main thread (${await ev(`__vb.hands.mode + ', ' + __vb.hands.delegate + ', ' + __vb.hands.fps.toFixed(1) + ' a second'`)})`, up && await ev(`__vb.hands.mode === 'main' && !__vb.hands.error`));
  const from = await ev(`performance.getEntriesByType('resource').filter(e => /mediapipe/.test(e.name) && !/package.json/.test(e.name)).map(e => new URL(e.name).origin === location.origin)`);
  ok(`ARCH-03 every MediaPipe file comes from the site itself (${from.length})`, from.length >= 1 && from.every(Boolean));
};
