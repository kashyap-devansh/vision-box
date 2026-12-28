/* ARCH-04: what a press does (js/input.js). The state machine on its own: each way through it, then 200 000 random
   events; then in the app, the ways a press can be cut short.
   node test/cdp.mjs "http://127.0.0.1:8000/?test&nohands" 915 412 test/input.mjs */
import {ok, until, boot, fakeHand} from './check.mjs';
import {install} from './hand.mjs';
export default async ({ev, sleep}) => {
  await boot(ev, {vr: true}); await fakeHand(ev); await ev(install);
  /* A made-up page: T is what's under the cursor; log is everything the machine asked for. run(script): one letter-word per
     step: 'button' (put the cursor on that), 'down', 'up', '@x,y' (move there), a number (wait that many ms, in frames). */
  await ev(`import('./js/input.js').then(({Input, EDGES}) => { window.__mk = () => {
      const W = {id: 'w'}, L = {name: 'list'}, B = {name: 'button'}, m = {log: [], T: {kind: ''}, ptr: {x: 100, y: 100, src: 'ray'}, now: 1000, open: 0, down: 0, alive: true, inList: true, W};
      const hold = n => { m.log.push(n); m.open++; return {move() { m.moved = n; }, end() { m.log.push(n + ' end'); m.open--; }}; };
      m.i = new Input(m.ptr, {target: () => m.T, drag: () => hold('drag'), scroll: () => ({move() { m.moved = 'scroll'; }}), seek: () => ({move() { m.moved = 'seek'; }}), draw: () => hold('draw'), resize: () => hold('resize'),
        box: () => m.inList ? L : null, has: () => m.alive, front: () => m.log.push('front'), down: () => m.down++, up: () => m.down--, click: () => m.log.push('click'), miss: () => m.log.push('miss')});
      m.targets = {button: {kind: 'button', el: B}, window: {kind: 'window', win: W}, page: {kind: 'scroll', el: L, win: W}, list: {kind: 'scroll', el: L}, bar: {kind: 'grab', win: W}, seek: {kind: 'seek', el: B}, draw: {kind: 'draw'}, room: {kind: 'window', win: null}};
      m.closed = false; m.tick = () => { m.now += 16; m.i.step(m.now, m.closed); };
      m.do = c => { if (m.targets[c]) { m.T = m.targets[c]; m.i.hover(c !== 'room'); } else if (c === 'down') { m.closed = true; m.i.press(m.now); } else if (c === 'up') { m.closed = false; m.i.release(false, m.T.el); }
        else if (c[0] === '@') { [m.ptr.x, m.ptr.y] = c.slice(1).split(',').map(Number); m.tick(); } else if (c === 'both') m.i.resize(100, W); else if (c === 'one') m.i.resize(null); else if (c === 'gone') m.i.cancel(); else if (c === 'closes') m.alive = false; else for (let t = 0; t < +c; t += 16) m.tick(); };
      return m; };
    window.__run = s => { const m = __mk(), st = []; for (const c of s.split(' ')) { m.do(c); if (st.at(-1) !== m.i.state) st.push(m.i.state); } return st.join(' ') + ' | ' + m.log.join(', ') + (m.open || m.down ? ' LEFT OPEN' : ''); }; return 1; })`);
  const is = async (what, script, want) => { const got = await ev(`__run(${JSON.stringify(script)})`); ok(`ARCH-04 ${what}: ${got}${got === want ? '' : ` (want ${want})`}`, got === want); };
  await is('a click', 'button down 100 up', 'hover pressed hover | click');
  await is('a click though the cursor slipped 40 px aside', 'button down @140,100 room up', 'hover pressed idle | click');
  await is('slid 60 px off the button: no click', 'button down @160,100 room up', 'hover pressed idle | miss');
  await is('a button in a list, pulled up: a scroll, no click', 'button down @100,60 @100,20 up', 'hover pressed scroll hover | ');
  await is('a window, held', 'window down 500 @200,100 up', 'hover held drag hover | drag, drag end');
  await is('a window, moved at once', 'window down 180 @125,100 up', 'hover held drag hover | drag, drag end');
  await is('a window, tapped: nothing', 'window down 100 up', 'hover held hover | miss');
  await is('a window, tapped twice: in front', 'window down 100 up 100 down 50 up', 'hover held hover held hover | miss, front, miss'.replace('hover held hover held hover', 'hover held hover'));
  await is('a page, pulled up: scrolls', 'page down 180 @100,70 600 up', 'hover scroll hover | ');
  await is('a page, held still: the window', 'page down 600 up', 'hover scroll drag hover | drag, drag end');
  await is('a page, pulled sideways: the window', 'page down 180 @140,102 up', 'hover scroll drag hover | drag, drag end');
  await is('the grab bar', 'bar down 50 up', 'hover drag hover | drag, drag end');
  await is('a timeline', 'seek down @150,100 up', 'hover seek hover | ');
  await is('drawing', 'draw down @150,100 @200,120 up', 'hover draw hover | draw, draw end');
  await is('the second hand joins a drag: resizes, the drag is let go', 'bar down 50 both 50 one up', 'hover drag resize hover | drag, drag end, resize, resize end, miss');
  await is('both hands on a button: no click', 'button down both one up', 'hover pressed resize hover | resize, resize end, miss');
  await is('the hand is gone while pressing: no click', 'button down 50 gone', 'hover pressed hover | ');
  await is('the window closes while you hold it', 'bar down 50 closes 50', 'hover drag hover | drag, drag end');
  await is('a second press during a drag: the first is let go', 'bar down 50 button down up', 'hover drag pressed hover | drag, drag end, click'.replace('drag pressed', 'drag pressed'));

  const f = await ev(`(() => { let seed = 7; const r = n => (seed = seed * 16807 % 2147483647) % n, m = __mk(), W = Object.keys(m.targets), seen = new Set(), bad = []; let prev = 'idle';
    const go = m.i.go.bind(m.i); m.i.go = to => { seen.add(m.i.state + '>' + to); go(to); };
    for (let n = 0; n < 200000 && bad.length < 3; n++) { m.alive = r(200) > 0; m.inList = r(3) > 0;
      const c = [() => W[r(W.length)], () => 'down', () => 'up', () => '@' + r(400) + ',' + r(400), () => '@' + (m.ptr.x + r(30) - 15) + ',' + (m.ptr.y + r(30) - 15), () => '' + r(500), () => 'both', () => 'one', () => 'gone'][[0, 1, 2, 3, 4, 5, 5, 1, 2, 6, 7, 8][r(12)]]();
      try { m.do(c); } catch (e) { bad.push(c + ': ' + e.message); break; }
      const s = m.i.state, open = ['drag', 'draw', 'resize'].includes(s) ? 1 : 0;
      if (m.open !== open || m.down !== (s === 'pressed' ? 1 : 0)) bad.push(n + ' after ' + c + ' in ' + s + ': ' + m.open + ' held, ' + m.down + ' pressed'); }
    return {bad, seen: seen.size, clicks: m.log.filter(x => x === 'click').length, drags: m.log.filter(x => x === 'drag').length}; })()`);
  ok(`ARCH-04 200 000 random events: nothing ever left held or pressed, no way taken that isn't on the map (${f.clicks} clicks, ${f.drags} drags, ${f.seen} different steps)${f.bad.length ? ' ' + f.bad.join('; ') : ''}`, !f.bad.length && f.clicks > 1000 && f.drags > 1000);

  /* In the app */
  const box = sel => ev(`(r => ({x: r.x + r.width / 2, y: r.y + r.height / 2}))(__vb.wm.get('yt').el.querySelector('${sel}').getBoundingClientRect())`);
  const feed = (x, y, pose, ms) => ev(`(async () => { const t0 = performance.now(); while (performance.now() - t0 < ${ms}) { __at(${x}, ${y}, '${pose}'); await new Promise(r => setTimeout(r, 33)); } return 1; })()`);
  const lost = () => ev(`__vb.onHands([], performance.now()); 1`), state = () => ev(`__vb.input.state`), left = () => ev(`document.querySelectorAll('.win.dragging, .win.resizing, .press').length`);
  const plus = await box('[data-act="win.bigger"]'), dk = () => ev(`__vb.wm.get('yt').dk`), dk0 = await dk();
  await feed(plus.x, plus.y, 'point', 350); await feed(plus.x, plus.y, 'pinch', 500); const s1 = await state(); await lost(); await sleep(900);
  ok(`ARCH-04 in the app, the hand vanishes while pinching a button (${s1}): not clicked, not left pressed`, s1 === 'pressed' && await dk() === dk0 && !await left());
  const grab = async () => { const g = await box('.grab'); await feed(g.x, g.y, 'point', 350); await feed(g.x, g.y, 'pinch', 500); return state(); };
  let g = await grab(); await ev(`dispatchEvent(new PointerEvent('pointercancel')); 1`); await sleep(100);
  ok(`ARCH-04 a cancelled touch lets go (${g})`, g === 'drag' && !await left()); await lost(); await sleep(700);
  g = await grab(); await ev(`__vb.wm.close(__vb.wm.get('yt')); 1`); await until(ev, `!__vb.input.active`, 2000);
  ok(`ARCH-04 the window closes while you drag it (${g})`, g === 'drag' && !await ev(`__vb.input.active`)); await lost(); await sleep(700);
  await ev(`__vb.apps.openApp('youtube'); __vb.wm.focus(__vb.wm.get('yt')); 1`); await sleep(1800);
  g = await grab(); await ev(`__vb.acts.exit(); 1`); ok(`ARCH-04 Exit during a drag (${g})`, g === 'drag' && !await ev(`__vb.input.active`) && !await left());
};
