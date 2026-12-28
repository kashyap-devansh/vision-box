/* Shared by the tests: PASS / FAIL lines that make the run exit non-zero, and a clean start of the app. */
export const ok = (name, v) => { console.log((v ? 'PASS ' : 'FAIL ') + name); if (!v) process.exitCode = 1; return !!v; };
export const skip = why => console.log('SKIP ' + why);
const sleep = ms => new Promise(r => setTimeout(r, ms));

/* Polls a page expression until it's true (or `ms` pass). Says whether it became true. */
export async function until(ev, expr, ms = 8000, every = 100) {
  for (const t0 = Date.now(); ;) {
    if (await ev(`!!(${expr})`).catch(() => false)) return true;
    if (Date.now() - t0 > ms) return false;
    await sleep(every);
  }
}

/* Reloads the app with only these settings saved, and waits until it's running with its first window drawn. */
export async function boot(ev, settings) {
  await until(ev, `location.protocol.startsWith('http') && document.readyState === 'complete'`, 10000);
  await ev(`window.__old = 1; localStorage.clear(); localStorage.setItem('vb.settings5', ${JSON.stringify(JSON.stringify(settings))}); location.reload(); 1`);
  if (!await until(ev, `!window.__old && window.__vb?.wm.get('yt')?.obj.userData.aff?.on`, 20000)) throw new Error('the app did not start');
  await sleep(2000);   // windows glide into place
}

/* With &nohands the model isn't loaded (it would only slow the computer down: the hand here is a fake one);
   this lets the app take the fake hand. */
export const fakeHand = ev => ev(`__vb.S.hands = true; __vb.hands.onResult = () => {}; __vb.setMirror(false); 1`);

/* Stand-ins for the phone's motion sensors, before the app loads: __truth(t) is where the head really looks (yaw, radians). */
export async function fakeSensors(send) {
  await send('Page.addScriptToEvaluateOnNewDocument', {source: `(() => {
    window.__asked = {};
    const yaw = t => 0.7 * Math.sin(t / 1000), rate = t => 0.7 * Math.cos(t / 1000);
    window.__truth = yaw;
    const make = (name, read) => class extends EventTarget {
      constructor(o) { super(); __asked[name] = o; }
      start() { this.iv = setInterval(() => { const t = performance.now() - 4; this.timestamp = t; read(this, t); this.dispatchEvent(new Event('reading')); }, 1000 / 60); }
      stop() { clearInterval(this.iv); } };
    // the app turns the sensor's world (z up) into its own (y up): a turn about its z axis, of a phone held upright
    window.RelativeOrientationSensor = make('orientation', (s, t) => { const a = Math.SQRT1_2, c = Math.cos(yaw(t) / 2), d = Math.sin(yaw(t) / 2); s.quaternion = [a * c, a * d, a * d, a * c]; });
    window.Gyroscope = make('gyro', (s, t) => { s.x = 0; s.y = rate(t); s.z = 0; });
    const q = navigator.permissions.query.bind(navigator.permissions);
    navigator.permissions.query = d => /gyro|accel/.test(d.name) ? Promise.resolve({state: 'granted'}) : q(d); })()`});
}
