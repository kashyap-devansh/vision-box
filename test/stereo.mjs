/* VR box depth: each window's right-eye shift (disparity) and a screenshot of both eyes. */
const OUT = process.env.OUT || '/tmp/';
export default async ({ev, shot, sleep}) => {
  for (let i = 0; i < 50 && !(await ev('location.protocol').catch(() => '')).startsWith('http'); i++) await sleep(200);
  await sleep(500);
  await ev(`localStorage.clear(); localStorage.setItem('vb.settings5', JSON.stringify({vr: true})); location.reload(); 1`);
  await sleep(7000);
  await ev(`__vb.hands.onResult = () => {}; __vb.apps.openApp('clock'); __vb.apps.openApp('weather'); 1`);
  await sleep(2500);
  const info = () => ev(`JSON.stringify([...__vb.wm.wins.values()].map(w => [w.id, +w.obj.position.length().toFixed(2), w.obj.userData.dis, w.obj.userData.outer?.style.webkitBoxReflect, w.obj.userData.inner?.style.webkitBoxReflect]))`);
  console.log('eye', JSON.stringify(await ev(`__vb.eye()`)), 'T', await ev(`getComputedStyle(document.querySelector('#hudR')).left`));
  console.log('windows [id, distance m, shift px, reflections]', await info());
  await shot(OUT + 'st_1.png');
  // + three times on YouTube: closer -> bigger shift
  await ev(`(() => { const w = __vb.wm.get('yt'); for (let i = 0; i < 3; i++) __vb.wm.nudgeDist(w, -1); return 1; })()`);
  await sleep(2500);
  console.log('after 3x closer', await info());
  await shot(OUT + 'st_2.png');
  console.log('controls shift', await ev(`getComputedStyle(document.querySelector('#hudR')).left`));
  // 3D depth off: every window back to no shift
  await ev(`__vb.S.depth = 0; __vb.ctx.apply('depth'); 1`); await sleep(1000);
  console.log('depth off', await info(), 'controls', await ev(`getComputedStyle(document.querySelector('#hudR')).left`));
};
