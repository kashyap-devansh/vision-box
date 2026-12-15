import * as THREE from 'three';
import {CSS3DRenderer} from 'three/addons/renderers/CSS3DRenderer.js';
import {$, toast, store, clamp, OneEuro} from './util.js';
import {Head} from './head.js';
import {Hands} from './hands.js';
import {WM} from './wm.js';
import {initApps} from './apps.js';
import {Twins} from './twins.js';

/* aim:      'ray'  = a line comes out of your hand and a dot shows where it points. Pinch to click.
             'look' = the dot in the middle of your view points (turn your head). Pinch anywhere to click.
   world:    how big the room looks in a VR box. 1 = cropped to fill each eye (looks about 2× too big
             through the lenses). Lower shows more of the camera picture, so things look their real size.
   handLook: how your real hand shows over windows: 'ghost' (see-through), 'solid', 'off'.
   theme:    'vision' (glass) or 'hypr' (dark tiles with a gradient border). */
const DEF = {vr: true, ipd: 0.46, fov: 66, world: 0.6, hands: true, aim: 'ray', handLook: 'ghost', dwellGaze: true,
  glass: false, theme: 'vision', res: 720, camId: '', cal: null};
// v4: frosted glass off and a 720p camera by default (both cost a lot on phones). Keep everything else.
const S = Object.assign({}, DEF, store.get('settings4') || Object.assign(store.get('settings3', {}), {glass: false, res: 720}));
const saveS = () => store.set('settings4', S);
const params = new URLSearchParams(location.search);
if (params.has('nohands')) S.hands = false; // for testing only, not saved

const stage = $('#stage'), eye = $('#eye'), video = $('#cam'), space = $('#space');
const handc = $('#handc'), hctx = handc.getContext('2d');
const cursors = [...document.querySelectorAll('.cursor')], reticles = [...document.querySelectorAll('.reticle')];
const rays = [...document.querySelectorAll('.rays')].map(svg => ({svg, line: svg.querySelector('.ray'), sh: svg.querySelector('.rayS'), grad: svg.querySelector('linearGradient'),
  t: svg.querySelector('.tipT'), i: svg.querySelector('.tipI'), end: svg.querySelector('.end'), prog: svg.querySelector('.prog')}));
const hudL = $('#hudL'), hudR = $('#hudR'), twinsEl = $('#twins');

/* ---------- 3D scene of HTML windows ---------- */
const scene = new THREE.Scene();
const camera = new THREE.PerspectiveCamera(40, 1, 0.05, 50);
scene.add(camera);
const renderer = new CSS3DRenderer();
space.appendChild(renderer.domElement);
const head = new Head();
const wm = new WM(scene, camera);

const twins = new Twins(twinsEl);
const closeWin = wm.close.bind(wm);
wm.close = w => { if (w) twins.remove(w); closeWin(w); };

const ctx = {wm, S, saveS, apply, twins};
const apps = initApps(ctx);
const acts = Object.assign({}, apps.acts);

/* ---------- layout: one real eye, mirrored twice into the other ---------- */
const MASK = 3;   // the hand layer is drawn at 1/3 size: cheaper, and the upscale softens its edge
let EW = 1, EH = 1, eyeX = 0, EYE_T = 0;
function layout() {
  const W = innerWidth, H = innerHeight;
  document.body.classList.toggle('vr', S.vr);
  document.body.classList.toggle('handheld', !S.vr);
  document.body.classList.toggle('glass', S.glass);
  document.body.classList.toggle('t-hypr', S.theme === 'hypr');
  wm.setDistK(S.vr ? 1 : 1.5);
  apps.placeChrome(S.vr);
  if (S.vr) {
    // Each eye is centred under its lens: T = distance between the two eye centres.
    const T = Math.round(S.ipd * W);
    const w = Math.min(T, W - T);
    const left = Math.round(W / 2 - T / 2 - w / 2);
    const er = left + w;
    // Two reflections = a copy shifted by T. The first mirror image lands off-screen.
    let o = Math.max(W - er + 40, 0);
    if ((o + T) % 2) o++;
    const L2 = er + (o + T) / 2;
    stage.style.cssText = `width:${L2}px;-webkit-box-reflect:right 0px`;
    eye.style.cssText = `left:${left}px;width:${w}px;height:${H}px;-webkit-box-reflect:right ${o}px`;
    EW = w; eyeX = left; EYE_T = T;
  } else {
    stage.style.cssText = `width:${W}px`;
    eye.style.cssText = `left:0;width:${W}px;height:${H}px`;
    EW = W; eyeX = 0; EYE_T = 0;
  }
  EH = H;
  renderer.setSize(EW, EH);
  camera.aspect = EW / EH;
  hudL.style.cssText = `left:${eyeX}px;width:${EW}px`;
  hudR.style.cssText = `left:${eyeX + EYE_T}px;width:${EW}px`;
  for (const r of rays) r.svg.setAttribute('viewBox', `0 0 ${EW} ${EH}`);
  twinsEl.style.cssText = `left:${eyeX + EYE_T}px;width:${EW}px;height:${EH}px`;
  twins.setSize(EW, EH);
  twins.setOn(S.vr);
  handc.width = Math.max(1, Math.round(W / MASK)); handc.height = Math.max(1, Math.round(H / MASK));
  maskDirty = true; clearMask();
  updateFov();
  hand.ray.dc = null;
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
  hand.ray.dc = null;
}
addEventListener('resize', () => setTimeout(layout, 50));

