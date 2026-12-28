/* Can the camera see? From a tiny copy of its picture, twice a second: how bright it is on average and how much that
   varies (0 to 255). Black all over: something is in front of it. Dark: hands are found badly. */
const COVERED = 700, DARK = 4000, AGAIN = 45000;   // ms it has to last; ms before the same hint comes again
export class Light {
  constructor(tell) { this.tell = tell; this.since = {}; this.said = {}; this.state = ''; }
  /* mean, spread: the picture; seen: a hand is being tracked (then the light is good enough) */
  see(mean, spread, seen, now) {
    this.state = mean < 16 && spread < 10 ? 'covered' : mean < 42 && !seen ? 'dark' : '';
    for (const k of ['covered', 'dark']) if (this.state !== k) this.since[k] = 0; else this.since[k] ||= now;
    const k = this.state;
    if (!k || now - this.since[k] < (k === 'covered' ? COVERED : DARK) || now - (this.said[k] ?? -1e9) < AGAIN) return;
    this.said[k] = now; this.tell(k);
  }
}
/* The numbers, from a picture or video. */
let small = null;
export function measure(src) {
  small ||= new OffscreenCanvas(16, 12).getContext('2d', {willReadFrequently: true});
  small.drawImage(src, 0, 0, 16, 12);
  const d = small.getImageData(0, 0, 16, 12).data; let s = 0, q = 0;
  for (let i = 0; i < d.length; i += 4) { const y = 0.3 * d[i] + 0.6 * d[i + 1] + 0.1 * d[i + 2]; s += y; q += y * y; }
  const n = d.length / 4, m = s / n; return [m, Math.sqrt(Math.max(0, q / n - m * m))];
}
