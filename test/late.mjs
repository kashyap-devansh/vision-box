/* TRK-07: a phone whose first motion reading comes after we've given up on it: the view follows the head all the same,
   and says so. node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/late.mjs */
import {ok, until, boot} from './check.mjs';
export default async ({ev, sleep, send}) => {
  await send('Page.addScriptToEvaluateOnNewDocument', {source: `delete window.RelativeOrientationSensor; DeviceOrientationEvent.requestPermission = undefined;
    window.__tilt = a => dispatchEvent(new DeviceOrientationEvent('deviceorientation', {alpha: a, beta: 90, gamma: 0}));`});
  await boot(ev, {vr: true}); await sleep(500);
  const st = () => ev(`(() => ({src: __vb.head.src, toast: document.querySelector('.toast').textContent, off: Math.abs(Math.atan2(Math.sin(__vb.wm.get('yt').y.t - __vb.wm.yaw), Math.cos(__vb.wm.get('yt').y.t - __vb.wm.yaw))) * 57.3}))()`);
  let s = await st(); ok(`TRK-07 no readings: arrow keys (${s.toast})`, s.src === 'desktop' && /No motion sensor/.test(s.toast));
  await ev(`__tilt(130); 1`); await sleep(700); s = await st();
  ok(`TRK-07 the first late one: it takes over, and says so (${s.toast})`, s.src === 'orientation' && /Motion sensor found/.test(s.toast));
  ok(`TRK-07 the windows are in front of where you look (${s.off.toFixed(1)}° off)`, s.off < 1);
  const y0 = await ev(`__vb.wm.yaw`);
  await ev(`(async () => { for (let i = 0; i <= 30; i++) { __tilt(130 + i); await new Promise(r => setTimeout(r, 16)); } })()`); await sleep(500);
  const d = (await ev(`__vb.wm.yaw`) - y0) * 57.3; ok(`TRK-07 the view follows the head (turned 30°: ${d.toFixed(1)}°)`, Math.abs(Math.abs(d) - 30) < 1);
  await ev(`dispatchEvent(new KeyboardEvent('keydown', {key: 'ArrowLeft'})); 1`); await sleep(600);
  ok('TRK-07 the arrow keys are off', Math.abs((await ev(`__vb.wm.yaw`) - y0) * 57.3 - d) < 0.5 && await until(ev, `/Motion on/.test(document.querySelector('#chipT').textContent)`, 3000));
};
