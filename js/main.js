import * as THREE from 'three';
import {FlatRenderer, localToScreen, screenToLocal} from './flat.js';
import {$, toast, store, clamp, OneEuro, TipFilter} from './util.js';
import {Head} from './head.js';
import {Hands} from './hands.js';
import {WM} from './wm.js';
import {initApps} from './apps.js';
import {Twins} from './twins.js';
import {Telemetry, rowText} from './telemetry.js';
import {PinchGate, RULE} from './pinch.js';
import {Recorder} from './record.js';
import {Governor} from './governor.js';
import {Light} from './light.js';
import * as sound from './sound.js';

/* aim:      'ray'  = a line comes out of your hand and a dot shows where it points. Pinch to click.
             'look' = the dot in the middle of your view points (turn your head). Pinch anywhere to click.
   world:    how big the room looks in a VR box. 1 = cropped to fill each eye (looks about 2× too big
             through the lenses). Lower shows more of the camera picture, so things look their real size.
   handLines: draw lines over your hands (SK Vision's skeleton). Off: you see just your hand and the cursor.
   swapLR:   swap the L / R labels on your hands. */
const MAX_DIS = Math.tan(Math.PI / 180);   // the largest shift between the eyes: 1 degree (twice that for "Exaggerated")
const DEF = {vr: true, ipd: 0.46, lensY: 0, viewer: 0, depth: 1, fov: 66, world: 0.6, hands: true, aim: 'ray', handLines: false, twoHands: false, swapLR: false, dwellGaze: true,
  twinWeb: true, glass: false, camLock: false, curAt: 'window', mainHand: 'R', sounds: true, stats: false, res: 720, camId: ''};
// v5: SK Vision look. Keep the earlier settings that still mean the same thing.
const S = Object.assign({}, DEF, store.get('settings5') || (({vr, ipd, fov, world, hands, aim, dwellGaze, res, camId}) =>
  JSON.parse(JSON.stringify({vr, ipd, fov, world, hands, aim, dwellGaze, res, camId})))(store.get('settings4', {})));
/* The right eye is a CSS reflection of the left one. A browser without it (Firefox) would show a blank right eye,
   so there VisionBox runs in hand only. (Not saved: the settings stay as you chose them until you change one.) */
const canVR = CSS.supports('-webkit-box-reflect', 'right 0px'), NO_VR = 'VR box mode needs Chrome or Safari';
if (!canVR) S.vr = false;
/* Headsets: each has its own lens spacing, picture height and world size. Whatever is changed is kept for the one in use. */
S.viewers = Array.isArray(S.viewers) ? S.viewers : [];
const saveS = () => { S.viewers[S.viewer] = {ipd: S.ipd, lensY: S.lensY, world: S.world}; store.set('settings5', S); };
function pickViewer(n) {
  saveS();
  S.viewer = n; Object.assign(S, S.viewers[n]);   // (a new one starts out like the one before)
  saveS(); layout();
}
const params = new URLSearchParams(location.search);
if (params.has('nohands')) S.hands = false; // for testing only, not saved

const stage = $('#stage'), eye = $('#eye'), video = $('#cam'), space = $('#space'), wst = $('#wst'), stage2 = $('#stage2'), eye2 = $('#eye2');
const handc = $('#handc'), hctx = handc.getContext('2d');
const cursors = [...document.querySelectorAll('.cursor')], reticles = [...document.querySelectorAll('.reticle')];
const hudL = $('#hudL'), hudR = $('#hudR'), twinsEl = $('#twins');
const uiEl = $('#ui'), menuEl = $('#menu'), drawBar = $('#drawBar');

/* ---------- 3D scene of HTML windows ---------- */
const scene = new THREE.Scene();
const camera = new THREE.PerspectiveCamera(40, 1, 0.05, 50);
scene.add(camera);
const renderer = new FlatRenderer();
space.appendChild(renderer.domElement);
const head = new Head();
const wm = new WM(scene, camera);

const twins = new Twins(twinsEl); twins.noHoles = /[?&]noholes\b/.test(location.search);
const closeWin = wm.close.bind(wm);
wm.close = w => { if (w) twins.remove(w); closeWin(w); };

const ctx = {wm, S, saveS, apply, twins};
const apps = initApps(ctx);
const acts = Object.assign({}, apps.acts);

/* ---------- layout: one real eye, mirrored twice into the other ---------- */
let DPR = 1;   // the hand / cursor / drawing layer's pixel density
let EW = 1, EH = 1, eyeX = 0, eyeY = 0,   // the left eye's size and its corner on the screen: eye pixels + (eyeX, eyeY) = page pixels
   EYE_T = 0, UI_DIS = 0;
function layout() {
  const W = innerWidth, H = innerHeight;
  if (S.vr && !canVR) { S.vr = false; saveS(); toast(NO_VR, 4000, 1); }   // picked in the settings or the menu
  document.body.classList.toggle('vr', S.vr);
  document.body.classList.toggle('handheld', !S.vr);
  applyGlass();
  wm.setVR(S.vr);
  wm.setDistK(S.vr ? 1 : 1.5);
  eyeY = S.vr ? -Math.round(S.lensY * H) : 0;   // every layer is moved by this (css: --lensY)
  document.body.style.setProperty('--lensY', eyeY + 'px');
  if (S.vr) {
    // Each eye is centred under its lens: T = distance between the two eye centres.
    const T = Math.round(S.ipd * W);
    const w = Math.min(T, W - T);
    const left = Math.round(W / 2 - T / 2 - w / 2);
    const er = left + w;
    // Two reflections = a copy shifted by s. The first mirror image lands off-screen.
    // The room (camera) is copied straight across (s = T: far away). The on-screen controls are copied a little
    // less far, so they float in front of the windows.
    vrL = {W, H, T, w, left, er};
    EW = w; eyeX = left; EYE_T = T; EH = H;
    const ipdM = S.depth ? 0.063 * S.depth : 0;
    copyEye(stage, eye, T);
    // Windows: each one gets its own copy at its own depth (js/flat.js). Clipped to the two eyes.
    space.style.cssText = `left:${left}px;width:${w}px;height:${H}px`;
    wst.style.clipPath = `path("M${left} 0H${left + w}V${H}H${left}ZM${left + T} 0H${left + T + w}V${H}H${left + T}Z")`;
    renderer.stereo = {T, ipd: ipdM, cap: MAX_DIS * (S.depth || 1)};
  } else {
    for (const e of [stage, stage2]) e.style.cssText = `width:${W}px`;
    for (const e of [eye, eye2]) e.style.cssText = `left:0;width:${W}px;height:${H}px`;
    space.style.cssText = `left:0;width:${W}px;height:${H}px`;
    wst.style.clipPath = '';
    renderer.stereo = null; UI_DIS = 0; vrL = null;
    EW = W; eyeX = 0; EYE_T = 0;
  }
  EH = H;
  renderer.setSize(EW, EH);
  camera.aspect = EW / EH;
  hudL.style.cssText = `left:${eyeX}px;width:${EW}px`;
  twinsEl.style.cssText = `left:${eyeX + EYE_T}px;width:${EW}px;height:${EH}px`;
  twins.setSize(EW, EH);
  twins.setOn(S.vr);
  twins.noWeb = S.twinWeb === false || gov.has('web copies');
  DPR = Math.min(devicePixelRatio || 1, 2);
  handc.width = Math.max(1, Math.round(W * DPR)); handc.height = Math.max(1, Math.round(H * DPR));
  hudDrawn = true;
  updateFov();
}
let vrL = null;
function copyEye(st, e, s) {
  const {W, H, w, left, er} = vrL;
  let o = Math.max(W - er + 40, 0);
  if ((o + s) % 2) o++;
  st.style.cssText = `width:${er + (o + s) / 2}px;-webkit-box-reflect:right 0px`;
  e.style.cssText = `left:${left}px;width:${w}px;height:${H}px;-webkit-box-reflect:right ${o}px`;
}
/* The on-screen controls and messages float in front of the windows: at the largest shift, which no window goes past (needs the camera's
   angle, so it's redone whenever that changes). */
function uiDepth() {
  UI_DIS = vrL && S.depth ? Math.round(focal() * MAX_DIS * S.depth) : 0;
  if (vrL) copyEye(stage2, eye2, vrL.T - UI_DIS);
  // (its darkened edge belongs to the lens, not to the controls: in the middle of the eye, and over its full width)
  hudR.style.cssText = `left:${eyeX + EYE_T - UI_DIS}px;width:${EW}px;overflow:visible;clip-path:inset(0 ${-UI_DIS}px 0 ${UI_DIS}px)`;
  $('.vignette', hudR).style.translate = `${UI_DIS}px 0`;
  $('.xhair', hudR).style.translate = `${UI_DIS}px 0`;   // far away: right in the middle of the eye
}

/* The camera picture is placed explicitly (not object-fit), so its size is under our control:
   in a VR box it is shrunk by S.world so the room looks its real size through the lenses.
   The 3D camera is matched to the picture, so windows stay glued to the room at any size. */
let VW = 1280, VH = 720, vScale = 1, vOX = 0, vOY = 0;
function updateFov() {
  VW = video.videoWidth || 1280; VH = video.videoHeight || 720;
  const k = S.vr ? S.world : 1;
  vScale = Math.max(EW / VW, EH / VH) * k;
  vOX = (EW - VW * vScale) / 2; vOY = (EH - VH * vScale) / 2;
  video.style.cssText = `left:${vOX}px;top:${vOY}px;width:${VW * vScale}px;height:${VH * vScale}px${mirror ? ';transform:scaleX(-1)' : ''}`;
  const tanH = Math.tan(S.fov * Math.PI / 360);
  const tanV = tanH * VH / VW;                       // camera's vertical half-angle
  const shown = (EH / vScale) / VH;                  // eye height, in camera heights
  camera.fov = 2 * Math.atan(tanV * shown) * 180 / Math.PI;
  camera.updateProjectionMatrix();
  // Where the camera picture sits in the eye: your fingertip can only be seen (and point) inside it, so the
  // on-screen buttons are laid out inside it (css: --camT / --camB).
  for (const [k, v] of [['X', vOX], ['Y', vOY], ['W', VW * vScale], ['H', VH * vScale]]) eye.style.setProperty('--cam' + k, v.toFixed(1) + 'px');   // (its edges fade out: css)
  document.body.style.setProperty('--camT', Math.max(0, Math.round(vOY)) + 'px');
  document.body.style.setProperty('--camB', Math.max(0, Math.round(EH - vOY - VH * vScale)) + 'px');
  uiDepth();
}
addEventListener('resize', () => setTimeout(layout, 50));

/* ---------- camera ---------- */
const DOCK = `<button data-act="snap" aria-label="Snapshot">📸</button><button class="apps" data-act="menu">Apps</button><button data-act="sound" aria-label="Sound on">🔊</button>`;
const running = () => document.body.classList.contains('running');
let camStream = null, mirror = false;
let camN = 0;          // counts starts and stops: a camera that arrives after a newer one, or after Exit, is let go
let camLost = false;   // the picture stopped by itself (another app took the camera, …)
let camTry = 0, muteT = 0;
function stopCam() {
  camN++;
  clearTimeout(muteT);
  camStream?.getTracks().forEach(t => t.stop());
  camStream = null; video.srcObject = null; camLost = false;
}
/* The camera stopped sending pictures: say so, instead of leaving the last one frozen on the screen. */
function lostCam() {
  if (camLost || !running()) return;
  camLost = true;
  eye.classList.add('nocam');
  hand.vis = false; hand.P = null; hand2.vis = false; hand2.P = null;
  toast('The camera stopped. Tap the screen to start it again', 6000, 1);
}
/* 'ended': the phone took the camera away for good. 'mute': no pictures for now, which also happens for a moment by
   itself, so it only counts if it lasts. */
