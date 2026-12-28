/* Headless-Chromium test runner: node test/cdp.mjs <url> <width> <height> <script.mjs>
   The script's default export gets {ev, shot, sleep, send} (send: a raw DevTools protocol call, e.g. a real mouse click). Env: DPR (device pixel ratio). Console output is printed after
   the script. Exits non-zero if the script throws, a check fails (check.mjs) or the app's own code throws. A fresh browser profile each run, removed afterwards. Needs `chromium` on the PATH, or its command in CHROME. */
import {spawn} from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {pathToFileURL} from 'node:url';

const [url, W, H, script] = process.argv.slice(2);
const prof = fs.mkdtempSync(path.join(os.tmpdir(), 'vb-prof-'));
const br = spawn(process.env.CHROME || 'chromium', ['--headless=new', '--remote-debugging-port=0', `--user-data-dir=${prof}`,
  '--use-fake-ui-for-media-stream', '--use-fake-device-for-media-stream', '--autoplay-policy=no-user-gesture-required', '--mute-audio',
  '--no-first-run', '--no-default-browser-check', '--enable-unsafe-swiftshader', `--window-size=${W},${H}`, 'about:blank'], {stdio: 'ignore'});
br.on('error', e => { console.log('FAIL browser did not start: ' + e.message); process.exit(1); });
process.on('SIGTERM', () => { br.kill(); process.exit(1); });
const sleep = ms => new Promise(r => setTimeout(r, ms));
const logs = [];
let ws, id = 0;
const wait = new Map();
const send = (method, params = {}) => new Promise((res, rej) => { const i = ++id; wait.set(i, {res, rej}); ws.send(JSON.stringify({id: i, method, params})); });
try {
  let tgt;
  for (let i = 0; i < 150 && !tgt; i++) {
    await sleep(200);
    // (the browser picks a free port and writes it to its profile, so several can run at once)
    try { const port = fs.readFileSync(path.join(prof, 'DevToolsActivePort'), 'utf8').split('\n')[0]; tgt = (await (await fetch(`http://127.0.0.1:${port}/json`)).json()).find(t => t.type === 'page'); } catch {}
  }
  if (!tgt) throw new Error('the browser did not start');
  ws = new WebSocket(tgt.webSocketDebuggerUrl);
  await new Promise(r => ws.onopen = r);
  ws.onmessage = m => {
    const d = JSON.parse(m.data);
    if (d.id && wait.has(d.id)) { const w = wait.get(d.id); wait.delete(d.id); d.error ? w.rej(new Error(d.error.message)) : w.res(d.result); }
    else if (d.method === 'Runtime.consoleAPICalled') logs.push(d.params.type + ': ' + d.params.args.map(a => a.value ?? a.description ?? '').join(' '));
    else if (d.method === 'Runtime.exceptionThrown') {
      const x = d.params.exceptionDetails, src = x.url || x.stackTrace?.callFrames[0]?.url || '';
      if (src.startsWith(new URL(url).origin)) { console.log('FAIL the app threw an error (see EXC below)'); process.exitCode = 1; }
      logs.push('EXC ' + (d.params.exceptionDetails.exception?.description || d.params.exceptionDetails.text).split('\n')[0]);
    }
  };
  await send('Runtime.enable'); await send('Page.enable');
  await send('Emulation.setDeviceMetricsOverride', {width: +W, height: +H, deviceScaleFactor: +(process.env.DPR || 1), mobile: false});
  await send('Browser.grantPermissions', {permissions: ['videoCapture']}).catch(() => {});
  await send('Page.navigate', {url});
  const ev = async expr => {
    const r = await send('Runtime.evaluate', {expression: expr, awaitPromise: true, returnByValue: true});
    if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description || r.exceptionDetails.text);
    return r.result.value;
  };
  const shot = async file => fs.writeFileSync(file, Buffer.from((await send('Page.captureScreenshot', {format: 'png'})).data, 'base64'));
  const mod = await import(pathToFileURL(path.resolve(script)).href);
  try { await mod.default({ev, shot, sleep, send}); } catch (e) { console.log('FAIL the test stopped: ' + e.message); process.exitCode = 1; }
} finally {
  console.log('--- console ---');
  for (const l of logs) if (!/^(log|info|debug): (\[vite\]|Download the)/.test(l)) console.log(l);
  ws?.close(); br.kill();
  await sleep(300);
  fs.rmSync(prof, {recursive: true, force: true, maxRetries: 5, retryDelay: 200});
}
