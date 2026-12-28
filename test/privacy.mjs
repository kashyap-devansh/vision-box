/* SEC-01: your location only leaves the phone rounded to 2 decimals (about 1 km), also one kept by an earlier version,
   and the note about what goes where is there. The page's requests are watched; the answers are made up.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/privacy.mjs */
import {ok, until, boot} from './check.mjs';
export default async ({ev, sleep, send}) => {
  await send('Page.addScriptToEvaluateOnNewDocument', {source: `(() => { window.__sent = []; window.__geo = 0; window.__state = 'granted';
    const f = window.fetch; window.fetch = (u, o) => { u = String(u?.url || u); if (!/open-meteo|bigdatacloud/.test(u)) return f(u, o); __sent.push(u);
      return Promise.resolve(new Response(JSON.stringify(/meteo/.test(u) ? {current: {temperature_2m: 21, weather_code: 1, relative_humidity_2m: 40, wind_speed_10m: 5, time: '2026-01-01T10:00'}, daily: {temperature_2m_max: [25], temperature_2m_min: [15]}, hourly: {time: ['2026-01-01T10:00'], temperature_2m: [21], weather_code: [1]}} : {city: 'Testville'}))); };
    Geolocation.prototype.getCurrentPosition = y => { __geo++; y({coords: {latitude: 12.345678 + __geo, longitude: 76.543219}}); };
    const q = Permissions.prototype.query; Permissions.prototype.query = function (o) { return o.name === 'geolocation' ? Promise.resolve({state: __state}) : q.call(this, o); }; })()`});
  await boot(ev, {vr: true});
  const nums = () => ev(`__sent.flatMap(u => [...u.matchAll(/(?:lat|lon)[a-z]*=(-?[\\d.]+)/g)].map(m => m[1]))`), two = a => a.length > 0 && a.every(n => /^-?\d+(\.\d{1,2})?$/.test(n));
  const wx = async () => { await ev(`__sent.length = 0; __vb.wm.close(__vb.wm.get('weather')); __vb.apps.openApp('weather'); 1`); await until(ev, `/Testville/.test(document.querySelector('.win:not([style*="none"]) .wxL')?.textContent) || __sent.length > 1`, 5000); return nums(); };
  let n = await wx(), l = await ev(`JSON.parse(localStorage.getItem('vb.loc'))`);
  ok(`SEC-01 weather: rounded in both requests (${[...new Set(n)].join(', ')})`, two(n) && n.length === 4 && l.lat === 13.35 && l.lon === 76.54);
  await ev(`__vb.apps.openApp('maps'); 1`); await sleep(400);
  const m = await ev(`__vb.wm.get('maps').body.querySelector('iframe').src`);
  ok(`SEC-01 maps: rounded (${m.match(/marker=.*/)?.[0]})`, two(m.match(/marker=([-\d.]+),([-\d.]+)/).slice(1)));
  // kept by an earlier version: 3 decimals, no date. Then: a day old, and one still fresh.
  const again = async (loc, state) => { await ev(`__vb.wm.close(__vb.wm.get('weather')); 1`); await ev(`localStorage.setItem('vb.loc', ${JSON.stringify(JSON.stringify(loc))}); window.__old = 1; location.reload(); 1`); await until(ev, `!window.__old && window.__vb?.wm.get('yt')`, 15000); await ev(`__state = '${state}'; 1`); const n = await wx(); return {n, geo: await ev(`__geo`)}; };
  let r = await again({lat: 1.234, lon: 5.678}, 'prompt');
  ok(`SEC-01 one kept by an earlier version is rounded before it's used, without a question (${[...new Set(r.n)].join(', ')})`, two(r.n) && r.n[0] === '1.23' && r.geo === 0);
  r = await again({lat: 1.23, lon: 5.68, at: Date.now() - 25 * 3600e3}, 'granted');
  ok('SEC-01 looked up again after a day', r.geo === 1 && r.n[0] === '13.35');
  r = await again({lat: 1.23, lon: 5.68, at: Date.now() - 3600e3}, 'granted');
  ok('SEC-01 not before', r.geo === 0 && r.n[0] === '1.23');
  await ev(`__vb.apps.openApp('settings'); 1`); await sleep(500);
  ok('SEC-01 the note is in the settings', await ev(`/rounded to about 1 km/.test(__vb.wm.get('settings').body.textContent)`));
  await ev(`__vb.acts.exit(); document.querySelector('#privacy summary').click(); 1`); await sleep(300);
  ok('SEC-01 and on the start screen', await ev(`(e => e.open && e.getBoundingClientRect().height > 100 && /Piped/.test(e.textContent) && /1 km/.test(e.textContent))(document.querySelector('#privacy'))`));
};
