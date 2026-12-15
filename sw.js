/* Offline support: app files are network-first (so updates arrive), pinned CDN libraries are cache-first. */
const APP = 'vb-app-v2', CDN = 'vb-cdn-v1';
const CORE = ['./', 'index.html', 'css/app.css', 'js/main.js', 'js/util.js', 'js/head.js', 'js/hands.js', 'js/wm.js', 'js/apps.js', 'js/twins.js',
  'manifest.webmanifest', 'icons/icon-192.png', 'icons/icon-512.png'];

self.addEventListener('install', e => e.waitUntil(caches.open(APP).then(c => c.addAll(CORE)).then(() => self.skipWaiting())));
self.addEventListener('activate', e => e.waitUntil(
  caches.keys().then(ks => Promise.all(ks.filter(k => k !== APP && k !== CDN).map(k => caches.delete(k)))).then(() => self.clients.claim())));

self.addEventListener('fetch', e => {
  const r = e.request;
  if (r.method !== 'GET') return;
  const u = new URL(r.url);
  if (u.origin === location.origin) {
    e.respondWith(fetch(r).then(res => {
      if (res.ok) { const c = res.clone(); caches.open(APP).then(x => x.put(r, c)); }
      return res;
    }).catch(() => caches.match(r, {ignoreSearch: true}).then(m => m || caches.match('./'))));
    return;
  }
  if (u.host === 'cdn.jsdelivr.net' || u.host === 'storage.googleapis.com') {
    e.respondWith(caches.open(CDN).then(async c => {
      const m = await c.match(r);
      if (m) return m;
      const res = await fetch(r);
      if (res.ok) c.put(r, res.clone());
      return res;
    }));
  }
});
