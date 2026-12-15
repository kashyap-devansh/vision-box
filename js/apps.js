import {$, h, esc, toast, store, clamp, fmtTime} from './util.js';
import {I, BRAND} from './icons.js';
import {initTour} from './tour.js';
import * as feed from './ytfeed.js';

/* App list. Web apps here allow being shown inside another page (checked: no X-Frame-Options / frame-ancestors block).
   Icons: 'sys' = interface icon on a colour, 'brand' = the real logo (Simple Icons), 'img' = the site's own app icon. */
const APPS = [
  {id: 'youtube', name: 'YouTube', brand: 'youtube', bg: '#fff', fg: '#f00', w: 1240},
  {id: 'spotify', name: 'Spotify', brand: 'spotify', bg: '#121212', fg: '#1ed760', w: 800, url: 'https://open.spotify.com/embed/playlist/37i9dQZF1DXcBWIGoYBM5M', fixed: true},
  {id: 'browser', name: 'Browser', sys: 'globe', bg: 'linear-gradient(160deg,#5ab0ff,#0a5bd8)', w: 1000},
  {id: 'photos', name: 'Photos', sys: 'image', bg: 'linear-gradient(160deg,#ffc04d,#ff5a6e)', w: 1000},
  {id: 'music', name: 'Music', sys: 'music', bg: 'linear-gradient(160deg,#ff6a95,#d8204f)', w: 800},
  {id: 'wiki', name: 'Wikipedia', brand: 'wikipedia', bg: '#fff', fg: '#111', w: 800, url: 'https://en.m.wikipedia.org/wiki/Main_Page'},
  {id: 'maps', name: 'Maps', brand: 'openstreetmap', bg: '#7ebc6f', fg: '#fff', w: 1000},
  {id: 'weather', name: 'Weather', sys: 'cloud-sun', bg: 'linear-gradient(160deg,#6fd0ff,#2275d8)'},
  {id: 'clock', name: 'Clock', sys: 'clock', bg: 'linear-gradient(160deg,#3b3e48,#101115)'},
  {id: 'cricket', name: 'Cricinfo', img: 'cricinfo', w: 800, url: 'https://www.espncricinfo.com/'},
  {id: 'amazon', name: 'Amazon', img: 'amazon', w: 800, url: 'https://www.amazon.in/'},
  {id: 'flipkart', name: 'Flipkart', img: 'flipkart', w: 800, url: 'https://www.flipkart.com/'},
  {id: 'news', name: 'NDTV News', img: 'ndtv', w: 800, url: 'https://www.ndtv.com/'},
  {id: 'imdb', name: 'IMDb', brand: 'imdb', bg: '#f5c518', fg: '#000', w: 800, url: 'https://m.imdb.com/'},
  {id: 'movies', name: 'Free Movies', brand: 'internetarchive', bg: '#1d1d1f', fg: '#fff', w: 1000, url: 'https://archive.org/details/feature_films'},
  {id: 'desmos', name: 'Desmos', img: 'desmos', w: 1000, url: 'https://www.desmos.com/calculator', fixed: true},
  {id: 'draw', name: 'Excalidraw', brand: 'excalidraw', bg: '#6965db', fg: '#fff', w: 1240, url: 'https://excalidraw.com/', fixed: true},
  {id: 'photopea', name: 'Photopea', brand: 'photopea', bg: '#18a497', fg: '#fff', w: 1240, url: 'https://www.photopea.com/', fixed: true},
  {id: 'settings', name: 'Settings', sys: 'settings', bg: 'linear-gradient(160deg,#9aa0b0,#4b5060)', w: 800},
  {id: 'tour', name: 'Tutorial', sys: 'graduation-cap', bg: 'linear-gradient(160deg,#ffd76a,#ff8a3d)'},
];

export function appIcon(a, cls = 'ico') {
  if (a.img) return `<span class="${cls} img" style="background-image:url(icons/apps/${a.img}.png)"></span>`;
  if (a.brand) return `<span class="${cls}" style="background:${a.bg};color:${a.fg}"><svg viewBox="0 0 24 24" class="b"><path d="${BRAND[a.brand]}"/></svg></span>`;
  return `<span class="${cls}" style="background:${a.bg}">${I[a.sys]}</span>`;
}

const WX = {0: ['sun', 'Clear'], 1: ['sun', 'Mostly clear'], 2: ['cloud-sun', 'Partly cloudy'], 3: ['cloud', 'Cloudy'], 45: ['fog', 'Fog'], 48: ['fog', 'Fog'],
  51: ['drizzle', 'Drizzle'], 53: ['drizzle', 'Drizzle'], 55: ['drizzle', 'Drizzle'], 61: ['rain', 'Rain'], 63: ['rain', 'Rain'], 65: ['rain', 'Heavy rain'],
  71: ['snow', 'Snow'], 73: ['snow', 'Snow'], 75: ['snow', 'Heavy snow'], 80: ['rain', 'Showers'], 81: ['rain', 'Showers'], 82: ['storm', 'Storm showers'],
  95: ['storm', 'Thunderstorm'], 96: ['storm', 'Thunderstorm'], 99: ['storm', 'Thunderstorm']};
const WXE = {sun: '☀️', 'cloud-sun': '⛅', cloud: '☁️', fog: '🌫️', drizzle: '🌦️', rain: '🌧️', snow: '🌨️', storm: '⛈️'};

export function ytId(s) {
  const m = String(s || '').match(/(?:youtu\.be\/|[?&]v=|\/shorts\/|\/live\/|\/embed\/)([\w-]{11})/);
  return m ? m[1] : null;
}
const firstUrl = s => (String(s || '').match(/https?:\/\/\S+/) || [])[0] || null;
const hostOf = u => { try { return new URL(u).host.replace(/^www\./, ''); } catch { return u; } };

