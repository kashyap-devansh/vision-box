/* Screenshot of a playing video in both eyes (to look at; checks nothing, not part of npm test). */
import {boot} from './check.mjs';
const OUT = process.env.OUT || '/tmp/';
export default async ({ev, shot, sleep}) => {
  await boot(ev, {vr: true});
  await ev(`__vb.hands.onResult = () => {}; __vb.apps.playYT('aqz-KE-bpKQ', {title: 'Big Buck Bunny'}); __vb.apps.openApp('clock'); 1`);
  await sleep(6000);
  console.log('right-eye copies', await ev(`document.querySelectorAll('iframe').length - 1`));
  await shot(OUT + 'vr_video.png');
};
