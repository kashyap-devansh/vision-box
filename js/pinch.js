/* When is it a pinch? On its own (no page, no camera), so recordings of real hands can be run through exactly the same
   code: test/pinch-eval.mjs.
   With the hand in real centimetres (MediaPipe's world landmarks) the thumb and index tips must really be together:
   closer than 2.8 cm. The picture only has a veto (tips not clearly apart in it). The other way round, tips that merely
   overlap in the picture, one behind the other as when you point away from you, counted as a pinch. Two distances
   (together, apart) stop it flickering, a change must hold for two camera results, and for LOCK ms after letting go
   it can't close again: opening fingers bounce. */
export const RULE = {on: 0.028, veto: 0.5, off: 0.05, lock: 150};
export const OLD = {on: 0.03, flat: 0.2, off: 0.05, offFlat: 0.38, lock: 0};   // before, to compare with
const d2 = (a, b) => Math.hypot(a.x - b.x, a.y - b.y), d3 = (a, b) => Math.hypot(a.x - b.x, a.y - b.y, (a.z || 0) - (b.z || 0));

export class PinchGate {
  constructor(rule = RULE, fists = true) { this.rule = rule; this.fists = fists; this.on = false; this.fist = false; this.n = 0; this.upAt = -1e9; }
  /* The hand is gone: whatever it held is let go. */
  lost(t) { this.n = 0; this.fist = false; if (this.on) { this.on = false; this.upAt = t; return 'up'; } return null; }
  /* P: the 21 points in the picture (any unit, as long as x and y have the same one); world: in metres, or null; t: when
     the picture was taken, ms. Returns 'down' or 'up' when it changes. */
  step(P, world, t) {
    const R = this.rule, r2 = d2(P[4], P[8]) / (d2(P[0], P[9]) || 1), d = world ? d3(world[4], world[8]) : 0;
    let on, off;
    if (!world) { on = r2 < 0.3; off = r2 > 0.45; }
    else if (R.flat) { on = d < R.on || r2 < R.flat; off = d > R.off && r2 > R.offFlat; }
    else { on = d < R.on && r2 < R.veto; off = d > R.off; }
    // Fist: all four fingertips curled in toward the wrist, and not pinching.
    const W = world || P;
    this.fist = this.fists && !this.on && t - this.upAt > 600 && (!world || d > 0.03)
      && [8, 12, 16, 20].every(i => d3(W[i], W[0]) < d3(W[i - 3], W[0]) * 1.08);
    const want = this.fist ? false : this.on ? !off : on && t - this.upAt >= R.lock;
    if (want === this.on) { this.n = 0; return null; }
    if (++this.n < 2) return null;
    this.on = want; this.n = 0;
    if (!want) this.upAt = t;
    return want ? 'down' : 'up';
  }
}

/* How a rule does on a recording (js/record.js). Every "pinch" cue the hand was seen for should give one pinch (from
   the cue until a moment after "open"); any other pinch is a mistake. */
const AFTER = 600;
export function score(rec, rule = RULE) {
  const g = new PinchGate(rule), downs = [], pts = a => Array.from({length: 21}, (_, i) => ({x: a[i * 3], y: a[i * 3 + 1], z: a[i * 3 + 2]}));
  const [vw, vh] = rec.video;
  for (const f of rec.frames) {
    const e = f.p ? g.step(pts(f.p).map(p => ({x: p.x * vw, y: p.y * vh, z: p.z * vw})), f.w ? pts(f.w) : null, f.t) : g.lost(f.t);
    if (e === 'down') downs.push(f.t);
  }
  let cues = 0, hit = 0, unseen = 0;
  const good = new Set();
  rec.cues.forEach((c, i) => {
    if (c.kind !== 'pinch') return;
    const to = (rec.cues[i + 1]?.at ?? Infinity), fr = rec.frames.filter(f => f.t >= c.at && f.t < to);
    if (!fr.length || fr.filter(f => f.p).length < fr.length * 0.6) { unseen++; for (const t of downs) if (t >= c.at && t < to + AFTER) good.add(t); return; }   // can't tell: not counted either way
    cues++;
    const d = downs.find(t => t >= c.at && t < to + AFTER && !good.has(t));
    if (d != null) { hit++; good.add(d); }
  });
  const wrong = downs.filter(t => !good.has(t)), where = {};
  for (const t of wrong) { const k = rec.cues.findLast(c => c.at <= t)?.kind || 'before'; where[k] = (where[k] || 0) + 1; }
  return {cues, hit, unseen, wrong: wrong.length, where};
}
export const rates = s => ({precision: s.hit + s.wrong ? s.hit / (s.hit + s.wrong) : 0, recall: s.cues ? s.hit / s.cues : 0});
