/* Settings → Record my pinches: the app tells you what to do (point, pinch, open…) and keeps what the hand model saw,
   so pinch rules can be measured on real hands: node test/pinch-eval.mjs <files>. Only the 21 points of the hand, never
   a picture; kept in memory until you save the file, sent nowhere. About two and a half minutes. */
const r4 = v => Math.round(v * 1e4) / 1e4, flat = a => a.flatMap(p => [r4(p.x), r4(p.y), r4(p.z || 0)]);
const pinches = (n, say) => Array.from({length: n}, (_, i) => [['pinch', `PINCH and hold (${i + 1} of ${n})${say}`, 1.3], ['open', 'Open: point again', 1.2 + (i * 7 % 5) * 0.15]]).flat();
export const PROGRAM = [
  ['ready', 'Hold your hand up in front of the camera', 4],
  ['point', 'Point at things and move around. Don\'t pinch', 12],
  ['point', 'Point at one thing and hold still. Don\'t pinch', 8],
  ...pinches(20, ''),
  ['point', 'Point with your thumb close to your finger, not touching', 10],
  ['point', 'Point straight ahead, away from you. Don\'t pinch', 10],
  ...pinches(20, ', moving your hand'),
  ['relax', 'Open and close your hand, turn it, relax it. Don\'t pinch', 10],
];

export class Recorder {
  /* say(text, ms): shows a cue; done(rec | null): finished, or stopped early */
  constructor(say, done) { this.say = say; this.done = done; this.on = false; this.rec = null; }
  start(video, speed = 1) {
    if (this.on) return;
    this.on = true; this.i = -1; this.speed = speed; this.seen = performance.now();
    this.cur = {app: 'VisionBox hands', v: 1, started: new Date().toISOString(), video, frames: [], cues: []};
    this.next();
  }
  next() {
    const c = PROGRAM[++this.i];
    if (!c) return this.finish();
    const ms = c[2] * 1000 / this.speed;
    this.cur.cues.push({kind: c[0], at: performance.now()});
    this.say(performance.now() - this.seen > 1500 ? 'I can\'t see your hand. ' + c[1] : c[1], ms + 200);
    this.to = setTimeout(() => this.next(), ms);
  }
  frame(h, t) {
    if (h) this.seen = performance.now();
    this.cur.frames.push(h ? {t: Math.round(t * 10) / 10, p: flat(h.lms), w: h.world ? flat(h.world) : null} : {t: Math.round(t * 10) / 10});
  }
  finish() { this.on = false; this.rec = this.cur; this.cur = null; this.done(this.rec); }
  stop() { if (!this.on) return; clearTimeout(this.to); this.on = false; this.cur = null; this.done(null); }
}
