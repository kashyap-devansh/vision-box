/* Hand tracking off the main thread, so drawing never waits for the model.
   Classic worker: MediaPipe loads its wasm with importScripts(). */
var exports = {}, module = {exports};   // the CommonJS build writes to these
let lm = null;
/* How bright the picture is and how much that varies, twice a second (the same as measure() in js/light.js, which a
   classic worker can't import). */
let small = null, lightAt = 0;
function light(bmp) {
  const now = performance.now();
  if (now - lightAt < 500) return null;
  lightAt = now;
  try {
    small = small || new OffscreenCanvas(16, 12).getContext('2d', {willReadFrequently: true});
    small.drawImage(bmp, 0, 0, 16, 12);
    const d = small.getImageData(0, 0, 16, 12).data; let s = 0, q = 0;
    for (let i = 0; i < d.length; i += 4) { const y = 0.3 * d[i] + 0.6 * d[i + 1] + 0.1 * d[i + 2]; s += y; q += y * y; }
    const n = d.length / 4, m = s / n; return [m, Math.sqrt(Math.max(0, q / n - m * m))];
  } catch (err) { return null; }
}

onmessage = async e => {
  const d = e.data;
  if (d.type === 'init') {
    try {
      importScripts(d.base + 'vision_bundle.js');
      const {HandLandmarker} = module.exports.HandLandmarker ? module.exports : exports;
      const files = {wasmLoaderPath: d.base + 'vision_wasm_internal.js', wasmBinaryPath: d.base + 'vision_wasm_internal.wasm'};
      const opts = delegate => ({
        baseOptions: {modelAssetPath: d.base + 'hand_landmarker.task', delegate},
        runningMode: 'VIDEO', numHands: d.numHands || 1,
        minHandDetectionConfidence: 0.5, minHandPresenceConfidence: 0.5, minTrackingConfidence: 0.5,
      });
      let delegate = 'GPU';
      try { lm = await HandLandmarker.createFromOptions(files, opts('GPU')); }
      catch (err) { delegate = 'CPU'; lm = await HandLandmarker.createFromOptions(files, opts('CPU')); }
      postMessage({type: 'ready', delegate});
    } catch (err) {
      postMessage({type: 'error', msg: String(err && err.message || err)});
    }
    return;
  }
  // One hand or two. With two, the palm detector runs on every frame while only one hand is in view (it keeps
  // looking for the second), which roughly halves the rate; so two is only used when asked for.
  if (d.type === 'opts') { try { await lm.setOptions({numHands: d.numHands}); } catch (err) {} return; }
  if (d.type === 'frame') {
    const t0 = performance.now();
    let r = null, fail = '';
    try { r = lm.detectForVideo(d.bmp, d.t); } catch (err) { fail = String(err && err.message || err) || 'error'; }
    const li = light(d.bmp);
    d.bmp.close();
    if (fail) { postMessage({type: 'res', t: d.t, ms: performance.now() - t0, list: [], err: fail}); return; }   // told, not hidden: the page restarts us
    // Up to two hands: one moves the cursor, both together resize windows.
    const list = [];
    if (r && r.landmarks) for (let i = 0; i < r.landmarks.length; i++) list.push({
      lms: r.landmarks[i], world: r.worldLandmarks && r.worldLandmarks[i] || null,
      handed: r.handedness && r.handedness[i] && r.handedness[i][0] && r.handedness[i][0].categoryName || null});
    postMessage({type: 'res', t: d.t, ms: performance.now() - t0, list, light: li});
  }
};