function watchCam(tr) {
  const mine = () => camStream?.getVideoTracks()[0] === tr;
  tr.addEventListener('ended', () => { if (mine()) lostCam(); });
  tr.addEventListener('mute', () => { clearTimeout(muteT); muteT = setTimeout(() => { if (mine() && tr.muted) lostCam(); }, 1500); });
  tr.addEventListener('unmute', () => {
    if (!mine()) return;
    clearTimeout(muteT);
    if (camLost && tr.readyState === 'live') { camLost = false; eye.classList.remove('nocam'); video.play().catch(() => {}); toast('The camera is back', 1500, 1); }
  });
}
async function retryCam() {
  camTry = performance.now();
  if (await startCam()) toast('The camera is back', 1500, 1);
}
/* Back from another app: if the picture doesn't start moving again by itself, start the camera again. */
function checkCam() {
  const n = camN, t = video.currentTime;
  setTimeout(() => {
    if (n !== camN || !running() || !camStream || document.visibilityState !== 'visible') return;
    const tr = camStream.getVideoTracks()[0];
    if (camLost || !tr || tr.readyState === 'ended' || tr.muted || video.currentTime === t) retryCam();
  }, 1200);
}
/* Says whether the camera is running. */
let held = null;   // the camera, on since it was allowed on the start screen, until Start
async function startCam() {
  const n = ++camN;
  clearTimeout(muteT);
  camStream?.getTracks().forEach(t => t.stop());
  const hi = S.res === 1080;
  const v = {width: {ideal: hi ? 1920 : 1280}, height: {ideal: hi ? 1080 : 720}, frameRate: {ideal: 30, max: 30}};
  const ask = video => navigator.mediaDevices.getUserMedia({audio: false, video});
  try {
    let st0;
    if (held?.getVideoTracks()[0]?.readyState === 'live') { st0 = held; held = null; }   // already on: allowed on the start screen
    else try { st0 = await ask(S.camId ? {...v, deviceId: {exact: S.camId}} : {...v, facingMode: {ideal: 'environment'}}); }
    catch (e) { if (!S.camId || n !== camN) throw e; S.camId = ''; saveS(); st0 = await ask({...v, facingMode: {ideal: 'environment'}}); }
    if (n !== camN) { st0.getTracks().forEach(t => t.stop()); return false; }
    camStream = st0;
    // Sharper, steadier picture where the phone supports it; widest zoom the lens allows.
    watchCam(camStream.getVideoTracks()[0]);
    const tr = camStream.getVideoTracks()[0], caps = tr.getCapabilities?.() || {};
    const adv = {};
    if (caps.focusMode?.includes('continuous')) adv.focusMode = 'continuous';
    if (caps.exposureMode?.includes('continuous')) adv.exposureMode = 'continuous';
    if (caps.whiteBalanceMode?.includes('continuous')) adv.whiteBalanceMode = 'continuous';
    if (caps.zoom && caps.zoom.min < 1) adv.zoom = caps.zoom.min;
    if (Object.keys(adv).length) tr.applyConstraints({advanced: [adv]}).catch(() => {});
    // A camera that faces you (laptop webcam, selfie camera) is shown mirrored, like a mirror, and pointing
    // works differently (see castRay).
    const st = tr.getSettings?.() || {};
    mirror = st.facingMode === 'user' || (!st.facingMode && !/Android|iPhone|iPad/i.test(navigator.userAgent));
    document.body.classList.toggle('mirror', mirror);
    video.srcObject = camStream;
    camLost = false;
    await video.play().catch(() => {});
    if (n !== camN || camLost) return false;
    eye.classList.remove('nocam');
    perm.cam = 'ok';
    return true;
  } catch (e) {
    if (n !== camN) return false;
    console.warn(e);
    eye.classList.add('nocam');
    if (camLost) toast('The camera is still busy. Close the other app that uses it, then tap the screen', 5000, 1);
    else toast('Camera blocked. Allow camera access to see the room');
    return false;
  }
}
video.addEventListener('loadedmetadata', updateFov);
video.addEventListener('resize', updateFov);

/* When the picture on screen was taken (the camera's own time where the browser gives it), and how old it is by then. */
const cam = {t: 0, age: 0};
function camFrame(now, meta) {
  video.requestVideoFrameCallback(camFrame);
  const c = meta.captureTime, n = performance.now();
  cam.t = c > 0 && c <= n + 1 && n - c < 1000 ? c : n;
  cam.age = cam.age * 0.9 + (n - cam.t) * 0.1;
}
video.requestVideoFrameCallback?.(camFrame);

/* Next back camera. Many phones have a wide-angle one: it shows more of the room. */
async function nextCamera() {
  const all = (await navigator.mediaDevices.enumerateDevices()).filter(d => d.kind === 'videoinput');
  const back = all.filter(d => /back|rear|environment/i.test(d.label));
  const list = back.length > 1 ? back : all;
  if (list.length < 2) { toast('Only one camera found'); return; }
  const cur = camStream?.getVideoTracks()[0]?.getSettings().deviceId;
  const i = list.findIndex(d => d.deviceId === cur);
  const n = list[(i + 1) % list.length];
  S.camId = n.deviceId; saveS();
  await startCam();
  toast(`Camera ${(i + 1) % list.length + 1} of ${list.length}`, 1800);
}
acts['cam.next'] = () => nextCamera();

/* ---------- hands ---------- */
// SK Vision's hand: bones, and the palm drawn as one see-through shape
const BONES = [[0, 1], [1, 2], [2, 3], [3, 4], [0, 5], [5, 6], [6, 7], [7, 8], [5, 9], [9, 10], [10, 11], [11, 12],
  [9, 13], [13, 14], [14, 15], [15, 16], [13, 17], [17, 18], [18, 19], [19, 20], [0, 17]];
const PALM = [0, 1, 5, 9, 13, 17];
const hand = {vis: false, t: 0, x: 0, y: 0, pinch: false, gate: new PinchGate(), pinchCount: 0, fistT: 0, fistDone: false,
  px0: 0, py0: 0, moved: false, fx: new OneEuro(0.9, 0.004), fy: new OneEuro(0.9, 0.004), side: 1,
  tx: 0, ty: 0, ix: 0, iy: 0, seenAt: 0,
  // The cursor: ok once there's a position; tip smooths it at camera speed and moves it at screen speed (js/util.js).
  ray: {pointing: false, pointN: 0, ok: false, tip: new TipFilter()},
  P: null, lab: null};   // the hand's 21 points on screen, and MediaPipe's Left/Right label
const evq = [];
const d2 = (a, b) => Math.hypot(a.x - b.x, a.y - b.y);

function onHand(lms, world, t, handed) {
  if (!lms) {
    if (hand.vis) {
      hand.vis = false;
      if (hand.gate.lost(t)) { hand.pinch = false; evq.push('up'); }
      hand.fx.reset(); hand.fy.reset(); hand.fistT = 0;
      hand.ray.tip.reset(); hand.ray.pointing = false; hand.ray.pointN = 0; hand.ray.ok = false;
    }
    hand.P = null;
    return;
  }
  if (mirror) { lms = lms.map(p => ({...p, x: 1 - p.x})); if (world) world = world.map(p => ({...p, x: -p.x})); }
  const P = lms.map(p => ({x: p.x * VW * vScale + vOX, y: p.y * VH * vScale + vOY}));
  if (!P.every(p => Number.isFinite(p.x) && Number.isFinite(p.y))) return;   // a bad frame must not poison the filters
  // Pinch and fist: js/pinch.js
  const turned = hand.gate.step(P, world, t), fist = hand.gate.fist;
  if (turned) { hand.pinch = hand.gate.on; evq.push(turned); if (hand.pinch) hand.pinchCount++; }

  // Aim from the knuckles: they hardly move when you pinch, so the pointer doesn't jump.
  hand.x = hand.fx.filter((P[5].x + P[9].x) / 2, t);
  hand.y = hand.fy.filter((P[5].y + P[9].y) / 2, t);
  if (evq[evq.length - 1] === 'down') { hand.px0 = hand.x; hand.py0 = hand.y; hand.moved = false; }
  // Fingertips for the dots.
  hand.tx = P[4].x; hand.ty = P[4].y; hand.ix = P[8].x; hand.iy = P[8].y;
  // Which hand: MediaPipe assumes a mirrored selfie picture, so for an unmirrored camera picture its label is swapped.
  if (handed) hand.side = handed === 'Left' ? 1 : -1;
  else hand.side = hand.x > EW / 2 ? 1 : -1;
  castRay(P, world, t);
  if (!hand.vis) hand.seenAt = performance.now();
  hand.vis = true; hand.t = performance.now();
  if (fist) { if (!hand.fistT) hand.fistT = performance.now(); } else { hand.fistT = 0; hand.fistDone = false; }
  hand.P = P; hand.lab = handed;
}
/* L / R badge. MediaPipe labels hands as if the picture were a mirror; the back camera's picture of your own hands
   already looks like that, so its label is right. A camera facing you (selfie, laptop) gives the opposite. */
const sideOf = lab => !lab ? '' : ((lab === 'Left') !== mirror) !== S.swapLR ? 'L' : 'R';
/* Up to two hands. The cursor hand stays the same hand from frame to frame (the one nearest where it was);
   the other one only matters for two-hand resizing. */
const hand2 = {vis: false, t: 0, pinch: false, gate: new PinchGate(RULE, false), x: 0, y: 0, P: null};
let lastWrist = null;
/* Two hands in view: the cursor belongs to the hand you've chosen (Settings → Pointing hand), told by the model's left /
   right label. The label can be wrong for a moment, and says nothing when both hands get the same one, so the cursor
   stays with the hand it's on (the one nearest to where its wrist was) until the label has said otherwise SURE times in
   a row, and never changes hands in the middle of a pinch. */
