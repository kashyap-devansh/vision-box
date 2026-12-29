/* npm test: serves the app and runs every test, each in its own headless Chromium. Exits non-zero if any fails.
     npm test                 all of them
     npm test -- reg pan      only those whose name contains one of the words
   Tests that check behaviour run side by side; the ones that measure time or sync run alone afterwards, so the
   others can't disturb them. Env: CHROME (browser command), JOBS (how many side by side), OUT (folder for screenshots). */
import {spawn} from 'node:child_process';
import http from 'node:http';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const T = '?test', N = '?test&nohands';
const TESTS = [
  {name: 'p0', url: T, w: 915, h: 412, script: 'p0', alone: true},
  {name: 'pan', url: N, w: 915, h: 412, script: 'pan', alone: true},
  {name: 'sync-push', url: N, w: 915, h: 412, script: 'sync', env: {PART: 'push'}, alone: true},
  {name: 'sync-drift', url: N, w: 915, h: 412, script: 'sync', env: {PART: 'drift'}, alone: true},
  {name: 'session', url: T, w: 915, h: 412, script: 'session'},
  {name: 'rest', url: N, w: 915, h: 412, script: 'rest', alone: true},
  // (without the hand model: these feed the app a fake hand)
  {name: 'reg-handheld', url: N, w: 1280, h: 720, script: 'reg'},
  {name: 'reg-vr', url: N, w: 915, h: 412, script: 'reg', env: {VR: '1'}},
  {name: 'redraw', url: N, w: 915, h: 412, script: 'redraw'},
  {name: 'pointing', url: N, w: 915, h: 412, script: 'pointing'},
  {name: 'predict', url: N, w: 915, h: 412, script: 'predict'},
  {name: 'cursor', url: N, w: 915, h: 412, script: 'cursor'},
  {name: 'stamps', url: T, w: 915, h: 412, script: 'stamps'},
  {name: 'pinch', url: N, w: 915, h: 412, script: 'pinch'},
  {name: 'lens', url: N, w: 915, h: 412, script: 'lens'},
  {name: 'turn', url: N, w: 915, h: 412, script: 'turn'},
  {name: 'governor', url: T + '&gov', w: 915, h: 412, script: 'governor'},
  {name: 'safety', url: N, w: 915, h: 412, script: 'safety'},
  {name: 'camlock', url: N, w: 915, h: 412, script: 'camlock'},
  {name: 'dock', url: N, w: 915, h: 412, script: 'dock'},
  {name: 'sizes', url: N, w: 915, h: 412, script: 'sizes'},
  {name: 'edges', url: N, w: 915, h: 412, script: 'edges'},
  {name: 'allow', url: '', w: 915, h: 412, script: 'allow'},
  {name: 'privacy', url: N, w: 915, h: 412, script: 'privacy'},
  {name: 'reader', url: N, w: 915, h: 412, script: 'reader'},
  {name: 'back', url: '', w: 915, h: 412, script: 'back'},
  {name: 'hands2', url: N, w: 915, h: 412, script: 'hands2'},
  {name: 'main-thread', url: T + '&handsmain', w: 915, h: 412, script: 'offline'},
  {name: 'recenter', url: N, w: 915, h: 412, script: 'recenter'},
  {name: 'hints', url: T, w: 915, h: 412, script: 'hints'},
  {name: 'input', url: N, w: 915, h: 412, script: 'input'},
  {name: 'updown', url: N, w: 915, h: 412, script: 'updown'},
  {name: 'late', url: N, w: 915, h: 412, script: 'late'},
  {name: 'security', url: N, w: 915, h: 412, script: 'security'},
  {name: 'garbage', url: N, w: 915, h: 412, script: 'garbage'},
  {name: 'bend', url: N + '&lens=0.34,0.55,0', w: 915, h: 412, script: 'bend'},
  {name: 'stereo', url: N, w: 915, h: 412, script: 'stereo'},
  {name: 'motion', url: '', w: 915, h: 412, script: 'motion'},
  {name: 'compat', url: '?nohands', w: 915, h: 412, script: 'compat'},
  {name: 'look', url: N, w: 1280, h: 720, script: 'look'},
  {name: 'ads', url: N, w: 915, h: 412, script: 'ads'},
  {name: 'shaders', url: N, w: 915, h: 412, script: 'shaders'},
];
const LIMIT = 180e3;   // a test that takes longer than this is stuck

const TYPES = {html: 'text/html', js: 'text/javascript', mjs: 'text/javascript', css: 'text/css', json: 'application/json', webmanifest: 'application/manifest+json',
  png: 'image/png', wasm: 'application/wasm', woff2: 'font/woff2'};
const server = http.createServer((q, r) => {
  let p = decodeURIComponent(new URL(q.url, 'http://x').pathname);
  if (p.endsWith('/')) p += 'index.html';
  const f = path.join(ROOT, p);
  fs.readFile(f, (e, d) => {
    if (e || !f.startsWith(ROOT + path.sep)) { r.writeHead(404); r.end(); return; }
    r.writeHead(200, {'content-type': TYPES[path.extname(f).slice(1)] || 'application/octet-stream', 'cache-control': 'no-store'}); r.end(d);
  });
});
await new Promise(r => server.listen(0, '127.0.0.1', r));
const base = `http://127.0.0.1:${server.address().port}/`;

const run = t => new Promise(res => {
  const t0 = Date.now(); let out = '';
  const p = spawn(process.execPath, [path.join(ROOT, 'test/cdp.mjs'), base + t.url, t.w, t.h, path.join(ROOT, `test/${t.script}.mjs`)], {env: {...process.env, ...t.env}});
  const stuck = setTimeout(() => { out += `FAIL stopped: still running after ${LIMIT / 1000} s\n`; p.kill('SIGTERM'); }, LIMIT);
  p.stdout.on('data', d => out += d); p.stderr.on('data', d => out += d);
  p.on('close', code => {
    clearTimeout(stuck);
    const n = k => out.split('\n').filter(l => l.startsWith(k + ' ')).length;
    // a test that checked nothing counts as failed, unless it says why it was skipped
    const good = code === 0 && !n('FAIL') && (n('PASS') || n('SKIP'));
    console.log(`\n=== ${t.name}: ${good ? 'ok' : 'FAILED'} (${n('PASS')} passed, ${n('FAIL')} failed${n('SKIP') ? `, ${n('SKIP')} skipped` : ''}, ${((Date.now() - t0) / 1000).toFixed(0)} s)\n${out.trimEnd()}`);
    res({name: t.name, good});
  });
});

const want = process.argv.slice(2), list = TESTS.filter(t => !want.length || want.some(w => t.name.includes(w)));
if (!list.length) { console.log('No such test. There are: ' + TESTS.map(t => t.name).join(', ')); process.exit(1); }
const jobs = Math.max(1, +process.env.JOBS || Math.min(4, Math.floor(os.availableParallelism() / 3)));
const results = [], queue = list.filter(t => !t.alone);
await Promise.all(Array.from({length: jobs}, async () => { while (queue.length) results.push(await run(queue.shift())); }));
for (const t of list.filter(t => t.alone)) results.push(await run(t));
server.close();
const bad = results.filter(r => !r.good).map(r => r.name);
console.log(`\n${results.length - bad.length} of ${results.length} tests ok${bad.length ? '. Failed: ' + bad.join(', ') : ''}`);
process.exitCode = bad.length ? 1 : 0;
