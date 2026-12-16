/* Hand tracking with MediaPipe Hand Landmarker.
   Runs in a Web Worker on small copies of camera frames, so the 3D view never waits for it.
   Falls back to the main thread if workers can't run it. Only one frame is in flight at a time:
   if the model is slower than the camera, frames are skipped instead of piling up. */

const BASE = new URL('../vendor/mediapipe/', import.meta.url).href;
const CDN = 'https://cdn.jsdelivr.net/npm/@mediapipe/tasks-vision@0.10.14/vision_bundle.mjs';
const IN_W = +(new URLSearchParams(location.search).get('inw')) || 480;   // the model looks at 224 px crops anyway; smaller frames copy and upload faster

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
        if (d.type === 'res') return this.got(d.list, d.t, d.ms);
        if (d.type === 'ready') { clearTimeout(to); this.delegate = d.delegate; this.wk = wk; res(); }
        if (d.type === 'error') { clearTimeout(to); wk.terminate(); rej(new Error(d.msg)); }
      };
      wk.onerror = e => { clearTimeout(to); wk.terminate(); rej(e); };
      wk.postMessage({type: 'init', base: BASE, numHands: this.numHands});
    });
  }

  async loadMain() {
    const {HandLandmarker} = await import(CDN);
    const files = {wasmLoaderPath: BASE + 'vision_wasm_internal.js', wasmBinaryPath: BASE + 'vision_wasm_internal.wasm'};
    const opts = delegate => ({baseOptions: {modelAssetPath: BASE + 'hand_landmarker.task', delegate}, runningMode: 'VIDEO', numHands: this.numHands,
      minHandDetectionConfidence: 0.5, minHandPresenceConfidence: 0.5, minTrackingConfidence: 0.5});
    try { this.lm = await HandLandmarker.createFromOptions(files, opts('GPU')); this.delegate = 'GPU'; }
    catch { this.lm = await HandLandmarker.createFromOptions(files, opts('CPU')); this.delegate = 'CPU'; }
  }

  got(list, t, ms) {
    this.busy = false;
    this.ms = this.ms * 0.9 + ms * 0.1;
    this.lat = (this.lat || 0) * 0.9 + (performance.now() - t) * 0.1;   // camera frame -> result, ms
    const now = performance.now();
    if (this.lastT) this.fps = this.fps * 0.9 + 1000 / Math.max(1, now - this.lastT) * 0.1;
    this.lastT = now;
    if (this.on) this.onResult(list || [], t);
  }

  start() {
    if (this.running) return;
    this.running = true;
    const v = this.video;
    let lastT = -1;
    const step = async () => {
      if ('requestVideoFrameCallback' in v) v.requestVideoFrameCallback(step); else requestAnimationFrame(step);
      if (!this.on || this.busy || v.readyState < 2 || v.currentTime === lastT || !v.videoWidth) return;
      lastT = v.currentTime;
      const t = performance.now();
      if (this.wk) {
        this.busy = true;
        try {
          const bmp = await createImageBitmap(v, {resizeWidth: IN_W, resizeHeight: Math.round(IN_W * v.videoHeight / v.videoWidth), resizeQuality: 'low'});
          this.wk.postMessage({type: 'frame', bmp, t}, [bmp]);
        } catch { this.busy = false; }
      } else if (this.lm) {
        let r = null;
        try { r = this.lm.detectForVideo(v, t); } catch {}
        const list = (r?.landmarks || []).map((lms, i) => ({lms, world: r.worldLandmarks?.[i] || null, handed: r.handedness?.[i]?.[0]?.categoryName || null}));
        this.got(list, t, performance.now() - t);
      }
    };
    step();
  }
}
