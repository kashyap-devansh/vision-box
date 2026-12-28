/* What a press is doing: one state at a time, and one way in and out of each.

     idle ──► hover ──► pressed  a button is held ───────────► click when let go, or scroll if you move up / down
                   ├──► held     a window is held, not moving ► drag when you move or wait, nothing if let go
                   ├──► scroll   a list or page follows you ──► drag when you hold still or go sideways
                   ├──► seek     a timeline follows you
                   ├──► drag     a window moves
                   └──► draw     a line grows
     any of these ──► resize     both hands pinching
     any of these ──► idle       let go, or cancelled: hand gone, touch cancelled, window closed, Exit

   It knows nothing about hands, pages or windows: it gets a cursor position (ptr) and what's under it, and calls `on`
   (main.js) for the rest. So it can be tested without either (test/input.mjs). */
const REST = ['idle', 'hover'], HOLD = ['pressed', 'held', 'scroll', 'seek', 'drag', 'draw'];
export const EDGES = {   // from: to
  idle: ['hover', ...HOLD, 'resize'], hover: ['idle', ...HOLD, 'resize'],
  pressed: [...REST, 'scroll', 'resize'], held: [...REST, 'drag', 'resize'], scroll: [...REST, 'drag', 'resize'],
  seek: [...REST, 'resize'], drag: [...REST, 'resize'], draw: [...REST, 'resize'], resize: REST,
};
const SLIP = 45;         // px: a button is still clicked if the cursor slid this far off it while your fingers closed
const TO_SCROLL = 28;    // px up or down on a button in a list: you're scrolling
const TWICE = 450;       // ms between two pinches on a window
const SETTLE = 150;      // ms: closing the fingers shifts the pinch point a little; movement counts from where it settles

export class Input {
  /* ptr: {x, y, src}, kept up to date by the caller. on:
       target() -> {el, win, kind}  kind: 'grab' | 'seek' | 'scroll' | 'button' | 'window' | 'draw' | '' (what's under the cursor)
       drag(win), scroll(el, y0), seek(el), draw() -> {move(), end?()}
       resize(win) -> {move(d), end()}
       box(el): the list a button is in, or null;  has(win): still open?;  front(win): pinched twice
       down(el), up(el): show it as pressed;  click(el, trusted);  miss(trusted): let go on nothing */
  constructor(ptr, on) {
    this.ptr = ptr; this.on = on;
    this.state = 'idle'; this.over = false;
    this.clear(); this.tap = {win: null, t: -1e9};
  }
  clear() { this.el = null; this.win = null; this.act = null; this.at = null; this.last = null; this.wait = null; }
  go(to) {
    if (to === this.state) return;
    if (!EDGES[this.state].includes(to)) throw new Error(`input: ${this.state} -> ${to}`);
    this.state = to;
  }
  rest() { this.clear(); this.go(this.over ? 'hover' : 'idle'); }
  get active() { return !REST.includes(this.state); }      // something is held
  get moving() { return !!this.act && this.state !== 'draw' && this.state !== 'resize'; }   // a window, list or timeline follows the cursor

  /* What's under the cursor changed. */
  hover(any) { this.over = !!any; if (!this.active) this.go(any ? 'hover' : 'idle'); }

  /* settled: until when the cursor is held still after a pinch */
  press(now, settled = 0) {
    if (this.active) this.cancel();
    const {el, win, kind} = this.on.target(), p = this.ptr;
    this.at = {x: p.x, y: p.y}; this.last = {x: p.x, y: p.y};
    if (kind === 'draw') return this.begin('draw', this.on.draw());
    if (kind === 'grab') { this.win = win; return this.begin('drag', this.on.drag(win)); }
    if (kind === 'seek') return this.begin('seek', this.on.seek(el));
    if (kind === 'button') { this.el = el; this.on.down(el); return this.go('pressed'); }
    if (kind !== 'scroll' && kind !== 'window') return;
    if (win) {   // (win: only windows that can be moved)
      if (this.tap.win === win && now - this.tap.t < TWICE) { this.tap.win = null; this.clear(); this.on.front(win); return; }
      this.tap.win = win; this.tap.t = now; this.win = win;
      this.wait = {x: p.x, y: p.y, t: now, t0: now, settle: Math.max(now, settled) + SETTLE};
    }
    if (kind === 'scroll') { this.el = el; this.begin('scroll', this.on.scroll(el, p.y)); } else if (win) this.go('held');
  }
  begin(state, act) { this.go(state); this.act = act; }

  /* Every frame. closed: the fingers are (still) together */
  step(now, closed) {
    const p = this.ptr, s = this.state;
    if (!this.active || s === 'resize') return;
    if (this.win && !this.on.has(this.win)) return this.cancel();   // it closed while you held it
    if (closed) { this.last.x = p.x; this.last.y = p.y; }
    if (this.wait) this.decide(now);
    if (this.state === 'pressed' && Math.abs(p.y - this.at.y) > TO_SCROLL) {
      const box = this.on.box(this.el);
      if (box) { const y = this.at.y; this.on.up(this.el); this.el = box; this.begin('scroll', this.on.scroll(box, y)); }
    }
    this.act?.move();
  }
  /* A window you pinched, or a page in one: do you want to move the window? */
  decide(now) {
    const w = this.wait, p = this.ptr;
    if (now < w.settle) { w.x = p.x; w.y = p.y; w.t0 = now; }
    const dx = Math.abs(p.x - w.x), dy = Math.abs(p.y - w.y), m = Math.hypot(dx, dy);
    let go;
    if (this.state === 'scroll') {
      go = (m < 10 && now - w.t0 > 300) || (dx > 24 && dx > 2 * dy);   // held still on the page, or moved sideways
      if (!go && dy > 14) this.wait = null;                            // it's a scroll
    } else go = m > 18 || now - w.t > 250;
    if (!go) return;
    this.wait = null; this.tap.win = null; this.el = null;
    this.act?.end?.(); this.act = null;
    this.begin('drag', this.on.drag(this.win, true));
  }

  /* Let go. trusted: a real touch (some things browsers allow only then). hovered: what's under the cursor now.
     q: where the cursor was while the fingers were still closed (as they open, it goes from the thumb back to the index). */
  release(trusted, hovered) {
    const s = this.state;
    if (s === 'resize') return;   // (ends when either hand opens: resize(null))
    if (s !== 'pressed') {
      const nothing = !this.act;
      this.act?.end?.(); this.rest();
      if (nothing) this.on.miss(trusted);
      return;
    }
    const el = this.el, q = this.ptr.src === 'ray' ? this.last : this.ptr;
    const hit = el === hovered || Math.hypot(q.x - this.at.x, q.y - this.at.y) < SLIP;
    this.on.up(el); this.rest();
    if (hit) this.on.click(el, trusted); else this.on.miss(trusted);
  }

  /* Both hands pinching, d apart: the window under the first one changes size. d null: one of them opened. */
  resize(d, win) {
    if (this.state === 'resize') {
      if (d == null || !this.on.has(this.win)) { this.act.end(); this.rest(); return; }
      return this.act.move(d);
    }
    if (d == null || !win) return;
    if (this.active) this.cancel();   // the first pinch may have grabbed something: let go of it
    this.win = win; this.begin('resize', this.on.resize(win, d));
  }

  /* Whatever was held is let go where it is; nothing is clicked. */
  cancel() {
    if (!this.active) return;
    if (this.state === 'pressed') this.on.up(this.el);
    this.act?.end?.();
    this.rest();
  }
}