const SURE = 5;
let otherN = 0;
function onHands(list, t) {
  if (rec.on) { rec.frame(list[0] || null, t); list = []; }   // recording: nothing you do with your hand clicks anything
  let a = list[0] || null, b = list[1] || null;
  if (a && b) {
    const mine = h => sideOf(h.handed) === S.mainHand, apart = sideOf(a.handed) !== sideOf(b.handed) && a.handed && b.handed;
    const dist = h => Math.hypot(h.lms[0].x - lastWrist.x, h.lms[0].y - lastWrist.y);
    if (lastWrist ? dist(b) < dist(a) : apart && mine(b)) [a, b] = [b, a];
    otherN = apart && mine(b) && !hand.pinch ? otherN + 1 : 0;
    if (otherN >= SURE) { [a, b] = [b, a]; otherN = 0; }
  } else otherN = 0;
  lastWrist = a ? {x: a.lms[0].x, y: a.lms[0].y} : null;
  onHand2(b, t);
  onHand(a?.lms || null, a?.world || null, t, a?.handed || null);
}
function onHand2(h, t) {
  if (!h) { if (hand2.vis) { hand2.vis = false; hand2.pinch = false; hand2.gate.lost(t); } hand2.P = null; return; }
  hand2.lab = h.handed;
  let {lms, world} = h;
  if (mirror) { lms = lms.map(p => ({...p, x: 1 - p.x})); if (world) world = world.map(p => ({...p, x: -p.x})); }
  const F = lms.map(p => ({x: p.x * VW * vScale + vOX, y: p.y * VH * vScale + vOY}));
  if (!F.every(p => Number.isFinite(p.x) && Number.isFinite(p.y))) return;
  hand2.P = F;
  const P = [F[0], F[4], F[8], F[9]];
  hand2.gate.step(F, world, t); hand2.pinch = hand2.gate.on;
  const x = (P[1].x + P[2].x) / 2, y = (P[1].y + P[2].y) / 2, k = hand2.vis ? 0.5 : 1;
  hand2.x += (x - hand2.x) * k; hand2.y += (y - hand2.y) * k;
  hand2.vis = true; hand2.t = performance.now();
}
/* Settings → Record my pinches (js/record.js) */
const rec = new Recorder((text, ms) => { toast(text, ms, 2); if (/^PINCH/.test(text)) buzz(30); }, r => {
  if (r) { toast('Recorded. Saving the file…', 3000, 2); saveRec(); } else toast('Recording stopped', 1500, 2);
});
function saveRec() {
  if (!rec.rec) { toast('Nothing recorded yet'); return; }
  saveFile(`visionbox-hands-${rec.rec.started.slice(0, 16).replace(/[T:]/g, '-')}.json`, JSON.stringify(rec.rec));
}
acts['rec.start'] = () => {
  if (!hand.t || !hands.ready) { toast('Hand tracking has to be on. Hold your hand in front of the camera first'); return; }
  wm.close(wm.get('settings')); hideRing(); toggleMenu(false);
  rec.start([VW, VH]);
};
acts['rec.save'] = () => saveRec();
const hands = new Hands(video, onHands);
hands.numHands = S.twoHands ? 2 : 1;
// The hand worker stopped answering or kept failing and is being restarted (js/hands.js): say so in the headset.
const light = new Light(k => toast(k === 'covered' ? 'The camera sees nothing: is the front cover of the box still on?' : 'More light helps: it\'s too dark to find your hand well', 5000));
hands.onLight = (mean, spread) => { if (running() && !camLost && !calib) light.see(mean, spread, hand.vis && performance.now() - hand.t < 1000, performance.now()); };
hands.onStatus = st => {
  if (st === 'restarting') { onHands([], performance.now()); toast('Hand tracking stopped. Restarting it…', 4000); }
  else if (st === 'ok') toast('Hand tracking is back', 1800);
  else toast('Hand tracking couldn\'t restart. Look at a button for a second to click, or tap the screen', 6000);
};

/* ---------- the layer on top of everything, drawn every frame in both eyes ----------
   SK Vision's look: your hands as a see-through palm with a white skeleton (and an L / R badge), a ring cursor with a
   line from your wrist, a ring that fills while you point and hold, and air drawings. */
let hudDrawn = false;
const ACC = '#4c9dff';   // Meta blue
const hud = {hot: false, dwell: 0, palm: null, palmP: 0};
function drawHud(now) {
  const handOn = S.hands && hand.vis && now - hand.t < 500 && hand.P;
  const two2 = S.hands && hand2.vis && hand2.P && now - hand2.t < 300;
  const lines = strokes.length ? projectStrokes() : null;
  // Only what needs a canvas: air drawings, hand lines (if turned on) and the open-palm progress arc. The cursor is
  // a small element the GPU just moves, so a full-screen canvas isn't re-drawn and re-uploaded every frame for it.
  const palmArc = handOn && hud.palmP > 0.05 && hud.palm && !ring.on;
  const want = lines?.length || (S.handLines && (handOn || two2)) || palmArc;
  if (!want && !hudDrawn) return;
  const c = hctx;
  c.setTransform(1, 0, 0, 1, 0, 0);
  c.clearRect(0, 0, handc.width, handc.height);
  hudDrawn = !!want;
  if (!want) return;
  for (const off of S.vr ? [0, EYE_T] : [0]) {
    c.setTransform(DPR, 0, 0, DPR, (eyeX + off) * DPR, 0);
    c.save();
    c.beginPath(); c.rect(0, 0, EW, EH); c.clip();
    c.lineCap = c.lineJoin = 'round';
    if (lines) drawStrokes(c, lines);
    if (S.handLines) {
      if (two2) drawHand(c, hand2.P, sideOf(hand2.lab));
      if (handOn) drawHand(c, hand.P, sideOf(hand.lab));
    }
    if (palmArc) drawPalmArc(c);
    c.restore();
  }
}
function drawHand(c, P, side) {
  const size = d2(P[0], P[9]) || 1;
  c.beginPath(); PALM.forEach((i, k) => k ? c.lineTo(P[i].x, P[i].y) : c.moveTo(P[i].x, P[i].y)); c.closePath();
  c.fillStyle = 'rgba(210,220,255,.1)'; c.fill();
  c.beginPath(); for (const [a, b] of BONES) { c.moveTo(P[a].x, P[a].y); c.lineTo(P[b].x, P[b].y); }
  c.lineCap = 'round';
  c.strokeStyle = 'rgba(210,220,255,.16)'; c.lineWidth = size * 0.12; c.stroke();
  c.strokeStyle = 'rgba(255,255,255,.7)'; c.lineWidth = 1.4; c.stroke();
  c.fillStyle = 'rgba(255,255,255,.9)';
  for (const p of P) { c.beginPath(); c.arc(p.x, p.y, 2.1, 0, 7); c.fill(); }
  if (side) {
    const x = P[0].x, y = P[0].y + 20;
    c.fillStyle = side === 'R' ? ACC : '#ff4f9a'; c.beginPath(); c.arc(x, y, 10, 0, 7); c.fill();
    c.fillStyle = '#001018'; c.font = '700 12px Inter,system-ui,sans-serif'; c.textAlign = 'center'; c.textBaseline = 'middle'; c.fillText(side, x, y + 1);
  }
}
function drawPalmArc(c) {
  if (hud.palmP > 0.05 && !ring.on && hud.palm) {   // open palm held still: the apps are coming
    const s = d2(hud.palm[0], hud.palm[9]) || 1, q = hud.palm[9];
    c.beginPath(); c.arc(q.x, q.y, s * 0.7, -Math.PI / 2, -Math.PI / 2 + Math.PI * 2 * Math.min(1, hud.palmP));
    c.strokeStyle = ACC; c.lineWidth = 6; c.stroke();
  }
}

/* ---------- air drawing (SK Vision): strokes live in the room, or on a window and move with it ---------- */
let mode = 'ui';
const strokes = [];
const pen = {c: ACC, line: false};
let stroke = null;
const tv = new THREE.Vector3(), tv2 = new THREE.Vector3();
function rayDir(x, y) { return new THREE.Vector3(x / EW * 2 - 1, 1 - y / EH * 2, 0.5).unproject(camera).normalize(); }
function onWin(w, x, y) {   // the screen point (x, y) on the window, in its own pixels
  const l = screenToLocal(w.obj, x, y);
  return l ? new THREE.Vector3(l[0], l[1], 0) : null;
}
function penPoint(x, y) {   // in the air: a bigger (closer) hand draws nearer
  const size = hand.P ? d2(hand.P[0], hand.P[9]) : 100;
  return rayDir(x, y).multiplyScalar(clamp(170 / Math.max(size, 40), 0.6, 2.6));
}
// A stroke point on screen: on a window through the window's on-screen mapping, in the air by the camera.
function strokeScr(s, v) {
  if (s.w) return localToScreen(s.w.obj, v.x, v.y);
  tv.copy(v).project(camera);
  return tv.z > 1 ? null : [(tv.x + 1) / 2 * EW, (1 - tv.y) / 2 * EH];
}
function startStroke() {
  const w = hotWin?.__win;
  const loc = w && w.kind !== 'ui' && onWin(w, ptr.x, ptr.y);
  stroke = loc ? {c: pen.c, w, pts: [loc]} : {c: pen.c, pts: [penPoint(ptr.x, ptr.y)]};
  stroke.line = pen.line; strokes.push(stroke);
}
function growStroke() {
  if (!stroke) return;
  const np = stroke.w ? onWin(stroke.w, ptr.x, ptr.y) : penPoint(ptr.x, ptr.y);
  if (!np) return;
  if (stroke.line) { stroke.pts[1] = np; return; }
  const lp = strokeScr(stroke, stroke.pts[stroke.pts.length - 1]);
  if (!lp || Math.hypot(lp[0] - ptr.x, lp[1] - ptr.y) > 3) stroke.pts.push(np);
}
function projectStrokes() {
  const f = focal(), out = [];
  for (const s of strokes) {
    if (s.pts.length < 2) continue;
    if (s.w && (!wm.wins.has(s.w.id) || !s.w.obj.visible)) continue;
    const pts = s.pts.map(v => strokeScr(s, v));
    const depth = s.w ? s.w.obj.position.length() : s.pts[0].length();
    out.push({c: s.c, pts, lw: (s.w ? 0.009 : 0.013) * f / Math.max(0.2, depth)});
  }
  return out;
}
function drawStrokes(c, lines) {
  for (const s of lines) {
    for (const [lw, a, col] of [[s.lw * 2.6, 0.25, s.c], [s.lw, 1, s.c], [s.lw * 0.35, 0.9, '#fff']]) {
      c.globalAlpha = a; c.strokeStyle = col; c.lineWidth = lw; c.beginPath();
      let on = false;
      for (const p of s.pts) { if (!p) { on = false; continue; } on ? c.lineTo(p[0], p[1]) : c.moveTo(p[0], p[1]); on = true; }
      c.stroke();
    }
  }
  c.globalAlpha = 1;
}
function setMode(m) {
  mode = m; drawBar.hidden = m !== 'draw';
  document.body.classList.toggle('drawing', m === 'draw');
  toggleMenu(false); hideRing();
  if (m === 'draw') toast('Pinch and move to draw. Hand closer = nearer. Pinch on a screen to draw on it', 3200);
}
ctx.setMode = setMode;
acts['pen.col'] = el => { pen.c = el.dataset.c; drawBar.querySelectorAll('.pen').forEach(b => b.classList.toggle('sel', b === el)); };
acts['pen.mode'] = el => { pen.line = !pen.line; el.textContent = pen.line ? '／ Line' : '✎ Free'; toast(pen.line ? 'Line: pinch at the start, move, let go at the end' : 'Free drawing'); };
acts['pen.undo'] = () => strokes.pop();
acts['pen.clear'] = () => { strokes.length = 0; toast('Drawings cleared'); };
acts['pen.done'] = () => setMode('ui');

/* ---------- palm ring (open palm, hold still) and the menu ---------- */
/* Your apps: the app grid opens in front of you (open palm held still, or the Menu). */
const ring = {get on() { return !!wm.get('home'); }};
function showRing() { if (ring.on) return; apps.openHome(); buzz(12); }
function hideRing() { if (ring.on) wm.close(wm.get('home')); }
function toggleMenu(v) {
  const show = v === undefined ? menuEl.hidden : !!v;
  if (show) apps.renderMenu();
  if (menuEl.hidden === !show) return;
  menuEl.hidden = !show;
  if (show) hideRing();
}
ctx.hideRing = hideRing; ctx.toggleMenu = toggleMenu;
ctx.ringOn = () => ring.on; ctx.palmT = () => hud.palmP;
const isOpenHand = Q => {
  const sz = d2(Q[0], Q[9]) || 1, ext = (t, p) => d2(Q[0], Q[t]) > d2(Q[0], Q[p]) * 1.12;
  return d2(Q[4], Q[8]) / sz > 0.6 && [[8, 6], [12, 10], [16, 14], [20, 18]].every(([t, p]) => ext(t, p));
};
const isFistHand = Q => [[8, 6], [12, 10], [16, 14], [20, 18]].every(([t, p]) => d2(Q[0], Q[t]) < d2(Q[0], Q[p]));
const palm = {t: 0, at: null, fistT: 0, now: 0};
/* Everything back in front of you: a fist held still for a second, or two quick taps with the headset's button. Without
   a compass the phone's sense of direction creeps (a few degrees in minutes), and the windows with it. */