export function initApps(ctx) {
  const {wm, S, saveS} = ctx;
  const acts = {};
  const winOf = el => el.closest('.win')?.__win;
  const gesture = fn => (fn.gesture = true, fn);
  const appOf = id => APPS.find(a => a.id === id);

  /* ---------- window controls ---------- */
  acts['win.close'] = el => wm.close(winOf(el));
  acts['win.float'] = el => {
    const w = winOf(el); if (!w) return;
    wm.toggleFloat(w);
    toast(w.kind === 'tile' ? 'Tiled' : 'Floating: pinch the bar to move it, drop it on the row to tile it', 2400);
  };
  acts['win.follow'] = el => {
    const w = winOf(el); if (!w) return;
    const on = wm.toggleFollow(w);
    toast(on ? 'Following you: it moves with your head and keeps its place in view' : 'Stays here: it stays in this spot in the room', 2400);
  };
  acts['win.closer'] = el => { const w = winOf(el); if (w) toast(`Distance ${Math.round(wm.nudgeDist(w, -1) * 100)}%`, 1200); };
  acts['win.further'] = el => { const w = winOf(el); if (w) toast(`Distance ${Math.round(wm.nudgeDist(w, 1) * 100)}%`, 1200); };
  acts['win.bigger'] = el => { const w = winOf(el); w && wm.grow(w, 1); };
  acts['win.smaller'] = el => { const w = winOf(el); w && wm.grow(w, -1); };

  /* ---------- launcher (like wofi: a floating panel in front of you) ---------- */
  function openHome() {
    // Like visionOS: everything else fades back while your apps are open.
    wm.dim = true; document.body.classList.add('homeopen');
    return wm.open({id: 'home', kind: 'ui', cls: 'home', w: 1080, h: 700, dist: 1.3, lazy: 0.18, chrome: false,
      onClose: () => { wm.dim = false; document.body.classList.remove('homeopen'); },
      html: `<div class="lhead"><button class="search" data-act="home.search">${I.search}<span>Search the web or type a website</span></button>
        <button class="cbtn" data-act="home" aria-label="Close">${I.x}</button></div>
        <div class="grid">${APPS.map(a => `<button class="app" data-act="app" data-app="${a.id}">${appIcon(a)}<span class="lbl">${a.name}</span></button>`).join('')}</div>`});
  }
  function toggleHome() {
    const w = wm.get('home');
    if (w) wm.close(w); else openHome();
  }
  acts.home = () => toggleHome();
  acts.app = el => { wm.close(wm.get('home')); openApp(el.dataset.app); };
  acts['home.search'] = () => {
    wm.close(wm.get('home'));
    openKeyboard({ph: 'Website (like amazon.in) or search', onGo: t => { const u = toUrl(t); const y = ytId(u); if (y) return playYT(y); openWeb(u, {id: 'web'}); }});
  };

  /* ---------- top bar (like Waybar) and dock ---------- */
  let bar, dock;
  function openBar() {
    bar = wm.open({id: 'bar', kind: 'ui', cls: 'bar', w: 1060, h: 68, pitch: 0.31, lazy: 0.32, chrome: false, html: `
      <div class="wsl">${[0, 1, 2, 3].map(n => `<button class="wsb" data-act="ws" data-n="${n}">${n + 1}</button>`).join('')}</div>
      <span class="spacer"></span><span class="bclock"></span><span class="spacer"></span>
      <span class="bwx"></span><span class="bbat"></span><span class="bhand">${I.hand}</span>`});
    const tick = () => {
      const n = new Date();
      bar.body.querySelector('.bclock').textContent = n.toLocaleDateString([], {weekday: 'short', day: 'numeric', month: 'short'}) + '  ' + n.toLocaleTimeString([], {hour: 'numeric', minute: '2-digit'});
    };
    tick(); setInterval(tick, 10000);
    navigator.getBattery?.().then(b => {
      const s = () => { bar.body.querySelector('.bbat').innerHTML = `${b.charging ? I['battery-charging'] : I.battery}${Math.round(b.level * 100)}%`; };
      s(); b.addEventListener('levelchange', s); b.addEventListener('chargingchange', s);
    });
    setInterval(() => bar.body.querySelector('.bhand').classList.toggle('on', /Hand seen/.test(ctx.handStatus?.() || '')), 500);
    weatherNow().then(x => { if (x) bar.body.querySelector('.bwx').textContent = `${WXE[x.ico]} ${x.t}°`; });
  }
  function openDock() {
    dock = wm.open({id: 'dock', kind: 'ui', cls: 'dock', w: 200, h: 104, pitch: -0.31, lazy: 0.32, chrome: false, html: ''});
  }
  function renderChrome() {
    if (bar) bar.body.querySelectorAll('.wsb').forEach(b => {
      const n = +b.dataset.n;
      b.classList.toggle('sel', n === wm.cur);
      b.classList.toggle('used', wm.count(n) > 0);
    });
    if (!dock) return;
    const open = [...wm.wins.values()].filter(w => (w.kind === 'tile' || w.kind === 'float' || w.kind === 'widget') && (w.ws < 0 || w.ws === wm.cur));
    const ic = w => appIcon(appOf(w.app) || {sys: 'app-window', bg: 'linear-gradient(160deg,#6a6f80,#3a3e4a)'}, 'dico');
    dock.body.innerHTML = `<button class="dbtn" data-act="home" aria-label="Apps">${I['layout-grid']}</button>
      ${open.length ? '<i class="dsep"></i>' : ''}
      ${open.map(w => `<button class="dapp ${w === wm.active ? 'sel' : ''}" data-act="dock.win" data-id="${w.id}">${ic(w)}</button>`).join('')}
      <i class="dsep"></i><button class="dbtn" data-act="recenter" aria-label="Bring windows here">${I['locate-fixed']}</button>`;
    const width = 30 + (open.length + 2) * 92 + (open.length ? 26 : 0) + 26;
    if (width !== dock.pw) wm.setSize(dock, width, 104);
  }
  let chromeT = 0;
  wm.onChange = () => { clearTimeout(chromeT); chromeT = setTimeout(renderChrome, 30); };
  acts.ws = el => setWs(+el.dataset.n);
  function setWs(n) { wm.setWs(n); renderChrome(); toast(`Workspace ${n + 1}`, 1000); }
  acts['dock.win'] = el => { const w = wm.get(el.dataset.id); if (w) { wm.focus(w); renderChrome(); } };

  function openApp(id) {
    const a = appOf(id);
    if (!a) return;
    let w;
    if (id === 'youtube') w = openYT();
    else if (id === 'photos') w = openPhotos();
    else if (id === 'music') w = openMusic();
    else if (id === 'browser') w = openWeb(store.get('lastUrl', 'https://en.m.wikipedia.org/wiki/Main_Page'), {id: 'web'});
    else if (id === 'weather') w = openWeather();
    else if (id === 'clock') w = openClock();
    else if (id === 'settings') w = openSettings();
    else if (id === 'tour') w = openTour();
    else if (id === 'maps') {
      const l = store.get('loc', {lat: 20.59, lon: 78.96});
      const d = store.get('loc') ? 0.04 : 12;
      w = openWeb(`https://www.openstreetmap.org/export/embed.html?bbox=${l.lon - d * 1.6},${l.lat - d},${l.lon + d * 1.6},${l.lat + d}&layer=mapnik${store.get('loc') ? `&marker=${l.lat},${l.lon}` : ''}`, {id: 'maps', title: 'Maps', noScroll: true, w: a.w});
    } else if (a.url) w = openWeb(a.url, {id: 'app:' + id, title: a.name, noScroll: !!a.fixed, w: a.w});
    if (w) { w.app = id; renderChrome(); }
    return w;
  }

  /* ---------- browser ---------- */
  function openWeb(url, o = {}) {
    const fresh = !wm.get(o.id || 'web');
    const w = wm.open({id: o.id || 'web', w: o.w || 1000, h: 720, html: `
      <div class="tbar">
        <button class="ib" data-act="web.back" aria-label="Back">${I['arrow-left']}</button>
        <button class="ib" data-act="web.reload" aria-label="Reload">${I['rotate-cw']}</button>
        <button class="url" data-act="web.type"><span></span></button>
        ${o.noScroll ? '' : `<button class="ib" data-act="web.up" aria-label="Scroll up">${I['chevron-up']}</button><button class="ib" data-act="web.down" aria-label="Scroll down">${I['chevron-down']}</button>`}
      </div>
      <div class="webview" data-scroll data-twin>
        <iframe ${o.noScroll ? 'style="height:100%"' : ''} allow="autoplay; encrypted-media; fullscreen; clipboard-write"
          sandbox="allow-scripts allow-same-origin allow-forms allow-popups allow-popups-to-escape-sandbox allow-presentation"></iframe>
      </div>
      <div class="tip">Blank page? That site doesn't allow being opened inside other apps.</div>
      <div class="splash"><div class="sico"></div><div class="sname"></div><i class="spin"></i></div>`});
    if (fresh) {
      const f = w.body.querySelector('iframe'), sp = w.body.querySelector('.splash');
      f.addEventListener('load', () => { if (f.src && f.src !== 'about:blank') sp.classList.add('gone'); });
      const a = appOf(o.id === 'web' ? 'browser' : o.id === 'maps' ? 'maps' : (o.id || '').replace('app:', ''));
      if (a) { sp.querySelector('.sico').innerHTML = appIcon(a, 'ico big'); sp.querySelector('.sname').textContent = a.name; }
    }
    if (fresh) { w.hist = []; w.title = o.title; w.app = o.id === 'web' ? 'browser' : o.id === 'maps' ? 'maps' : o.id?.replace('app:', ''); }
    navWeb(w, url, true);
    return w;
  }
  function navWeb(w, url, push) {
    const f = w.body.querySelector('iframe');
    const sp = w.body.querySelector('.splash'); sp?.classList.remove('gone');
    clearTimeout(w.spT); w.spT = setTimeout(() => sp?.classList.add('gone'), 9000);
    f.src = url;
    if (push) w.hist.push(url);
    w.body.querySelector('.url span').textContent = w.title || hostOf(url);
    scrollEl(w.body.querySelector('.webview'), -1e9);
    if (w.id === 'web') store.set('lastUrl', url);
    const tip = w.body.querySelector('.tip');
    tip.hidden = false;
    clearTimeout(w.tipT); w.tipT = setTimeout(() => (tip.hidden = true), 6000);
  }
  function toUrl(t) {
    t = t.trim();
    if (/^https?:\/\//i.test(t)) return t;
    if (/^[\w-]+(\.[\w-]+)+(\/\S*)?$/.test(t)) return 'https://' + t;
    return 'https://en.m.wikipedia.org/w/index.php?search=' + encodeURIComponent(t);
  }
  acts['web.back'] = el => { const w = winOf(el); if (w.hist.length > 1) { w.hist.pop(); navWeb(w, w.hist[w.hist.length - 1], false); } };
  acts['web.reload'] = el => { const w = winOf(el); navWeb(w, w.hist[w.hist.length - 1], false); };
  acts['web.up'] = el => scrollEl(winOf(el).body.querySelector('.webview'), -420);
  acts['web.down'] = el => scrollEl(winOf(el).body.querySelector('.webview'), 420);
  acts['web.type'] = el => {
    const w = winOf(el);
    openKeyboard({ph: 'Website (like amazon.in) or search', onGo: t => {
      const u = toUrl(t);
      const y = ytId(u);
      if (y) return playYT(y);
      w.title = null; navWeb(w, u, true);
    }});
  };

  /* Scroll a [data-scroll] box by moving its child. Shared with pinch-drag scrolling in main.js. */
  function scrollEl(box, dy) {
    if (!box) return;
    const inner = box.firstElementChild;
    const max = Math.max(0, inner.offsetHeight - box.clientHeight);
    const y = clamp((+box.dataset.sy || 0) + dy, 0, max);
    box.dataset.sy = y;
    inner.style.transform = `translate3d(0,${-y}px,0)`;
  }
  ctx.scrollEl = scrollEl;

  /* ---------- YouTube ---------- */
  const yt = {id: null, playing: false, time: 0, at: 0, muted: false, frame: null, ready: false, cinema: false,
    twin: null, tTime: 0, tAt: 0, tState: -1};
  const ytHello = f => {
    let n = 0;
    const iv = setInterval(() => {
      if (++n > 25 || !f.isConnected) return clearInterval(iv);
      f.contentWindow?.postMessage(JSON.stringify({event: 'listening', id: 1, channel: 'widget'}), '*');
    }, 400);
  };
  // Right-eye twin of the YouTube player: muted, kept in step with the real one.
  ctx.twins.onFrame = (f, box) => {
    if (!box.classList.contains('ytbox')) return;
    yt.twin = f; yt.tState = -1;
    f.addEventListener('load', () => ytHello(f), {once: true});
  };
  setInterval(() => {
    if (!yt.frame || !yt.twin?.isConnected || !yt.ready) return;
    const now = performance.now();
    const main = yt.time + (yt.playing ? (now - yt.at) / 1000 : 0);
    const twin = yt.tTime + (yt.tState === 1 ? (now - yt.tAt) / 1000 : 0);
    if (yt.playing && yt.tState !== 1 && yt.tState !== 3) ytCmd('playVideo', [], 'twin');
    if (!yt.playing && yt.tState === 1) ytCmd('pauseVideo', [], 'twin');
    if (Math.abs(main - twin) > 0.2) ytCmd('seekTo', [main + (yt.playing ? 0.15 : 0), true], 'twin');
  }, 1500);
  function openYT() {
    const w = wm.open({id: 'yt', w: 1240, h: 720, onClose: () => { yt.frame = null; yt.id = null; setCinema(false); }});
    w.app = 'youtube';
    if (!yt.id) renderYTHome(w);
    return w;
  }
  /* Our own YouTube screen: search, topics, a home feed, up next and history. (youtube.com itself can't be shown
     inside another page, so the lists come from ytfeed.js and videos play in YouTube's embedded player.) */
  const CHIPS = [['home', 'Home'], ['next', 'Up next'], ['Music', 'Music'], ['Gaming', 'Gaming'], ['News', 'News'],
    ['Cricket', 'Cricket'], ['Comedy', 'Comedy'], ['hist', 'Watched']];
  yt.tab = 'home'; yt.q = ''; yt.last = null;
  function renderYTHome(w, tab = yt.tab, q = yt.q) {
    if (!w) return;
    if (tab === 'next' && !yt.last) tab = 'home';
    yt.tab = tab; yt.q = q;
    yt.frame = null; yt.id = null;
    const chips = CHIPS.filter(([k]) => k !== 'next' || yt.last)
      .map(([k, n]) => `<button class="chip${tab === k ? ' sel' : ''}" data-act="yt.tab" data-tab="${k}">${n}</button>`).join('');
    w.body.innerHTML = `<div class="pad ythome">
      <div class="row"><span class="ytlogo">${appIcon(appOf('youtube'), 'mini')}YouTube</span>
        <button class="ysearch" data-act="yt.search">${I.search}<span>${tab === 'search' ? esc(q) : 'Search YouTube'}</span></button>
        <button data-act="yt.paste">${I.clipboard}Paste link</button></div>
      <div class="ychips">${chips}</div>
      <div data-scroll><div class="ytlist"><div class="empty">Loading videos…</div></div></div>
    </div>`;
    const list = w.body.querySelector('.ytlist'), my = ++yt.req;
    const show = (items, empty) => {
      if (my !== yt.req || !list.isConnected) return;
      list.innerHTML = items.length ? `<div class="ytgrid">${items.map(card).join('')}</div>` : `<div class="empty">${empty}</div>`;
      ctx.scrollEl?.(list.closest('[data-scroll]'), -1e9);
    };
    if (tab === 'hist') {
      const rec = store.get('ytRecent', []).map(r => typeof r === 'string' ? {id: r} : r);
      return show(rec, 'Videos you watch show up here.');
    }
    const job = tab === 'home' ? feed.trending() : tab === 'next' ? feed.upNext(yt.last) : feed.search(tab === 'search' ? q : tab);
    job.then(items => show(items.filter(v => !v.short), 'Nothing found.'))
      .catch(() => show([], `Couldn't reach YouTube's video list right now. You can still search again in a moment,
        paste a link, or open a video from the YouTube app with Share → VisionBox.`));
  }
  yt.req = 0;
  const card = v => `<button class="vcard" data-act="yt.play" data-id="${v.id}" data-t="${esc(v.title || '')}" data-c="${esc(v.ch || '')}">
      <span class="vt"><img src="https://i.ytimg.com/vi/${v.id}/mqdefault.jpg" alt="" loading="lazy">${v.dur ? `<b class="dur${v.dur < 0 ? ' live' : ''}">${feed.dur(v.dur)}</b>` : ''}</span>
      ${v.title ? `<span class="ti">${esc(v.title)}</span>` : ''}
      ${v.ch || v.views >= 0 ? `<span class="me">${esc([v.ch, feed.views(v.views ?? -1), v.ago].filter(Boolean).join(' · '))}</span>` : ''}
    </button>`;
  function playYT(id, info = {}) {
    const w = openYT();
    const rec = store.get('ytRecent', []).map(r => typeof r === 'string' ? {id: r} : r).filter(r => r.id !== id);
    rec.unshift({id, title: info.title || '', ch: info.ch || ''}); store.set('ytRecent', rec.slice(0, 30));
    yt.last = id;
    yt.id = id; yt.playing = true; yt.time = 0; yt.at = performance.now(); yt.ready = false;
    const src = `https://www.youtube.com/embed/${id}?enablejsapi=1&playsinline=1&rel=0&autoplay=1&origin=${encodeURIComponent(location.origin)}`;
    w.body.innerHTML = `
      <div class="ytbox" data-twin data-twin-src="${src}&mute=1&controls=0"><iframe src="${src}" allow="autoplay; encrypted-media; picture-in-picture; fullscreen" referrerpolicy="strict-origin-when-cross-origin"></iframe>
        <button class="ytcatch" data-act="yt.toggle" aria-label="Play or pause"></button></div>
      <div class="tbar">
        <button class="ib" data-act="yt.home" aria-label="Videos">${I.list}</button>
        <span class="spacer"></span>
        <button class="ib" data-act="yt.back" aria-label="Back 10 seconds">${I.rewind}</button>
        <button class="ib big ytPlay" data-act="yt.toggle" aria-label="Play or pause">${I.pause}</button>
        <button class="ib" data-act="yt.fwd" aria-label="Forward 10 seconds">${I['fast-forward']}</button>
        <button class="ib ytMute" data-act="yt.mute" aria-label="Mute">${I['volume-2']}</button>
        <span class="spacer"></span>
        <button data-act="yt.cinema" class="ytCin">${I.clapperboard}Cinema</button>
      </div>`;
    yt.frame = w.body.querySelector('iframe');
    yt.frame.addEventListener('load', () => ytHello(yt.frame), {once: true});
    wm.focus(w);
  }
  function ytCmd(func, args = [], to = 'both') {
    const msg = JSON.stringify({event: 'command', func, args, id: 1, channel: 'widget'});
    if (to !== 'twin') yt.frame?.contentWindow?.postMessage(msg, '*');
    if (to !== 'main' && yt.twin?.isConnected && func !== 'unMute' && func !== 'mute') yt.twin.contentWindow?.postMessage(msg, '*');
  }
  function ytUI() {
    const w = wm.get('yt'); if (!w) return;
    const p = w.body.querySelector('.ytPlay'); if (p) p.innerHTML = yt.playing ? I.pause : I.play;
    const m = w.body.querySelector('.ytMute'); if (m) m.innerHTML = yt.muted ? I['volume-x'] : I['volume-2'];
    w.body.querySelector('.ytCin')?.classList.toggle('sel', yt.cinema);
  }
  addEventListener('message', e => {
    if (!/^https:\/\/www\.youtube(-nocookie)?\.com$/.test(e.origin) || !yt.frame) return;
    let d; try { d = typeof e.data === 'string' ? JSON.parse(e.data) : e.data; } catch { return; }
    const i = d?.info;
    if (yt.twin && e.source === yt.twin.contentWindow) {
      if (i && typeof i === 'object') {
        if (typeof i.currentTime === 'number') { yt.tTime = i.currentTime; yt.tAt = performance.now(); }
        if (typeof i.playerState === 'number') yt.tState = i.playerState;
      }
      return;
    }
    if (e.source !== yt.frame.contentWindow) return;
    if (d.event === 'initialDelivery' || d.event === 'onReady') yt.ready = true;
    if (i && typeof i === 'object') {
      yt.ready = true;
      if (typeof i.currentTime === 'number') { yt.time = i.currentTime; yt.at = performance.now(); }
      if (typeof i.playerState === 'number') yt.playing = i.playerState === 1 || i.playerState === 3;
      if (typeof i.muted === 'boolean') yt.muted = i.muted;
      ytUI();
    }
  });
  acts['yt.play'] = el => playYT(el.dataset.id, {title: el.dataset.t, ch: el.dataset.c});
  acts['yt.home'] = el => { setCinema(false); renderYTHome(winOf(el), yt.last ? 'next' : yt.tab); };
  acts['yt.tab'] = el => renderYTHome(winOf(el), el.dataset.tab, '');
  acts['yt.search'] = el => { const w = winOf(el); openKeyboard({ph: 'Search YouTube', value: yt.tab === 'search' ? yt.q : '', onGo: t => {
    t = t.trim(); if (!t) return;
    const id = ytId(t); if (id) return playYT(id);
    renderYTHome(w, 'search', t);
  }}); };
  acts['yt.toggle'] = () => { yt.time = ytNow(); yt.at = performance.now(); ytCmd(yt.playing ? 'pauseVideo' : 'playVideo'); yt.playing = !yt.playing; ytUI(); };
  const ytNow = () => yt.time + (yt.playing ? (performance.now() - yt.at) / 1000 : 0);
  acts['yt.back'] = () => { yt.time = Math.max(0, ytNow() - 10); yt.at = performance.now(); ytCmd('seekTo', [yt.time, true]); };
  acts['yt.fwd'] = () => { yt.time = ytNow() + 10; yt.at = performance.now(); ytCmd('seekTo', [yt.time, true]); };
  acts['yt.mute'] = () => { ytCmd(yt.muted ? 'unMute' : 'mute'); yt.muted = !yt.muted; ytUI(); };
  // Cinema: the video floats big in front of you and the room goes dark.
  function setCinema(on) {
    const w = wm.get('yt');
    if (on === yt.cinema) return;
    yt.cinema = on;
    document.body.classList.toggle('cinema', on);
    if (w) {
      if (on) { if (w.kind === 'tile') wm.toggleFloat(w); w.s = 1; w.d.t = 1.6; w.dirty = true; wm.focus(w); }
      else if (w.kind === 'float') wm.toggleFloat(w);
    }
    for (const c of [bar, dock]) if (c) c.minimised = on;   // nothing in the way of the film
    ytUI();
  }
  acts['yt.cinema'] = () => setCinema(!yt.cinema);
  acts['yt.paste'] = gesture(async () => {
    try {
      const t = await navigator.clipboard.readText();
      const id = ytId(t);
      if (id) playYT(id); else toast('No YouTube link on the clipboard');
    } catch { toast('Clipboard blocked. Use Share → VisionBox instead'); }
  });
  acts['yt.type'] = () => openKeyboard({ph: 'Paste or type a YouTube link', onGo: t => {
    const id = ytId(t) || (/^[\w-]{11}$/.test(t.trim()) ? t.trim() : null);
    if (id) playYT(id); else toast('That doesn\'t look like a YouTube link');
  }});

  /* ---------- photos & videos ---------- */
  const media = [];
  function addMedia(files) {
    for (const f of files) media.push({url: URL.createObjectURL(f), type: f.type.startsWith('video') ? 'video' : 'image', name: f.name});
    renderPhotos();
  }
  ctx.addMedia = addMedia;
  ctx.mediaCount = () => media.length;
  function openPhotos() {
    const w = wm.open({id: 'photos', w: 1000, h: 720});
    renderPhotos();
    return w;
  }
  function renderPhotos() {
    const w = wm.get('photos'); if (!w) return;
    w.body.innerHTML = `<div class="pad">
      <div class="row"><h2>Photos</h2><span class="spacer"></span><button data-act="media.add">${I.plus}Add</button></div>
      <div data-scroll><div class="thumbs">${media.length ? media.map((m, i) => `<button class="thumb" data-act="media.open" data-i="${i}">
        ${m.type === 'image' ? `<img src="${m.url}" alt="" loading="lazy">` : `<video src="${m.url}#t=0.5" muted preload="metadata"></video><span class="badge">${I.play}</span>`}
      </button>`).join('') : '<div class="empty">Add photos and videos from your phone. It is easiest on the start screen, before the phone goes in the headset.</div>'}</div></div>
    </div>`;
  }
  acts['media.add'] = gesture(() => $('#pickMedia').click());
  acts['media.open'] = el => openViewer(+el.dataset.i);

  let viewerVideo = null;
  function openViewer(i) {
    const m = media[i]; if (!m) return;
    const w = wm.open({id: 'viewer', w: 1240, h: 720, onClose: () => { viewerVideo?.pause(); viewerVideo = null; }});
    w.app = 'photos';
    w.i = i;
    viewerVideo?.pause();
    w.body.innerHTML = `<div class="stage">${m.type === 'image' ? `<img src="${m.url}" alt="">` : `<video src="${m.url}" playsinline autoplay></video>`}</div>
      <div class="tbar">
        <button class="ib" data-act="view.prev" aria-label="Previous">${I['chevron-left']}</button>
        ${m.type === 'video' ? `<button class="ib" data-act="vid.back">${I.rewind}</button><button class="ib vPlay" data-act="vid.toggle">${I.pause}</button><button class="ib" data-act="vid.fwd">${I['fast-forward']}</button>
          <button class="seek" data-seek="vid"><b></b></button><span class="time">0:00</span>` : `<span class="name">${esc(m.name)}</span>`}
        <button class="ib" data-act="view.next" aria-label="Next">${I['chevron-right']}</button>
      </div>`;
    viewerVideo = w.body.querySelector('video');
    if (viewerVideo) {
      const bar = w.body.querySelector('.seek b'), time = w.body.querySelector('.time'), btn = w.body.querySelector('.vPlay');
      const v = viewerVideo;
      v.addEventListener('timeupdate', () => {
        bar.style.transform = `scaleX(${v.duration ? v.currentTime / v.duration : 0})`;
        time.textContent = `${fmtTime(v.currentTime)} / ${fmtTime(v.duration)}`;
      });
      v.addEventListener('play', () => (btn.innerHTML = I.pause));
      v.addEventListener('pause', () => (btn.innerHTML = I.play));
      v.play().catch(() => {});
    }
  }
  acts['view.prev'] = el => openViewer((winOf(el).i - 1 + media.length) % media.length);
  acts['view.next'] = el => openViewer((winOf(el).i + 1) % media.length);
  acts['vid.toggle'] = () => viewerVideo && (viewerVideo.paused ? viewerVideo.play() : viewerVideo.pause());
  acts['vid.back'] = () => viewerVideo && (viewerVideo.currentTime -= 10);
  acts['vid.fwd'] = () => viewerVideo && (viewerVideo.currentTime += 10);

  /* ---------- music ---------- */
  const tracks = [];
  const audio = new Audio();
  let cur = -1;
  audio.addEventListener('ended', () => playTrack((cur + 1) % tracks.length));
  audio.addEventListener('timeupdate', () => {
    const w = wm.get('music'); if (!w) return;
    const b = w.body.querySelector('.seek b'), t = w.body.querySelector('.time');
    if (b) b.style.transform = `scaleX(${audio.duration ? audio.currentTime / audio.duration : 0})`;
    if (t) t.textContent = `${fmtTime(audio.currentTime)} / ${fmtTime(audio.duration)}`;
  });
  audio.addEventListener('play', musicUI);
  audio.addEventListener('pause', musicUI);
  function addAudio(files) {
    for (const f of files) tracks.push({url: URL.createObjectURL(f), name: f.name.replace(/\.[^.]+$/, '')});
    renderMusic();
  }
  ctx.addAudio = addAudio;
  ctx.trackCount = () => tracks.length;
  function openMusic() { const w = wm.open({id: 'music', w: 800, h: 720}); renderMusic(); return w; }
  function renderMusic() {
    const w = wm.get('music'); if (!w) return;
    w.body.innerHTML = `<div class="pad">
      <div class="row"><h2>Music</h2><span class="spacer"></span><button data-act="music.add">${I.plus}Add</button></div>
      <div class="np"><span class="art">${I.music}</span><div><b>${cur >= 0 ? esc(tracks[cur].name) : 'Nothing playing'}</b><span class="sub">${tracks.length} songs</span></div></div>
      <div class="row ctl"><button class="ib" data-act="music.prev">${I['skip-back']}</button><button class="ib big mPlay" data-act="music.toggle">${I.play}</button><button class="ib" data-act="music.next">${I['skip-forward']}</button>
        <button class="seek" data-seek="music"><b></b></button><span class="time">0:00</span></div>
      <div data-scroll><div class="tracks">${tracks.length ? tracks.map((t, i) => `<button class="track ${i === cur ? 'sel' : ''}" data-act="music.play" data-i="${i}">${esc(t.name)}</button>`).join('')
        : '<div class="empty">Add songs from your phone. It is easiest on the start screen.</div>'}</div></div>
    </div>`;
    musicUI();
  }
  function musicUI() {
    const b = wm.get('music')?.body.querySelector('.mPlay');
    if (b) b.innerHTML = audio.paused ? I.play : I.pause;
  }
  function playTrack(i) {
    if (!tracks[i]) return;
    cur = i; audio.src = tracks[i].url; audio.play().catch(() => {});
    renderMusic();
  }
  acts['music.add'] = gesture(() => $('#pickAudio').click());
  acts['music.play'] = el => playTrack(+el.dataset.i);
  acts['music.toggle'] = () => { if (cur < 0) return playTrack(0); audio.paused ? audio.play() : audio.pause(); };
  acts['music.next'] = () => playTrack((cur + 1) % tracks.length);
  acts['music.prev'] = () => playTrack((cur - 1 + tracks.length) % tracks.length);

  /* Seek bars: pinch/tap position along the bar picks the time. */
  ctx.seek = (el, frac) => {
    const m = el.dataset.seek === 'vid' ? viewerVideo : audio;
    if (m && m.duration) m.currentTime = clamp(frac, 0, 1) * m.duration;
  };

  /* ---------- clock widget ---------- */
  let clockT = 0;
  function openClock() {
    const w = wm.open({id: 'clock', kind: 'widget', cls: 'clock', w: 470, h: 230, dist: 1.45,
      onClose: () => clearInterval(clockT), html: '<div class="pad"><div class="t"></div><div class="d"></div></div>'});
    const tick = () => {
      const n = new Date();
      w.body.querySelector('.t').textContent = n.toLocaleTimeString([], {hour: 'numeric', minute: '2-digit'});
      w.body.querySelector('.d').textContent = n.toLocaleDateString([], {weekday: 'long', day: 'numeric', month: 'long'});
    };
    tick(); clearInterval(clockT); clockT = setInterval(tick, 5000);
    return w;
  }

  /* ---------- weather ---------- */
  function getLoc() {
    const c = store.get('loc');
    if (c) return Promise.resolve(c);
    return new Promise(r => {
      if (!navigator.geolocation) return r(null);
      navigator.geolocation.getCurrentPosition(p => {
        const l = {lat: +p.coords.latitude.toFixed(3), lon: +p.coords.longitude.toFixed(3)};
        store.set('loc', l); r(l);
      }, () => r(null), {timeout: 10000, maximumAge: 3600e3});
    });
  }
  ctx.getLoc = getLoc;
  let wxCache = null;
  async function weatherData() {
    if (wxCache && Date.now() - wxCache.at < 15 * 60e3) return wxCache;
    const loc = await getLoc();
    if (!loc) return null;
    const [wx, place] = await Promise.all([
      fetch(`https://api.open-meteo.com/v1/forecast?latitude=${loc.lat}&longitude=${loc.lon}&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min,weather_code&forecast_days=4&timezone=auto`).then(r => r.json()),
      fetch(`https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=${loc.lat}&longitude=${loc.lon}&localityLanguage=en`).then(r => r.json()).catch(() => ({})),
    ]);
    wxCache = {wx, place, at: Date.now()};
    return wxCache;
  }
  async function weatherNow() {
    try { const d = await weatherData(); if (!d) return null; const c = d.wx.current; return {t: Math.round(c.temperature_2m), ico: (WX[c.weather_code] || ['cloud'])[0]}; }
    catch { return null; }
  }
  function openWeather() {
    const fresh = !wm.get('weather');
    const w = wm.open({id: 'weather', kind: 'widget', cls: 'weather', w: 560, h: 290, dist: 1.45, html: '<div class="pad"><div class="sub">Loading weather…</div></div>'});
    if (fresh) fillWeather(w);
    return w;
  }
  async function fillWeather(w) {
    try {
      const data = await weatherData();
      if (!data) { w.body.innerHTML = '<div class="pad"><h2>Weather</h2><p class="sub">Allow location to see the weather.</p></div>'; return; }
      const {wx, place} = data;
      const c = wx.current, d = wx.daily, [ico, txt] = WX[c.weather_code] || ['cloud', ''];
      const day = i => new Date(d.time[i] + 'T12:00').toLocaleDateString([], {weekday: 'short'});
      w.body.innerHTML = `<div class="pad">
        <div class="sub">${esc(place.city || place.locality || 'Your location')} · ${txt}</div>
        <div class="now"><span class="em">${WXE[ico]}</span><span class="tmp">${Math.round(c.temperature_2m)}°</span>
          <span class="sub">H ${Math.round(d.temperature_2m_max[0])}°<br>L ${Math.round(d.temperature_2m_min[0])}°</span></div>
        <div class="days">${[1, 2, 3].map(i => `<span>${day(i)} ${WXE[(WX[d.weather_code[i]] || ['cloud'])[0]]} ${Math.round(d.temperature_2m_max[i])}°</span>`).join('')}</div>
      </div>`;
    } catch { w.body.innerHTML = '<div class="pad"><h2>Weather</h2><p class="sub">Couldn\'t load the weather. Check your internet.</p></div>'; }
  }

  /* ---------- keyboard ---------- */
  const kb = {text: '', onGo: null};
  function openKeyboard({ph = '', value = '', onGo}) {
    kb.text = value; kb.onGo = onGo;
    const rows = ['1234567890', 'qwertyuiop', 'asdfghjkl', 'zxcvbnm'];
    const w = wm.open({id: 'kbd', kind: 'ui', cls: 'kbd', w: 1060, h: 560, pitch: -0.2, dist: 1.3, lazy: 0.2, chrome: false,
      html: `<div class="pad"><div class="kout" data-ph="${esc(ph)}"></div>
      ${rows.map(r => `<div class="krow">${[...r].map(c => `<button class="key" data-act="key" data-k="${c}">${c}</button>`).join('')}</div>`).join('')}
      <div class="krow">${['.', '/', ':', '-', '_'].map(c => `<button class="key" data-act="key" data-k="${c}">${c}</button>`).join('')}
        <button class="key wide" data-act="key" data-k=" ">space</button><button class="key" data-act="key" data-k=".com">.com</button>
        <button class="key" data-act="kbsp" aria-label="Delete">${I.delete}</button></div>
      <div class="krow"><button data-act="kclear">Clear</button><button data-act="kpaste">${I.clipboard}Paste</button><span class="spacer"></span>
        <button data-act="kclose">Cancel</button><button class="kgo" data-act="kgo">${I['corner-down-left']}Go</button></div></div>`});
    kbUI();
    return w;
  }
  function kbUI() { const o = wm.get('kbd')?.body.querySelector('.kout'); if (o) o.textContent = kb.text; }
  acts.key = el => { kb.text += el.dataset.k; kbUI(); };
  acts.kbsp = () => { kb.text = kb.text.slice(0, -1); kbUI(); };
  acts.kclear = () => { kb.text = ''; kbUI(); };
  acts.kclose = () => wm.close(wm.get('kbd'));
  acts.kgo = () => { const t = kb.text.trim(); wm.close(wm.get('kbd')); if (t) kb.onGo?.(t); };
  acts.kpaste = gesture(async () => { try { kb.text += await navigator.clipboard.readText(); kbUI(); } catch { toast('Clipboard blocked'); } });
  addEventListener('keydown', e => {
    if (!wm.get('kbd')) return;
    if (e.key === 'Enter') acts.kgo();
    else if (e.key === 'Backspace') acts.kbsp();
    else if (e.key === 'Escape') acts.kclose();
    else if (e.key.length === 1) { kb.text += e.key; kbUI(); }
    else return;
    e.preventDefault();
  });

  /* ---------- settings ---------- */
  let statT = 0;
  function openSettings() {
    const w = wm.open({id: 'settings', cls: 'set', w: 800, h: 720, onClose: () => clearInterval(statT)});
    renderSettings();
    clearInterval(statT);
    statT = setInterval(() => { const e = wm.get('settings')?.body.querySelector('.hstat'); if (e) e.textContent = ctx.handStatus(); }, 500);
    return w;
  }
  function renderSettings() {
    const w = wm.get('settings'); if (!w) return;
    const seg = (k, label, opts) => `<div class="srow"><span>${label}</span><div class="segs">${opts.map(([v, t]) =>
      `<button data-act="set.pick" data-k="${k}" data-v="${v}" class="${String(S[k]) === String(v) ? 'sel' : ''}">${t}</button>`).join('')}</div></div>`;
    const tog = (k, label) => `<div class="srow"><span>${label}</span><button data-act="set.tog" data-k="${k}" class="sw ${S[k] ? 'on' : ''}" aria-label="${label}"><i></i></button></div>`;
    const num = (k, label, v) => `<div class="srow"><span>${label}</span><div class="segs"><button class="ib" data-act="set.num" data-k="${k}" data-d="-1">${I.minus}</button><span class="val">${v}</span><button class="ib" data-act="set.num" data-k="${k}" data-d="1">${I.plus}</button></div></div>`;
    w.body.innerHTML = `<div class="pad"><h2>Settings</h2>
      <div data-scroll><div class="slist">
      <h3>View</h3>
      ${seg('vr', 'Mode', [[true, 'VR box'], [false, 'In hand']])}
      ${seg('theme', 'Style', [['vision', 'Vision'], ['hypr', 'Hyprland']])}
      ${num('world', 'World size (VR box)', Math.round(S.world * 100) + '%')}
      ${num('ipd', 'Eye distance', Math.round(S.ipd * 1000) / 10 + '%')}
      ${num('fov', 'Camera angle', S.fov + '°')}
      <div class="srow"><span>Camera</span><button data-act="cam.next">${I['switch-camera']}Switch camera</button></div>
      ${seg('res', 'Camera quality', [[720, '720p'], [1080, '1080p']])}
      ${tog('glass', 'Frosted glass')}
      <h3>Hands</h3>
      ${tog('hands', 'Hand tracking')}
      ${seg('aim', 'Point with', [['ray', 'Fingertip'], ['look', 'Look + pinch']])}
      ${seg('handLook', 'Your hand over windows', [['ghost', 'See-through'], ['solid', 'Solid'], ['off', 'Hidden']])}
      ${tog('dwellGaze', 'No hand: look at a button to click')}
      <div class="srow"><span>Status</span><span class="hstat sub">${esc(ctx.handStatus())}</span></div>
      <h3>Windows</h3>
      <div class="row"><button data-act="recenter">${I['locate-fixed']}Bring windows here</button><button data-act="set.reset">${I.x}Close all</button><button data-act="exit">${I.power}Exit</button></div>
      <div class="row"><button data-act="app" data-app="tour">${I['graduation-cap']}Tutorial</button></div>
      </div></div></div>`;
  }
  acts['set.tog'] = el => { const k = el.dataset.k; S[k] = !S[k]; saveS(); ctx.apply(k); renderSettings(); };
  acts['set.pick'] = el => {
    const k = el.dataset.k, v = el.dataset.v;
    S[k] = v === 'true' ? true : v === 'false' ? false : /^\d+$/.test(v) ? +v : v;
    saveS(); ctx.apply(k); renderSettings();
  };
  acts['set.num'] = el => {
    const k = el.dataset.k, d = +el.dataset.d;
    if (k === 'ipd') S.ipd = clamp(Math.round((S.ipd + d * 0.005) * 1000) / 1000, 0.36, 0.6);
    if (k === 'fov') S.fov = clamp(S.fov + d * 2, 40, 100);
    if (k === 'world') S.world = clamp(Math.round((S.world + d * 0.05) * 100) / 100, 0.35, 1);
    saveS(); ctx.apply(k); renderSettings();
  };
  acts['set.reset'] = () => { for (const w of [...wm.wins.values()]) if (w.kind !== 'ui') wm.close(w); };
  acts.recenter = () => { wm.recenter(); toast('Windows moved in front of you', 1400); };

  /* ---------- shared links (Android share sheet → VisionBox) ---------- */
  function openShared(p) {
    const raw = p.get('url') || p.get('text') || p.get('title');
    const url = firstUrl(raw) || firstUrl(p.get('text'));
    if (!url) return false;
    wm.close(wm.get('home'));
    const id = ytId(url);
    if (id) { playYT(id); return true; }
    const sp = url.match(/open\.spotify\.com\/(track|album|playlist|episode|show|artist)\/(\w+)/);
    if (sp) { const w = openWeb(`https://open.spotify.com/embed/${sp[1]}/${sp[2]}`, {id: 'app:spotify', title: 'Spotify', noScroll: true, w: 800}); w.app = 'spotify'; return true; }
    openWeb(url, {id: 'web'});
    return true;
  }

  function openDefaults() {
    openBar();
    openDock();
    placeChrome(S.vr);
    openHome();
    renderChrome();
  }

  // Hand-held, the view is shorter: bring the bar and dock closer to the middle.
  function placeChrome(vr) {
    const p = vr ? 0.43 : 0.3;   // clear of the (big) app windows: the bar above them, the dock below
    if (bar) { bar.op = p; bar.chasing = true; }
    if (dock) { dock.op = -p; dock.chasing = true; }
  }

  const tourOpen = initTour(ctx, acts, openHome);
  function openTour() { const w = tourOpen(); w.app = 'tour'; renderChrome(); return w; }

  return {acts, openDefaults, openShared, openApp, toggleHome, openKeyboard, playYT, setWs, placeChrome, openTour};
}
