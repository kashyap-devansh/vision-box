/* SEC-02/03/04. node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/security.mjs */
import {ok, until, boot} from './check.mjs';
export default async ({ev, sleep, shot}) => {
  await boot(ev, {vr: true});
  const src = id => ev(`__vb.wm.get('${id}')?.body.querySelector('iframe').getAttribute('src')`);
  await ev(`localStorage.setItem('vb.lastUrl', JSON.stringify(location.href)); 1`);
  await ev(`__vb.apps.openApp('browser'); 1`); await sleep(300);
  const first = await src('web');
  const bad = [];
  for (const u of ['location.href', `location.origin + '/index.html'`, `'javascript:alert(1)'`, `'data:text/html,x'`, `'blob:' + location.origin + '/x'`]) {
    await ev(`__vb.apps.openWeb(${u}, {id: 'web'}); 1`); await sleep(50); const s = await src('web'); if (s !== first) bad.push(`${u} -> ${s}`);
  }
  ok(`SEC-04 our own pages, javascript:, data: and blob: aren't opened (stays on ${first})${bad.length ? ' ' + bad.join('; ') : ''}`, !bad.length && /wikipedia/.test(first));
  const told = await until(ev, `/can't be opened/.test(document.querySelector('.toast').textContent)`, 6000);   // (the start-up message goes first)
  await ev(`__vb.apps.openWeb('https://example.com/', {id: 'web'}); 1`); await sleep(100);
  ok('SEC-04 and it says so', told);
  ok('SEC-04 another site still is', await src('web') === 'https://example.com/');
  await ev(`__vb.wm.close(__vb.wm.get('web')); 1`);

  // SEC-02: every message sent to a frame, and to whom
  const to = await ev(`(async () => { const seen = [], fake = {isConnected: true}; __vb.apps.playYT('aqz-KE-bpKQ'); const f = __vb.wm.get('yt').body.querySelector('iframe');
    Object.defineProperty(f, 'contentWindow', {value: {postMessage: (m, t) => seen.push(t)}}); f.dispatchEvent(new Event('load')); await new Promise(r => setTimeout(r, 900)); __vb.acts['yt.toggle'](); return seen; })()`);
  ok(`SEC-02 messages to the player go to YouTube only (${to.length}: ${[...new Set(to)].join(' ')})`, to.length >= 2 && to.every(t => t === 'https://www.youtube.com'));

  // SEC-03
  const r = await ev(`(async () => { const off = [], R = URL.revokeObjectURL.bind(URL); URL.revokeObjectURL = u => { off.push(u); R(u); };
    const cv = document.createElement('canvas'); cv.width = cv.height = 64; const b = await new Promise(r => cv.toBlob(r)), F = n => new File([b], n, {type: 'image/png', lastModified: 5});
    const c = __vb.ctx, wait = ms => new Promise(r => setTimeout(r, ms));
    c.addMedia([F('a.png'), F('b.png')]); c.addMedia([F('a.png')]); const n = c.mediaCount(); __vb.apps.openApp('photos'); await wait(200);
    const press = (id, act) => { const el = __vb.wm.get(id).el.querySelector('[data-act="' + act + '"]'); __vb.acts[act](el); };
    press('photos', 'media.open'); await wait(300); const u = __vb.wm.get('viewer').body.querySelector('img').src; press('viewer', 'media.rm'); await wait(100);
    const left = c.mediaCount(), next = __vb.wm.get('viewer').body.querySelector('img').src, gone = await fetch(u).then(() => false, () => true), kept = await fetch(next).then(() => true, () => false);
    window.__last = () => { press('viewer', 'media.rm'); return c.mediaCount(); };
    c.addAudio([new File([b], 's.mp3', {lastModified: 1}), new File([b], 't.mp3', {lastModified: 1})]); c.addAudio([new File([b], 's.mp3', {lastModified: 1})]); const songs = c.trackCount(); __vb.apps.openApp('music'); await wait(200); press('music', 'music.clear');
    return {n, left, gone, kept, first: off[0] === u, songs, after: c.trackCount(), off: off.length}; })()`);
  if (process.env.OUT) await shot(process.env.OUT + 'security-viewer.png');
  ok(`SEC-03 the same file twice is one (${r.n} photos, ${r.songs} songs)`, r.n === 2 && r.songs === 2);
  ok('SEC-03 a photo removed: let go of, the next one is shown', r.left === 1 && r.gone && r.kept && r.first);
  ok('SEC-03 music cleared: let go of', r.after === 0 && r.off === 3);
  const l = await ev(`__last()`); await sleep(500); ok('SEC-03 the last photo removed: the viewer closes', l === 0 && !await ev(`!!__vb.wm.get('viewer')`));
};
