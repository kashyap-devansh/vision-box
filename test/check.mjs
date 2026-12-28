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
