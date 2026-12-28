/* Keeps things smooth when the phone can't keep up (busy, or slowed down by heat): gives up the least missed thing
   first, and takes it back when there's room again.
   Every 2 s the slowest frames (95th percentile of the time between frames) are compared with a budget. Slow twice in a
   row: the next step down. Comfortable for 30 s: one step back up; if that turns out too much within a minute, the next
   try waits twice as long (8 times at most), so it doesn't go up and down for ever. */
export const SLOW = 27, GOOD = 21;   // ms: 60 frames a second is 16.7; at 27 one frame in twenty is missed
const WIN = 2000, DOWN = 2, UP = 15;

export class Governor {
  /* steps: [{name, can(), on(), off()}] in the order they're given up; changed(names, why) */
  constructor(steps, changed) { this.steps = steps; this.changed = changed; this.active = []; this.gaps = []; this.reset(); this.back = 1; this.upAt = -1e9; this.time = 0; }
  /* Forget the frames so far (the page was hidden, a camera started…): they say nothing about how it runs. */
  reset() { this.gaps.length = 0; this.sum = 0; this.slow = 0; this.good = 0; }
  frame(gap) {
    if (gap > 1000) { this.reset(); return; }   // stopped, not slow
    this.gaps.push(gap); this.sum += gap; this.time += gap;
    if (this.sum < WIN) return;
    this.gaps.sort((a, b) => a - b);
    this.p95 = this.gaps[Math.floor(this.gaps.length * 0.95)];
    this.gaps.length = 0; this.sum = 0;
    if (this.p95 > SLOW) { this.good = 0; if (++this.slow >= DOWN) this.down(); }
    else { this.slow = 0; if (this.p95 > GOOD) this.good = 0; else if (++this.good >= UP * this.back) this.up(); }
  }
  down() {
    const s = this.steps.find(s => !this.active.includes(s) && s.can());
    this.slow = 0;
    if (!s) return;
    if (this.time - this.upAt < 60000) this.back = Math.min(8, this.back * 2);
    this.active.push(s); s.on(); this.tell('slower');
  }
  up() {
    this.good = 0;
    const s = this.active.pop();
    if (!s) { this.back = 1; return; }
    this.upAt = this.time; s.off(); this.tell('smoother');
  }
  has(name) { return this.active.some(s => s.name === name); }
  tell(why) { this.changed?.(this.active.map(s => s.name), why, this.p95); }
}