const back = {t: 0, t0: 0, at: null, done: false, tap: 0};
function recenter() { acts.recenter(); buzz(16); }
function fistBack(now, F) {   // F: a fist's points, when nothing else is going on
  if (!F) { back.t = back.t0 = 0; back.at = null; back.done = false; return; }
  if (ring.on || !menuEl.hidden) back.done = true;   // this one closes your apps
  if (back.done) return;   // (one fist does one thing, once)
  const sz = d2(F[0], F[9]) || 1;
  if (back.at && d2(back.at, F[9]) < sz * 0.35) back.t = (now - back.t0) / 1000; else { back.t = 0; back.t0 = now; back.at = F[9]; }
  if (back.t > 1) { back.done = true; recenter(); }
}
function palmRing(now, handOn) {
  const dt = Math.min(0.3, (now - palm.now) / 1000); palm.now = now;   // (real time: the frame loop's own is capped, so holding still would take longer on a slow phone)
  const H1 = handOn ? hand.P : null, H2 = S.hands && hand2.vis && hand2.P && now - hand2.t < 300 ? hand2.P : null;
  const busy = drag || two || stroke || pendGrab || mode === 'draw';
  const F = busy || calib ? null : H1 && hand.fistT ? H1 : H2 && isFistHand(H2) ? H2 : null;
  fistBack(now, F);
  // A fist (either hand) closes the ring and the menu.
  if ((H1 && hand.fistT) || (H2 && isFistHand(H2))) {
    palm.fistT += dt;
    if (palm.fistT > 0.25 && (ring.on || !menuEl.hidden)) { hideRing(); toggleMenu(false); palm.fistT = -1; }
  } else palm.fistT = 0;
  // An open palm (the other hand, or this one when it isn't pinching), held still, brings the ring up around it.
  const PH = busy ? null : H2 && isOpenHand(H2) ? H2 : H1 && !hand.pinch && isOpenHand(H1) ? H1 : null;
  hud.palm = PH || F;
  if (PH) {
    const sz = d2(PH[0], PH[9]) || 1;
    if (palm.at && d2(palm.at, PH[9]) < sz * 0.35) palm.t += dt; else { palm.t = 0; palm.at = PH[9]; }
    if (!ring.on && palm.t > 0.45 && !palm.done) { showRing(); palm.done = true; }
  } else {
    palm.t = 0; palm.at = null; palm.done = false;
  }
  hud.palmP = PH ? palm.t / 0.9 : F && !back.done && back.t > 0.25 ? back.t : 0;   // (the arc around the hand)
}

/* ---------- status chip (top left) ---------- */
const chipT = $('#chipT'), dotEl = $('#dot');
setInterval(() => {
  if (!running()) return;
  const seen = hand.vis && performance.now() - hand.t < 500;
  const sides = [seen && sideOf(hand.lab), hand2.vis && hand2.P && sideOf(hand2.lab)].filter(Boolean).sort().join('+');
  const hs = camLost ? 'Camera stopped' : !S.hands ? 'Hands off' : handsError || hands.status === 'error' ? 'Hands: error' : hands.status === 'restarting' ? 'Hands: restarting…'
    : !hands.ready ? 'Loading hands…'
    : (seen ? 'Hands: ' + (sides || '1') : 'Show your hand') + ` ${Math.round(hands.fps)}/s`;
  // screen frames per second, then how many hand readings per second the camera and model deliver
  chipT.textContent = `${Math.round(drawFps)} fps · ` + hs + (head.src === 'sensor' || head.src === 'orientation' ? ' · Motion on' : ' · Motion off') + (gov.active.length ? ` · Lighter ${gov.active.length}` : '');
  dotEl.classList.toggle('ok', seen);
}, 1000);

/* ---------- snapshot: room + screens + drawings + hands in one picture ---------- */
let shotUrl = '';
const SNAME = {yt: '▶ YouTube', web: '🌐 Browser', stocks: '📈 Stocks', photos: 'Photos', music: '♫ Music', settings: 'Settings', viewer: 'Photo', tour: 'Tutorial', info: 'Hand controls', kbd: '⌨ Keyboard'};
acts.snap = () => {
  const cv = document.createElement('canvas'); cv.width = EW * DPR; cv.height = EH * DPR;
  const x = cv.getContext('2d'); x.scale(DPR, DPR);
  x.fillStyle = '#05070c'; x.fillRect(0, 0, EW, EH);
  if (video.videoWidth && !eye.classList.contains('nocam')) {
    x.save(); if (mirror) { x.translate(2 * vOX + VW * vScale, 0); x.scale(-1, 1); }
    x.drawImage(video, vOX, vOY, VW * vScale, VH * vScale); x.restore();
  }
  // Pages from other sites can't be copied into a picture, so each screen is drawn as a glass card with its name.
  const wins = [...wm.wins.values()].filter(w => w.obj.visible).sort((a, b) => (+a.el.style.zIndex || 0) - (+b.el.style.zIndex || 0));
  for (const w of wins) {
    if (w.dock) continue;
    const hw = w.el.offsetWidth / 2, hh = w.el.offsetHeight / 2;
    const q = [[-hw, hh], [hw, hh], [hw, -hh], [-hw, -hh]].map(([a, b]) => localToScreen(w.obj, a, b));
    if (q.some(p => !p || !Number.isFinite(p[0]))) continue;
    x.beginPath(); q.forEach((p, i) => i ? x.lineTo(p[0], p[1]) : x.moveTo(p[0], p[1])); x.closePath();
    x.fillStyle = 'rgba(18,20,28,.82)'; x.fill(); x.strokeStyle = 'rgba(255,255,255,.3)'; x.lineWidth = 1.5; x.stroke();
    const cx = q.reduce((a, p) => a + p[0], 0) / 4, cy = q.reduce((a, p) => a + p[1], 0) / 4, pw = Math.hypot(q[1][0] - q[0][0], q[1][1] - q[0][1]);
    const label = w.id === 'clock' ? w.body.querySelector('.t')?.textContent : w.id === 'weather' ? `${w.body.querySelector('.wxI')?.textContent} ${w.body.querySelector('.wxT')?.textContent}`
      : SNAME[w.id] || w.title || w.id.replace('app:', '');
    x.fillStyle = '#fff'; x.font = `700 ${Math.max(12, Math.min(40, pw / 9))}px Inter,system-ui,sans-serif`; x.textAlign = 'center'; x.textBaseline = 'middle';
    x.fillText(label || '', cx, cy);
  }
  x.lineCap = x.lineJoin = 'round';
  if (strokes.length) drawStrokes(x, projectStrokes());
  if (S.handLines && hand.P && hand.vis) drawHand(x, hand.P, sideOf(hand.lab));
  x.fillStyle = 'rgba(0,0,0,.45)'; x.fillRect(EW - 128, EH - 40, 116, 28);
  x.fillStyle = ACC; x.font = '700 15px Inter,system-ui,sans-serif'; x.textAlign = 'center'; x.fillText('VisionBox', EW - 70, EH - 25);
  shotUrl = cv.toDataURL('image/jpeg', 0.9);
  $('#shotImg').src = shotUrl; $('#shot').hidden = false;
  hideRing(); toggleMenu(false);
};
acts['shot.close'] = () => { $('#shot').hidden = true; };
acts['shot.share'] = Object.assign(async () => {
  try {
    const blob = await (await fetch(shotUrl)).blob(), f = new File([blob], 'visionbox.jpg', {type: 'image/jpeg'});
    if (navigator.canShare?.({files: [f]})) await navigator.share({files: [f], title: 'VisionBox'}); else toast('Long-press the picture to save it');
  } catch {}
}, {gesture: true});

let handsLoading = false, handsError = '', welcome = '';
async function enableHands() {
  hands.setOn(S.hands && running());
  if (!running()) return;   // after Exit; start() calls this again
  if (!S.hands) { hand.vis = false; hand.P = null; return; }
  if (hands.ready || handsLoading) return;
  handsLoading = true; handsError = '';
  toast('Loading hand tracking…', 10000);
  try {
    await hands.load();
    hands.start();
    toast(welcome || 'Hands ready', welcome ? 4500 : 1500); welcome = '';
  } catch (e) {
    console.warn(e);
    handsError = String(e?.message || e).slice(0, 80);
    toast('Hand tracking couldn\'t start. Look at a button for a second to click');
  }
  handsLoading = false;
}
ctx.hand = hand;
ctx.handsState = () => ({on: S.hands, ready: hands.ready, loading: handsLoading, error: handsError, vis: hand.vis && performance.now() - hand.t < 400,
  pinch: hand.pinch, pinchCount: hand.pinchCount, fps: hands.fps});

/* ---------- pointer: hand ray, look, touch or mouse ---------- */
const ptr = {x: 0, y: 0, src: null};
let hoverEl = null, hotWin = null, pressEl = null, pressAt = null, drag = null;
const dwellAt = {x: 0, y: 0}, pressLast = {x: 0, y: 0}, afterClick = {on: false, x: 0, y: 0};
let dwellEl = null, dwellT = 0, dwellDone = null, pending = null, touchPtr = null;
const DWELL = 1100, GAIN = 1.5, DEAD = 16;
let lastP = -1, lastCls = '';
const v3 = new THREE.Vector3();
const hit = {x: -1, y: -1, t: 0};

function ray(x, y) {
  v3.set(x / EW * 2 - 1, -(y / EH * 2 - 1), 0.5).unproject(camera).normalize();
  return {yaw: Math.atan2(-v3.x, -v3.z), pitch: Math.asin(clamp(v3.y, -1, 1))};
}

/* What the cursor is on. With a hand, buttons are made easier to hit (they're small once a window is across the
   room, and fingertip tracking wobbles a few pixels):
   - sticky: the button you're on stays chosen until the cursor is clearly off it (10 px), so it never flickers
     between two neighbouring buttons;
   - magnetic: just beside a small button (up to ~26 px away, nothing pressable right under the cursor), that button is
     chosen. Found from the outlines of the buttons around, then checked to really be visible there (not under
     another window, not scrolled away).
   Reading outlines and asking what's at a point is cheap as long as nothing on the page was changed since it was last
   drawn; otherwise the browser has to work out all styles and positions again first. So this runs before anything
   else in the frame (see frame()). */
