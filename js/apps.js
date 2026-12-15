import {$, h, esc, toast, store, clamp, fmtTime} from './util.js';
import {ICONS} from './wm.js';

/* Web apps that allow being shown inside another page (checked: no X-Frame-Options / frame-ancestors block). */
const APPS = [
  {id: 'youtube', name: 'YouTube', ico: '▶', bg: '#ff4d4d,#b0001a'},
  {id: 'photos', name: 'Photos', ico: '🌼', bg: '#ffd36e,#f0567a'},
  {id: 'music', name: 'Music', ico: '🎵', bg: '#ff7ab6,#c2245f'},
  {id: 'browser', name: 'Browser', ico: '🧭', bg: '#6fc3ff,#1f66d1'},
  {id: 'spotify', name: 'Spotify', ico: '🎧', bg: '#4be07d,#0e8a3a', url: 'https://open.spotify.com/embed/playlist/37i9dQZF1DXcBWIGoYBM5M'},
  {id: 'wiki', name: 'Wikipedia', ico: 'W', bg: '#f4f4f4,#a8a8a8', url: 'https://en.m.wikipedia.org/wiki/Main_Page'},
  {id: 'maps', name: 'Maps', ico: '🗺️', bg: '#9be38a,#2f9a63'},
  {id: 'weather', name: 'Weather', ico: '⛅', bg: '#7ec8ff,#2867c9'},
  {id: 'clock', name: 'Clock', ico: '🕒', bg: '#40434f,#121318'},
  {id: 'cricket', name: 'Cricket', ico: '🏏', bg: '#5fd0c4,#1a7b74', url: 'https://www.espncricinfo.com/'},
  {id: 'amazon', name: 'Amazon', ico: '🛒', bg: '#ffc864,#e07a00', url: 'https://www.amazon.in/'},
  {id: 'flipkart', name: 'Flipkart', ico: '🛍️', bg: '#5a9bff,#1e3fbf', url: 'https://www.flipkart.com/'},
  {id: 'news', name: 'News', ico: '📰', bg: '#ff8a6b,#b02d14', url: 'https://www.bbc.com/news'},
  {id: 'imdb', name: 'IMDb', ico: '🎬', bg: '#ffe066,#d9a400', url: 'https://m.imdb.com/'},
  {id: 'movies', name: 'Free Movies', ico: '🎞️', bg: '#b28dff,#5b2fc9', url: 'https://archive.org/details/feature_films'},
  {id: 'desmos', name: 'Calculator', ico: '📈', bg: '#8ee6a8,#238a4e', url: 'https://www.desmos.com/calculator'},
  {id: 'draw', name: 'Draw', ico: '✏️', bg: '#c3b6ff,#6857d6', url: 'https://excalidraw.com/'},
  {id: 'settings', name: 'Settings', ico: '⚙️', bg: '#9aa1b3,#4a5063'},
];

