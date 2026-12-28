/* A fake hand for tests: at(x, y, pose, S) returns page code that feeds one frame of 21 hand landmarks to the app.
   pose: 'point' (index out, others curled), 'pinch' (thumb on index tip), 'open' (all out), 'fist'.
   (x, y) is where the index tip is (the thumb tip for 'pinch'), in screen pixels; S is the palm size (wrist to the
   middle knuckle) in pixels. The hand points up, wrist below. */
const POSE = {
  base: {0: [0, 0], 1: [-.3, -.25], 2: [-.5, -.45], 3: [-.62, -.65], 5: [-.3, -.95], 9: [0, -1], 13: [.25, -.9], 17: [.45, -.8]},
  point: {4: [-.7, -.85], 6: [-.35, -1.35], 7: [-.38, -1.6], 8: [-.4, -1.85], 10: [0, -1.35], 11: [.05, -1.15], 12: [.05, -.95],
    14: [.28, -1.25], 15: [.28, -1.05], 16: [.27, -.88], 18: [.5, -1.05], 19: [.48, -.9], 20: [.46, -.78]},
  open: {4: [-.95, -.9], 6: [-.35, -1.35], 7: [-.38, -1.6], 8: [-.4, -1.85], 10: [0, -1.4], 11: [0, -1.65], 12: [0, -1.9],
    14: [.28, -1.25], 15: [.3, -1.5], 16: [.31, -1.72], 18: [.5, -1.05], 19: [.53, -1.25], 20: [.55, -1.42]},
  pinch: {4: [-.45, -1.45], 6: [-.35, -1.3], 7: [-.42, -1.42], 8: [-.46, -1.47], 10: [0, -1.35], 11: [.05, -1.15], 12: [.05, -.95],
    14: [.28, -1.25], 15: [.28, -1.05], 16: [.27, -.88], 18: [.5, -1.05], 19: [.48, -.9], 20: [.46, -.78]},
  fist: {4: [.05, -.6], 6: [-.35, -1.2], 7: [-.42, -1], 8: [-.45, -.8], 10: [0, -1.25], 11: [.05, -1.05], 12: [.05, -.85],
    14: [.28, -1.15], 15: [.28, -.98], 16: [.27, -.82], 18: [.5, -1], 19: [.48, -.88], 20: [.46, -.76]},
};
export function at(x, y, pose = 'point', S = 78) {
  const L = {...POSE.base, ...POSE[pose]}, tip = L[pose === 'pinch' ? 4 : 8];
  const pts = Array.from({length: 21}, (_, i) => [x + (L[i][0] - tip[0]) * S, y + (L[i][1] - tip[1]) * S]);
  return `(() => { const L = ${JSON.stringify(pts)}.map(([x, y]) => ({...__vb.toLm(x - __vb.eye().eyeX, y - __vb.eye().eyeY), z: 0}));
    __vb.onHands([{lms: L, handed: 'Right'}], performance.now()); return 1; })()`;
}
/* Page code that puts the same hand in the page as __at(x, y, pose, S), for tests that move it every drawn frame. */
export const install = `(() => { const POSE = ${JSON.stringify(POSE)};
  window.__at = (x, y, pose = 'point', S = 78) => {
    const L = {...POSE.base, ...POSE[pose]}, tip = L[pose === 'pinch' ? 4 : 8], pts = [];
    for (let i = 0; i < 21; i++) pts.push({...__vb.toLm(x + (L[i][0] - tip[0]) * S - __vb.eye().eyeX, y + (L[i][1] - tip[1]) * S - __vb.eye().eyeY), z: 0});
    __vb.onHands([{lms: pts, handed: 'Right'}], performance.now());
  }; return 1; })()`;
