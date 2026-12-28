/* Soft clicks, so you hear that a pinch did something (there's nothing to feel in the air). Made with Web Audio: no
   files, and nothing is played before the first tap on the page (browsers don't allow it). */
let ctx = null;
export function wake() {
  try { ctx ||= new (window.AudioContext || window.webkitAudioContext)(); if (ctx.state === 'suspended') ctx.resume().catch(() => {}); } catch {}
}
/* One short tick on audio context `c` at time t: 'click' (a button), 'grab' (a window picked up: lower). */
const TICK = {click: [1500, 900, 0.05, 0.07], grab: [520, 380, 0.07, 0.09]};   // from Hz, to Hz, seconds, loudness
export function tick(c, t, kind) {
  const [f0, f1, len, vol] = TICK[kind] || TICK.click, o = c.createOscillator(), g = c.createGain();
  o.frequency.setValueAtTime(f0, t); o.frequency.exponentialRampToValueAtTime(f1, t + len);
  g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(vol, t + 0.003); g.gain.exponentialRampToValueAtTime(0.0005, t + len);
  o.connect(g); g.connect(c.destination); o.start(t); o.stop(t + len);
}
export function play(kind) { if (ctx?.state === 'running') tick(ctx, ctx.currentTime, kind); }