/* ---------- camera ---------- */
let camStream = null, mirror = false;
async function startCam() {
  camStream?.getTracks().forEach(t => t.stop());
  const hi = S.res === 1080;
  const v = {width: {ideal: hi ? 1920 : 1280}, height: {ideal: hi ? 1080 : 720}, frameRate: {ideal: 30, max: 30}};
  try {
    try { camStream = await navigator.mediaDevices.getUserMedia({audio: false, video: S.camId ? {...v, deviceId: {exact: S.camId}} : {...v, facingMode: {ideal: 'environment'}}}); }
    catch (e) { if (!S.camId) throw e; S.camId = ''; saveS(); camStream = await navigator.mediaDevices.getUserMedia({audio: false, video: {...v, facingMode: {ideal: 'environment'}}}); }
    // Sharper, steadier picture where the phone supports it; widest zoom the lens allows.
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
    await video.play().catch(() => {});
    eye.classList.remove('nocam');
  } catch (e) {
    console.warn(e);
    eye.classList.add('nocam');
    toast('Camera blocked. Allow camera access to see the room');
  }
}
video.addEventListener('loadedmetadata', updateFov);
video.addEventListener('resize', updateFov);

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
const BONES = [[0, 1], [1, 2], [2, 3], [3, 4], [5, 6], [6, 7], [7, 8], [9, 10], [10, 11], [11, 12],
  [13, 14], [14, 15], [15, 16], [17, 18], [18, 19], [19, 20]];
const PALM = [0, 1, 2, 5, 9, 13, 17];
const hand = {vis: false, t: 0, x: 0, y: 0, pinch: false, flipN: 0, pinchEnd: 0, pinchCount: 0, fistT: 0, fistDone: false,
  px0: 0, py0: 0, moved: false, fx: new OneEuro(0.9, 0.004), fy: new OneEuro(0.9, 0.004), pd: 0, side: 1,
  tx: 0, ty: 0, ix: 0, iy: 0, seenAt: 0,
  // The ray, worked out at camera speed (15-30 times a second)…
  ray: {ok: false, on: false, ox: 0, oy: 0, ex: 0, ey: 0, ay: new OneEuro(0.8, 2), ap: new OneEuro(0.8, 2), fx: new OneEuro(0.8, 0.006), fy: new OneEuro(0.8, 0.006), dc: null, z: 0.4, rawY: 0, rawP: 0, O: null},
  // …and drawn at screen speed (60 a second), gliding toward it.
  draw: {ox: 0, oy: 0, ex: 0, ey: 0, tx: 0, ty: 0, ix: 0, iy: 0, init: false}};
let maskDirty = false;
const evq = [];
const d2 = (a, b) => Math.hypot(a.x - b.x, a.y - b.y);
const d3 = (a, b) => Math.hypot(a.x - b.x, a.y - b.y, (a.z || 0) - (b.z || 0));

function onHand(lms, world, t, handed) {
  if (!lms) {
    if (hand.vis) {
      hand.vis = false;
      if (hand.pinch) { hand.pinch = false; evq.push('up'); }
      hand.fx.reset(); hand.fy.reset(); hand.fistT = 0; hand.flipN = 0;
      hand.ray.ay.reset(); hand.ray.ap.reset(); hand.ray.fx.reset(); hand.ray.fy.reset(); hand.ray.ok = false; hand.draw.init = false;
    }
    clearMask();
    return;
  }
  if (mirror) { lms = lms.map(p => ({...p, x: 1 - p.x})); if (world) world = world.map(p => ({...p, x: -p.x})); }
  const P = lms.map(p => ({x: p.x * VW * vScale + vOX, y: p.y * VH * vScale + vOY}));
  if (!P.every(p => Number.isFinite(p.x) && Number.isFinite(p.y))) return;   // a bad frame must not poison the filters
  const palm = d2(P[0], P[9]) || 1;

  // Pinch: thumb tip to index tip. In real centimetres (world landmarks) so it works near or far, and in the
  // picture as a backup for when the hand is side-on. Two thresholds stop it flickering, and it must agree
  // for two frames before it changes.
  const r2 = d2(P[4], P[8]) / palm;
  let on, off;
  if (world) { const d = d3(world[4], world[8]); hand.pd = d; on = d < 0.03 || r2 < 0.2; off = d > 0.05 && r2 > 0.38; }
  else { hand.pd = r2; on = r2 < 0.3; off = r2 > 0.45; }

  // Fist: all four fingertips curled in toward the wrist, and not pinching.
  const W = world || lms;
  const curled = [8, 12, 16, 20].every(i => d3(W[i], W[0]) < d3(W[i - 3], W[0]) * 1.08);
  const fist = curled && !hand.pinch && performance.now() - hand.pinchEnd > 600 && (!world || d3(world[4], world[8]) > 0.03);

  const want = fist ? false : hand.pinch ? !off : on;
  if (want !== hand.pinch) {
    if (++hand.flipN >= 2) {
      hand.pinch = want; hand.flipN = 0;
      evq.push(want ? 'down' : 'up');
      if (want) hand.pinchCount++; else hand.pinchEnd = performance.now();
    }
  } else hand.flipN = 0;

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
  if (S.handLook !== 'off') drawMask(P, palm); else clearMask();
}
const hands = new Hands(video, onHand);

