/* VR + YouTube ads: both eyes see the same "Ad playing" card while a player shows an ad; our timeline in both eyes. */
import {at} from './hand.mjs';
const OUT = process.env.OUT || '/tmp/';
export default async ({ev, shot, sleep}) => {
  for (let i = 0; i < 50 && !(await ev('location.protocol').catch(() => '')).startsWith('http'); i++) await sleep(200);
  await sleep(500);
  await ev(`localStorage.clear(); localStorage.setItem('vb.settings5', JSON.stringify({vr: true})); location.reload(); 1`);
  await sleep(7000);
  await ev(`__vb.hands.onResult = () => {}; __vb.setMirror(false); __vb.apps.playYT('aqz-KE-bpKQ', {title: 'Big Buck Bunny'}); 1`);
  await sleep(9000);
  const st = () => ev(`(() => { const y = __vb.apps.yt, b = document.querySelector('.twinbox'), c = document.querySelector('.ytad');
    return JSON.stringify({len: y.cdur, ad: y.ad, card: c && !c.hidden, rightEyeCopy: b ? getComputedStyle(b).visibility : 'none', countdown: c?.querySelector('.cd').textContent,
      timeline: document.querySelector('.ytline .t0')?.textContent + ' / ' + document.querySelector('.ytline .t1')?.textContent,
      ytControls: /controls=0/.test(y.frame.src)}); })()`);
  console.log('playing:', await st());
  await shot(OUT + 'ad_0.png');
  const fake = dur => ev(`window.dispatchEvent(new MessageEvent('message', {origin: 'https://www.youtube.com', source: __vb.apps.yt.frame.contentWindow,
    data: JSON.stringify({event: 'infoDelivery', info: {duration: ${dur}, currentTime: 3}})})); 1`);
  await fake(15.2);
  await sleep(600);
  console.log('ad in the main player:', await st());
  await shot(OUT + 'ad_1.png');
  await fake(635);
  await sleep(600);
  console.log('ad over:', await st());
  // point at the middle of our timeline and pinch: seeks to ~half
  const r = await ev(`(() => { const b = document.querySelector('.ytline .seek').getBoundingClientRect(); return {x: b.x + b.width / 2, y: b.y + b.height / 2}; })()`);
  for (let i = 0; i < 6; i++) { await ev(at(r.x, r.y, 'point', 60)); await sleep(33); }
  for (let i = 0; i < 6; i++) { await ev(at(r.x, r.y, 'pinch', 60)); await sleep(33); }
  for (let i = 0; i < 6; i++) { await ev(at(r.x, r.y, 'point', 60)); await sleep(33); }
  await sleep(2500);
  console.log('after pinching the middle of the timeline:', await st());
};