const WX = {0: ['☀️', 'Clear'], 1: ['🌤️', 'Mostly clear'], 2: ['⛅', 'Partly cloudy'], 3: ['☁️', 'Cloudy'], 45: ['🌫️', 'Fog'], 48: ['🌫️', 'Fog'],
  51: ['🌦️', 'Drizzle'], 53: ['🌦️', 'Drizzle'], 55: ['🌦️', 'Drizzle'], 61: ['🌧️', 'Rain'], 63: ['🌧️', 'Rain'], 65: ['🌧️', 'Heavy rain'],
  71: ['🌨️', 'Snow'], 73: ['🌨️', 'Snow'], 75: ['❄️', 'Heavy snow'], 80: ['🌦️', 'Showers'], 81: ['🌧️', 'Showers'], 82: ['⛈️', 'Storm showers'],
  95: ['⛈️', 'Thunderstorm'], 96: ['⛈️', 'Thunderstorm'], 99: ['⛈️', 'Thunderstorm']};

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

  /* ---------- window chrome ---------- */
  acts['win.close'] = el => wm.close(winOf(el));
  acts['win.mode'] = el => {
    const w = winOf(el); if (!w) return;
    wm.setMode(w, w.mode === 'pin' ? 'follow' : 'pin');
    toast(w.mode === 'pin' ? '📌 Pinned: stays in this spot' : '🚶 Follows you around');
  };
  acts['win.bigger'] = el => { const w = winOf(el); w && wm.resize(w, 1.15); };
  acts['win.smaller'] = el => { const w = winOf(el); w && wm.resize(w, 1 / 1.15); };

  /* ---------- home ---------- */
  function openHome() {
    return wm.open({id: 'home', cls: 'home', w: 960, h: 470, mode: 'follow', pitch: -0.02, yaw: 0,
      html: `<div class="grid">${APPS.map(a => `<button class="app" data-act="app" data-app="${a.id}">
        <span class="ico" style="background:linear-gradient(150deg,${a.bg});${a.id === 'wiki' ? 'color:#222;font-family:Georgia,serif' : ''}">${a.ico}</span>
        <span class="lbl">${a.name}</span></button>`).join('')}</div>`});
  }
  function toggleHome() {
    const w = wm.get('home');
    if (w) wm.close(w); else openHome();
  }
  acts.home = () => toggleHome();
  acts.app = el => {
    wm.close(wm.get('home'));
    openApp(el.dataset.app);
  };

  function openApp(id) {
    const a = APPS.find(x => x.id === id);
    if (!a) return;
    if (id === 'youtube') return openYT();
    if (id === 'photos') return openPhotos();
    if (id === 'music') return openMusic();
    if (id === 'browser') return openWeb(store.get('lastUrl', 'https://en.m.wikipedia.org/wiki/Main_Page'), {id: 'web'});
    if (id === 'weather') return openWeather();
    if (id === 'clock') return openClock();
    if (id === 'settings') return openSettings();
    if (id === 'maps') {
      const l = store.get('loc', {lat: 20.59, lon: 78.96});
      const d = store.get('loc') ? 0.04 : 12;
      return openWeb(`https://www.openstreetmap.org/export/embed.html?bbox=${l.lon - d * 1.6},${l.lat - d},${l.lon + d * 1.6},${l.lat + d}&layer=mapnik${store.get('loc') ? `&marker=${l.lat},${l.lon}` : ''}`, {id: 'maps', title: 'Maps', noScroll: true});
    }
    if (a.url) return openWeb(a.url, {id: 'app:' + id, title: a.name, noScroll: id === 'spotify' || id === 'desmos' || id === 'draw'});
  }

  /* ---------- browser ---------- */
  function openWeb(url, o = {}) {
    const fresh = !wm.get(o.id || 'web');
    const w = wm.open({id: o.id || 'web', w: 1120, h: 740, html: `
      <div class="bar">
        <button data-act="web.back">‹</button>
        <button data-act="web.reload">⟳</button>
        <div class="url"></div>
        <button data-act="web.type">⌨️</button>
        ${o.noScroll ? '' : '<button data-act="web.up">▲</button><button data-act="web.down">▼</button>'}
      </div>
      <div class="webview" data-scroll data-twin>
        <iframe ${o.noScroll ? 'style="height:100%"' : ''} allow="autoplay; encrypted-media; fullscreen; clipboard-write"
          sandbox="allow-scripts allow-same-origin allow-forms allow-popups allow-popups-to-escape-sandbox allow-presentation"></iframe>
      </div>
      <div class="tip">Blank page? That site doesn't allow being opened inside other apps.</div>`});
    if (fresh) { w.hist = []; w.title = o.title; }
    navWeb(w, url, true);
    return w;
  }
  function navWeb(w, url, push) {
    const f = w.body.querySelector('iframe');
    f.src = url;
    if (push) w.hist.push(url);
    w.body.querySelector('.url').textContent = w.title || hostOf(url);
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
    openKeyboard({ph: 'Website (like amazon.in) or search Wikipedia', onGo: t => {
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
    const w = wm.open({id: 'yt', w: 1200, h: 720, onClose: () => { yt.frame = null; yt.id = null; }});
    if (!yt.id) renderYTHome(w);
    return w;
  }
  function renderYTHome(w) {
    const rec = store.get('ytRecent', []);
    yt.frame = null; yt.id = null;
    w.body.innerHTML = `<div class="pad">
      <h2>YouTube</h2>
      <p class="sub">In the YouTube app tap Share → VisionBox and the video opens here. Or:</p>
      <div class="row"><button data-act="yt.paste">📋 Paste link</button><button data-act="yt.type">⌨️ Type link</button></div>
      <h3>Recent</h3>
      <div data-scroll><div class="thumbs ytthumbs">${rec.length ? rec.map(id => `<button class="thumb" data-act="yt.play" data-id="${id}">
        <img src="https://i.ytimg.com/vi/${id}/mqdefault.jpg" alt="" loading="lazy"></button>`).join('') : '<div class="empty">Nothing yet.</div>'}</div></div>
    </div>`;
  }
  function playYT(id) {
    const w = openYT();
    const rec = store.get('ytRecent', []).filter(x => x !== id);
    rec.unshift(id); store.set('ytRecent', rec.slice(0, 24));
    yt.id = id; yt.playing = true; yt.time = 0; yt.at = performance.now(); yt.ready = false;
    const src = `https://www.youtube.com/embed/${id}?enablejsapi=1&playsinline=1&rel=0&autoplay=1&origin=${encodeURIComponent(location.origin)}`;
    w.body.innerHTML = `
      <div class="ytbox" data-twin data-twin-src="${src}&mute=1&controls=0"><iframe src="${src}" allow="autoplay; encrypted-media; picture-in-picture; fullscreen" referrerpolicy="strict-origin-when-cross-origin"></iframe>
        <button class="ytcatch" data-act="yt.toggle" aria-label="Play or pause"></button></div>
      <div class="bar">
        <button data-act="yt.home">☰</button>
        <button data-act="yt.back">−10s</button>
        <button data-act="yt.toggle" class="ytPlay">⏸</button>
        <button data-act="yt.fwd">+10s</button>
        <button data-act="yt.mute" class="ytMute">🔊</button>
        <span class="spacer"></span>
        <button data-act="yt.cinema">🎬 Cinema</button>
      </div>`;
    yt.frame = w.body.querySelector('iframe');
    yt.frame.addEventListener('load', () => ytHello(yt.frame), {once: true});
  }
  function ytCmd(func, args = [], to = 'both') {
    const msg = JSON.stringify({event: 'command', func, args, id: 1, channel: 'widget'});
    if (to !== 'twin') yt.frame?.contentWindow?.postMessage(msg, '*');
    if (to !== 'main' && yt.twin?.isConnected && func !== 'unMute' && func !== 'mute') yt.twin.contentWindow?.postMessage(msg, '*');
  }
  function ytUI() {
    const w = wm.get('yt'); if (!w) return;
    const p = w.body.querySelector('.ytPlay'); if (p) p.textContent = yt.playing ? '⏸' : '▶';
    const m = w.body.querySelector('.ytMute'); if (m) m.textContent = yt.muted ? '🔇' : '🔊';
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
  acts['yt.play'] = el => playYT(el.dataset.id);
  acts['yt.home'] = el => renderYTHome(winOf(el));
  acts['yt.toggle'] = () => { yt.time = ytNow(); yt.at = performance.now(); ytCmd(yt.playing ? 'pauseVideo' : 'playVideo'); yt.playing = !yt.playing; ytUI(); };
  const ytNow = () => yt.time + (yt.playing ? (performance.now() - yt.at) / 1000 : 0);
  acts['yt.back'] = () => { yt.time = Math.max(0, ytNow() - 10); yt.at = performance.now(); ytCmd('seekTo', [yt.time, true]); };
  acts['yt.fwd'] = () => { yt.time = ytNow() + 10; yt.at = performance.now(); ytCmd('seekTo', [yt.time, true]); };
  acts['yt.mute'] = () => { ytCmd(yt.muted ? 'unMute' : 'mute'); yt.muted = !yt.muted; ytUI(); };
  acts['yt.cinema'] = el => {
    const w = winOf(el);
    yt.cinema = !yt.cinema;
    wm.resize(w, yt.cinema ? 1.7 : 1 / 1.7);
    wm.bring(w);
  };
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
    const w = wm.open({id: 'photos', w: 1040, h: 720});
    renderPhotos();
    return w;
  }
  function renderPhotos() {
    const w = wm.get('photos'); if (!w) return;
    w.body.innerHTML = `<div class="pad">
      <div class="row"><h2>Photos &amp; Videos</h2><span class="spacer"></span><button data-act="media.add">＋ Add</button></div>
      <div data-scroll><div class="thumbs">${media.length ? media.map((m, i) => `<button class="thumb" data-act="media.open" data-i="${i}">
        ${m.type === 'image' ? `<img src="${m.url}" alt="" loading="lazy">` : `<video src="${m.url}#t=0.5" muted preload="metadata"></video><span class="badge">▶</span>`}
      </button>`).join('') : '<div class="empty">Pick photos and videos from your phone. Tip: do it on the start screen before you put the phone in the headset, or tap the screen to confirm here.</div>'}</div></div>
    </div>`;
  }
  acts['media.add'] = gesture(() => $('#pickMedia').click());
  acts['media.open'] = el => openViewer(+el.dataset.i);

  let viewerVideo = null;
  function openViewer(i) {
    const m = media[i]; if (!m) return;
    const w = wm.open({id: 'viewer', w: 1280, h: 800, onClose: () => { viewerVideo?.pause(); viewerVideo = null; }});
    w.i = i;
    viewerVideo?.pause();
    w.body.innerHTML = `<div class="stage">${m.type === 'image' ? `<img src="${m.url}" alt="">` : `<video src="${m.url}" playsinline autoplay></video>`}</div>
      <div class="bar">
        <button data-act="view.prev">‹</button>
        ${m.type === 'video' ? `<button data-act="vid.back">−10s</button><button data-act="vid.toggle" class="vPlay">⏸</button><button data-act="vid.fwd">+10s</button>
          <button class="seek" data-seek="vid"><b></b></button><span class="time">0:00</span>` : `<span class="url">${esc(m.name)}</span>`}
        <button data-act="view.next">›</button>
      </div>`;
    viewerVideo = w.body.querySelector('video');
    if (viewerVideo) {
      const bar = w.body.querySelector('.seek b'), time = w.body.querySelector('.time'), btn = w.body.querySelector('.vPlay');
      const v = viewerVideo;
      v.addEventListener('timeupdate', () => {
        bar.style.width = (v.duration ? v.currentTime / v.duration * 100 : 0) + '%';
        time.textContent = `${fmtTime(v.currentTime)} / ${fmtTime(v.duration)}`;
      });
      v.addEventListener('play', () => (btn.textContent = '⏸'));
      v.addEventListener('pause', () => (btn.textContent = '▶'));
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
    if (b) b.style.width = (audio.duration ? audio.currentTime / audio.duration * 100 : 0) + '%';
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
  function openMusic() { const w = wm.open({id: 'music', w: 900, h: 720}); renderMusic(); return w; }
  function renderMusic() {
    const w = wm.get('music'); if (!w) return;
    w.body.innerHTML = `<div class="pad">
      <div class="row"><h2>Music</h2><span class="spacer"></span><button data-act="music.add">＋ Add</button></div>
      <div class="np">${cur >= 0 ? '♫ ' + esc(tracks[cur].name) : '<span class="sub">Nothing playing</span>'}</div>
      <div class="row"><button data-act="music.prev">⏮</button><button data-act="music.toggle" class="mPlay">▶</button><button data-act="music.next">⏭</button>
        <button class="seek" data-seek="music"><b></b></button><span class="time">0:00</span></div>
      <div data-scroll><div class="tracks">${tracks.length ? tracks.map((t, i) => `<button class="track ${i === cur ? 'sel' : ''}" data-act="music.play" data-i="${i}">${esc(t.name)}</button>`).join('')
        : '<div class="empty">Add songs from your phone. Tip: do it on the start screen, or tap the screen to confirm here.</div>'}</div></div>
    </div>`;
    musicUI();
  }
  function musicUI() {
    const b = wm.get('music')?.body.querySelector('.mPlay');
    if (b) b.textContent = audio.paused ? '▶' : '⏸';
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

  /* ---------- clock ---------- */
  let clockT = 0;
  function openClock(o = {}) {
    const w = wm.open({id: 'clock', cls: 'clock', w: 470, h: 250, scale: 0.85, ...o,
      onClose: () => clearInterval(clockT), html: '<div class="pad"><div class="t"></div><div class="d"></div><div class="b"></div></div>'});
    const tick = () => {
      const n = new Date();
      w.body.querySelector('.t').textContent = n.toLocaleTimeString([], {hour: 'numeric', minute: '2-digit'});
      w.body.querySelector('.d').textContent = n.toLocaleDateString([], {weekday: 'long', day: 'numeric', month: 'long'});
    };
    tick(); clearInterval(clockT); clockT = setInterval(tick, 5000);
    navigator.getBattery?.().then(b => {
      const s = () => { const e = w.body.querySelector('.b'); if (e) e.textContent = `🔋 ${Math.round(b.level * 100)}%${b.charging ? ' ⚡' : ''}`; };
      s(); b.addEventListener('levelchange', s); b.addEventListener('chargingchange', s);
    });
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
  async function openWeather(o = {}) {
    const w = wm.open({id: 'weather', cls: 'weather', w: 560, h: 290, scale: 0.85, ...o, html: '<div class="pad"><div class="sub">Loading weather…</div></div>'});
    const loc = await getLoc();
    if (!loc) { w.body.innerHTML = '<div class="pad"><h2>Weather</h2><p class="sub">Allow location to see the weather.</p></div>'; return w; }
    try {
      const [wx, place] = await Promise.all([
        fetch(`https://api.open-meteo.com/v1/forecast?latitude=${loc.lat}&longitude=${loc.lon}&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min,weather_code&forecast_days=4&timezone=auto`).then(r => r.json()),
        fetch(`https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=${loc.lat}&longitude=${loc.lon}&localityLanguage=en`).then(r => r.json()).catch(() => ({})),
      ]);
      const c = wx.current, d = wx.daily, [em, txt] = WX[c.weather_code] || ['🌡️', ''];
      const day = i => new Date(d.time[i] + 'T12:00').toLocaleDateString([], {weekday: 'short'});
      w.body.innerHTML = `<div class="pad">
        <div class="sub">${esc(place.city || place.locality || 'Your location')} · ${txt}</div>
        <div class="now"><span class="em">${em}</span><span class="tmp">${Math.round(c.temperature_2m)}°</span>
          <span class="sub">H ${Math.round(d.temperature_2m_max[0])}°<br>L ${Math.round(d.temperature_2m_min[0])}°</span></div>
        <div class="days">${[1, 2, 3].map(i => `<span>${day(i)} ${(WX[d.weather_code[i]] || ['🌡️'])[0]} ${Math.round(d.temperature_2m_max[i])}°</span>`).join('')}</div>
      </div>`;
    } catch { w.body.innerHTML = '<div class="pad"><h2>Weather</h2><p class="sub">Couldn\'t load the weather. Check your internet.</p></div>'; }
    return w;
  }

  /* ---------- keyboard ---------- */
  const kb = {text: '', onGo: null};
  function openKeyboard({ph = '', value = '', onGo}) {
    kb.text = value; kb.onGo = onGo;
    const rows = ['1234567890', 'qwertyuiop', 'asdfghjkl', 'zxcvbnm'];
    const w = wm.open({id: 'kbd', cls: 'kbd', w: 1060, h: 560, mode: 'follow', pitch: -0.22, yaw: 0,
      html: `<div class="pad"><div class="kout" data-ph="${esc(ph)}"></div>
      ${rows.map(r => `<div class="krow">${[...r].map(c => `<button class="key" data-act="key" data-k="${c}">${c}</button>`).join('')}</div>`).join('')}
      <div class="krow">${['.', '/', ':', '-', '_'].map(c => `<button class="key" data-act="key" data-k="${c}">${c}</button>`).join('')}
        <button class="key wide" data-act="key" data-k=" ">space</button><button class="key" data-act="key" data-k=".com">.com</button>
        <button class="key" data-act="kbsp">⌫</button></div>
      <div class="krow"><button data-act="kclear">Clear</button><button data-act="kpaste">📋 Paste</button><span class="spacer"></span>
        <button data-act="kclose">Cancel</button><button class="kgo" data-act="kgo">Go</button></div></div>`});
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
  function openSettings() { const w = wm.open({id: 'settings', cls: 'set', w: 860, h: 800}); renderSettings(); return w; }
  function renderSettings() {
    const w = wm.get('settings'); if (!w) return;
    const tog = (k, label) => `<div class="srow"><span>${label}</span><button data-act="set.tog" data-k="${k}" class="${S[k] ? 'sel' : ''}">${S[k] ? 'On' : 'Off'}</button></div>`;
    const num = (k, label, v) => `<div class="srow"><span>${label}</span><button data-act="set.num" data-k="${k}" data-d="-1">−</button><span class="val">${v}</span><button data-act="set.num" data-k="${k}" data-d="1">+</button></div>`;
    w.body.innerHTML = `<div class="pad">
      <h2>Settings</h2>
      <div class="srow"><span>View</span><button data-act="set.vr" data-v="1" class="${S.vr ? 'sel' : ''}">🥽 VR box</button><button data-act="set.vr" data-v="0" class="${S.vr ? '' : 'sel'}">📱 In hand</button></div>
      ${num('ipd', 'Eye distance (VR box)', Math.round(S.ipd * 1000) / 10 + '%')}
      ${num('fov', 'Camera angle (fix sliding windows)', S.fov + '°')}
      ${tog('hands', 'Hand tracking')}
      ${tog('occlude', 'Real hands in front of windows')}
      ${tog('dwellGaze', 'Look at a button to click it')}
      ${tog('dwellHand', 'Hold your finger still to click')}
      ${tog('glass', 'Frosted glass (slower)')}
      <div class="srow"><span>Camera quality</span><button data-act="set.res" data-v="720" class="${S.res === 720 ? 'sel' : ''}">720p smooth</button><button data-act="set.res" data-v="1080" class="${S.res === 1080 ? 'sel' : ''}">1080p sharp</button></div>
      <div class="row"><button data-act="recenter">⟲ Bring windows here</button><button data-act="set.reset">Close all windows</button><button data-act="exit">⏏ Exit</button></div>
    </div>`;
  }
  acts['set.tog'] = el => { const k = el.dataset.k; S[k] = !S[k]; saveS(); ctx.apply(k); renderSettings(); };
  acts['set.num'] = el => {
    const k = el.dataset.k, d = +el.dataset.d;
    if (k === 'ipd') S.ipd = clamp(Math.round((S.ipd + d * 0.005) * 1000) / 1000, 0.36, 0.6);
    if (k === 'fov') S.fov = clamp(S.fov + d * 2, 40, 100);
    saveS(); ctx.apply(k); renderSettings();
  };
  acts['set.vr'] = el => { S.vr = el.dataset.v === '1'; saveS(); ctx.apply('vr'); renderSettings(); };
  acts['set.res'] = el => { S.res = +el.dataset.v; saveS(); ctx.apply('res'); renderSettings(); };
  acts['set.reset'] = () => { for (const w of [...wm.wins.values()]) wm.close(w); openHome(); };
  acts.recenter = () => { wm.recenter(); for (const w of wm.wins.values()) if (w.mode === 'follow') { w.oy = clamp(w.oy, -0.6, 0.6); } toast('Windows moved in front of you'); };

  /* ---------- shared links (Android share sheet → VisionBox) ---------- */
  function openShared(p) {
    wm.close(wm.get('home'));
    const raw = p.get('url') || p.get('text') || p.get('title');
    const url = firstUrl(raw) || firstUrl(p.get('text'));
    if (!url) return false;
    const id = ytId(url);
    if (id) { playYT(id); return true; }
    const sp = url.match(/open\.spotify\.com\/(track|album|playlist|episode|show|artist)\/(\w+)/);
    if (sp) { openWeb(`https://open.spotify.com/embed/${sp[1]}/${sp[2]}`, {id: 'app:spotify', title: 'Spotify', noScroll: true}); return true; }
    openWeb(url, {id: 'web'});
    return true;
  }

  function openDefaults() {
    wm.open({id: 'orb', cls: 'orb', w: 110, h: 110, chrome: false, fixed: true, mode: 'follow', yaw: 0, pitch: -0.5,
      html: `<button class="orbbtn" data-act="home" aria-label="Apps">${ICONS.home}</button>`});
    openHome();
    openClock({yaw: 0.7, pitch: 0.36});
    openWeather({yaw: -0.7, pitch: 0.36});
  }

  return {acts, openDefaults, openShared, openApp, toggleHome, openKeyboard, playYT};
}
