const OUT = process.env.OUT || '/tmp/';
export default async ({ev, shot, sleep}) => {
  for (let i = 0; i < 50 && !(await ev('location.protocol').catch(() => '')).startsWith('http'); i++) await sleep(200);
  await sleep(500);
  await ev(`localStorage.clear(); localStorage.setItem('vb.settings5', JSON.stringify({vr: true})); location.reload(); 1`);
  await sleep(7000);
  await ev(`__vb.hands.onResult = () => {}; __vb.apps.playYT('aqz-KE-bpKQ', {title: 'Big Buck Bunny'}); __vb.apps.openApp('clock'); 1`);
  await sleep(6000);
  console.log('right-eye copies', await ev(`document.querySelectorAll('iframe').length - 1`));
  await shot(OUT + 'vr_video.png');
};
