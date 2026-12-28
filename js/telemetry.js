/* Measurements from a real phone (Settings → Measurements): how evenly the screen is drawn, how fast the hands and
   the motion sensor are read, and how the phone copes over a long session. One row every 10 seconds, kept on this
   phone (never sent anywhere) and saved as a JSON file when you ask.

   Row: t (s since the log started), sec (seconds measured), frames, p50 / p95 / p99 / max (ms between frames), hz (the screen's rate),
   dropped (screen refreshes with no new frame), long [how many, longest ms] (frames that took over 50 ms, or long
   tasks where the browser can't tell), hands {fps, ms (model), lat (camera frame to result, ms), on}, sensor (motion
   readings a second), heap (MB), battery (%), charging, cpu (pressure: nominal, fair, serious, critical), cam (ms from taking a camera picture to getting it: add one or two
   screen refreshes for when you see it), off (what js/governor.js has given up). Browsers
   give no temperature; cpu pressure and a falling hz / rising p95 are the nearest thing. null = not available. */
import {store} from './util.js';

const EVERY = 10000, KEEP = 1080;   // 3 hours
const r1 = v => Math.round(v * 10) / 10;

/* gaps: ms between frames. The screen's own rate is taken from the quickest frames (the 10th percentile), and is never
   lower than what was seen before (minHz), so a slow stretch isn't mistaken for a slower screen. */
export function frameStats(gaps, minHz = 0) {
  if (!gaps.length) return {frames: 0, p50: null, p95: null, p99: null, max: null, hz: minHz || null, dropped: 0};
  const s = Float64Array.from(gaps).sort(), q = p => s[Math.min(s.length - 1, Math.floor(p * s.length))];
  const near = [30, 48, 60, 72, 90, 120, 144, 165].reduce((a, b) => Math.abs(1000 / b - q(0.1)) < Math.abs(1000 / a - q(0.1)) ? b : a), hz = Math.max(near, minHz);
  let dropped = 0;
  for (const g of s) dropped += Math.max(0, Math.round(g * hz / 1000) - 1);
  return {frames: s.length, p50: r1(q(0.5)), p95: r1(q(0.95)), p99: r1(q(0.99)), max: r1(s[s.length - 1]), hz, dropped};
}

export class Telemetry {
  /* info(): what the app knows right now: {hands: {fps, ms, lat, on}, readings (motion readings so far)} */
  constructor(info, onRow) {
    this.info = info; this.onRow = onRow; this.on = false;
    this.log = store.get('telemetry', null);
    this.gaps = []; this.last = 0; this.long = [0, 0]; this.cpu = null; this.bat = null;
  }

  setOn(v) {
    if (v === this.on) return;
    this.on = v;
    if (!v) { this.po?.disconnect(); this.po = null; this.pr?.disconnect?.(); this.pr = null; this.cpu = null; return; }
    this.log = {started: Date.now(), rows: []};   // each time it's switched on is a new log
    this.reset(); this.hz = 0;
    const kinds = globalThis.PerformanceObserver?.supportedEntryTypes || [];
    const type = ['long-animation-frame', 'longtask'].find(t => kinds.includes(t));
    this.long = type ? [0, 0] : null;
    if (type) {
      this.po = new PerformanceObserver(l => { for (const e of l.getEntries()) { this.long[0]++; this.long[1] = Math.max(this.long[1], Math.round(e.duration)); } });
      this.po.observe({type});
    }
    navigator.getBattery?.().then(b => { this.bat = b; }).catch(() => {});
    if ('PressureObserver' in globalThis) {
      try { this.pr = new PressureObserver(rs => { this.cpu = rs[rs.length - 1].state; }); this.pr.observe('cpu', {sampleInterval: 5000}).catch(() => {}); } catch {}
    }
  }

  reset() { this.gaps.length = 0; this.last = 0; this.t0 = 0; if (this.long) this.long = [0, 0]; }

  /* Every drawn frame. Time spent with the page hidden isn't counted: call reset() when it's shown again. */
  frame(now) {
    if (!this.on) return;
    if (!this.last) { this.t0 = now; this.n0 = this.info().readings; }
    else this.gaps.push(now - this.last);
    this.last = now;
    if (now - this.t0 >= EVERY) this.row(now);
  }

  /* Something worth knowing next to the rows: a step of js/governor.js. */
  note(o) { if (this.on) (this.log.notes ||= []).push({t: Math.round((Date.now() - this.log.started) / 1000), ...o}); }

  row(now) {
    const i = this.info(), sec = (now - this.t0) / 1000, b = this.bat, m = performance.memory;
    const r = {t: Math.round((Date.now() - this.log.started) / 1000), sec: r1(sec), ...frameStats(this.gaps, this.hz), long: this.long && [...this.long],
      hands: {fps: r1(i.hands.fps), ms: r1(i.hands.ms), lat: r1(i.hands.lat), on: i.hands.on}, sensor: r1((i.readings - this.n0) / sec),
      heap: m ? Math.round(m.usedJSHeapSize / 1e6) : null, battery: b ? Math.round(b.level * 100) : null, charging: b ? b.charging : null, cpu: this.cpu, cam: r1(i.cam), off: i.off};
    this.hz = r.hz || 0;
    this.log.rows.push(r);
    if (this.log.rows.length > KEEP) this.log.rows.shift();
    store.set('telemetry', this.log);   // kept if the page crashes or is closed
    this.reset(); this.last = now; this.t0 = now; this.n0 = i.readings;
    this.onRow?.(r);
  }

  /* The file's contents. settings: the ones that change how much work the phone does. */
  json(settings) {
    return JSON.stringify({app: 'VisionBox', started: new Date(this.log.started).toISOString(), browser: navigator.userAgent, cores: navigator.hardwareConcurrency || null,
      memoryGB: navigator.deviceMemory || null, screen: [innerWidth, innerHeight, devicePixelRatio], settings, notes: this.log.notes || [], rows: this.log.rows}, null, 1);
  }
}

/* The last row as a few short lines, for the overlay. */
export const rowText = r => `${r.p50} / ${r.p95} / ${r.p99} ms · ${r.hz} Hz\ndropped ${r.dropped} · long ${r.long ? r.long[0] + (r.long[0] ? ` (${r.long[1]} ms)` : '') : '–'}`
  + `\nhands ${r.hands.on ? `${r.hands.fps}/s · ${r.hands.ms} ms · late ${r.hands.lat} ms` : 'off'}\nmotion ${r.sensor}/s · picture ${r.cam} ms old${r.battery == null ? '' : ` · battery ${r.battery}%`}${r.cpu ? ' · cpu ' + r.cpu : ''}`;
