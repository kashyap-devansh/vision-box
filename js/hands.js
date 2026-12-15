/* Hand tracking with MediaPipe Hand Landmarker, run once per camera frame. */

const VER = '0.10.14';
const BASE = `https://cdn.jsdelivr.net/npm/@mediapipe/tasks-vision@${VER}`;
const MODEL = 'https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task';

export class Hands {
  constructor(video, onResult) {
    this.video = video;
    this.onResult = onResult;
    this.on = false;
    this.lm = null;
    this.ms = 0;
  }

  async load() {
    if (this.lm) return;
    const {FilesetResolver, HandLandmarker} = await import(`${BASE}/vision_bundle.mjs`);
    const fs = await FilesetResolver.forVisionTasks(`${BASE}/wasm`);
    const opts = delegate => ({
      baseOptions: {modelAssetPath: MODEL, delegate},
      runningMode: 'VIDEO',
      numHands: 1,
      minHandDetectionConfidence: 0.55,
      minHandPresenceConfidence: 0.5,
      minTrackingConfidence: 0.5,
    });
    try { this.lm = await HandLandmarker.createFromOptions(fs, opts('GPU')); this.delegate = 'GPU'; }
    catch (e) { console.warn('GPU hand tracking failed, using CPU', e); this.lm = await HandLandmarker.createFromOptions(fs, opts('CPU')); this.delegate = 'CPU'; }
  }

  start() {
    if (this.running) return;
    this.running = true;
    const v = this.video;
    let lastT = -1;
    const step = () => {
      if (this.on && this.lm && v.readyState >= 2 && v.currentTime !== lastT) {
        lastT = v.currentTime;
        const t0 = performance.now();
        let res = null;
        try { res = this.lm.detectForVideo(v, t0); } catch (e) { console.warn(e); }
        this.ms = this.ms * 0.9 + (performance.now() - t0) * 0.1;
        this.onResult(res?.landmarks?.[0] || null, t0);
      }
      if ('requestVideoFrameCallback' in v) v.requestVideoFrameCallback(step);
      else requestAnimationFrame(step);
    };
    step();
  }
}