/* Your real hand, cut out of the camera image and drawn over the windows.
   'ghost' keeps it see-through so it never hides what you are pointing at. */
function drawMask(P, palm) {
  const c = hctx, k = 1 / MASK;
  c.setTransform(1, 0, 0, 1, 0, 0);
  c.globalCompositeOperation = 'source-over';
  c.globalAlpha = 1;
  c.clearRect(0, 0, handc.width, handc.height);
  c.save();
  c.setTransform(k, 0, 0, k, eyeX * k, 0);
  c.beginPath(); c.rect(0, 0, EW, EH); c.clip();
  c.strokeStyle = c.fillStyle = '#fff';
  c.lineCap = c.lineJoin = 'round';
  // Fingers: thicker near the palm, thinner at the tips.
  for (const [a, b] of BONES) {
    c.lineWidth = palm * (a % 4 === 1 || a === 0 ? 0.27 : a % 4 === 2 ? 0.24 : 0.21);
    c.beginPath(); c.moveTo(P[a].x, P[a].y); c.lineTo(P[b].x, P[b].y); c.stroke();
  }
  c.lineWidth = palm * 0.2;
  c.beginPath();
  PALM.forEach((i, n) => n ? c.lineTo(P[i].x, P[i].y) : c.moveTo(P[i].x, P[i].y));
  c.closePath(); c.fill(); c.stroke();
  c.globalCompositeOperation = 'source-in';
  if (mirror) { c.translate(2 * vOX + VW * vScale, 0); c.scale(-1, 1); }
  c.drawImage(video, vOX, vOY, VW * vScale, VH * vScale);
  c.restore();
  if (S.vr) { // same hand into the right eye
    const sx = Math.round(eyeX * k), sw = Math.round(EW * k), sh = handc.height;
    c.drawImage(handc, sx, 0, sw, sh, sx + Math.round(EYE_T * k), 0, sw, sh);
  }
  maskDirty = true;
}
function clearMask() {
  if (!maskDirty) return;
  hctx.setTransform(1, 0, 0, 1, 0, 0);
  hctx.clearRect(0, 0, handc.width, handc.height);
  maskDirty = false;
}
function applyHandLook() {
  handc.style.opacity = S.handLook === 'ghost' ? '0.5' : '1';
  if (S.handLook === 'off') clearMask();
}

