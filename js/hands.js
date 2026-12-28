/* Hand tracking with MediaPipe Hand Landmarker.
   Runs in a Web Worker on small copies of camera frames, so the 3D view never waits for it.
   Falls back to the main thread if workers can't run it. Only one frame is in flight at a time:
   if the model is slower than the camera, frames are skipped instead of piling up.
   Watchdog: if the worker stops answering (it crashed, ran out of memory, lost its GPU) or keeps failing, it is
   restarted (on the main thread after two failed tries); the status chip says so instead of just "Show your hand". */

import {measure} from './light.js';

const BASE = new URL('../vendor/mediapipe/', import.meta.url).href;
const IN_W = +(new URLSearchParams(location.search).get('inw')) || 480;   // the model looks at 224 px crops anyway; smaller frames copy and upload faster
const STALL_MS = 1200;   // a frame with no answer for this long: the worker is stuck (a normal answer takes 20-80 ms)
const FIRST_MS = 6000;   // ...but the first frame after loading the model takes seconds on a slow phone: that's not a crash
const MAX_ERR = 30;      // this many failed frames in a row (about a second): restart

export class Hands {
  constructor(video, onResult) {
    this.video = video;
    this.onResult = onResult;   // ([{lms, world, handed}] (0 to 2 hands), time)
    this.on = false;
    this.ready = false;
    this.ms = 0;                // model time per frame
    this.fps = 0;
    this.mode = '';
    this.delegate = '';
    this.numHands = 1;
    this.inW = 0; this.every = 1; this.k = 0;   // a smaller picture, fewer of them: when the phone can't keep up
    this.status = '';           // '' | 'restarting' | 'error'
    this.error = '';
    this.onLight = null;        // (brightness, how much it varies: 0 to 255), twice a second
    this.onStatus = null;       // (status) when it restarts, comes back, or gives up
    this.stalls = 0; this.errN = 0; this.restarts = 0; this.sentAt = 0;
    this.warm = false;          // has answered since the model was loaded
  }

  /* Stop or go on reading the camera (the model stays loaded). */
  setOn(v) {
    if (v === this.on) return;
    this.on = v;
    if (!v) { this.fps = 0; this.lastT = 0; }
  }

  setNumHands(n) {
    if (n === this.numHands) return;
    this.numHands = n;
    if (this.wk) this.wk.postMessage({type: 'opts', numHands: n});
    else this.lm?.setOptions({numHands: n}).catch?.(() => {});
  }

  async load() {
    if (this.ready) return;
    const main = /[?&]handsmain\b/.test(location.search) || this.preferMain;
    if (main) { await this.loadMain(); this.mode = 'main'; this.ready = true; return; }
    try { await this.loadWorker(); this.mode = 'worker'; }
    catch (e) { console.warn('Hand worker failed, using main thread', e); await this.loadMain(); this.mode = 'main'; }
    this.ready = true;
  }

  loadWorker() {
    return new Promise((res, rej) => {
      const wk = new Worker(new URL('./hands-worker.js', import.meta.url));
      const to = setTimeout(() => { wk.terminate(); rej(new Error('timeout')); }, 45000);
      wk.onmessage = e => {
        const d = e.data;
        if (d.type === 'res') { if (wk !== this.wk) return; if (d.light && this.on) this.onLight?.(...d.light); return this.got(d.list, d.t, d.ms, d.err); }
        if (d.type === 'ready') {
          clearTimeout(to); this.delegate = d.delegate; this.wk = wk;
          wk.onerror = e => { e.preventDefault?.(); if (wk === this.wk) this.restart('worker error: ' + (e.message || 'crashed')); };
          res();
        }
        if (d.type === 'error') { clearTimeout(to); wk.terminate(); rej(new Error(d.msg)); }
      };
      wk.onerror = e => { clearTimeout(to); wk.terminate(); rej(e); };
      wk.postMessage({type: 'init', base: BASE, numHands: this.numHands});
    });
  }

  async loadMain() {
    const {HandLandmarker} = await import(BASE + 'vision_bundle.mjs');
    const files = {wasmLoaderPath: BASE + 'vision_wasm_internal.js', wasmBinaryPath: BASE + 'vision_wasm_internal.wasm'};
    const opts = delegate => ({baseOptions: {modelAssetPath: BASE + 'hand_landmarker.task', delegate}, runningMode: 'VIDEO', numHands: this.numHands,
      minHandDetectionConfidence: 0.5, minHandPresenceConfidence: 0.5, minTrackingConfidence: 0.5});
    try { this.lm = await HandLandmarker.createFromOptions(files, opts('GPU')); this.delegate = 'GPU'; }
    catch { this.lm = await HandLandmarker.createFromOptions(files, opts('CPU')); this.delegate = 'CPU'; }
  }