const ACT = '[data-act],[data-seek]';
const MAGNET = 26;
function actAt(x, y) { const e = document.elementFromPoint(eyeX + x, eyeY + y); return {e, a: e?.closest?.(ACT) || null}; }
/* Is this button really what you'd touch there? Asked a little inside its edge nearest to the cursor. */
function showsAt(el, r) {
  const x = clamp(eyeX + ptr.x, r.left, r.right), y = clamp(eyeY + ptr.y, r.top, r.bottom);
  return actAt(x + ((r.left + r.right) / 2 - x) * 0.3 - eyeX, y + ((r.top + r.bottom) / 2 - y) * 0.3 - eyeY).a === el;
}
function gapTo(el, r = el.getBoundingClientRect()) {   // screen pixels from the cursor to the element's box (0 inside)
  const x = eyeX + ptr.x, y = eyeY + ptr.y;
  return Math.hypot(Math.max(r.left - x, 0, x - r.right), Math.max(r.top - y, 0, y - r.bottom));
}
function hitTest() {
  const {e, a} = actAt(ptr.x, ptr.y);
  const win0 = e?.closest?.('.win') || null;
  let el = a;
  if (ptr.src === 'ray' || ptr.src === 'look') {
    // Only buttons of what the cursor is actually on: the same window, or the same on-screen panel; never one of a
    // window behind it (say, after the apps grid opened on top).
    const scope = e && uiEl.contains(e) ? (e.closest('#ui > *') || uiEl) : win0;
    const inScope = c => !scope || scope.contains(c);
    // Small buttons only (big targets are easy to hit), and not when the cursor is on a window's glass frame:
    // that's where you pinch to grab it.
    // (Pictures of videos and photos never count as small: you pinch the space between them to grab the window.)
    const small = (c, r = c.getBoundingClientRect()) => !c.matches('.vcard,.thumb') && Math.min(r.width, r.height) <= 80;
    const onFrame = e === win0;
    if (!onFrame && hoverEl && hoverEl !== el && hoverEl.isConnected && hoverEl.matches(ACT) && inScope(hoverEl) && small(hoverEl) && gapTo(hoverEl) < 10) el = hoverEl;
    else if ((!el || el.classList.contains('big')) && !onFrame) {
      const near = [];
      for (const root of scope ? [scope] : [space, uiEl]) for (const c of root.querySelectorAll(ACT)) {
        if (c === el || c.classList.contains('big')) continue;
        const r = c.getBoundingClientRect();
        if (!r.width || !small(c, r)) continue;   // hidden, or big (so you can still pinch the space between video cards to grab the window)
        const d = gapTo(c, r); if (d < MAGNET) near.push({c, r, d});
      }
      near.sort((a, b) => a.d - b.d);
      const best = near.slice(0, 3).find(n => showsAt(n.c, n.r));
      if (best) el = best.c;
    }
  }
  if (!el) el = e?.closest?.('[data-grab],[data-scroll]') || null;
  if (el && mode === 'draw' && !uiEl.contains(el)) el = null;   // drawing: screens ignore your hand, only the pen bar reacts
  return {el, win: el?.closest?.('.win') || win0};
}

let aimWin = null;
function setHover(el, win) {
  if (el !== hoverEl) { hoverEl?.classList.remove('hover'); el?.classList.add('hover'); hoverEl = el; }
  if (win !== hotWin) {
    hotWin?.classList.remove('hot'); win?.classList.add('hot'); hotWin = win;
    if (win?.__win && win.__win.kind !== 'ui') { lastApp.w = win.__win; lastApp.t = performance.now(); }
    if (win?.__win) wm.setActive(win.__win);   // focus follows the pointer
  }
  // SK Vision: the screen you point at (not at one of its buttons) gets a soft cyan outline
  const aim = !el && win && win.classList.contains('framed') && mode === 'ui' ? win : null;
  if (aim !== aimWin) { aimWin?.classList.remove('aim'); aim?.classList.add('aim'); aimWin = aim; }
  hud.hot = !!el || !!aim;
}

function press() {
  const el = hoverEl;
  pressEl = el; pressAt = {x: ptr.x, y: ptr.y}; pressLast.x = ptr.x; pressLast.y = ptr.y;
  if (!el && mode === 'draw') { startStroke(); return; }   // drawing: pinch (or touch) and move draws; the pen bar still clicks
  if (!el) { grabLater(hotWin?.__win, false); return; }
  if (el.hasAttribute('data-grab')) { const w = el.closest('.win').__win; drag = wm.beginDrag(w, ptr, ray); return; }
  if (el.hasAttribute('data-seek')) { seekAt(el); drag = {move: () => seekAt(el)}; return; }
  if (el.hasAttribute('data-scroll')) {
    // a page: pinch and move up/down scrolls it; hold still or move sideways grabs the window instead
    const w = el.closest('.win')?.__win;
    if (grabLater(w, true)) return;
    drag = beginScroll(el); return;
  }
  el.classList.add('press');
}

/* SK Vision: pinch on any part of a window (not a button) and hold or move to grab it; pinch twice to bring
   it in front of you. Returns true when the double pinch was used. */
let pendGrab = null;
const lastTap = {w: null, t: 0};
function grabLater(w, scroll) {
  if (!w || w.kind === 'ui' || w.closing) return false;
  const now = performance.now();
  if (lastTap.w === w && now - lastTap.t < 450) {
    lastTap.w = null; pendGrab = null;
    toast(wm.toggleFront(w) ? 'In front of you. Pinch twice again to send it back' : 'Sent back', 1800);
    buzz(12);
    return true;
  }
  lastTap.w = w; lastTap.t = now;
  pendGrab = {w, x: ptr.x, y: ptr.y, t: now, scroll, settle: Math.max(now, lockUntil) + 150};
  return false;
}
function release(trusted) {
  pendGrab = null;
  if (stroke) { stroke = null; pressEl = null; return; }
  if (drag) {
    drag.end?.();
    drag = null; pressEl = null; return;
  }
  const el = pressEl; pressEl = null;
  el?.classList.remove('press');
  // The button you pinched on is clicked when you let go, even if the cursor slid off it while your fingers closed
  // and opened (they move the tip a little); only a clear move (a drag or scroll) cancels it.
  // (Measured while the fingers were still closed: as they open, the cursor goes from the thumb tip back to the index tip.)
  const q = ptr.src === 'ray' ? pressLast : ptr;
  if (el && el.dataset.act && (el === hoverEl || (pressAt && Math.hypot(q.x - pressAt.x, q.y - pressAt.y) < 45))) return activate(el, trusted);
  if (trusted && pending && performance.now() - pending.t < 10000) { const p = pending; pending = null; p.fn(p.el, {trusted}); }
}

function beginScroll(box, y0 = ptr.y) {
  const r = box.getBoundingClientRect();
  const k = r.height / box.offsetHeight || 1;   // screen pixels per window pixel
  const s0 = +box.dataset.sy || 0;
  return {move: () => ctx.scrollEl(box, s0 - (ptr.y - y0) / k - (+box.dataset.sy || 0))};
}

function seekAt(el) {
  const r = el.getBoundingClientRect();
  ctx.seek(el, (eyeX + ptr.x - r.left) / r.width);
}

const buzz = ms => { if (navigator.userActivation?.hasBeenActive) navigator.vibrate?.(ms); };

/* Look-to-click only arms once your head has moved: a window that just opened under the dot,
   or the button you just clicked, must not click itself. */
const arm = {yaw: 0, pitch: 0, on: false, sig: ''};
function disarm() { arm.on = false; arm.yaw = wm.yaw; arm.pitch = wm.pitch; }
function checkArm() {
  const sig = wm.wins.size + ':' + wm.cur;
  if (sig !== arm.sig) { arm.sig = sig; disarm(); }
  if (!arm.on && Math.hypot(wm.yaw - arm.yaw, wm.pitch - arm.pitch) > 0.05) arm.on = true;
}

function activate(el, trusted) {
  // After a click, point-and-hold waits until the finger moves: what was behind the button (a closing menu, the apps
  // grid) must not get clicked just because the finger is still there.
  afterClick.on = true; afterClick.x = ptr.x; afterClick.y = ptr.y;
  disarm();
  const fn = acts[el.dataset.act];
  if (!fn) return;
  el.classList.add('flash');
  setTimeout(() => el.classList.remove('flash'), 220);
  buzz(8); if (S.sounds) sound.play('click');
  if (fn.gesture && !trusted) {
    pending = {fn, el, t: performance.now()};
    toast('Tap the screen (or the headset button) to confirm');
    return;
  }
  fn(el, {trusted});
  setTimeout(() => twins.syncAll([...wm.wins.values()]), 0);
}

/* The cursor sits ON your fingertip, like SK Vision: when you point (index out, other fingers curled) it's the tip
   of your index finger; otherwise it's between your thumb and index tips, which is where a pinch closes. No
   mapping, no calibration: what your finger is on is what you click, and the cursor is always at the front of
   your hand. Smoothed only while the finger rests, so it keeps up with it (TipFilter in js/util.js). */
function castRay(P, world, t) {
  const r = hand.ray, size = d2(P[0], P[9]) || 1, pd = d2(P[4], P[8]) / size;
  const ext = (tip, mid) => d2(P[0], P[tip]) > d2(P[0], P[mid]) * 1.12;
  const pointNow = ext(8, 6) && !ext(12, 10) && !ext(16, 14) && pd > 0.42 && !hand.pinch;
  // two frames in a row before switching, so one odd frame doesn't make the cursor jump
  if (pointNow !== r.pointing) { if (++r.pointN >= 2) { r.pointing = pointNow; r.pointN = 0; } } else r.pointN = 0;
  // (kept fully on screen when your finger goes past the edge)
  // The cursor is your index fingertip. While you pinch it's your thumb tip (where the fingers meet; the thumb is
  // the steadier of the two while you drag). Nothing in between, nothing ahead: what your finger is on is what
  // you get.
  const tip = hand.pinch ? P[4] : P[8];
  const px = clamp(tip.x, 6, EW - 6), py = clamp(tip.y, 6, EH - 6);
  r.tip.push(px, py, t, performance.now());
  r.ok = true;
}
const lerp2 = (a, b, k) => ({x: a.x + (b.x - a.x) * k, y: a.y + (b.y - a.y) * k});
const focal = () => (EH / 2) / Math.tan(camera.fov * Math.PI / 360);
ctx.mirror = () => mirror;
ctx.calibrateRay = () => true;

/* Clicks happen where you pointed just before your fingers closed: pinching moves the hand a little,
   and the click must not land on the button next door. */
const trail = [];
function remember(now) { trail.push({x: ptr.x, y: ptr.y, t: now}); while (trail.length > 20) trail.shift(); }
function before(now, ms) { for (let i = trail.length - 1; i >= 0; i--) if (now - trail[i].t >= ms) return trail[i]; return trail[0]; }
let lockUntil = 0, lockAt = null;

