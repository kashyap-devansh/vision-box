/* Hand tracking off the main thread, so drawing never waits for the model.
   Classic worker: MediaPipe loads its wasm with importScripts(). */
var exports = {}, module = {exports};   // the CommonJS build writes to these
let lm = null;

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
    d.bmp.close();
    if (fail) { postMessage({type: 'res', t: d.t, ms: performance.now() - t0, list: [], err: fail}); return; }   // told, not hidden: the page restarts us
    // Up to two hands: one moves the cursor, both together resize windows.
    const list = [];
    if (r && r.landmarks) for (let i = 0; i < r.landmarks.length; i++) list.push({
      lms: r.landmarks[i], world: r.worldLandmarks && r.worldLandmarks[i] || null,
      handed: r.handedness && r.handedness[i] && r.handedness[i][0] && r.handedness[i][0].categoryName || null});
    postMessage({type: 'res', t: d.t, ms: performance.now() - t0, list});
  }
};