  got(list, t, ms, err) {
    this.busy = false; this.warm = true;
    this.stalls = 0;
    if (err) {   // the model failed on this frame
      if (++this.errN >= MAX_ERR) this.restart('model keeps failing: ' + err);
      return;
    }
    this.errN = 0;
    if (!this.on) return;   // switched off while this frame was being read
    this.ms = this.ms * 0.9 + ms * 0.1;
    this.lat = (this.lat || 0) * 0.9 + (performance.now() - t) * 0.1;   // picture taken -> result, ms
    const now = performance.now();
    if (this.lastT) this.fps = this.fps * 0.9 + 1000 / Math.max(1, now - this.lastT) * 0.1;
    this.lastT = now;
    this.onResult(list || [], t);
  }

  /* When this camera picture was taken (performance.now() clock): the camera says so itself where the browser passes it
     on (captureTime). The callback comes later, and not evenly: anything timed by it (how fast the finger moves) would
     wobble with how busy the page is. Always later than the one before: the model refuses anything else. */
  stamp(now, meta) {
    const c = meta?.captureTime;
    const t = c > 0 && c <= now + 1 && now - c < 1000 ? c : now;
    return (this.frameT = Math.max(t, (this.frameT || 0) + 0.1));
  }

  start() {
    if (this.running) return;
    this.running = true;
    const v = this.video;
    let lastT = -1, seen = -1;
    const each = 'requestVideoFrameCallback' in v ? f => v.requestVideoFrameCallback(f) : f => requestAnimationFrame(f);
    const step = async (_, meta) => {
      each(step);
      const fresh = v.currentTime !== seen;
      seen = v.currentTime;
      if (fresh) this.stamp(performance.now(), meta);   // frameT: the camera picture on screen now
      // Watchdog: a frame sent long ago and never answered means the worker is stuck or gone.
      if (this.busy && this.wk && performance.now() - this.sentAt > (this.warm ? STALL_MS : FIRST_MS)) {
        this.busy = false;
        if (++this.stalls >= 2) { this.restart('no answer from the hand worker'); return; }
      }
      if (!this.on || !this.ready || this.busy || v.readyState < 2 || v.currentTime === lastT || !v.videoWidth) return;
      lastT = v.currentTime;
      if (this.every > 1 && ++this.k % this.every) return;   // only every 2nd camera picture
      const t = this.frameT, sent = performance.now();
      if (this.wk) {
        this.busy = true; this.sentAt = sent;
        const W = this.inW || IN_W;
        try {
          const bmp = await createImageBitmap(v, {resizeWidth: W, resizeHeight: Math.round(W * v.videoHeight / v.videoWidth), resizeQuality: 'low'});
          this.wk.postMessage({type: 'frame', bmp, t}, [bmp]);
        } catch { this.busy = false; }
      } else if (this.lm) {
        let r = null, err = '';
        if (sent - (this.lightAt || 0) > 500) { this.lightAt = sent; try { this.onLight?.(...measure(v)); } catch {} }
        try { r = this.lm.detectForVideo(v, t); } catch (e) { err = String(e?.message || e); }
        const list = (r?.landmarks || []).map((lms, i) => ({lms, world: r.worldLandmarks?.[i] || null, handed: r.handedness?.[i]?.[0]?.categoryName || null}));
        this.got(list, t, performance.now() - sent, err);
      }
    };
    each(step);
  }

  /* Start the model again from scratch. In the background worker the first two times, then on the main thread;
     after five tries it gives up and reports the error. */
  async restart(why) {
    if (this.restarting) return;
    this.restarting = true;
    const now = performance.now();
    if (now - (this.lastRestart || 0) > 300000) this.restarts = 0;   // working for 5 minutes: count afresh
    this.lastRestart = now;
    this.restarts++;
    console.warn('Hand tracking restarting:', why);
    try { this.wk?.terminate(); } catch {}
    try { this.lm?.close?.(); } catch {}
    this.wk = null; this.lm = null; this.ready = false; this.busy = false; this.warm = false; this.stalls = 0; this.errN = 0;
    this.status = 'restarting'; this.onStatus?.('restarting');
    try {
      if (this.restarts > 5) throw new Error(why);
      if (this.restarts > 2 || this.mode === 'main') { await this.loadMain(); this.mode = 'main'; }
      else { await this.loadWorker(); this.mode = 'worker'; }
      this.ready = true; this.status = ''; this.error = '';
      this.onStatus?.('ok');
    } catch (e) {
      this.status = 'error'; this.error = String(e?.message || e).slice(0, 80);
      this.onStatus?.('error');
    }
    this.restarting = false;
  }
}