let upAt = 0, handUp = false;
function updatePointer(now, dt) {
  const handOn = S.hands && hand.vis && now - hand.t < 500;
  const useRay = S.aim === 'ray' || !S.vr || calib;   // (lining up: its buttons stay in place as you look around, so only a finger can reach them)
  // Tracking can drop a few frames. While you drag, hold the pointer still for a moment instead of jumping elsewhere.
  const handDrag = drag && !handOn && (ptr.src === 'ray' || ptr.src === 'look');
  const holding = handDrag && now - hand.t < 700;
  // Gone for longer: let go of the window right where it is, rather than letting it fly to wherever you look.
  if (handDrag && !holding) { release(false); hand.moved = false; }
  if (holding) { /* keep ptr */ }
  else if (touchPtr && (touchPtr.down || now - touchPtr.t < 1500)) { ptr.x = touchPtr.x; ptr.y = touchPtr.y; ptr.src = 'touch'; }
  else if (handOn && useRay && hand.ray.ok) {
    const g = hand.ray.tip.at(performance.now(), hands.frameT ? hands.frameT - hand.ray.tip.t : Infinity);
    // Right after a pinch the dot holds still for a moment (unless you clearly move), so clicks don't slip.
    if (now < lockUntil && lockAt && Math.hypot(g.x - lockAt.x, g.y - lockAt.y) < 40) { ptr.x = lockAt.x; ptr.y = lockAt.y; }
    else { lockUntil = 0; ptr.x = clamp(g.x, 0, EW - 1); ptr.y = clamp(g.y, 0, EH - 1); }
    ptr.src = 'ray';
  }
  // Look + pinch only (Settings → Point with): the ring in the middle of your view points. With the fingertip
  // (the default) your hand's cursor is the only cursor: no hand in view, no cursor.
  else if (S.vr && S.aim === 'look') {
    ptr.x = EW / 2; ptr.y = EH / 2;
    // Look mode: pinch and move your hand to drag or scroll from the spot you look at.
    if (handOn && hand.pinch) {
      const dx = (hand.x - hand.px0) * GAIN, dy = (hand.y - hand.py0) * GAIN;
      if (!hand.moved && Math.hypot(dx, dy) > DEAD) hand.moved = true;
      if (hand.moved) { ptr.x = clamp(ptr.x + dx, 0, EW - 1); ptr.y = clamp(ptr.y + dy, 0, EH - 1); }
    }
    ptr.src = handOn ? 'look' : 'gaze';
  } else ptr.src = null;

  palmRing(now, handOn);

  if (ptr.src === 'ray' && now >= lockUntil) remember(now);
  if (!ptr.src) setHover(null, null);
  else if (evq[0] === 'down' && ptr.src === 'ray' && !drag && !two) { /* a pinch: looked up below, where you pointed just before it */ }
  else if (!drag && (Math.abs(ptr.x - hit.x) > 1.5 || Math.abs(ptr.y - hit.y) > 1.5 || now - hit.t > 120)) {
    // Asking the page what's under the dot is not free: only when it moved, or a few times a second.
    hit.x = ptr.x; hit.y = ptr.y; hit.t = now;
    const {el, win} = hitTest(); setHover(el, win);
  }

  while (evq.length) {
    const e = evq.shift();
    if (two) continue;
    if (ptr.src !== 'ray' && ptr.src !== 'look') continue;
    if (e === 'down' && ptr.src === 'ray' && !drag) {
      const b = before(now, 120);
      if (b) { ptr.x = b.x; ptr.y = b.y; lockAt = {x: b.x, y: b.y}; lockUntil = now + 220; const {el, win} = hitTest(); setHover(el, win); }
    }
    if (e === 'down') press();
    else { release(false); hand.moved = false; }
  }
  if (stroke) growStroke();
  if (pressEl && hand.pinch && ptr.src === 'ray') { pressLast.x = ptr.x; pressLast.y = ptr.y; }

  twoHands(now, handOn);
  if (pendGrab && !two) {
    const g = pendGrab;
    // closing the fingers shifts the pinch point a little: measure movement from where it settles
    if (now < g.settle) { g.x = ptr.x; g.y = ptr.y; g.t0 = now; }
    const dx = ptr.x - g.x, dy = ptr.y - g.y, m = Math.hypot(dx, dy), age = now - g.t;
    let go = false;
    if (g.scroll) {
      if (m < 10 && now - (g.t0 || g.t) > 300) go = true;                          // held still on the page
      else if (Math.abs(dx) > 24 && Math.abs(dx) > 2 * Math.abs(dy)) go = true;    // moved sideways
      else if (Math.abs(dy) > 14) pendGrab = null;                                 // it's a scroll
    } else go = !drag && (m > 18 || age > 250);
    if (go) {
      if (g.scroll) drag = null;   // stop scrolling, move the window instead
      if (wm.wins.has(g.w.id)) { g.w.prev = null; drag = wm.beginDrag(g.w, ptr, ray); buzz(8); if (S.sounds) sound.play('grab'); }
      pendGrab = null; lastTap.w = null;
    }
  }

  // Pinch on a button inside a scroll list, then move: turn it into a scroll.
  if (pressEl && !drag && pressAt && Math.abs(ptr.y - pressAt.y) > 28) {
    const box = pressEl.closest('[data-scroll]');
    if (box) { pressEl.classList.remove('press'); drag = beginScroll(box, pressAt.y); pressEl = box; }
  }
  drag?.move(ptr);

  // Dwell: with no hand in view, hold the dot on a button to click it. Only once you've stopped using your
  // hand for a few seconds: a hand that just left the view must not leave the dot clicking things.
  checkArm();
  const dwellOn = !drag && ptr.src === 'gaze' && S.dwellGaze && arm.on && (!S.hands || !hand.t || now - hand.t > 5000);
  let p = 0;
  if (dwellOn && hoverEl?.dataset.act) {
    if (dwellEl !== hoverEl) { dwellEl = hoverEl; dwellT = now; }
    p = (now - dwellT) / DWELL;
    if (p >= 1) { activate(hoverEl, false); dwellT = now + 700; p = 0; }
  } else if (dwellOn) dwellEl = null;
  // Point and hold: index finger out, held STILL on a button, clicks it. About a second (keys a bit quicker), and
  // the time starts again if the finger moves, so sweeping across buttons never clicks one by accident.
  if (afterClick.on && Math.hypot(ptr.x - afterClick.x, ptr.y - afterClick.y) > 25) afterClick.on = false;
  if (!dwellOn && !drag && !afterClick.on && ptr.src === 'ray' && hand.ray.pointing && !hand.pinch && hoverEl?.dataset.act && !hoverEl.classList.contains('big')) {
    if (dwellEl !== hoverEl || Math.hypot(ptr.x - dwellAt.x, ptr.y - dwellAt.y) > 20) { dwellEl = hoverEl; dwellT = now; dwellAt.x = ptr.x; dwellAt.y = ptr.y; }
    if (hoverEl !== dwellDone) {
      const need = hoverEl.classList.contains('key') ? 450 : 650;
      p = (now - dwellT) / need;
      if (p >= 1) {
        const again = 'rep' in hoverEl.dataset;   // − / + of a value: goes on while you hold still
        activate(hoverEl, false); buzz(8); p = 0;
        if (again) { afterClick.on = false; dwellT = now - need + 300; } else dwellDone = hoverEl;
      }
    }
  } else if (!dwellOn) { dwellEl = null; if (hoverEl !== dwellDone) dwellDone = null; }
  // Cinema mode: put a hand up and the room is there again, until a moment after it's gone.
  if (handOn) upAt = now;
  const up = !!upAt && now - upAt < 1500;
  if (up !== handUp) { handUp = up; document.body.classList.toggle('handup', up); }
  // The fingertip cursor: a ring on your index tip (on your thumb tip while pinching) that fills while you point
  // and hold, cyan over something you can press.
  const fing = ptr.src === 'ray' && handOn;
  const showCur = fing || ptr.src === 'touch' && S.vr || ptr.src === 'look' && hand.moved && hand.pinch;
  const cls = `${showCur ? 'on' : ''} ${fing ? 'fing' : ''} ${fing && hud.hot ? 'hot' : ''} ${hand.pinch && handOn ? 'pinch' : ''}`;
  const rcls = `${ptr.src === 'gaze' || ptr.src === 'look' ? 'on' : ''} ${ptr.src === 'look' ? 'hand' : ''} ${ptr.src === 'look' && hand.pinch ? 'pinch' : ''}`;
  if (cls + rcls !== lastCls) {
    lastCls = cls + rcls;
    for (const c of cursors) c.className = 'cursor ' + cls;
    for (const r of reticles) r.className = 'reticle ' + rcls;
  }
  // The right eye's cursor (and the gaze ring) sits at the depth of what it's on (a window, the controls, or the
  // room far away), so your eyes see it on the window, not floating in front of it or behind it.
  // (Or, a setting: at your finger, which is part of the camera picture, so without any shift.)
  const cdis = UI_DIS - (fing && S.curAt === 'hand' ? 0 : hotWin?.__win ? (hotWin.__win.obj.userData.dis || 0) : hoverEl && uiEl.contains(hoverEl) ? UI_DIS : 0);
  if (showCur) {
    cursors[0].style.transform = `translate3d(${ptr.x}px,${ptr.y}px,0)`;
    cursors[1].style.transform = `translate3d(${ptr.x + cdis}px,${ptr.y}px,0)`;
  }
  const rt = cdis ? `${cdis}px 0` : '';
  if (reticles[1].style.translate !== rt) reticles[1].style.translate = rt;
  const pp = clamp(p, 0, 1);
  if (pp !== lastP) {
    lastP = pp;
    for (const c of [...cursors, ...reticles]) c.style.setProperty('--p', pp);
  }
  hud.dwell = ptr.src === 'ray' ? pp : 0;
}

/* Two hands: pinch with both and pull them apart or together to resize the window under the cursor,
   like on Vision Pro and Quest. */
let two = null;
const lastApp = {w: null, t: 0};
const pinchPt = () => ({x: (hand.tx + hand.ix) / 2, y: (hand.ty + hand.iy) / 2});
function twoHands(now, handOn) {
  const both = handOn && hand.pinch && hand2.vis && hand2.pinch && now - hand2.t < 500;
  if (both && !two) {
    // Which window: the one under the cursor, or the app window it was on a moment ago, or the focused one.
    const app = x => x && x.kind !== 'ui' && wm.wins.has(x.id) ? x : null;
    const w = app((pressEl || hoverEl || hotWin)?.closest?.('.win')?.__win)
      || (now - lastApp.t < 2500 ? app(lastApp.w) : null) || app(wm.active);
    if (!w) return;
    if (drag) { drag.end?.(); drag = null; }       // the first pinch may have grabbed something: let go of it
    pressEl?.classList.remove('press'); pressEl = null; pressAt = null;
    const p = pinchPt();
    two = {w, d0: Math.max(40, Math.hypot(p.x - hand2.x, p.y - hand2.y)), s0: w.s, pct: 0};
    w.el.classList.add('resizing');
    buzz(10);
  } else if (two && !both) {
    two.w.el.classList.remove('resizing');
    wm.savePref(two.w);
    two = null;
    hand.moved = false;
  } else if (two) {
    const p = pinchPt(), d = Math.hypot(p.x - hand2.x, p.y - hand2.y);
    const sc = wm.scaleTo(two.w, two.s0 * d / two.d0);
    const pct = Math.round(sc * 100 / 5) * 5;
    if (pct !== two.pct) { two.pct = pct; toast(`Size ${pct}%`, 900); }
  }
}

/* Real touches. VR box: a tap anywhere = click where you point (works with the headset's button).
   Hand-held: you touch windows directly. A mouse acts like a direct pointer on desktop. */
