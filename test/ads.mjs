/* VR + YouTube ads: both eyes see the same "Ad playing" card while a player shows an ad; our timeline in both eyes. */
import {at} from './hand.mjs';
import {ok, skip, until, boot, fakeHand} from './check.mjs';
const OUT = process.env.OUT;
export default async ({ev, shot, sleep}) => {
  await boot(ev, {vr: true});
  await fakeHand(ev);
  await ev(`__vb.apps.playYT('aqz-KE-bpKQ', {title: 'Big Buck Bunny'}); 1`);
  // needs the real player (its length, and to have started)
  if (!await until(ev, `__vb.apps.yt.cdur > 600 && __vb.apps.yt.time > 1 && !__vb.apps.yt.ad && getComputedStyle(document.querySelector('.twinbox')).visibility === 'visible'`, 20000)) return skip('ads: the video never started (no network to YouTube?)');
  const st = () => ev(`(() => { const y = __vb.apps.yt, b = document.querySelector('.twinbox'), c = document.querySelector('.ytad');
    return {len: y.cdur, ad: y.ad, card: c && !c.hidden, rightEyeCopy: b ? getComputedStyle(b).visibility : 'none', countdown: c?.querySelector('.cd').textContent,
      timeline: document.querySelector('.ytline .t0')?.textContent + ' / ' + document.querySelector('.ytline .t1')?.textContent,
      ytControls: /controls=0/.test(y.frame.src)}; })()`);
  const secs = s => s.timeline.split(' / ')[0].split(':').reduce((a, b) => a * 60 + +b, 0);
  let s;
  await until(ev, `document.querySelector('.ytline .t1')?.textContent`, 3000);   // (the timeline is written a few times a second)
  s = await st();
  ok('playing: no ad card, both eyes on, our own timeline ' + JSON.stringify(s), !s.ad && !s.card && s.rightEyeCopy === 'visible' && s.ytControls && / 10:3[45]$/.test(s.timeline));
  if (OUT) await shot(OUT + 'ad_0.png');
  const fake = dur => ev(`window.dispatchEvent(new MessageEvent('message', {origin: 'https://www.youtube.com', source: __vb.apps.yt.frame.contentWindow,
    data: JSON.stringify({event: 'infoDelivery', info: {duration: ${dur}, currentTime: 3}})})); 1`);
  await fake(15.2);
  await sleep(600);
  s = await st();
  ok('ad in the main player: card shown, right-eye copy hidden ' + JSON.stringify(s), s.ad && s.card && s.rightEyeCopy === 'hidden');
  if (OUT) await shot(OUT + 'ad_1.png');
  await fake(635);
  // (the right eye's copy stays covered while it's brought back in step)
  await until(ev, `getComputedStyle(document.querySelector('.twinbox')).visibility === 'visible'`, 8000);
  s = await st();
  ok('ad over: card gone, right eye back ' + JSON.stringify(s), !s.ad && !s.card && s.rightEyeCopy === 'visible');
  // point at the middle of our timeline and pinch: seeks to ~half
  const r = await ev(`(() => { const b = document.querySelector('.ytline .seek').getBoundingClientRect(); return {x: b.x + b.width / 2, y: b.y + b.height / 2}; })()`);
  for (let i = 0; i < 6; i++) { await ev(at(r.x, r.y, 'point', 60)); await sleep(33); }
  for (let i = 0; i < 6; i++) { await ev(at(r.x, r.y, 'pinch', 60)); await sleep(33); }
  for (let i = 0; i < 6; i++) { await ev(at(r.x, r.y, 'point', 60)); await sleep(33); }
  await sleep(2500);
  s = await st();
  ok('pinching the middle of the timeline seeks to about half (' + s.timeline + ')', secs(s) > 634 * 0.4 && secs(s) < 634 * 0.6);
};
