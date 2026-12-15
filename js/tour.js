import {store, toast, esc} from './util.js';
import {I} from './icons.js';

/* Interactive tutorial. Each step waits until you actually do the thing (the camera sees your hand,
   you pinch, you hit the targets…) and tells you what to fix when it doesn't work. */

const ART = {
  hello: `<div class="art hello">${I.sparkles}</div>`,
  size: `<div class="art size"><span class="ring r1"></span><span class="ring r2"></span>${I.hand}</div>`,
  hand: `<div class="art wave">${I.hand}</div>`,
  pinch: `<div class="art pinchart"><svg viewBox="0 0 160 120"><g class="pa-t"><path d="M40 118 Q44 84 62 62"/><circle cx="62" cy="62" r="8"/></g>
    <g class="pa-i"><path d="M120 118 Q114 70 96 46"/><circle cx="96" cy="46" r="8"/></g><circle class="pa-m" cx="79" cy="54" r="5"/></svg></div>`,
  aim: `<div class="art pointart"><svg viewBox="0 0 160 120"><line class="pl" x1="30" y1="100" x2="112" y2="44"/><circle class="pt" cx="30" cy="100" r="6"/><circle class="pe" cx="112" cy="44" r="10"/></svg></div>`,
  point: `<div class="art pointart"><svg viewBox="0 0 160 120"><line class="pl" x1="40" y1="108" x2="120" y2="24"/><circle class="pt" cx="40" cy="108" r="6"/><circle class="pe" cx="120" cy="24" r="10"/></svg></div>`,
  scroll: `<div class="art scrollart">${I['chevron-up']}${I['chevron-up']}</div>`,
  move: `<div class="art moveart"><span class="mw"></span><span class="mb"></span></div>`,
  apps: `<div class="art fistart">${I['hand-grab']}</div>`,
  done: `<div class="art done">${I['circle-check']}</div>`,
};