function localPt(e) { return {x: e.clientX - eyeX, y: e.clientY - eyeY}; }
addEventListener('pointerdown', e => {
  if (!document.body.classList.contains('running') || e.button === 2) return;
  e.preventDefault();
  sound.wake();
  if (rec.on) { rec.stop(); return; }   // a tap ends a recording
  if (camLost && performance.now() - camTry > 3000) { retryCam(); return; }   // this tap only brings the camera back
  const direct = !S.vr || e.pointerType === 'mouse';
  if (direct) { touchPtr = {...localPt(e), down: true, t: performance.now()}; ptr.x = touchPtr.x; ptr.y = touchPtr.y; ptr.src = 'touch'; const {el, win} = hitTest(); setHover(el, win); }
  if (calib && !hoverEl) { calDone(); return; }   // no hand to press Done with: a tap
  // The headset's button, twice within 0.35 s and not on a button: everything back in front of you
  if (!direct && mode !== 'draw' && !hoverEl?.dataset.act) {
    const n = performance.now(), twice = n - back.tap < 350;
    back.tap = twice ? 0 : n;
    if (twice) { recenter(); return; }
  }
  press();
}, {capture: true, passive: false});
addEventListener('pointermove', e => {
  if (!document.body.classList.contains('running')) return;
  if (!S.vr || e.pointerType === 'mouse') { if (touchPtr?.down || e.pointerType === 'mouse') touchPtr = {...localPt(e), down: !!touchPtr?.down, t: performance.now()}; }
}, {capture: true});
addEventListener('pointerup', e => {
  if (!document.body.classList.contains('running') || e.button === 2) return;
  if (touchPtr) { touchPtr.down = false; touchPtr.t = performance.now(); }
  release(true);
}, {capture: true});
addEventListener('pointercancel', () => { if (touchPtr) touchPtr.down = false; if (drag) { drag.end?.(); drag = null; } });
addEventListener('keydown', e => {
  if (!document.body.classList.contains('running') || wm.get('kbd')) return;
  if (e.key === 'a' || e.key === 'Escape') toggleMenu();
});

/* ---------- core actions ---------- */
acts.exit = () => {
  document.body.classList.remove('running');
  $('#start').hidden = false; $('#fs').hidden = true; wasFull = false;
  if (history.state?.vb) history.back();
  startUI();
  document.exitFullscreen?.().catch(() => {});
  // Nothing keeps running behind the start screen: camera, hand tracking, screen kept awake. start() turns them on again.
  stopCam();
  hands.setOn(false); hand.vis = false; hand.P = null; hand2.vis = false; hand2.P = null;
  wakeLock?.release().catch(() => {}); wakeLock = null;
  tele.setOn(false);
  rec.stop();
  calShow(false);
};
/* ---------- measurements (js/telemetry.js) ---------- */
const statsEl = $('#stats');
const tele = new Telemetry(() => ({hands: {fps: hands.fps, ms: hands.ms, lat: hands.lat || 0, on: hands.on}, readings: head.n, cam: cam.age, off: gov.active.map(s => s.name)}),
  r => { statsEl.textContent = rowText(r); });
function applyStats() {
  tele.setOn(S.stats && running());
  statsEl.hidden = !S.stats;
  if (S.stats) statsEl.textContent = 'Measuring… (every 10 s)';
}
function saveFile(name, text) {
  const a = document.createElement('a'), u = URL.createObjectURL(new Blob([text], {type: 'application/json'}));
  a.href = u; a.download = name;
  document.body.append(a); a.click(); a.remove();
  setTimeout(() => URL.revokeObjectURL(u), 60000);
}
function saveStats() {
  if (!tele.log?.rows.length) { toast('Nothing measured yet. Turn on Measurements and wait 10 seconds'); return; }
  const {vr, world, res, glass, twinWeb, hands, twoHands, depth} = S;
  saveFile(`visionbox-${new Date(tele.log.started).toISOString().slice(0, 16).replace(/[T:]/g, '-')}.json`, tele.json({vr, world, res, glass, twinWeb, hands, twoHands, depth}));
  toast('Measurements saved to your downloads', 2500);
}
acts['stats.save'] = () => saveStats();
/* ---------- lining up with the lenses ---------- */
let calib = false;   // or the step shown: 'lens' | 'angle' | 'world'
const lensText = () => !S.lensY ? '0' : (S.lensY > 0 ? '↑ ' : '↓ ') + (Math.abs(S.lensY) * 100).toFixed(1) + '%';
ctx.lensText = lensText; ctx.pickViewer = pickViewer;
function calShow(on) {
  calib = on;
  document.body.classList.toggle('calib', !!on); document.body.classList.toggle('cal-lens', on === 'lens');
  $('#calib').hidden = !on;
  for (const g of $('#calib').querySelectorAll('[data-step]')) g.hidden = g.dataset.step !== on;
  $('#calNext').textContent = on === 'angle' ? 'Next' : 'Done';
  $('#calFov').textContent = S.fov + '°'; $('#calWorld').textContent = Math.round(S.world * 100) + '%';
  $('#calIpd').textContent = (S.ipd * 100).toFixed(1) + '%'; $('#calY').textContent = lensText();
}
function calReady() {
  if (!S.vr) { toast('This is for the VR box: switch Mode to VR box first'); return false; }
  wm.close(wm.get('settings')); hideRing(); toggleMenu(false); if (mode === 'draw') setMode('ui');
  return true;
}
/* Turning your head: does everything stay where it is in the room? Two separate things can be wrong.
   1. The camera's angle: windows are placed by it, so if it's off they slide over the camera picture. Two markers stay
      at one place in the room, 30° apart: turn, stop, and see if they're still on the same things. (Stop first: while
      you turn, the camera picture is a little late, whatever the angle.)
   2. The world size: how big the whole picture is for your lenses. Off, the room itself seems to slide as you turn. */
const marks = [...document.querySelectorAll('.mark')], markDir = [new THREE.Vector3(), new THREE.Vector3()], mv = new THREE.Vector3();
function placeMarks() {
  markDir.forEach((v, i) => { const y = wm.yaw + (i ? -1 : 1) * Math.PI / 12; v.set(-Math.sin(y) * Math.cos(wm.pitch), Math.sin(wm.pitch), -Math.cos(y) * Math.cos(wm.pitch)); });
}
let marksOn = false;
function drawMarks() {
  const on = calib === 'angle';
  if (!on && !marksOn) return;
  marksOn = on;
  marks.forEach((m, i) => {
    mv.copy(markDir[i % 2]).applyQuaternion(cq.copy(camera.quaternion).invert());
    const see = on && mv.z < -0.1;
    m.classList.toggle('on', see);
    // the same place in both eyes, like the camera picture (far away)
    if (see) m.style.transform = `translate(${(EW / 2 + focal() * mv.x / -mv.z + (i > 1 ? UI_DIS : 0)).toFixed(1)}px,${(EH / 2 - focal() * mv.y / -mv.z).toFixed(1)}px)`;
  });
}
const cq = new THREE.Quaternion();
acts['cal.turn'] = () => {
  if (!calReady()) return;
  placeMarks(); calShow('angle');
  toast('Turn your head and stop: are the rings still on the same things? Moved too far: +. Not far enough: −', 12000, 1);
};
acts['cal.here'] = () => placeMarks();
acts['cal.fov'] = el => { S.fov = clamp(S.fov + +el.dataset.d, 40, 100); saveS(); updateFov(); calShow('angle'); };
acts['cal.world'] = el => { S.world = clamp(Math.round((S.world + el.dataset.d * 0.02) * 100) / 100, 0.35, 1); saveS(); updateFov(); calShow('world'); };
acts['cal.open'] = () => {
  if (!calReady()) return;
  calShow('lens');
  toast('Move the cross until it\'s one cross, in the middle of the lenses, easy to look at', 6000, 1);
};
acts['cal.ipd'] = el => { S.ipd = clamp(Math.round((S.ipd + el.dataset.d * 0.005) * 1000) / 1000, 0.36, 0.6); saveS(); layout(); calShow('lens'); };
acts['cal.y'] = el => { S.lensY = clamp(Math.round((S.lensY + el.dataset.d * 0.005) * 1000) / 1000, -0.15, 0.15); saveS(); layout(); calShow('lens'); };
function calDone() {
  if (calib === 'angle') {
    calShow('world');
    toast('Now turn your head slowly: the room should stand still. It slides against your turn: −. It comes along with you: +', 12000, 1);
    return;
  }
  calShow(false); 
  toast(`Saved for headset ${S.viewer + 1}`, 2000, 1);
}
acts['cal.done'] = calDone;
ctx.handStatus = () => !S.hands ? 'Off' : handsError || hands.error ? 'Error: ' + (handsError || hands.error) : hands.status === 'restarting' ? 'Restarting…'
  : !hands.ready ? (handsLoading ? 'Loading…' : 'Not loaded')
  : `${hand.vis ? 'Hand seen' : 'No hand'} · ${Math.round(hands.fps)} fps · ${hands.delegate}${hands.mode === 'worker' ? ', background' : ''}`;

function apply(k) {
  if (k === 'vr' || k === 'ipd' || k === 'lensY' || k === 'glass' || k === 'aim' || k === 'depth') layout();
  if (k === 'twinWeb') webCopies();
  if (k === 'fov' || k === 'world') updateFov();
  if (k === 'hands') enableHands();
  if (k === 'stats') applyStats();
  if (k === 'twoHands') hands.setNumHands(S.twoHands ? 2 : 1);
  if (k === 'res') startCam();
}

/* ---------- loop ---------- */
// When the phone can't keep up: what is given up, in this order (js/governor.js). For now only: the settings stay as they are.
const gov = new Governor([
  {name: 'glass', can: () => S.glass, on: applyGlass, off: applyGlass},
  {name: 'hand picture', can: () => hands.on, on: () => { hands.inW = 384; }, off: () => { hands.inW = 0; }},
  {name: 'web copies', can: () => S.vr && S.twinWeb !== false && twins.hasWeb, on: webCopies, off: webCopies},
  {name: 'hand rate', can: () => hands.on, on: () => { hands.every = 2; }, off: () => { hands.every = 1; }},
  {name: 'advice', can: () => true, on: () => toast('This phone is struggling. Close a window or let it cool down. Look + pinch (Settings) needs less from the hand tracking', 6000), off() {}},
], (names, why, p95) => { tele.note({step: why, p95: Math.round(p95 * 10) / 10, off: names}); });
function applyGlass() { document.body.classList.toggle('glass', S.glass && !gov.has('glass')); }
function webCopies() { twins.noWeb = S.twinWeb === false || gov.has('web copies'); twins.syncAll([...wm.wins.values()]); }
const govOn = !params.has('test') || params.has('gov');   // (a test's browser draws in software: always "slow")

/* Windows are drawn as flat layers (js/flat.js): no 3D scene for the phone to sort and re-draw. */
function cssRender() { renderer.render(scene, camera); }

let last = performance.now(), started = false;
let drawFps = 60;   // how often the screen is drawn
function frame(now) {
  requestAnimationFrame(frame);
  const gap = now - last, dt = Math.min(0.05, gap / 1000); last = now;
  if (dt > 0) drawFps = drawFps * 0.95 + Math.min(120, 1 / Math.max(dt, 1 / 240)) * 0.05;
  if (document.visibilityState === 'visible') { if (govOn && running()) gov.frame(gap); tele.frame(now); }
  head.update(dt);
  // Turning your head: the view is the sensor's, moved on to when this frame will be seen (one screen refresh from
  // now), with no smoothing (smoothing here is lag you feel).
  // Holding still: the sensor's tiny jitter (under ~0.1°) is ignored, so a still phone gives a perfectly still
  // picture (every camera change moves every window on screen), and anything bigger is eased onto at the same
  // speed whatever the screen's refresh rate.
  // Or (a setting) where the head was when the camera took the picture now on screen: windows then sit still against the
  // room in it, but move as late, and as seldom (30 times a second), as the picture does.
  const locked = S.camLock && cam.t && now - cam.t < 300 && !eye.classList.contains('nocam');
  const view = locked ? head.at(cam.t) : head.predict(now + 1000 / Math.max(30, drawFps));
  const ang = camera.quaternion.angleTo(view);
  if (head.moving || (locked && now - head.movedAt < 400)) camera.quaternion.copy(view);
  else if (ang > 0.0018) camera.quaternion.slerp(view, 1 - Math.exp(-dt * 20));
  camera.updateMatrixWorld();
  wm.head();
  wm.dock(S.vr && running() && !calib && mode !== 'draw' && menuEl.hidden && $('#shot').hidden && !ring.on && !wm.get('kbd'), DOCK);
  // First everything that reads the page (what's under the cursor, window sizes), then what changes it. The other way
  // round, each read makes the browser redo styles and layout in the middle of the frame.
  if (S.vr) twins.measure(wm.wins.values(), now);
  updatePointer(now, dt);
  wm.update(dt);
  cssRender();
  twins.render(camera, [...wm.wins.values(), ...wm.dying], []);   // (the on-screen controls are drawn above the copies now)
  drawHud(now);
  drawMarks();
}
setInterval(() => twins.syncAll([...wm.wins.values()]), 1000);   // changes are synced right away anyway

