/* YouTube video lists (home feed, search, up next) without an API key.
   youtube.com refuses to be shown inside another page, so VisionBox draws its own YouTube screen and plays
   videos in YouTube's embedded player. The lists come from Piped, an open YouTube front end with a public
   API. Public servers come and go, so several are tried in order and the one that worked is remembered. */
import {store} from './util.js';

const SERVERS = [
  'https://api.piped.private.coffee',
  'https://pipedapi.kavin.rocks',
  'https://pipedapi.leptons.xyz',
  'https://pipedapi.nosebs.ru',
  'https://pipedapi.reallyaweso.me',
  'https://piped-api.lunar.icu',
  'https://pipedapi.drgns.space',
  'https://pipedapi.ducks.party',
];
const forced = new URLSearchParams(location.search).get('piped');   // testing: use only this server
let good = store.get('pipedOk', null);

async function get(path) {
  const list = forced ? [forced] : [...new Set([good, ...SERVERS].filter(Boolean))];
  let err = new Error('no server');
  for (const base of list) {
    const ctl = new AbortController(), to = setTimeout(() => ctl.abort(), 7000);
    try {
      const r = await fetch(base + path, {signal: ctl.signal});
      if (!r.ok) throw new Error('HTTP ' + r.status);
      const j = await r.json();
      if (!forced && good !== base) { good = base; store.set('pipedOk', base); }
      return j;
    } catch (e) { err = e; } finally { clearTimeout(to); }
  }
  throw err;
}

export const region = () => {
  const tz = Intl.DateTimeFormat().resolvedOptions().timeZone || '';
  if (tz === 'Asia/Kolkata' || tz === 'Asia/Calcutta' || /-IN$/i.test(navigator.language)) return 'IN';
  return (navigator.language.split('-')[1] || 'US').toUpperCase();
};

const video = it => {
  const m = (it.url || '').match(/[?&]v=([\w-]{11})/);
  if (!m || it.type && it.type !== 'stream') return null;
  return {id: m[1], title: it.title || '', ch: it.uploaderName || '', views: it.views ?? -1, ago: it.uploadedDate || '',
    dur: it.duration ?? 0, short: !!it.isShort};
};

const cache = new Map();   // the same list asked again within 10 minutes isn't fetched again
async function cached(key, fn) {
  const c = cache.get(key);
  if (c && Date.now() - c.t < 600000) return c.v;
  const v = await fn();
  cache.set(key, {t: Date.now(), v});
  return v;
}

export const trending = () => cached('trend', async () => (await get('/trending?region=' + region())).map(video).filter(Boolean));
export const search = q => cached('s:' + q, async () => ((await get('/search?q=' + encodeURIComponent(q) + '&filter=videos')).items || []).map(video).filter(Boolean));
export const upNext = id => cached('n:' + id, async () => ((await get('/streams/' + id)).relatedStreams || []).map(video).filter(Boolean));

export const views = n => n < 0 ? '' : n >= 1e9 ? (n / 1e9).toFixed(1).replace(/\.0$/, '') + 'B views'
  : n >= 1e6 ? (n / 1e6).toFixed(1).replace(/\.0$/, '') + 'M views' : n >= 1e3 ? Math.round(n / 1e3) + 'K views' : n + ' views';
export const dur = s => {
  if (s < 0) return 'LIVE';
  if (!s) return '';
  const h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60, x = String(s % 60).padStart(2, '0');
  return h ? `${h}:${String(m).padStart(2, '0')}:${x}` : `${m}:${x}`;
};