export function initTour(ctx, acts, openHome) {
  const {wm, S, saveS} = ctx;
  const t = {i: 0, w: null, iv: 0, steps: [], t0: 0, pc0: 0, hits: new Set(), y0: 0, p0: 0, seenT: 0};

  function stepList() {
    const look = S.vr && S.aim === 'look';
    const L = ['hello'];
    if (S.vr) L.push('size');
    if (S.hands) L.push('hand', 'pinch');
    if (S.hands && !look && !ctx.mirror?.()) L.push('aim');
    L.push('point', 'scroll', 'move', 'apps', 'done');
    t.look = look;
    return L;
  }

  function open() {
    wm.close(wm.get('home'));
    t.steps = stepList();
    t.i = 0;
    t.w = wm.open({id: 'tour', kind: 'widget', cls: 'tour', w: 900, h: 640, dist: 1.4, pitch: 0.02,
      onClose: () => { clearInterval(t.iv); t.w = null; }});
    render();
    clearInterval(t.iv);
    t.iv = setInterval(tick, 120);
    return t.w;
  }

  const point = () => t.look ? 'Turn your head so the dot in the middle is on it' : 'Point at it with your hand (the line shows where)';

  function render() {
    const id = t.steps[t.i], w = t.w;
    if (!w) return;
    t.t0 = performance.now(); t.pc0 = ctx.hand.pinchCount; t.hits.clear(); t.seenT = 0;
    t.y0 = w.y.v; t.p0 = w.p.v;
    const dots = t.steps.map((s, n) => `<i class="${n < t.i ? 'd' : n === t.i ? 'c' : ''}"></i>`).join('');
    let title = '', body = '', extra = '', btns = '', left = '';
    const next = label => `<button class="primary" data-act="tour.next">${label}</button>`;
    const skip = `<button class="ghost" data-act="tour.next">Skip</button>`;
    switch (id) {
      case 'hello':
        title = 'Welcome to VisionBox';
        body = 'This takes about a minute. You\'ll learn to point, click, scroll, move windows and open apps.';
        extra = `<p class="hint">To press a button before your hand is set up: tap the screen, or hold the middle dot on the button for a second.</p>`;
        btns = `<button class="ghost" data-act="tour.close">Not now</button>${next('Start')}`;
        break;
      case 'size':
        title = 'Is everything the right size?';
        body = 'Through the lenses the room can look too big or too close. Hold your hand up and change the size until it looks like your real hand.';
        extra = `<div class="sizer"><button class="ib" data-act="tour.world" data-d="-1">${I.minus}</button><span class="val">${Math.round(S.world * 100)}%</span>
          <button class="ib" data-act="tour.world" data-d="1">${I.plus}</button><button data-act="cam.next">${I['switch-camera']}Switch camera</button></div>
          <p class="hint">Switch camera: many phones have a wide camera that shows more of the room.</p>`;
        btns = next('Looks right');
        break;
      case 'hand':
        title = 'Show your hand';
        body = 'Hold one hand up in front of you, 30 to 50 cm away, so the camera can see it. Keep it a bit low, under the windows.';
        extra = `<p class="status"></p><p class="hint help" hidden></p>`;
        btns = skip;
        break;
      case 'pinch':
        title = 'Pinch to click';
        body = 'Tap your thumb and index finger together, then open them. The two dots on your fingertips join when it works. Do it twice.';
        extra = `<p class="status"></p>`;
        left = skip;
        break;
      case 'aim':
        title = 'Aim the line';
        body = 'The line works like pointing with your whole arm: move your hand and the dot follows, a lot faster. How your hand is turned doesn\'t matter. Keep your hand a bit low, move the dot onto the circle, and pinch.';
        extra = `<div class="calt"><span></span></div><p class="status"></p>`;
        left = skip;
        break;
      case 'point':
        title = 'Point and click';
        body = `${point()}, and pinch. Hit all three circles.`;
        extra = `<div class="targets">${[0, 1, 2].map(n => `<button class="target" data-act="tour.hit" data-n="${n}">${n + 1}</button>`).join('')}</div>`;
        btns = skip;
        break;
      case 'scroll':
        title = 'Scroll';
        body = `${point()} on the list, pinch, move your hand up, then let go.`;
        extra = `<div class="tlist" data-scroll><div>${Array.from({length: 14}, (_, n) => `<div class="titem">Item ${n + 1}</div>`).join('')}</div></div>`;
        btns = skip;
        break;
      case 'move':
        title = 'Move a window';
        body = `${t.look ? 'Look at' : 'Point at'} the bar under this window, pinch, move your hand, then let go.`;
        extra = `<p class="status"></p>`;
        btns = skip;
        break;
      case 'apps':
        title = 'Open your apps';
        body = `Make a fist and hold it for a second. Or ${t.look ? 'look' : 'point'} at the ${I['layout-grid']} button in the dock below you and pinch.`;
        extra = `<p class="status"></p>`;
        btns = skip;
        break;
      case 'done':
        title = 'You\'re ready';
        body = 'Quick reminder:';
        extra = `<ul class="cheat">
          <li>${I.pointer}<span><b>Point</b> with your hand, <b>pinch</b> to click</span></li>
          <li>${I['chevron-up']}<span><b>Pinch and move</b> to scroll or drag</span></li>
          <li>${I['hand-grab']}<span><b>Fist</b> or the dock for apps</span></li>
          <li>${I.settings}<span><b>Settings</b> for size, style and camera. This tutorial is in your apps.</span></li></ul>`;
        btns = `<button class="primary" data-act="tour.close">Finish</button>`;
        break;
    }
    w.body.innerHTML = `<div class="tpad">
      <div class="tdots">${dots}</div>
      <div class="tmain">${ART[id]}<div class="ttext"><h2>${title}</h2><p class="sub">${body}</p>${extra}</div></div>
      <div class="tbtns">${t.i > 0 && id !== 'done' ? `<button class="ghost" data-act="tour.back">${I['arrow-left']}</button>` : ''}${left}<span class="spacer"></span>${btns}</div></div>`;
  }

  const status = (txt, ok) => {
    const e = t.w?.body.querySelector('.status');
    if (!e) return;
    const html = (ok ? I.check : '') + esc(txt);
    if (e.dataset.h !== html) { e.dataset.h = html; e.innerHTML = html; e.classList.toggle('ok', !!ok); }
  };
  const done = () => {
    if (t.finishing) return;
    t.finishing = true;
    const cur = t.i;
    setTimeout(() => { if (t.w && t.i === cur) go(1); }, 700);
  };

  function tick() {
    if (!t.w) return;
    const id = t.steps[t.i], h = ctx.handsState(), el = performance.now() - t.t0;
    if (t.finishing) return;
    if (id === 'hand') {
      const help = t.w.body.querySelector('.help');
      if (h.error) { status('Hand tracking couldn\'t start on this phone.'); help.hidden = false; help.textContent = `${h.error}. You can still click by holding the middle dot on a button, or by tapping the screen.`; return; }
      if (!h.ready) { status(h.loading ? 'Loading hand tracking (first time can take 20 seconds)…' : 'Hand tracking is off in Settings.'); return; }
      if (h.vis) {
        if (!t.seenT) t.seenT = performance.now();
        status('Got it, keep it there…', true);
        if (performance.now() - t.seenT > 700) { status('Your hand is tracked', true); done(); }
      } else {
        t.seenT = 0;
        status('Looking for your hand…');
        if (el > 10000) { help.hidden = false; help.textContent = 'Can\'t find it? Turn on more light, open the front cover of the box, and keep your whole hand in view. The hand icon in the top bar turns green when it\'s seen.'; }
      }
    } else if (id === 'pinch') {
      const n = h.pinchCount - t.pc0;
      if (!h.vis) status('Show your hand to the camera first');
      else status(n >= 2 ? 'Perfect' : h.pinch ? 'Pinching… now open' : `Pinch ${n + 1} of 2`, n >= 2);
      if (n >= 2) done();
    } else if (id === 'aim') {
      if (el < 1200) { t.pc0 = h.pinchCount; return; }   // a pinch left over from the last step must not count
      if (!h.vis) status('Show your hand to the camera');
      else status(h.pinch ? '' : 'Point at the circle, then pinch');
      if (h.pinchCount > t.pc0 && ctx.calibrateRay(t.w.body.querySelector('.calt span'))) { status('Aim set. The line now goes where you point', true); done(); }
    } else if (id === 'scroll') {
      const box = t.w.body.querySelector('.tlist');
      if (+box.dataset.sy > 120) done();
    } else if (id === 'move') {
      const moved = Math.hypot(t.w.y.v - t.y0, t.w.p.v - t.p0);
      if (t.w.dragging) status('Moving… let go when you like');
      else if (moved > 0.1) { status('Nice', true); done(); }
      else status('');
    } else if (id === 'apps') {
      if (wm.get('home')) { status('That\'s your apps', true); t.finishing = true; setTimeout(() => { wm.close(wm.get('home')); if (t.w) go(1); }, 1400); }
      else if (ctx.hand.fistT) status('Keep holding…');
    }
  }

  function go(d) {
    t.finishing = false;
    t.i = Math.max(0, Math.min(t.steps.length - 1, t.i + d));
    if (t.w) wm.focus(t.w);
    render();
  }

  acts['tour.next'] = () => go(1);
  acts['tour.back'] = () => go(-1);
  acts['tour.close'] = () => { store.set('tourDone', true); wm.close(t.w); toast('Tutorial is in your apps any time', 2200); };
  acts['tour.hit'] = el => {
    el.classList.add('hit');
    t.hits.add(el.dataset.n);
    if (t.hits.size >= 3 && !t.finishing) done();
  };
  acts['tour.world'] = el => {
    S.world = Math.min(1, Math.max(0.35, Math.round((S.world + +el.dataset.d * 0.05) * 100) / 100));
    saveS(); ctx.apply('world');
    const v = t.w?.body.querySelector('.sizer .val'); if (v) v.textContent = Math.round(S.world * 100) + '%';
  };

  return open;
}