/* ---------- start ---------- */
let wakeLock = null;
async function keepAwake() {
  if (wakeLock && !wakeLock.released) return;
  try {
    const l = await navigator.wakeLock?.request('screen');
    if (!running() || (wakeLock && !wakeLock.released)) l?.release().catch(() => {}); else wakeLock = l || null;
  } catch {}
}
document.addEventListener('visibilitychange', () => {
  tele.reset(); gov.reset();
  if (document.visibilityState === 'visible' && running()) { keepAwake(); checkCam(); }
});

/* Full screen can end without you asking for it (Android: a swipe from the edge, a notification). The browser only lets a
   tap bring it back, so there's a button for it. */
let wasFull = false;
const goFull = () => document.documentElement.requestFullscreen?.({navigationUI: 'hide'}).catch(() => {});
document.addEventListener('fullscreenchange', () => {
  const on = !!document.fullscreenElement;
  $('#fs').hidden = on || !wasFull || !running();
  wasFull ||= on;
});
$('#fs').onclick = () => { goFull(); if (S.vr) screen.orientation?.lock?.('landscape').catch(() => {}); };
/* Android's Back: opens the menu instead of leaving the app. With the menu open, Back goes to the start screen; from
   there it leaves as usual. (Start adds a page to the browser's history; Back uses it up.) */
const holdBack = () => { if (!history.state?.vb) history.pushState({vb: 1}, ''); };
addEventListener('popstate', () => {
  if (!running()) return;
  if (!menuEl.hidden) return acts.exit();
  toggleMenu(true);
  holdBack();
});

async function start(userTap, tour, motionPerm, cal) {
  $('#start').hidden = true;
  document.body.classList.add('running');
  if (userTap) {
    sound.wake();
    holdBack();   // (in the tap itself: browsers skip history pages added without one)
    await goFull();
    if (S.vr) { try { await screen.orientation?.lock?.('landscape'); } catch {} }
  }
  keepAwake();
  layout();
  applyStats();
  if (started) {   // back after Exit
    await startCam();
    enableHands();
    if (tour && running()) apps.openTour();
    if (cal && running()) acts['cal.open']();
    return;
  }
  started = true;
  if (perm.cam === 'no') { eye.classList.add('nocam'); toast('Camera blocked. Allow camera access to see the room'); }   // (asking again now would put a question on the screen)
  else await startCam();
  layout();
  requestAnimationFrame(frame);
  const src = await head.start(motionPerm);
  camera.quaternion.copy(head.q); camera.updateMatrixWorld(); wm.head();
  if (head.denied) toast('Motion access was refused, so the view can\'t follow your head. Reload the page and tap Allow', 6000, 1);
  else if (src === 'desktop') toast('No motion sensor: use the arrow keys or right-drag to look around', 4000, 1);
  const back = apps.openDefaults();
  const shared = apps.openShared(params);
  welcome = shared ? '' : back ? 'Welcome back. Layout restored. Open your palm for your apps, tap 🔊 for sound'
    : 'Pinch a video to play it. Open your palm and hold it still for your apps';
  if (params.get('open')) apps.openApp(params.get('open'));
  enableHands();
  if (!S.hands && welcome) { toast(welcome, 4500); welcome = ''; }
  if (tour) apps.openTour();
  if (cal && running()) acts['cal.open']();
}

/* start screen */
/* First allow, then start: every question the browser asks comes from the Allow button, while you can still see the
   screen, and none after Start, when the phone is on its way into the box. (The weather asks for your location when you
   open it.) A phone that has already said yes, and has nothing more to ask, goes straight to Start. */
const perm = {cam: '', mot: '', motAns: null};   // '' not asked yet, 'ok', 'no'
const asksMotion = typeof DeviceOrientationEvent !== 'undefined' && typeof DeviceOrientationEvent.requestPermission === 'function';
function permUI() {
  const ready = started || !!(perm.cam && perm.mot), tried = !started && !!(perm.cam || perm.mot);
  $('#allow').hidden = ready && !(perm.cam === 'no' && !started); $('#allow').textContent = tried ? 'Try again' : 'Allow camera and motion'; $('#perm').hidden = !tried;
  for (const b of ['#go', '#tourBtn', '#calBtn']) $(b).hidden = !ready;
  const row = (li, v, name, no) => { li.className = v; $('i', li).textContent = v === 'ok' ? '✓' : v ? '✕' : '…'; $('span', li).textContent = v === 'no' ? no : v ? name + ' allowed' : name; };
  row($('#pCam'), perm.cam, 'Camera', 'Camera blocked: you won\'t see the room or use your hands. Tap Try again, or allow it in the browser\'s site settings');
  row($('#pMot'), perm.mot, 'Motion', 'Motion blocked: the view can\'t follow your head. Reload the page and tap Allow');
}
async function allow() {
  const m = perm.mot === 'ok' ? perm.motAns : askMotion();   // (first thing in the tap: see askMotion)
  Promise.resolve(m).then(a => { perm.motAns = a; perm.mot = a === 'denied' ? 'no' : 'ok'; permUI(); });
  try {
    const s = await navigator.mediaDevices.getUserMedia({audio: false, video: {facingMode: {ideal: 'environment'}, width: {ideal: S.res === 1080 ? 1920 : 1280}, height: {ideal: S.res === 1080 ? 1080 : 720}, frameRate: {ideal: 30, max: 30}}});
    // Kept on until Start, so it needn't ask again; not for a camera picked in the settings, and not while the page is away.
    if (S.camId || started || document.hidden) s.getTracks().forEach(t => t.stop()); else held = s;
    perm.cam = 'ok';
  } catch { perm.cam = 'no'; }
  permUI();
}
addEventListener('visibilitychange', () => { if (document.hidden) { held?.getTracks().forEach(t => t.stop()); held = null; } });
navigator.permissions?.query({name: 'camera'}).then(p => { if (p.state === 'granted' && (!asksMotion || 'RelativeOrientationSensor' in window))   // (Chrome's own sensors never ask)
    { perm.cam = perm.mot = 'ok'; permUI(); } }).catch(() => {});
const mVr = $('#mVr'), mHand = $('#mHand'), ipd = $('#ipd'), aRay = $('#aRay'), aLook = $('#aLook');
function startUI() {
  permUI();
  mVr.classList.toggle('sel', S.vr); mHand.classList.toggle('sel', !S.vr);
  aRay.classList.toggle('sel', S.aim === 'ray'); aLook.classList.toggle('sel', S.aim === 'look');
  mVr.disabled = !canVR; if (!canVR) $('small', mVr).textContent = 'Needs Chrome or Safari';
  $('#saveStats').hidden = !tele.log?.rows.length;
  $('#saveRec').hidden = !rec.rec;
  $('#vrOnly').hidden = !S.vr; ipd.value = S.ipd;
  $('#ipdVal').textContent = (S.ipd * 100).toFixed(1) + '%';
  $('#lensY').value = S.lensY; $('#lensYVal').textContent = lensText();
  for (const b of $('#viewers').children) b.classList.toggle('sel', +b.dataset.v === S.viewer);
  const n = ctx.mediaCount(), m = ctx.trackCount();
  $('#mediaCount').textContent = n || m ? `${n} photos and videos, ${m} songs ready` : '';
}
mVr.onclick = () => { S.vr = true; saveS(); startUI(); };
mHand.onclick = () => { S.vr = false; saveS(); startUI(); };
aRay.onclick = () => { S.aim = 'ray'; saveS(); startUI(); };
aLook.onclick = () => { S.aim = 'look'; saveS(); startUI(); };
$('#viewers').onclick = e => { const v = e.target.closest('[data-v]')?.dataset.v; if (v) { pickViewer(+v); startUI(); } };
$('#lensY').oninput = e => { S.lensY = +e.target.value; saveS(); startUI(); };
$('#calBtn').onclick = () => start(true, false, perm.motAns, true);
ipd.oninput = () => { S.ipd = +ipd.value; saveS(); startUI(); };
$('#saveStats').onclick = saveStats;
$('#saveRec').onclick = saveRec;
$('#addMedia').onclick = () => $('#pickMedia').click();
$('#addMusic').onclick = () => $('#pickAudio').click();
$('#pickMedia').onchange = e => { ctx.addMedia(e.target.files); e.target.value = ''; startUI(); };
$('#pickAudio').onchange = e => { ctx.addAudio(e.target.files); e.target.value = ''; startUI(); };
/* iPhone: Safari shows its motion-sensor prompt only when asked inside the tap itself, before anything is awaited
   (going full screen, the camera prompt…). So it's asked first thing in the tap, and the answer is passed on. */
const askMotion = () => asksMotion
  ? DeviceOrientationEvent.requestPermission().catch(() => 'denied') : null;
$('#allow').onclick = allow;
$('#go').onclick = () => start(true, false, perm.motAns);
$('#tourBtn').onclick = () => start(true, true, perm.motAns);
if (params.get('url') || params.get('text')) { const n = $('#shareNote'); n.hidden = false; n.textContent = 'Your shared link opens when you tap Start'; }
let installEvt = null;
addEventListener('beforeinstallprompt', e => { e.preventDefault(); installEvt = e; $('#install').hidden = false; });
$('#install').onclick = async () => { if (!installEvt) return; installEvt.prompt(); await installEvt.userChoice; installEvt = null; $('#install').hidden = true; };
startUI();

if ('serviceWorker' in navigator && location.protocol === 'https:') navigator.serviceWorker.register('sw.js').catch(() => {});
if (params.has('test')) {
  window.__vb = {gov, tele, rec, acts, get cam() { return {stream: camStream, lost: camLost, t: cam.t}; }, get wake() { return wakeLock; },get pg() { return pendGrab; }, get drag() { return drag; }, get mode() { return mode; }, ring, strokes, hud, wm, apps, ctx, S, hands, hand, hand2, onHand, onHands, ptr, head, camera,
    toNorm: (x, y) => ({x: (x - vOX) / (VW * vScale), y: (y - vOY) / (VH * vScale)}), eye: () => ({eyeX, eyeY, EW, EH}), setMirror: v => { mirror = v; document.body.classList.toggle('mirror', v); updateFov(); }, toLm: (x, y) => ({x: (x - vOX) / (VW * vScale), y: (y - vOY) / (VH * vScale)}), focal};
  start(false, params.has('tour'));
}
