/* VR: the right eye's YouTube copy is shown only while both players report the same length (not in an ad). */
export default async ({ev, sleep}) => {
  for (let i = 0; i < 50 && !(await ev('location.protocol').catch(() => '')).startsWith('http'); i++) await sleep(200);
  await sleep(500);
  await ev(`localStorage.clear(); localStorage.setItem('vb.settings5', JSON.stringify({vr: true})); location.reload(); 1`);
  await sleep(7000);
  await ev(`__vb.hands.onResult = () => {}; __vb.apps.playYT('aqz-KE-bpKQ', {title: 'Big Buck Bunny'}); 1`);
  for (let t = 0; t < 8; t++) {
    await sleep(2000);
    console.log(`${2 * t + 2}s`, await ev(`(() => { const y = __vb.apps.yt, b = document.querySelector('.twinbox'); return JSON.stringify({dur: y.dur, twinDur: y.tDur, same: y.same, hidden: b ? b.classList.contains('adwait') : 'no copy', time: +(y.time || 0).toFixed(1), twinTime: +(y.tTime || 0).toFixed(1)}); })()`));
  }
  // simulate an ad in the main player: it reports another length
  await ev(`window.dispatchEvent(new MessageEvent('message', {origin: 'https://www.youtube.com', source: __vb.apps.yt.frame.contentWindow, data: JSON.stringify({event: 'infoDelivery', info: {duration: 15.2}})})); 1`);
  console.log('main reports 15.2 s (an ad): right-eye copy hidden?', await ev(`document.querySelector('.twinbox').classList.contains('adwait')`));
  await sleep(2500);
  console.log('after the next update from the real player:', await ev(`JSON.stringify({dur: __vb.apps.yt.dur, hidden: document.querySelector('.twinbox').classList.contains('adwait')})`));
};
