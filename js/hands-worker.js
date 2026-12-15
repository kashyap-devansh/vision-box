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
        runningMode: 'VIDEO', numHands: 1,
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
  if (d.type === 'frame') {
    const t0 = performance.now();
    let r = null;
    try { r = lm.detectForVideo(d.bmp, d.t); } catch (err) {}
    d.bmp.close();
    postMessage({type: 'res', t: d.t, ms: performance.now() - t0,
      lms: r && r.landmarks && r.landmarks[0] || null, world: r && r.worldLandmarks && r.worldLandmarks[0] || null,
      handed: r && r.handedness && r.handedness[0] && r.handedness[0][0] && r.handedness[0][0].categoryName || null});
  }
};