let handsLoading = false, handsError = '';
async function enableHands() {
  hands.on = S.hands;
  if (!S.hands) { hand.vis = false; clearMask(); return; }
  if (hands.ready || handsLoading) return;
  handsLoading = true; handsError = '';
  toast('Loading hand tracking…', 10000);
  try {
    await hands.load();
    hands.start();
    toast('Hands ready', 1500);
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
let dwellEl = null, dwellT = 0, pending = null, touchPtr = null;
const DWELL = 1100, GAIN = 1.5, DEAD = 16;
let lastP = -1, lastCls = '';
const v3 = new THREE.Vector3();
const hit = {x: -1, y: -1, t: 0};

function ray(x, y) {
  v3.set(x / EW * 2 - 1, -(y / EH * 2 - 1), 0.5).unproject(camera).normalize();
  return {yaw: Math.atan2(-v3.x, -v3.z), pitch: Math.asin(clamp(v3.y, -1, 1))};
}

function hitTest() {
  const e = document.elementFromPoint(eyeX + ptr.x, ptr.y);
  return {
    el: e?.closest?.('[data-act],[data-grab],[data-seek],[data-scroll]') || null,
    win: e?.closest?.('.win') || null,
  };
}

function setHover(el, win) {
  if (el !== hoverEl) { hoverEl?.classList.remove('hover'); el?.classList.add('hover'); hoverEl = el; }
  if (win !== hotWin) {
    hotWin?.classList.remove('hot'); win?.classList.add('hot'); hotWin = win;
    if (win?.__win) wm.setActive(win.__win);   // focus follows the pointer
  }
}

function press() {
  const el = hoverEl;
  pressEl = el; pressAt = {x: ptr.x, y: ptr.y};
  if (!el) return;
  if (el.hasAttribute('data-grab')) { const w = el.closest('.win').__win; drag = wm.beginDrag(w, ptr, ray); return; }
  if (el.hasAttribute('data-seek')) { seekAt(el); drag = {move: () => seekAt(el)}; return; }
  if (el.hasAttribute('data-scroll')) { drag = beginScroll(el); return; }
  el.classList.add('press');
}

function release(trusted) {
  if (drag) {
    const kind = drag.end?.();
    if (kind === 'tile' || kind === 'float') toast(kind === 'tile' ? 'Tiled' : 'Floating: drop it on the row to tile it again', 1600);
    drag = null; pressEl = null; return;
  }
  const el = pressEl; pressEl = null;
  el?.classList.remove('press');
  if (el && el === hoverEl && el.dataset.act) return activate(el, trusted);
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
  disarm();
  const fn = acts[el.dataset.act];
  if (!fn) return;
  el.classList.add('flash');
  setTimeout(() => el.classList.remove('flash'), 220);
  buzz(8);
  if (fn.gesture && !trusted) {
    pending = {fn, el, t: performance.now()};
    toast('Tap the screen (or the headset button) to confirm');
    return;
  }
  fn(el, {trusted});
  setTimeout(() => twins.syncAll([...wm.wins.values()]), 0);
}

/* ---------- the hand ray ----------
   Built the way Ultraleap and Meta build theirs: the ray does NOT follow how your hand is turned (that is shaky, and
   an open hand with fingers up would point at the ceiling). It starts between your shoulder and your wrist and goes
   through a steady spot on your hand near the pinch, like pointing with your whole arm. Only where your hand is
   matters. Moving it a little moves the dot a lot, so the hand can stay low, under the windows.

   Camera at your eyes (VR box, phone held up): done in 3D. The camera is at your eyes, so each pixel is a
   direction; the hand's distance comes from its real size (MediaPipe's 3D landmarks, metres) against its size in
   pixels. The shoulder is estimated from your head. The ray runs until it meets the sphere the windows sit on.

   Camera facing you (laptop, selfie camera): the picture is shown as a mirror, and the dot moves like a mouse
   driven by your hand: its comfortable resting spot is the middle of the screen. */
const RAY_R = 1.6;
const RAY_GAIN = 2.2;   // the phone camera sees only a small area, so a small hand move covers all the windows
const SHOULDER = {x: 0.17, y: 0.24, z: -0.06};  // metres from your eyes: to the side, down, back
const focal = () => (EH / 2) / Math.tan(camera.fov * Math.PI / 360);
const sub = (a, b) => ({x: a.x - b.x, y: a.y - b.y, z: a.z - b.z});
const norm = v => { const l = Math.hypot(v.x, v.y, v.z) || 1; return {x: v.x / l, y: v.y / l, z: v.z / l}; };
const lerp2 = (a, b, k) => ({x: a.x + (b.x - a.x) * k, y: a.y + (b.y - a.y) * k});

// Back-project a screen point at depth z (metres), in eye space: x right, y down, z forward.
function toEye(p, z) { const f = focal(); return {x: (p.x - EW / 2) / f * z, y: (p.y - EH / 2) / f * z, z}; }
function toScreen(E) { const f = focal(); return {x: EW / 2 + f * E.x / E.z, y: EH / 2 + f * E.y / E.z}; }

/* Raw (uncalibrated) ray direction, as yaw and pitch. `start` is where the line leaves the hand (near the pinch);
   the direction goes through `base`, the bottom of the palm: tilting the hand or pinching hardly moves it, so
   neither does the dot. */
function armDir(start, base, wrist, z, side) {
  const A = toEye(start, z), B = toEye(base, z), Wr = toEye(wrist, z + 0.03);
  const Sh = {x: SHOULDER.x * side, y: SHOULDER.y, z: SHOULDER.z};
  const O = {x: Sh.x + (Wr.x - Sh.x) * 0.3, y: Sh.y + (Wr.y - Sh.y) * 0.3, z: Sh.z + (Wr.z - Sh.z) * 0.3};   // shoulder, a bit toward the wrist
  const d = norm(sub(B, O));
  return {A, y: Math.atan2(d.x, d.z), p: Math.atan2(d.y, Math.hypot(d.x, d.z))};
}

/* Out of the box, a hand held comfortably (a little low and to its side of the view) points at the middle.
   The phone camera only sees the hand when it is up in front of you, higher than a real shoulder ray expects,
   so without this every ray would aim up. The tutorial's aim step replaces it with your own. */
function defaultCal() {
  const wrist = {x: EW / 2 + 0.1 * EW, y: EH * 0.78}, base = {x: wrist.x - 0.005 * EW, y: wrist.y - 0.05 * EH};
  const r = armDir(base, base, wrist, 0.4, 1);
  return {y: -r.y, p: -r.p};
}

function castRay(P, world, t) {
  const r = hand.ray, f = focal();
  // Distance to the hand: the bone that looks longest compared with its real length is the least foreshortened.
  let z = 0.45;
  if (world) {
    z = 9;
    for (const [a, b] of [[0, 5], [0, 17], [5, 17], [0, 9]]) {
      const px = d2(P[a], P[b]);
      if (px > 4) z = Math.min(z, f * d3(world[a], world[b]) / px);
    }
    if (z > 5) z = 0.45;
  } else z = f * 0.085 / (d2(P[0], P[9]) || 1);
  r.z += (clamp(z, 0.15, 0.9) - r.z) * (r.ok ? 0.3 : 1);
  // The steady spot: between the index knuckle and the thumb's middle joint. It hardly moves when you pinch.
  const aim = lerp2(P[5], P[2], 0.45);
  r.ox = aim.x; r.oy = aim.y;
  const side = hand.side;

  if (mirror) {
    // Facing you (like Ultraleap's TouchFree for screens): a hand held up in front of you, a little below your face,
    // is the middle of the screen, and moving it moves the dot about twice as far. The same for either hand,
    // because guessing left or right wrong must never throw the dot across the screen.
    const base = lerp2(P[0], P[9], 0.3);
    const ex = r.fx.filter(EW / 2 + (base.x - EW / 2) * 1.9, t), ey = r.fy.filter(EH / 2 + (base.y - EH * 0.7) * 1.9, t);
    r.ex = ex; r.ey = ey; r.rawY = 0; r.rawP = 0; r.O = null;
  } else {
    const raw = armDir(aim, lerp2(P[0], P[9], 0.3), P[0], r.z, side);
    const cal = S.cal || (r.dc ||= defaultCal());
    r.rawY = raw.y; r.rawP = raw.p; r.O = raw.A;
    const ay = r.ay.filter((raw.y + cal.y * side) * RAY_GAIN, t), ap = r.ap.filter((raw.p + cal.p) * RAY_GAIN, t);
    const cp = Math.cos(ap);
    const D = {x: Math.sin(ay) * cp, y: Math.sin(ap), z: Math.cos(ay) * cp};
    const O = raw.A;
    // Meet the sphere of radius RAY_R around your head.
    const b = O.x * D.x + O.y * D.y + O.z * D.z, c = O.x * O.x + O.y * O.y + O.z * O.z - RAY_R * RAY_R;
    const k = -b + Math.sqrt(Math.max(0, b * b - c));
    const E = {x: O.x + D.x * k, y: O.y + D.y * k, z: O.z + D.z * k};
    if (E.z > 0.2) { const e = toScreen(E); r.ex = e.x; r.ey = e.y; }
    else {
      // Pointing far off to the side: no spot to point at, but still show the line heading that way.
      const Q = toScreen({x: O.x + D.x * 0.08, y: O.y + D.y * 0.08, z: Math.max(0.05, O.z + D.z * 0.08)});
      const qx = Q.x - aim.x, qy = Q.y - aim.y, l = Math.hypot(qx, qy) || 1;
      r.ex = aim.x + qx / l * 4 * EW; r.ey = aim.y + qy / l * 4 * EW;
    }
  }
  const m = 30;
  r.on = r.ex > -m && r.ex < EW + m && r.ey > -m && r.ey < EH + m;
  r.ok = true;
}

/* Point the hand ray at a spot on screen and save the difference as your personal offset (tutorial). */
function calibrateRay(x, y) {
  const r = hand.ray;
  if (mirror) return true;            // facing-you mode needs no aiming
  if (!r.O) return false;
  const f = focal(), T0 = norm({x: x - EW / 2, y: y - EH / 2, z: f});
  const d = norm(sub({x: T0.x * RAY_R, y: T0.y * RAY_R, z: T0.z * RAY_R}, r.O));
  const wantY = Math.atan2(d.x, d.z), wantP = Math.atan2(d.y, Math.hypot(d.x, d.z));
  S.cal = {y: clamp((wantY / RAY_GAIN - r.rawY) * hand.side, -0.8, 0.8), p: clamp(wantP / RAY_GAIN - r.rawP, -0.8, 0.8)};
  saveS();
  r.ay.reset(); r.ap.reset();
  return true;
}
ctx.mirror = () => mirror;
ctx.calibrateRay = el => { const b = el.getBoundingClientRect(); return calibrateRay(b.left + b.width / 2 - eyeX, b.top + b.height / 2); };

/* Glide the drawn ray toward the latest camera result every frame, so it moves smoothly at 60 fps even
   though the camera only updates 15-30 times a second. Far moves catch up faster than small jitters. */
function glideRay(dt) {
  const r = hand.ray, g = hand.draw;
  if (!g.init) { Object.assign(g, {ox: r.ox, oy: r.oy, ex: r.ex, ey: r.ey, tx: hand.tx, ty: hand.ty, ix: hand.ix, iy: hand.iy, init: true}); return; }
  const dist = Math.hypot(r.ex - g.ex, r.ey - g.ey);
  const ke = 1 - Math.exp(-dt * (14 + Math.min(40, dist * 0.25)));
  const kh = 1 - Math.exp(-dt * 22);
  g.ex += (r.ex - g.ex) * ke; g.ey += (r.ey - g.ey) * ke;
  g.ox += (r.ox - g.ox) * kh; g.oy += (r.oy - g.oy) * kh;
  g.tx += (hand.tx - g.tx) * kh; g.ty += (hand.ty - g.ty) * kh;
  g.ix += (hand.ix - g.ix) * kh; g.iy += (hand.iy - g.iy) * kh;
}

/* Clicks happen where you pointed just before your fingers closed: pinching moves the hand a little,
   and the click must not land on the button next door. */
const trail = [];
function remember(now) { trail.push({x: ptr.x, y: ptr.y, t: now}); while (trail.length > 20) trail.shift(); }
function before(now, ms) { for (let i = trail.length - 1; i >= 0; i--) if (now - trail[i].t >= ms) return trail[i]; return trail[0]; }
let lockUntil = 0, lockAt = null;

let raysOn = null;
function drawRays(show, p, onScreen) {
  if (show !== raysOn) { raysOn = show; for (const r of rays) r.svg.classList.toggle('on', show); }
  if (!show) return;
  const g = hand.draw, mx = g.ox, my = g.oy;
  const pin = hand.pinch ? 'pinch' : '';
  for (const r of rays) {
    r.line.setAttribute('x1', mx); r.line.setAttribute('y1', my);
    r.sh.setAttribute('x1', mx); r.sh.setAttribute('y1', my);
    const ex = onScreen ? ptr.x : g.ex, ey = onScreen ? ptr.y : g.ey;
    r.line.setAttribute('x2', ex); r.line.setAttribute('y2', ey);
    r.sh.setAttribute('x2', ex); r.sh.setAttribute('y2', ey);
    r.grad.setAttribute('x1', mx); r.grad.setAttribute('y1', my);
    r.grad.setAttribute('x2', ex); r.grad.setAttribute('y2', ey);
    if (r.offs !== !onScreen) { r.offs = !onScreen; r.svg.classList.toggle('offs', !onScreen); }
    const hot = !!hoverEl;   // the end dot grows on something you can press
    if (r.hot !== hot) { r.hot = hot; r.svg.classList.toggle('hot', hot); }
    r.t.setAttribute('cx', g.tx); r.t.setAttribute('cy', g.ty);
    r.i.setAttribute('cx', g.ix); r.i.setAttribute('cy', g.iy);
    r.end.setAttribute('cx', ptr.x); r.end.setAttribute('cy', ptr.y);
    r.prog.setAttribute('cx', ptr.x); r.prog.setAttribute('cy', ptr.y);
    r.prog.style.strokeDashoffset = String(100 - p * 100);
    if (r.svg.dataset.s !== pin) { r.svg.dataset.s = pin; r.svg.classList.toggle('pinch', !!pin); }
  }
}

function updatePointer(now, dt) {
  const handOn = S.hands && hand.vis && now - hand.t < 300;
  const useRay = S.aim === 'ray' || !S.vr;
  if (handOn && useRay && hand.ray.ok) glideRay(dt);
  // Tracking can drop a few frames. While you drag, hold the pointer still for a moment instead of jumping elsewhere.
  const holding = drag && !handOn && (ptr.src === 'ray' || ptr.src === 'look') && now - hand.t < 700;
  if (holding) { /* keep ptr */ }
  else if (touchPtr && (touchPtr.down || now - touchPtr.t < 1500)) { ptr.x = touchPtr.x; ptr.y = touchPtr.y; ptr.src = 'touch'; }
  else if (handOn && useRay && hand.ray.ok && hand.ray.on) {
    const g = hand.draw;
    // Right after a pinch the dot holds still for a moment (unless you clearly move), so clicks don't slip.
    if (now < lockUntil && lockAt && Math.hypot(g.ex - lockAt.x, g.ey - lockAt.y) < 40) { ptr.x = lockAt.x; ptr.y = lockAt.y; }
    else { lockUntil = 0; ptr.x = clamp(g.ex, 0, EW - 1); ptr.y = clamp(g.ey, 0, EH - 1); }
    ptr.src = 'ray';
  }
  else if (S.vr) {
    ptr.x = EW / 2; ptr.y = EH / 2;
    // Look mode: pinch and move your hand to drag or scroll from the spot you look at.
    if (handOn && hand.pinch) {
      const dx = (hand.x - hand.px0) * GAIN, dy = (hand.y - hand.py0) * GAIN;
      if (!hand.moved && Math.hypot(dx, dy) > DEAD) hand.moved = true;
      if (hand.moved) { ptr.x = clamp(ptr.x + dx, 0, EW - 1); ptr.y = clamp(ptr.y + dy, 0, EH - 1); }
    }
    ptr.src = handOn ? 'look' : 'gaze';
  } else ptr.src = null;

  const fisting = handOn && hand.fistT;
  const showCur = ptr.src === 'touch' && S.vr || ptr.src === 'look' && hand.moved && hand.pinch;
  const cls = `${showCur ? 'on' : ''} ${hand.pinch && handOn ? 'pinch' : ''}`;
  const rcls = `${ptr.src === 'gaze' || ptr.src === 'look' ? 'on' : ''} ${ptr.src === 'look' ? 'hand' : ''} ${ptr.src === 'look' && hand.pinch ? 'pinch' : ''}`;
  if (cls + rcls !== lastCls) {
    lastCls = cls + rcls;
    for (const c of cursors) c.className = 'cursor ' + cls;
    for (const r of reticles) r.className = 'reticle ' + rcls;
  }
  if (showCur) { const tf = `translate3d(${ptr.x}px,${ptr.y}px,0)`; for (const c of cursors) c.style.transform = tf; }

  // Fist held = apps
  let fp = 0;
  if (fisting && !hand.fistDone) {
    fp = Math.min(1, (performance.now() - hand.fistT) / 800);
    if (fp >= 1) { hand.fistDone = true; apps.toggleHome(); buzz(15); }
  }

  if (ptr.src === 'ray' && now >= lockUntil) remember(now);
  if (!ptr.src) setHover(null, null);
  else if (!drag && (Math.abs(ptr.x - hit.x) > 1.5 || Math.abs(ptr.y - hit.y) > 1.5 || now - hit.t > 120)) {
    // Asking the page what's under the dot is not free: only when it moved, or a few times a second.
    hit.x = ptr.x; hit.y = ptr.y; hit.t = now;
    const {el, win} = hitTest(); setHover(el, win);
  }

  while (evq.length) {
    const e = evq.shift();
    if (ptr.src !== 'ray' && ptr.src !== 'look') continue;
    if (e === 'down' && ptr.src === 'ray' && !drag) {
      const b = before(now, 120);
      if (b) { ptr.x = b.x; ptr.y = b.y; lockAt = {x: b.x, y: b.y}; lockUntil = now + 220; const {el, win} = hitTest(); setHover(el, win); }
    }
    if (e === 'down') press();
    else { release(false); hand.moved = false; }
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
  } else dwellEl = null;
  const pp = fisting ? fp : clamp(p, 0, 1);
  if (pp !== lastP) {
    lastP = pp;
    for (const c of [...cursors, ...reticles]) c.style.setProperty('--p', pp);
  }
  drawRays(handOn && useRay && hand.ray.ok && ptr.src !== 'touch', fisting ? fp : 0, ptr.src === 'ray');
}

/* Real touches. VR box: a tap anywhere = click where you point (works with the headset's button).
   Hand-held: you touch windows directly. A mouse acts like a direct pointer on desktop. */
function localPt(e) { return {x: e.clientX - eyeX, y: e.clientY}; }
addEventListener('pointerdown', e => {
  if (!document.body.classList.contains('running') || e.button === 2) return;
  e.preventDefault();
  const direct = !S.vr || e.pointerType === 'mouse';
  if (direct) { touchPtr = {...localPt(e), down: true, t: performance.now()}; ptr.x = touchPtr.x; ptr.y = touchPtr.y; ptr.src = 'touch'; const {el, win} = hitTest(); setHover(el, win); }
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
  if (/^[1-4]$/.test(e.key)) apps.setWs(+e.key - 1);
  else if (e.key === 'a' || e.key === 'Escape') apps.toggleHome();
});

/* ---------- core actions ---------- */
acts.exit = () => {
  document.body.classList.remove('running');
  $('#start').hidden = false;
  startUI();
  document.exitFullscreen?.().catch(() => {});
};
ctx.handStatus = () => !S.hands ? 'Off' : handsError ? 'Error: ' + handsError : !hands.ready ? (handsLoading ? 'Loading…' : 'Not loaded')
  : `${hand.vis ? 'Hand seen' : 'No hand'} · ${Math.round(hands.fps)} fps · ${hands.delegate}${hands.mode === 'worker' ? ', background' : ''}`;

function apply(k) {
  if (k === 'vr' || k === 'ipd' || k === 'glass' || k === 'aim' || k === 'theme') layout();
  if (k === 'fov' || k === 'world') updateFov();
  if (k === 'hands') enableHands();
  if (k === 'handLook') applyHandLook();
  if (k === 'res') startCam();
  if (k === 'glass') perf.n = 0;
}

/* ---------- loop ---------- */
// If frosted glass makes the phone drop frames, turn it off by itself.
const perf = {sum: 0, n: 0, slow: 0};
function watchPerf(dt) {
  if (!S.glass) return;
  perf.sum += dt; perf.n++;
  if (perf.n < 120) return;
  const avg = perf.sum / perf.n * 1000;
  perf.sum = 0; perf.n = 0;
  perf.slow = avg > 24 ? perf.slow + 1 : 0;
  if (perf.slow >= 2) { S.glass = false; saveS(); layout(); toast('Frosted glass turned off to keep things smooth', 3000); }
}

let last = performance.now(), started = false;
function frame(now) {
  requestAnimationFrame(frame);
  const dt = Math.min(0.05, (now - last) / 1000); last = now;
  if (document.visibilityState === 'visible') watchPerf(dt);
  head.update(dt);
  camera.quaternion.copy(head.q);
  camera.updateMatrixWorld();
  wm.head();
  wm.update(dt);
  updatePointer(now, dt);
  renderer.render(scene, camera);
  twins.render(camera, !!(wm.get('home') || wm.get('kbd') || wm.get('tour')));
}
setInterval(() => twins.syncAll([...wm.wins.values()]), 400);

/* ---------- start ---------- */
let wakeLock = null;
async function keepAwake() { try { wakeLock = await navigator.wakeLock?.request('screen'); } catch {} }
document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible' && started) keepAwake(); });

async function start(userTap, tour) {
  $('#start').hidden = true;
  document.body.classList.add('running');
  if (userTap) {
    try { await document.documentElement.requestFullscreen?.({navigationUI: 'hide'}); } catch {}
    if (S.vr) { try { await screen.orientation?.lock?.('landscape'); } catch {} }
    if (!store.get('loc')) ctx.getLoc();
  }
  keepAwake();
  layout();
  applyHandLook();
  if (started) { if (tour) apps.openTour(); return; }
  started = true;
  await startCam();
  layout();
  requestAnimationFrame(frame);
  const src = await head.start();
  camera.quaternion.copy(head.q); camera.updateMatrixWorld(); wm.head();
  if (src === 'desktop') toast('No motion sensor: use the arrow keys or right-drag to look around', 4000);
  apps.openDefaults();
  const shared = apps.openShared(params);
  if (params.get('open')) apps.openApp(params.get('open'));
  enableHands();
  if (tour || (!store.get('tourDone') && !shared && !params.has('test'))) apps.openTour();
}

/* start screen */
const mVr = $('#mVr'), mHand = $('#mHand'), ipd = $('#ipd'), aRay = $('#aRay'), aLook = $('#aLook');
function startUI() {
  mVr.classList.toggle('sel', S.vr); mHand.classList.toggle('sel', !S.vr);
  aRay.classList.toggle('sel', S.aim === 'ray'); aLook.classList.toggle('sel', S.aim === 'look');
  $('#vrOnly').hidden = !S.vr; ipd.value = S.ipd;
  $('#ipdVal').textContent = Math.round(S.ipd * 100) + '%';
  const n = ctx.mediaCount(), m = ctx.trackCount();
  $('#mediaCount').textContent = n || m ? `${n} photos and videos, ${m} songs ready` : '';
  $('#go').textContent = store.get('tourDone') ? 'Start' : 'Start with the tutorial';
  $('#tourBtn').hidden = !store.get('tourDone');
}
mVr.onclick = () => { S.vr = true; saveS(); startUI(); };
mHand.onclick = () => { S.vr = false; saveS(); startUI(); };
aRay.onclick = () => { S.aim = 'ray'; saveS(); startUI(); };
aLook.onclick = () => { S.aim = 'look'; saveS(); startUI(); };
ipd.oninput = () => { S.ipd = +ipd.value; saveS(); startUI(); };
$('#addMedia').onclick = () => $('#pickMedia').click();
$('#addMusic').onclick = () => $('#pickAudio').click();
$('#pickMedia').onchange = e => { ctx.addMedia(e.target.files); e.target.value = ''; startUI(); };
$('#pickAudio').onchange = e => { ctx.addAudio(e.target.files); e.target.value = ''; startUI(); };
$('#go').onclick = () => start(true);
$('#tourBtn').onclick = () => start(true, true);
if (params.get('url') || params.get('text')) { const n = $('#shareNote'); n.hidden = false; n.textContent = 'Your shared link opens when you tap Start'; }
let installEvt = null;
addEventListener('beforeinstallprompt', e => { e.preventDefault(); installEvt = e; $('#install').hidden = false; });
$('#install').onclick = async () => { if (!installEvt) return; installEvt.prompt(); await installEvt.userChoice; installEvt = null; $('#install').hidden = true; };
startUI();

if ('serviceWorker' in navigator && location.protocol === 'https:') navigator.serviceWorker.register('sw.js').catch(() => {});
if (params.has('test')) {
  window.__vb = {wm, apps, ctx, S, hands, hand, onHand, ptr, head, camera,
    toNorm: (x, y) => ({x: (x - vOX) / (VW * vScale), y: (y - vOY) / (VH * vScale)}), eye: () => ({eyeX, EW, EH}), setMirror: v => { mirror = v; document.body.classList.toggle('mirror', v); updateFov(); }, toLm: (x, y) => ({x: (x - vOX) / (VW * vScale), y: (y - vOY) / (VH * vScale)}), focal};
  start(false, params.has('tour'));
}
