/* Offline support.
   App files: network first, so updates arrive. vendor/ (libraries, hand model, font): cache first, they never change
   without a new file name or a new cache version. */
const APP = 'vb-app-v62', LIB = 'vb-lib-v1';
const CORE = ['./', 'index.html', 'css/app.css', 'js/main.js', 'js/util.js', 'js/head.js', 'js/hands.js', 'js/hands-worker.js', 'js/wm.js',
  'js/apps.js', 'js/twins.js', 'js/flat.js', 'js/icons.js', 'js/tour.js', 'js/ytfeed.js', 'js/telemetry.js', 'js/pinch.js', 'js/lens.js', 'js/input.js', 'js/sound.js', 'js/light.js', 'js/governor.js', 'js/record.js', 'manifest.webmanifest', 'icons/icon-192.png', 'icons/icon-512.png',
  'vendor/three/three.module.min.js', 'vendor/three/CSS3DRenderer.js', 'vendor/mediapipe/vision_bundle.mjs', 'vendor/inter/inter-latin-wght-normal.woff2'];

self.addEventListener('install', e => e.waitUntil(caches.open(APP).then(c => c.addAll(CORE)).then(() => self.skipWaiting())));
self.addEventListener('activate', e => e.waitUntil(
  caches.keys().then(ks => Promise.all(ks.filter(k => k !== APP && k !== LIB).map(k => caches.delete(k)))).then(() => self.clients.claim())));

const cacheFirst = async (name, r) => {
  const c = await caches.open(name);
  const m = await c.match(r) || await caches.match(r);   // (or among the app files, kept when the app was installed)
  if (m) return m;
  const res = await fetch(r);
  if (res.ok) c.put(r, res.clone());
  return res;
};

self.addEventListener('fetch', e => {
  const r = e.request;
  if (r.method !== 'GET') return;
  const u = new URL(r.url);
  if (u.origin === location.origin) {
    if (u.pathname.includes('/vendor/') || u.pathname.includes('/icons/apps/')) return e.respondWith(cacheFirst(LIB, r));
    e.respondWith(fetch(r).then(res => {
      if (res.ok) { const c = res.clone(); caches.open(APP).then(x => x.put(r, c)); }
      return res;
    }).catch(() => caches.match(r, {ignoreSearch: true}).then(m => m || caches.match('./'))));
    return;
  }
});
