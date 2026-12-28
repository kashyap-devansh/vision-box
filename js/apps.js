import {$, h, esc, toast, store, clamp, fmtTime} from './util.js';
import {I, BRAND} from './icons.js';
import {initTour} from './tour.js';
import * as feed from './ytfeed.js';
import {angDiff} from './wm.js';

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
  {id: 'stocks', name: 'Stocks', sys: 'chart-candlestick', bg: 'linear-gradient(160deg,#2bd48f,#0f7a4f)', w: 1000},
  {id: 'keyboard', name: 'Keyboard', sys: 'keyboard', bg: 'linear-gradient(160deg,#7b8294,#454b5a)'},
  {id: 'airdraw', name: 'Air draw', sys: 'pen-line', bg: 'linear-gradient(160deg,#ff7ab8,#e0307a)'},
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
  /* − / + (SK Vision's Bigger / Smaller): one control that moves the screen closer (bigger) or further away
     (smaller). With the same picture in both eyes, closer and bigger look exactly the same, so they're one thing. */
  const near = (el, dir) => { const w = winOf(el); if (!w) return; const dk = wm.nudgeDist(w, dir); toast(`Size ${Math.round(100 / dk)}%`, 1200); ctx.twins?.sync(w); };
  acts['win.bigger'] = el => near(el, -1);
  acts['win.smaller'] = el => near(el, 1);

  /* ---------- your apps: a grid of real app icons in front of you; everything else fades back ---------- */
  function openHome() {
    ctx.toggleMenu?.(false);
    return wm.open({id: 'home', kind: 'ui', cls: 'home', w: 1000, dist: 1.3, lazy: 0.2, chrome: false, modal: true,
      html: `<div class="lhead"><button class="search" data-act="home.search">${I.search}<span>Search the web or type a website</span></button>
        <button class="cbtn" data-act="home.more" aria-label="More">${I['ellipsis-vertical'] || '⋯'}</button>
        <button class="cbtn" data-act="home" aria-label="Close">${I.x}</button></div>
        <div class="grid">${APPS.map(a => `<button class="app" data-act="app" data-app="${a.id}">${appIcon(a)}<span class="lbl">${esc(nameOf(a))}</span></button>`).join('')}</div>`});
  }
  const toggleHome = () => { const w = wm.get('home'); if (w) wm.close(w); else openHome(); };
  acts.app = el => { wm.close(wm.get('home')); ctx.toggleMenu?.(false); openApp(el.dataset.app); };
  acts.home = () => toggleHome();
  acts.menu = () => toggleHome();
  acts['home.more'] = () => { wm.close(wm.get('home')); ctx.toggleMenu?.(true); };
  acts['home.search'] = () => { wm.close(wm.get('home')); openApp('keyboard'); };
  acts['menu.close'] = () => ctx.toggleMenu?.(false);

  // The Menu sheet: every app, then the things SK Vision's menu has.
  function renderMenu() {
    const box = $('#menu .mlist'); if (!box) return;
    const mi = a => a.img ? `<i class="mi" style="background-image:url(icons/apps/${a.img}.png)"></i>`
      : `<i class="mi" style="background:${a.bg};color:${a.fg || '#fff'}">${a.brand ? `<svg viewBox="0 0 24 24" class="b"><path d="${BRAND[a.brand]}"/></svg>` : I[a.sys]}</i>`;
    const on = id => !!wm.get(id);
    box.innerHTML = `
      <h3>Screens</h3>
      <div class="row"><button data-act="recenter">Bring all here</button>
        <button data-act="menu.widget" data-w="info">${on('info') ? 'Hide' : 'Show'} hand controls</button>
        <button data-act="menu.widget" data-w="clock">${on('clock') ? 'Hide' : 'Show'} clock</button>
        <button data-act="menu.widget" data-w="weather">${on('weather') ? 'Hide' : 'Show'} weather</button>
        <button data-act="set.tog" data-k="handLines">${S.handLines ? 'Hide hand lines' : 'Show hand lines'}</button>
        <button data-act="set.tog" data-k="swapLR">Swap left/right</button>
        <button data-act="layout.reset">Reset layout</button><button data-act="set.reset">Close all</button><button data-act="beep">Sound test</button></div>
      <h3>View</h3>
      <div class="row"><button data-act="set.pick" data-k="vr" data-v="true" class="${S.vr ? 'sel' : ''}">VR box</button>
        <button data-act="set.pick" data-k="vr" data-v="false" class="${S.vr ? '' : 'sel'}">In hand</button>
        <button data-act="app" data-app="settings">Settings</button><button data-act="app" data-app="tour">Tutorial</button><button data-act="exit">Exit</button></div>
      <h3>Type</h3>
      <div class="row"><button data-act="menu.search">Website or search</button><button data-act="yt.type">Play a YouTube link</button></div>
      <h3>All apps</h3>
      <div class="row">${APPS.filter(a => a.id !== 'tour' && a.id !== 'settings').map(a => `<button data-act="app" data-app="${a.id}">${mi(a)}${esc(nameOf(a))}</button>`).join('')}</div>
      <div class="row"><button data-act="menu.close">Close menu</button></div>`;
  }
  ctx.renderMenu = renderMenu;
  acts['menu.search'] = () => { ctx.toggleMenu?.(false); openApp('keyboard'); };
  acts['menu.widget'] = el => {
    const id = el.dataset.w, w = wm.get(id);
    if (w) wm.close(w); else openApp(id);
    renderMenu();
  };
  acts.beep = () => {
    try {
      const a = new (window.AudioContext || window.webkitAudioContext)(), o = a.createOscillator(), g = a.createGain();
      o.frequency.value = 660; g.gain.value = 0.25; o.connect(g); g.connect(a.destination); o.start(); o.stop(a.currentTime + 0.4);
      toast('Heard a beep? Then the phone is fine. If not: volume up, silent mode off');
    } catch { toast('Tap Sound test with your finger'); }
  };
  acts.sound = () => {
    if (!yt.frame) return toast('Play a video first, then tap 🔊');
    ytCmd('unMute'); ytCmd('setVolume', [100]); yt.muted = false; ytUI();
    toast('Sound on. Still silent? Tap the video once with your finger');
  };

  function openApp(id) {
    const a = appOf(id) || (id === 'info' ? {id} : null);
    if (!a) return;
    let w;
    if (id === 'info') w = openInfo();
    else if (id === 'stocks') w = openStocks();
    else if (id === 'keyboard') return openKeyboard({ph: 'Website (like amazon.in) or search', onGo: t => { const u = toUrl(t); const y = ytId(u); if (y) return playYT(y); openWeb(u, {id: 'web'}); }});
    else if (id === 'airdraw') return ctx.setMode?.('draw');
    else if (id === 'youtube') w = openYT();
    else if (id === 'photos') w = openPhotos();
    else if (id === 'music') w = openMusic();
    else if (id === 'browser') w = openWeb(store.get('lastUrl', 'https://en.m.wikipedia.org/wiki/Main_Page'), {id: 'web'});
    else if (id === 'weather') w = openWeather();
    else if (id === 'clock') w = openClock();
    else if (id === 'settings') w = openSettings();
    else if (id === 'tour') w = openTour();
    else if (id === 'maps') {
      const l = store.get('loc', {lat: 20.59, lon: 78.96}); l.lat = coarse(l.lat); l.lon = coarse(l.lon);
      const d = store.get('loc') ? 0.04 : 12;
      w = openWeb(`https://www.openstreetmap.org/export/embed.html?bbox=${l.lon - d * 1.6},${l.lat - d},${l.lon + d * 1.6},${l.lat + d}&layer=mapnik${store.get('loc') ? `&marker=${l.lat},${l.lon}` : ''}`, {id: 'maps', title: 'Maps', noScroll: true, w: a.w});
    } else if (a.url) w = openWeb(a.url, {id: 'app:' + id, title: a.name, noScroll: !!a.fixed, w: a.w});
    if (w) w.app = id;
    return w;
  }

  /* ---------- browser ---------- */
  /* In a VR box a website can be read and scrolled, not used: browsers don't let one page press things inside another
     site's page. So it's called what it is there, with a way to where it does work: phone in hand, touched directly. */
  const nameOf = a => a.id === 'browser' && ctx.S.vr ? 'Reader' : a.name;
  acts['web.hand'] = el => {
    const w = winOf(el); ctx.S.vr = false; ctx.saveS(); ctx.apply('vr'); wm.focus(w);
    toast('Take the phone out of the box: now you can touch the page. Settings → Mode brings the VR box back', 6000);
  };
  function openWeb(url, o = {}) {
    const fresh = !wm.get(o.id || 'web');
    const w = wm.open({id: o.id || 'web', w: o.w || 1000, h: 720, html: `
      <div class="tbar web">
        <button class="ib" data-act="web.back" aria-label="Back">${I['arrow-left']}</button>
        <button class="ib" data-act="web.reload" aria-label="Reload">${I['rotate-cw']}</button>
        <button class="url" data-act="web.type"><span></span></button>
        ${o.noScroll ? '' : `<button class="ib" data-act="web.up" aria-label="Scroll up">${I['chevron-up']}</button><button class="ib" data-act="web.down" aria-label="Scroll down">${I['chevron-down']}</button>`}
        <button class="vronly" data-act="web.hand">Open in hand mode</button>
      </div>
      <div class="webview" data-scroll data-twin>
        <iframe ${o.noScroll ? 'style="height:100%"' : ''} allow="autoplay; encrypted-media; fullscreen; clipboard-write"
          sandbox="allow-scripts allow-same-origin allow-forms allow-popups allow-popups-to-escape-sandbox allow-presentation"></iframe>
      </div>
      <div class="tip"><span class="vronly">Here you can read and scroll. To press links or fill in forms: Open in hand mode. </span>Blank page? That site doesn't allow being opened inside other apps.</div>
      <div class="splash"><div class="sico"></div><div class="sname"></div><i class="spin"></i></div>`});
    if (fresh) {
      const f = w.body.querySelector('iframe'), sp = w.body.querySelector('.splash');
      f.addEventListener('load', () => { if (f.src && f.src !== 'about:blank') sp.classList.add('gone'); });
      const a = appOf(o.id === 'web' ? 'browser' : o.id === 'maps' ? 'maps' : (o.id || '').replace('app:', ''));
      if (a) { sp.querySelector('.sico').innerHTML = appIcon(a, 'ico big'); sp.querySelector('.sname').textContent = nameOf(a); }
    }
    if (fresh) { w.hist = []; w.title = o.title; w.app = o.id === 'web' ? 'browser' : o.id === 'maps' ? 'maps' : o.id?.replace('app:', ''); }
    navWeb(w, url, true);
    return w;
  }
  /* Only other sites' pages: one of our own, in there, would be let into everything VisionBox has (its settings, the
     camera), because the page's frame may keep its own origin. */
  function webOk(url) {
    let u; try { u = new URL(url); } catch { return false; }
    return /^https?:$/.test(u.protocol) && u.origin !== location.origin;
  }
  function navWeb(w, url, push) {
    if (!webOk(url)) { toast('That page can\'t be opened in here'); if (w.hist.length) return; url = 'https://en.m.wikipedia.org/wiki/Main_Page'; push = true; }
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
    // A list is only its own GPU layer while it's being scrolled. Kept as a layer all the time, every list (a whole
    // feed of thumbnails, its full length) sat in the phone's graphics memory; with a few big windows that ran out
    // and Chrome kept throwing parts away and re-drawing them: flicker.
    if (!inner.classList.contains('scrolling')) inner.classList.add('scrolling');
    clearTimeout(inner.__st); inner.__st = setTimeout(() => inner.classList.remove('scrolling'), 400);
    inner.style.transform = y ? `translateY(${-y}px)` : '';
  }
  ctx.scrollEl = scrollEl;

  /* ---------- YouTube ---------- */
  const yt = {id: null, playing: false, time: 0, at: 0, muted: false, frame: null, ready: false, cinema: false,
    twin: null, tTime: 0, tAt: 0, tState: -1};
  const YT = 'https://www.youtube.com';   // messages to the player go to YouTube and nobody else
  const ytHello = f => {
    let n = 0;
    const iv = setInterval(() => {
      if (++n > 25 || !f.isConnected) return clearInterval(iv);
      f.contentWindow?.postMessage(JSON.stringify({event: 'listening', id: 1, channel: 'widget'}), YT);
    }, 400);
  };
  // Right-eye twin of the YouTube player: muted, kept in step with the real one.
  ctx.twins.onFrame = (f, box) => {
    if (!box.classList.contains('ytbox')) return;
    yt.twin = f; yt.tState = -1; yt.tDur = 0; yt.same = false; yt.tRate = null;
    f.parentElement?.classList.add('adwait');
    f.addEventListener('load', () => ytHello(f), {once: true});
  };
  // The window is out of view: its copy is paused. Seen again: back to where the left eye's player is (covered while it seeks).
  ctx.twins.onRest = (w, rest) => {
    if (w.id !== 'yt') return;
    yt.rest = rest;
    if (!yt.twin?.isConnected || !yt.ready) return;
    if (rest) { ytCmd('pauseVideo', [], 'twin'); return; }
    sync.cmdAt = sync.last = performance.now(); sync.ds.length = 0;
    cover(900);
    ytCmd('seekTo', [ytNow() + 0.15, true], 'twin');
    ytCmd(yt.playing ? 'playVideo' : 'pauseVideo', [], 'twin');
  };
  /* Ads: the right eye's copy is a second YouTube player, and YouTube gives each player its own ads, so the eyes
     could show two different ads. A player showing an ad reports the ad's length instead of the video's, so while
     the two lengths disagree one of them is in an ad: the right eye's copy is covered (black) and not synced, until
     both are on the video again. */
  function adCheck() {
    const same = yt.dur > 0 && yt.tDur > 0 && Math.abs(yt.dur - yt.tDur) < 1.5;
    yt.same = same;
    if (same && !yt.cdur) yt.cdur = yt.dur;            // both on the video: that's its real length
    const k = yt.cdur, off = d => d > 0 && Math.abs(d - k) > 2;
    yt.mainAd = k ? off(yt.dur) : false;
    yt.twinAd = k ? off(yt.tDur) : false;
    const twinOn = !!yt.twin?.isConnected && ctx.S.vr;
    // Which one is in an ad is only known once we know the video's length; until then, any disagreement counts.
    yt.ad = twinOn && (yt.mainAd || yt.twinAd || (!k && yt.dur > 0 && yt.tDur > 0 && !same));
    yt.twin?.parentElement?.classList.toggle('adwait', twinOn && (!same || yt.ad));
    const card = wm.get('yt')?.body.querySelector('.ytad');
    if (card && card.hidden === yt.ad) card.hidden = !yt.ad;
  }
  /* Both eyes see the same thing during an ad: a card over the video in the left eye, copied to the right eye by
     the reflection (the right eye's own player is hidden), with how long is left. The sound keeps playing. */
  function ytTick() {
    const w = wm.get('yt'); if (!w || !yt.id) return;
    const now = performance.now();
    if (!yt.mainAd) yt.cTime = ytNow();
    if (yt.ad) {
      const left = yt.mainAd ? yt.dur - ytNow() : yt.tDur - (yt.tTime + (yt.tState === 1 ? (now - yt.tAt) / 1000 : 0));
      const cd = w.body.querySelector('.ytad .cd');
      const s = left > 0 && left < 600 ? `${Math.ceil(left)} s left` : '';
      if (cd && cd.textContent !== s) cd.textContent = s;
    }
    const k = yt.cdur || (!yt.mainAd ? yt.dur : 0), t = yt.mainAd ? yt.cTime : ytNow();
    const b = w.body.querySelector('.ytline .seek b'), t0 = w.body.querySelector('.ytline .t0'), t1 = w.body.querySelector('.ytline .t1');
    if (b && k > 0) b.style.transform = `scaleX(${clamp(t / k, 0, 1).toFixed(4)})`;
    if (t0) { const x = fmtTime(t); if (t0.textContent !== x) t0.textContent = x; }
    if (t1) { const x = k > 0 ? fmtTime(k) : ''; if (t1.textContent !== x) t1.textContent = x; }
  }
  setInterval(ytTick, 250);
  /* Skip ad: YouTube's own Skip button is inside YouTube's page, which a hand cursor can't press. This reloads the
     player that's showing the ad at the point you were at. YouTube may show another ad after a reload. */
  acts['yt.skipad'] = () => {
    if (!yt.id) return;
    if (yt.mainAd || !yt.twinAd) {
      ytCmd('loadVideoById', [{videoId: yt.id, startSeconds: Math.max(0, yt.cTime)}], 'main');
      yt.time = yt.cTime; yt.at = performance.now(); yt.dur = 0;
    }
    if (yt.twinAd) { ytCmd('loadVideoById', [{videoId: yt.id, startSeconds: Math.max(0, ytNow())}], 'twin'); yt.tDur = 0; }
    toast('Skipping… if YouTube starts another ad, try again in a bit', 2200);
  };
  /* Keep the right eye's player on the same frame as the left eye's: two eyes on different frames shimmer on motion.
     Checked 4 times a second, from the two players' own reports (each one's time moves on only while it's really
     playing: one that is loading stands still). Small drifts are closed by playing the right eye's copy a little
     faster or slower (it's muted, so nobody hears it): 5% (10% for over 150 ms) until they're within 15 ms, with no
     jump. Seeking can't do better: a YouTube seek lands up to ~100 ms off, and each one is a visible jump in one
     eye. Only far-off drifts (over half a second: the copy starts late, or got stuck) are fixed with a seek, at
     most every 2 s, and the copy is covered while it seeks. */
  const sync = {ds: [], rate: 1, last: 0, cmdAt: 0, log: []};
  const cover = ms => { const box = yt.twin?.parentElement; box?.classList.add('seeking'); clearTimeout(sync.coverT); sync.coverT = setTimeout(() => box?.classList.remove('seeking'), ms); };
  const twinRate = r => {
    // (also resent when the copy says it plays at another speed: a reloaded player starts again at 1x)
    const off = yt.tRate != null && Math.abs(yt.tRate - r) > 1e-3 && performance.now() - (sync.rateAt || 0) > 1500;
    if (r === sync.rate && !off) return;
    sync.rate = r; sync.rateAt = performance.now(); ytCmd('setPlaybackRate', [r], 'twin');
    sync.log.push(['rate', r]); if (sync.log.length > 40) sync.log.splice(0, 20);
  };
  setInterval(() => {
    if (yt.rest) { sync.ds.length = 0; yt.drift = null; if (yt.twin?.isConnected && yt.tState === 1 && performance.now() - sync.cmdAt > 1000) { ytCmd('pauseVideo', [], 'twin'); sync.cmdAt = performance.now(); } return; }
    if (!yt.frame || !yt.twin?.isConnected || !yt.ready || !yt.same || yt.ad) { sync.ds.length = 0; yt.drift = null; if (yt.twin?.isConnected) twinRate(1); return; }
    const now = performance.now();
    const main = yt.time + (yt.mState === 1 ? (now - yt.at) / 1000 : 0);
    const twin = yt.tTime + (yt.tState === 1 ? (now - yt.tAt) / 1000 : 0);
    if (now - sync.cmdAt > 1000) {   // (the copy's state arrives a little later: don't repeat the command meanwhile)
      if (yt.playing && yt.tState !== 1 && yt.tState !== 3) { ytCmd('playVideo', [], 'twin'); sync.cmdAt = now; }
      if (!yt.playing && yt.tState === 1) { ytCmd('pauseVideo', [], 'twin'); sync.cmdAt = now; }
    }
    if (yt.mState !== 1 || yt.tState !== 1) { sync.ds.length = 0; twinRate(1); return; }   // one is loading or paused
    // median of the last 4 readings: one report that arrived late doesn't count as drift
    sync.ds.push(main - twin); if (sync.ds.length > 4) sync.ds.shift();
    if (sync.ds.length < 3) return;
    const d = [...sync.ds].sort((x, y) => x - y)[sync.ds.length >> 1];   // + : the right eye is behind
    yt.drift = d;
    if (Math.abs(d) > 0.5) {
      twinRate(1);
      if (now - sync.last < 2000) return;
      sync.last = now; sync.ds.length = 0;
      sync.log.push(['seek', Math.round(d * 1000)]);
      cover(400);
      ytCmd('seekTo', [main + 0.15, true], 'twin');   // (aimed a little ahead: the seek takes a moment)
      return;
    }
    const a = Math.abs(d), dir = Math.sign(d);
    if (a > 0.15) twinRate(1 + 0.1 * dir);
    else if (a > 0.03) { if (sync.rate === 1 || Math.sign(sync.rate - 1) !== dir) twinRate(1 + 0.05 * dir); else if (Math.abs(sync.rate - 1) > 0.06) twinRate(1 + 0.05 * dir); }
    else if (a < 0.015) twinRate(1);
  }, 250);
  yt.sync = sync;   // (for tests)
  function openYT() {
    const w = wm.open({id: 'yt', w: 1240, h: 720, onClose: () => { yt.frame = null; yt.id = null; yt.rest = false; setCinema(false); }});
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
    if (w.abar) w.abar.innerHTML = '';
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
  const card = v => `<button class="vcard" data-act="yt.play" data-id="${v.id}" data-t="${esc(v.title || '')}" data-c="${esc(v.ch || '')}" data-d="${v.dur > 0 ? v.dur : ''}">
      <span class="vt"><img src="https://i.ytimg.com/vi/${v.id}/mqdefault.jpg" alt="" loading="lazy">${v.dur ? `<b class="dur${v.dur < 0 ? ' live' : ''}">${feed.dur(v.dur)}</b>` : ''}</span>
      ${v.title ? `<span class="ti">${esc(v.title)}</span>` : ''}
      ${v.ch || v.views >= 0 ? `<span class="me">${esc([v.ch, feed.views(v.views ?? -1), v.ago].filter(Boolean).join(' · '))}</span>` : ''}
    </button>`;
  function playYT(id, info = {}) {
    const w = openYT();
    const rec = store.get('ytRecent', []).map(r => typeof r === 'string' ? {id: r} : r).filter(r => r.id !== id);
    rec.unshift({id, title: info.title || '', ch: info.ch || ''}); store.set('ytRecent', rec.slice(0, 30));
    yt.last = id;
    yt.id = id; yt.playing = true; yt.time = 0; yt.at = performance.now(); yt.ready = false; yt.dur = 0; yt.tDur = 0; yt.same = false;
    yt.cdur = info.dur || 0; yt.cTime = 0; yt.ad = yt.mainAd = yt.twinAd = false;
    const src = `https://www.youtube.com/embed/${id}?enablejsapi=1&playsinline=1&rel=0&autoplay=1&origin=${encodeURIComponent(location.origin)}`;
    // In a VR box YouTube's own controls are off (only the left eye's player would show them, its red timeline
    // included): our timeline under the video is in both eyes. Holding the phone, YouTube's controls stay (you can
    // tap its Skip ad button there).
    const vr = !!ctx.S.vr;
    w.body.innerHTML = `
      <div class="ytbox" data-twin data-twin-src="${src}&mute=1&controls=0"><iframe src="${src}${vr ? '&controls=0' : ''}" allow="autoplay; encrypted-media; picture-in-picture; fullscreen" referrerpolicy="strict-origin-when-cross-origin"></iframe>
        <button class="ytcatch big" data-act="yt.toggle" aria-label="Play or pause"></button>
        <div class="ytad" hidden><b>Ad playing</b><span class="cd"></span><button data-act="yt.skipad">${I['skip-forward']}Skip ad</button></div></div>
      <div class="ytline"><span class="t0">0:00</span><button class="seek" data-seek="yt" aria-label="Timeline"><b></b></button><span class="t1"></span></div>`;
    // SK Vision's player buttons, in the window's row of pills under the grab bar
    // Player controls: their own row of big buttons right under the video (the window's buttons are further down).
    if (w.abar) w.abar.innerHTML = `<button data-act="yt.home">${I.list}Videos</button><button data-act="yt.back">${I.rewind}10s</button>
      <button class="ytPlay main" data-act="yt.toggle">${I.pause}</button><button data-act="yt.fwd">10s${I['fast-forward']}</button>
      <button class="ytMute" data-act="yt.mute">${I['volume-2']}</button><button class="ytCin" data-act="yt.cinema">${I['maximize-2']}Cinema</button>`;
    yt.frame = w.body.querySelector('iframe');
    yt.frame.addEventListener('load', () => ytHello(yt.frame), {once: true});
    wm.focus(w);
  }
  function ytCmd(func, args = [], to = 'both') {
    const msg = JSON.stringify({event: 'command', func, args, id: 1, channel: 'widget'});
    if (to !== 'twin') yt.frame?.contentWindow?.postMessage(msg, YT);
    if (to !== 'main' && yt.twin?.isConnected && func !== 'unMute' && func !== 'mute') yt.twin.contentWindow?.postMessage(msg, YT);
  }
  function ytUI() {
    const w = wm.get('yt'); if (!w) return;
    const p = w.el.querySelector('.ytPlay'); if (p) p.innerHTML = yt.playing ? I.pause : I.play;
    const m = w.el.querySelector('.ytMute'); if (m) m.innerHTML = yt.muted ? I['volume-x'] : I['volume-2'];
    w.el.querySelector('.ytCin')?.classList.toggle('sel', yt.cinema);
  }
  addEventListener('message', e => {
    if (!/^https:\/\/www\.youtube(-nocookie)?\.com$/.test(e.origin) || !yt.frame) return;
    let d; try { d = typeof e.data === 'string' ? JSON.parse(e.data) : e.data; } catch { return; }
    const i = d?.info;
    if (yt.twin && e.source === yt.twin.contentWindow) {
      if (i && typeof i === 'object') {
        if (typeof i.currentTime === 'number') { yt.tTime = i.currentTime; yt.tAt = performance.now(); }
        if (typeof i.playerState === 'number') yt.tState = i.playerState;
        if (typeof i.playbackRate === 'number') yt.tRate = i.playbackRate;
        if (typeof i.duration === 'number') { yt.tDur = i.duration; adCheck(); }
      }
      return;
    }
    if (e.source !== yt.frame.contentWindow) return;
    if (d.event === 'initialDelivery' || d.event === 'onReady') yt.ready = true;
    if (i && typeof i === 'object') {
      yt.ready = true;
      if (typeof i.currentTime === 'number') { yt.time = i.currentTime; yt.at = performance.now(); }
      if (typeof i.playerState === 'number') { yt.playing = i.playerState === 1 || i.playerState === 3; yt.mState = i.playerState; }
      if (typeof i.muted === 'boolean') yt.muted = i.muted;
      if (typeof i.duration === 'number') { yt.dur = i.duration; adCheck(); }
      ytUI();
    }
  });
  acts['yt.play'] = el => playYT(el.dataset.id, {title: el.dataset.t, ch: el.dataset.c, dur: +el.dataset.d || 0});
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
      if (on) { w.cine = {s: w.s, d: w.d.t}; w.s = Math.max(w.s, 1.25); w.d.t = 1.6; w.dirty = true; wm.focus(w); }
      else if (w.cine) { w.s = w.cine.s; w.d.t = w.cine.d; w.cine = null; w.dirty = true; }
    }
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
  const fileKey = f => `${f.name}|${f.size}|${f.lastModified}`;
  function addMedia(files) {
    for (const f of files) if (!media.some(m => m.key === fileKey(f))) media.push({key: fileKey(f), url: URL.createObjectURL(f), type: f.type.startsWith('video') ? 'video' : 'image', name: f.name});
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
        <button data-act="media.rm">Remove</button>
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
  acts['media.rm'] = el => {   // out of VisionBox's list, and let go of; the file on the phone stays
    const w = winOf(el), [m] = media.splice(w.i, 1);
    viewerVideo?.pause(); viewerVideo = null;
    if (media.length) openViewer(w.i % media.length); else wm.close(w);
    if (m) URL.revokeObjectURL(m.url);
    renderPhotos();
  };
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
    for (const f of files) if (!tracks.some(t => t.key === fileKey(f))) tracks.push({key: fileKey(f), url: URL.createObjectURL(f), name: f.name.replace(/\.[^.]+$/, '')});
    renderMusic();
  }
  ctx.addAudio = addAudio;
  ctx.trackCount = () => tracks.length;
  function openMusic() { const w = wm.open({id: 'music', w: 800, h: 720}); renderMusic(); return w; }
  function renderMusic() {
    const w = wm.get('music'); if (!w) return;
    w.body.innerHTML = `<div class="pad">
      <div class="row"><h2>Music</h2><span class="spacer"></span>${tracks.length ? '<button data-act="music.clear">Clear list</button>' : ''}<button data-act="music.add">${I.plus}Add</button></div>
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
  acts['music.clear'] = () => {
    audio.pause(); audio.removeAttribute('src'); audio.load(); cur = -1;
    for (const t of tracks.splice(0)) URL.revokeObjectURL(t.url);
    renderMusic();
  };
  acts['music.play'] = el => playTrack(+el.dataset.i);
  acts['music.toggle'] = () => { if (cur < 0) return playTrack(0); audio.paused ? audio.play() : audio.pause(); };
  acts['music.next'] = () => playTrack((cur + 1) % tracks.length);
  acts['music.prev'] = () => playTrack((cur - 1 + tracks.length) % tracks.length);

  /* Seek bars: pinch/tap position along the bar picks the time. */
  ctx.seek = (el, frac) => {
    if (el.dataset.seek === 'yt') {
      if (!yt.cdur || yt.ad) return;
      yt.time = clamp(frac, 0, 1) * yt.cdur; yt.at = performance.now();
      ytCmd('seekTo', [yt.time, true]); ytTick(); return;
    }
    const m = el.dataset.seek === 'vid' ? viewerVideo : audio;
    if (m && m.duration) m.currentTime = clamp(frac, 0, 1) * m.duration;
  };

  /* ---------- widgets: SK Vision's cards, at its exact sizes (WIDGET scales the whole card) ---------- */
  const WIDGET = {kind: 'widget', chrome: 'mini', dist: 1.45, scale: 1.2};
  let clockT = 0;
  function openClock(o = {}) {
    const w = wm.open({...WIDGET, id: 'clock', cls: 'clockp', w: 300, ...o,
      onClose: () => clearInterval(clockT), html: '<div class="clk"><b class="t">--:--</b><span class="d"></span></div>'});
    const tick = () => {
      const n = new Date();
      w.body.querySelector('.t').textContent = n.toLocaleTimeString([], {hour: '2-digit', minute: '2-digit'});
      w.body.querySelector('.d').textContent = n.toLocaleDateString([], {weekday: 'long', day: 'numeric', month: 'short'});
    };
    tick(); clearInterval(clockT); clockT = setInterval(tick, 5000);
    return w;
  }
  function openInfo(o = {}) {
    return wm.open({...WIDGET, id: 'info', cls: 'infop', w: 372, ...o, html: `<div class="info">
      <h2>Hand controls</h2>
      <p><b>Point</b> your index finger at a button and hold still to click</p>
      <p><b>Pinch</b> thumb + index also clicks</p>
      <p><b>Pinch + hold</b> on a screen to move it. Pinch twice to bring it in front</p>
      <p><b>− / +</b> above a screen to resize it</p>
      <p><b>Open palm, hold still</b> for your apps. A fist closes them</p>
      <p><b>Fist, held a second:</b> everything back in front of you</p></div>`});
  }

  /* ---------- stocks (TradingView's free embeds) ---------- */
  const SYMS = [['Apple', 'NASDAQ:AAPL'], ['Nvidia', 'NASDAQ:NVDA'], ['Tesla', 'NASDAQ:TSLA'], ['Bitcoin', 'BITSTAMP:BTCUSD'], ['Ethereum', 'BITSTAMP:ETHUSD'],
    ['USD/INR', 'FX_IDC:USDINR'], ['Gold', 'TVC:GOLD'], ['Crude oil', 'TVC:USOIL']];
  const INDIA = [['NIFTY 50', 'NSE:NIFTY'], ['Bank Nifty', 'NSE:BANKNIFTY'], ['Reliance', 'NSE:RELIANCE'], ['TCS', 'NSE:TCS'], ['HDFC Bank', 'NSE:HDFCBANK']];
  function openStocks(o = {}) {
    const fresh = !wm.get('stocks');
    const w = wm.open({id: 'stocks', w: 1000, h: 0, ...o, html: `
      <div class="tbar web"><b class="stTitle" style="font-size:30px;margin-right:auto;padding-left:6px">Markets</b>
        <button data-act="st.overview">Market overview</button></div>
      <div class="wbox stbox" data-twin style="height:560px;border-radius:18px;overflow:hidden;position:relative"><iframe class="stf" style="width:100%;height:100%;border:0;display:block"
        referrerpolicy="strict-origin-when-cross-origin"></iframe></div>
      <div class="links">${SYMS.map(([n, s]) => `<button data-act="st.sym" data-s="${s}" data-n="${n}">${n}</button>`).join('')}</div>
      <div class="links"><p class="sub">Indian stocks (NSE/BSE) can't be shown inside other apps. Tap one with your finger to open it in TradingView:</p>
        ${INDIA.map(([n, s]) => `<button data-act="ext" data-u="https://www.tradingview.com/chart/?symbol=${encodeURIComponent(s)}">${n} ↗</button>`).join('')}</div>`});
    w.app = 'stocks';
    if (fresh) { if (o.sym) stockChart(w, o.sym, o.name); else stockOverview(w); }
    return w;
  }
  function stockChart(w, sym, name) {
    w.body.querySelector('.stTitle').textContent = name || sym;
    w.st = {sym, name};
    w.body.querySelector('.stf').src = 'https://s.tradingview.com/widgetembed/?symbol=' + encodeURIComponent(sym) + '&interval=D&theme=dark&style=1&locale=in&hidesidetoolbar=1&symboledit=1&saveimage=0&withdateranges=1';
  }
  function stockOverview(w) {
    w.body.querySelector('.stTitle').textContent = 'Markets';
    w.st = null;
    const cfg = {colorTheme: 'dark', dateRange: '1D', showChart: true, locale: 'en', isTransparent: false, width: '100%', height: '100%',
      tabs: [{title: 'US', symbols: [{s: 'NASDAQ:AAPL', d: 'Apple'}, {s: 'NASDAQ:NVDA', d: 'Nvidia'}, {s: 'NASDAQ:MSFT', d: 'Microsoft'}, {s: 'NASDAQ:TSLA', d: 'Tesla'}]},
        {title: 'Crypto', symbols: [{s: 'BITSTAMP:BTCUSD', d: 'Bitcoin'}, {s: 'BITSTAMP:ETHUSD', d: 'Ethereum'}]},
        {title: 'Forex & gold', symbols: [{s: 'FX_IDC:USDINR', d: 'USD/INR'}, {s: 'FX:EURUSD', d: 'EUR/USD'}, {s: 'TVC:GOLD', d: 'Gold'}, {s: 'TVC:USOIL', d: 'Crude oil'}]}]};
    w.body.querySelector('.stf').src = 'https://s.tradingview.com/embed-widget/market-overview/?locale=en#' + encodeURIComponent(JSON.stringify(cfg));
  }
  acts['st.sym'] = el => stockChart(winOf(el), el.dataset.s, el.dataset.n);
  acts['st.overview'] = el => stockOverview(winOf(el));
  // Leaves VisionBox for another site: needs a real tap (browsers only open new tabs from one).
  acts.ext = gesture((el) => { if (!window.open(el.dataset.u, '_blank')) toast('Tap it with your finger to open it'); });

  /* ---------- weather ---------- */
  /* ask: you've just asked for the weather, so the browser may ask you. Otherwise (the weather window coming back with
     your layout) only if it's already allowed: no questions while you're putting the box on. */
  // Only roughly where you are leaves the phone: 2 decimals, about a kilometre. Looked up again after a day.
  const coarse = v => Math.round(v * 100) / 100;
  async function getLoc(ask) {
    let c = store.get('loc');
    if (c && (c.lat !== coarse(c.lat) || c.lon !== coarse(c.lon))) store.set('loc', c = {...c, lat: coarse(c.lat), lon: coarse(c.lon)});   // (kept more exactly by earlier versions)
    if (c && Date.now() - (c.at || 0) < 24 * 3600e3) return c;
    if (!navigator.geolocation) return c;
    const may = (ask && !c) || await navigator.permissions?.query({name: 'geolocation'}).then(p => p.state === 'granted').catch(() => false);
    if (!may) return c;
    return new Promise(r => {
      navigator.geolocation.getCurrentPosition(p => {
        const l = {lat: coarse(p.coords.latitude), lon: coarse(p.coords.longitude), at: Date.now()};
        store.set('loc', l); r(l);
      }, () => r(c), {timeout: 10000, maximumAge: 3600e3});
    });
  }
  let wxCache = null;
  async function weatherData(ask) {
    if (wxCache && Date.now() - wxCache.at < 15 * 60e3) return wxCache;
    const loc = await getLoc(ask);
    if (!loc) return null;
    const [wx, place] = await Promise.all([
      fetch(`https://api.open-meteo.com/v1/forecast?latitude=${loc.lat}&longitude=${loc.lon}&current=temperature_2m,weather_code,relative_humidity_2m,wind_speed_10m&hourly=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min&forecast_days=2&timezone=auto`).then(r => r.json()),
      fetch(`https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=${loc.lat}&longitude=${loc.lon}&localityLanguage=en`).then(r => r.json()).catch(() => ({})),
    ]);
    wxCache = {wx, place, at: Date.now()};
    return wxCache;
  }
  let wxT = 0;
  acts['wx.ask'] = () => { const w = wm.get('weather'); if (w) { w.body.querySelector('.wxC').textContent = 'Getting weather…'; fillWeather(w, true); } };
  function openWeather(o = {}) {
    const fresh = !wm.get('weather');
    const w = wm.open({...WIDGET, id: 'weather', cls: 'wxp', w: 352, ...o, onClose: () => clearInterval(wxT), html: `<div class="wx">
      <div class="wxTop"><b class="wxT">--°</b><span class="wxI">⛅</span></div>
      <div class="wxC">Getting weather…</div><div class="wxL"></div><div class="hrs"></div></div>`});
    if (fresh) { fillWeather(w, !restoring); clearInterval(wxT); wxT = setInterval(() => { wxCache = null; fillWeather(w); }, 15 * 60e3); }
    return w;
  }
  async function fillWeather(w, ask) {
    const q = s => w.body.querySelector(s);
    try {
      const data = await weatherData(ask);
      if (!data) { q('.wxC').innerHTML = `<button data-act="wx.ask">Allow location</button> to see the weather`; return; }
      const {wx, place} = data, c = wx.current, d = wx.daily;
      const ico = code => WXE[(WX[code] || ['cloud'])[0]], txt = (WX[c.weather_code] || ['', 'Cloudy'])[1];
      q('.wxT').textContent = Math.round(c.temperature_2m) + '°';
      q('.wxI').textContent = ico(c.weather_code);
      q('.wxC').textContent = `${txt} · H ${Math.round(d.temperature_2m_max[0])}° L ${Math.round(d.temperature_2m_min[0])}°`;
      q('.wxL').textContent = `${place.city || place.locality || 'Your location'} · Humidity ${c.relative_humidity_2m}% · Wind ${Math.round(c.wind_speed_10m)} km/h`;
      const i0 = Math.max(0, wx.hourly.time.findIndex(t => t >= c.time.slice(0, 13)));
      q('.hrs').innerHTML = [1, 2, 3, 4, 5].map(k => {
        const i = i0 + k, t = wx.hourly.time[i]; if (!t) return '';
        return `<div>${t.slice(11, 13)}h<i>${ico(wx.hourly.weather_code[i])}</i>${Math.round(wx.hourly.temperature_2m[i])}°</div>`;
      }).join('');
    } catch { q('.wxC').textContent = 'Weather unavailable right now'; }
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
      ${num('world', 'World size (VR box)', Math.round(S.world * 100) + '%')}
      <div class="srow"><span>Headset (each keeps its own lens settings and world size)</span><div class="segs">${[0, 1, 2].map(i => `<button data-act="viewer.pick" data-v="${i}" class="${S.viewer === i ? 'sel' : ''}">${i + 1}</button>`).join('')}</div></div>
      <div class="srow"><span>Lenses</span><button data-act="cal.open">Line up with the lenses</button><button data-act="cal.turn">Check by turning</button></div>
      ${num('ipd', 'Lens spacing', Math.round(S.ipd * 1000) / 10 + '%')}
      ${num('lensY', 'Picture height', ctx.lensText())}
      ${seg('depth', '3D depth (VR box)', [[0, 'Off'], [1, 'Normal'], [2, 'Exaggerated (may tire eyes)']])}
      ${num('fov', 'Camera angle', S.fov + '°')}
      <div class="srow"><span>Camera</span><button data-act="cam.next">${I['switch-camera']}Switch camera</button></div>
      ${seg('res', 'Camera quality', [[720, '720p'], [1080, '1080p']])}
      ${tog('glass', 'Frosted glass')}
      ${tog('twinWeb', 'Web pages in both eyes (off: left eye only, so the eyes never see different things)')}
      ${seg('camLock', 'While you turn, windows keep up with', [[false, 'Your head'], [true, 'The camera picture']])}
      <h3>Hands</h3>
      ${tog('hands', 'Hand tracking')}
      ${seg('aim', 'Point with', [['ray', 'Fingertip'], ['look', 'Look + pinch']])}
      ${seg('curAt', 'Fingertip cursor looks as far away as (VR box)', [['window', 'The window'], ['hand', 'Your finger']])}
      ${tog('handLines', 'Show hand lines')}
      ${tog('twoHands', 'Two hands (resize with both; slower tracking)')}
      ${seg('mainHand', 'Pointing hand, when both are in view', [['L', 'Left'], ['R', 'Right']])}
      ${tog('swapLR', 'Swap left / right hand labels')}
      ${tog('dwellGaze', 'Look + pinch: with no hand, look at a button to click')}
      <div class="srow"><span>Status</span><span class="hstat sub">${esc(ctx.handStatus())}</span></div>
      ${tog('sounds', 'Click sounds')}
      <h3>Measurements</h3>
      ${tog('stats', 'Measure how smoothly it runs (kept on this phone)')}
      <div class="srow"><span>Last measurements</span><button data-act="stats.save">Save as a file</button></div>
      <div class="srow"><span>Record my pinches (2½ minutes, only the points of your hand; a tap stops it)</span><button data-act="rec.start">Record</button><button data-act="rec.save">Save again</button></div>
      <h3>Privacy</h3>
      <p class="sub">Camera, hands, photos and measurements stay on this phone. YouTube lists and searches come from public Piped servers; the weather and maps get your location rounded to about 1 km; websites see you as in any browser. More on the start screen.</p>
      <h3>Windows</h3>
      <div class="row"><button data-act="recenter">Bring all here</button><button data-act="layout.reset">Reset layout</button><button data-act="set.reset">Close all</button><button data-act="exit">Exit</button></div>
      <div class="row"><button data-act="app" data-app="tour">Tutorial</button></div>
      </div></div></div>`;
  }
  acts['set.tog'] = el => {
    const k = el.dataset.k; S[k] = !S[k]; saveS(); ctx.apply(k); renderSettings(); renderMenu();
    if (k === 'swapLR') toast('Swapped. Your hands are now labelled the other way');
  };
  acts['set.pick'] = el => {
    const k = el.dataset.k, v = el.dataset.v;
    S[k] = v === 'true' ? true : v === 'false' ? false : /^\d+$/.test(v) ? +v : v;
    saveS(); ctx.apply(k); renderSettings(); renderMenu();
  };
  acts['set.num'] = el => {
    const k = el.dataset.k, d = +el.dataset.d;
    if (k === 'ipd') S.ipd = clamp(Math.round((S.ipd + d * 0.005) * 1000) / 1000, 0.36, 0.6);
    if (k === 'lensY') S.lensY = clamp(Math.round((S.lensY + d * 0.005) * 1000) / 1000, -0.15, 0.15);
    if (k === 'fov') S.fov = clamp(S.fov + d * 2, 40, 100);
    if (k === 'world') S.world = clamp(Math.round((S.world + d * 0.05) * 100) / 100, 0.35, 1);
    saveS(); ctx.apply(k); renderSettings();
  };
  acts['viewer.pick'] = el => { ctx.pickViewer(+el.dataset.v); renderSettings(); };
  acts['set.reset'] = () => { for (const w of [...wm.wins.values()]) if (w.kind !== 'ui') wm.close(w); renderMenu(); };
  acts.recenter = () => { home.yaw += wm.recenter();   // (and "straight ahead" with them, so a saved layout comes back the same)
    toast('Moved everything in front of you', 1400); };
  acts['layout.reset'] = () => {
    store.set('layout', null);
    for (const w of [...wm.wins.values()]) if (w.kind !== 'ui') wm.close(w);
    home.yaw = wm.yaw; defaultLayout(); renderMenu();
    toast('Layout reset');
  };

  /* ---------- remember the layout (like SK Vision): which screens are open and where, saved on this phone ---------- */
  const home = {yaw: 0};   // "straight ahead" when the app started; positions are kept relative to it
  const KEYS = {yt: 'youtube', web: 'browser', maps: 'maps', stocks: 'stocks', photos: 'photos', music: 'music', settings: 'settings',
    clock: 'clock', weather: 'weather', info: 'info'};
  const keyOf = w => KEYS[w.id] || (w.id?.startsWith('app:') ? w.id.slice(4) : null);
  function saveLayout() {
    if (![...wm.wins.values()].some(w => w.kind !== 'ui')) return;
    const L = [];
    for (const w of wm.wins.values()) {
      const k = keyOf(w); if (!k || w.closing || w.kind === 'ui') continue;
      const e = {k, y: +angDiff(w.y.t, home.yaw).toFixed(3), p: +w.p.t.toFixed(3)};
      if (w.sticky) { e.f = 1; e.oy = +w.oy.toFixed(3); e.op = +w.op.toFixed(3); }
      if (w.kind === 'widget' && w.s !== WIDGET.scale) e.s = +w.s.toFixed(3);
      if (w.id === 'yt' && yt.id) e.v = yt.id;
      if (w.id === 'web') e.u = w.hist?.[w.hist.length - 1];
      if (w.id === 'stocks' && w.st) e.sym = w.st;
      L.push(e);
    }
    store.set('layout', L);
  }
  addEventListener('pagehide', saveLayout);
  document.addEventListener('visibilitychange', () => { if (document.hidden) saveLayout(); });
  setInterval(saveLayout, 3000);

  function placeAt(w, e) {
    if (!w) return;
    if (e.f && !w.sticky) wm.toggleFollow(w);
    if (w.sticky) { w.oy = e.oy ?? 0; w.op = e.op ?? 0; w.fy = wm.yaw + w.oy; w.fp = wm.pitch + w.op; }
    else { w.fy = home.yaw + e.y; w.fp = e.p; }
    if (e.s) { w.s = e.s; w.dirty = true; }
    w.y.snap(w.fy); w.p.snap(w.fp);
  }
  let restoring = false;
  function restoreLayout() {
    let L = store.get('layout');
    // Once: take away the extra windows earlier versions opened on their own (hand controls, clock, weather).
    if (!store.get('noAutoWidgets', false)) {
      store.set('noAutoWidgets', true);   // (also on a first start, so windows you open yourself are never taken away)
      if (Array.isArray(L)) { L = L.filter(e => !['info', 'clock', 'weather'].includes(e.k)); store.set('layout', L); }
    }
    if (!Array.isArray(L) || !L.length) return false;
    restoring = true;
    for (const e of L) {
      let w = null;
      if (e.k === 'youtube') { if (e.v) { playYT(e.v); w = wm.get('yt'); } else w = openYT(); }
      else if (e.k === 'browser') w = openWeb(e.u || store.get('lastUrl', 'https://en.m.wikipedia.org/wiki/Main_Page'), {id: 'web'});
      else if (e.k === 'stocks') w = openStocks(e.sym ? {sym: e.sym.sym, name: e.sym.name} : {});
      else w = openApp(e.k);
      placeAt(w, e);
    }
    restoring = false;
    return true;
  }
  // First time: just YouTube in front of you. Clock, weather and the hand-controls card are in the apps grid.
  function defaultLayout() {
    openYT();
    wm.focus(wm.get('yt'));
  }

  /* ---------- shared links (Android share sheet → VisionBox) ---------- */
  function openShared(p) {
    const raw = p.get('url') || p.get('text') || p.get('title');
    const url = firstUrl(raw) || firstUrl(p.get('text'));
    if (!url) return false;
    const id = ytId(url);
    if (id) { playYT(id); return true; }
    const sp = url.match(/open\.spotify\.com\/(track|album|playlist|episode|show|artist)\/(\w+)/);
    if (sp) { const w = openWeb(`https://open.spotify.com/embed/${sp[1]}/${sp[2]}`, {id: 'app:spotify', title: 'Spotify', noScroll: true, w: 800}); w.app = 'spotify'; return true; }
    openWeb(url, {id: 'web'});
    return true;
  }

  // Returns true when a saved layout came back.
  function openDefaults() {
    home.yaw = wm.yaw;
    const back = restoreLayout();
    if (!back) defaultLayout();
    renderMenu();
    return back;
  }

  const tourOpen = initTour(ctx, acts);
  function openTour() { const w = tourOpen(); w.app = 'tour'; return w; }

  return {acts, openDefaults, openShared, openApp, openWeb, openKeyboard, playYT, openTour, openHome, renderMenu, saveLayout, yt};
}
