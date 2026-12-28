/* UX-04: whatever the browser has to ask, it asks after a tap on Allow; after Start, nothing. The browser's questions
   are stood in for: each one is written down with what was on the screen.
   node test/cdp.mjs "http://127.0.0.1:8000/" 915 412 test/allow.mjs     (the start screen: no ?test) */
import {ok, until} from './check.mjs';
export default async ({ev, sleep, send, shot}) => {
  await until(ev, `location.protocol.startsWith('http') && document.readyState === 'complete'`);
  // state: what the browser says about the camera; answer: what you'd answer
  const load = async (state, answer, saved = '{}') => {
    const {identifier} = await send('Page.addScriptToEvaluateOnNewDocument', {source: `(() => { window.__asked = []; DeviceOrientationEvent.requestPermission = () => Promise.resolve('granted');
      const at = () => document.body.classList.contains('running') ? 'after Start' : 'before';
      const g = MediaDevices.prototype.getUserMedia; let state = '${state}';
      MediaDevices.prototype.getUserMedia = function (c) { if (state === 'prompt') __asked.push('camera ' + at()); if ('${answer}' !== 'yes') return Promise.reject(new DOMException('no', 'NotAllowedError')); state = 'granted'; return g.call(this, c); };
      Geolocation.prototype.getCurrentPosition = (y, n) => { __asked.push('location ' + at()); y({coords: {latitude: 12.34567, longitude: 76.54321}}); };
      const q = Permissions.prototype.query; Permissions.prototype.query = function (o) { return o.name === 'camera' ? Promise.resolve({state}) : o.name === 'geolocation' ? Promise.resolve({state: 'prompt'}) : q.call(this, o); }; })()`});
    await ev(`window.__old = 1; localStorage.clear(); for (const [k, v] of Object.entries(${saved})) localStorage.setItem(k, v); localStorage.setItem('vb.settings5', '{"vr":true}'); location.reload(); 1`);
    await until(ev, `!window.__old && document.querySelector('#mVr')?.classList.length > 0`, 10000); await sleep(600);
    await send('Page.removeScriptToEvaluateOnNewDocument', {identifier});
  };
  const vis = s => ev(`!!document.querySelector('${s}').offsetParent`), tap = s => ev(`document.querySelector('${s}').click(); 1`), asked = () => ev(`__asked.join(', ')`);
  const layout = JSON.stringify({'vb.layout': JSON.stringify([{k: 'youtube', y: 0, p: 0}, {k: 'weather', y: 1, p: 0}]), 'vb.noAutoWidgets': 'true'});

  await load('prompt', 'yes', layout);
  ok('UX-04 first time: Allow, and no Start yet', await vis('#allow') && !await vis('#go') && !await vis('#tourBtn') && !await vis('#perm'));
  await tap('#allow'); await until(ev, `document.querySelector('#pCam').className === 'ok'`, 5000); await sleep(200);
  if (process.env.OUT) { await ev(`document.querySelector('#go').scrollIntoView({block: 'center'}); 1`); await shot(process.env.OUT + 'allow.png'); }
  ok(`UX-04 then ticks (${await ev(`document.querySelector('#perm').innerText.replace(/\\s+/g, ' ')`)}) and Start`, await vis('#go') && !await vis('#allow') && await ev(`document.querySelectorAll('#perm .ok').length === 2`));
  await tap('#go');
  const on = await until(ev, `document.querySelector('#cam').readyState > 1 && !document.querySelector('#eye').classList.contains('nocam') && document.querySelector('.wxp')`, 8000); await sleep(2500);
  ok(`UX-04 after Start: camera on, weather back from last time, and nothing asked (${await asked()})`, on && await asked() === 'camera before');
  ok('UX-04 the weather says what to do instead', await ev(`/Allow location/.test(document.querySelector('.wxp').textContent)`));

  await load('granted', 'yes');
  ok('UX-04 allowed before: straight to Start', await vis('#go') && !await vis('#allow'));
  await load('prompt', 'no');
  await tap('#allow'); await sleep(600);
  ok(`UX-04 refused: says so, offers another try, and Start works anyway (${await ev(`document.querySelector('#pCam').textContent`)})`, await vis('#go') && await vis('#allow') && await ev(`document.querySelector('#pCam').className === 'no' && document.querySelector('#allow').textContent === 'Try again'`));
  await tap('#go'); await sleep(2500);
  ok(`UX-04 ...without asking again (${await asked()})`, await ev(`document.body.classList.contains('running')`) && await asked() === 'camera before');
};
