import * as THREE from 'three';
import {CSS3DRenderer} from 'three/addons/renderers/CSS3DRenderer.js';
import {$, toast, store, clamp, OneEuro} from './util.js';
import {Head} from './head.js';
import {Hands} from './hands.js';
import {WM} from './wm.js';
import {initApps} from './apps.js';
import {Twins} from './twins.js';

/* aim:      'look' = point with your head (dot in the middle), pinch anywhere to click. Like Vision Pro.
             'hand' = a cursor follows your hand.
   handLook: how your real hand shows over windows: 'ghost' (see-through), 'solid', 'off'. */
const DEF = {vr: true, ipd: 0.46, fov: 66, hands: true, aim: 'look', handLook: 'ghost', dwellGaze: true, glass: false, res: 1080};
const S = Object.assign({}, DEF, store.get('settings2', {}));
const saveS = () => store.set('settings2', S);
const params = new URLSearchParams(location.search);
if (params.has('nohands')) S.hands = false; // for testing only, not saved

const stage = $('#stage'), eye = $('#eye'), video = $('#cam'), space = $('#space');
const handc = $('#handc'), hctx = handc.getContext('2d');
const cursors = [...document.querySelectorAll('.cursor')], reticles = [...document.querySelectorAll('.reticle')];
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
  document.body.classList.toggle('aimlook', S.vr && S.aim === 'look');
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
  twinsEl.style.cssText = `left:${eyeX + EYE_T}px;width:${EW}px;height:${EH}px`;
  twins.setSize(EW, EH);
  twins.setOn(S.vr);
  handc.width = Math.max(1, Math.round(W / MASK)); handc.height = Math.max(1, Math.round(H / MASK));
  maskDirty = true; clearMask();
  updateFov();
}

/* Match the 3D camera to the phone camera so pinned windows stay glued to the room. */
let VW = 1280, VH = 720, vScale = 1, vOX = 0, vOY = 0;
function updateFov() {
  VW = video.videoWidth || 1280; VH = video.videoHeight || 720;
  vScale = Math.max(EW / VW, EH / VH);
  vOX = (EW - VW * vScale) / 2; vOY = (EH - VH * vScale) / 2;
  const tanH = Math.tan(S.fov * Math.PI / 360);
  const tanV = tanH * VH / VW;                       // camera's vertical half-angle
  const shown = (EH / vScale) / VH;                  // fraction of camera height visible
  camera.fov = 2 * Math.atan(tanV * shown) * 180 / Math.PI;
  camera.updateProjectionMatrix();
}
addEventListener('resize', () => setTimeout(layout, 50));

/* ---------- camera ---------- */
let camStream = null;
async function startCam() {
  camStream?.getTracks().forEach(t => t.stop());
  const hi = S.res === 1080;
  try {
    camStream = await navigator.mediaDevices.getUserMedia({audio: false, video: {
      facingMode: {ideal: 'environment'}, width: {ideal: hi ? 1920 : 1280}, height: {ideal: hi ? 1080 : 720}, frameRate: {ideal: 30, max: 30}}});
    // Sharper, steadier picture where the phone supports it.
    const tr = camStream.getVideoTracks()[0], caps = tr.getCapabilities?.() || {};
    const adv = {};
    if (caps.focusMode?.includes('continuous')) adv.focusMode = 'continuous';
    if (caps.exposureMode?.includes('continuous')) adv.exposureMode = 'continuous';
    if (caps.whiteBalanceMode?.includes('continuous')) adv.whiteBalanceMode = 'continuous';
    if (Object.keys(adv).length) tr.applyConstraints({advanced: [adv]}).catch(() => {});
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

/* ---------- hands ---------- */
const BONES = [[0, 1], [1, 2], [2, 3], [3, 4], [5, 6], [6, 7], [7, 8], [9, 10], [10, 11], [11, 12],
  [13, 14], [14, 15], [15, 16], [17, 18], [18, 19], [19, 20]];
const PALM = [0, 1, 2, 5, 9, 13, 17];
const hand = {vis: false, t: 0, x: 0, y: 0, pinch: false, flipN: 0, pinchEnd: 0, fistT: 0, fistDone: false,
  px0: 0, py0: 0, moved: false, fx: new OneEuro(0.9, 0.004), fy: new OneEuro(0.9, 0.004), pd: 0};
let maskDirty = false;
const evq = [];
const d2 = (a, b) => Math.hypot(a.x - b.x, a.y - b.y);
const d3 = (a, b) => Math.hypot(a.x - b.x, a.y - b.y, a.z - b.z);

function onHand(lms, world, t) {
  if (!lms) {
    if (hand.vis) {
      hand.vis = false;
      if (hand.pinch) { hand.pinch = false; evq.push('up'); }
      hand.fx.reset(); hand.fy.reset(); hand.fistT = 0; hand.flipN = 0;
    }
    clearMask();
    return;
  }
  const P = lms.map(p => ({x: p.x * VW * vScale + vOX, y: p.y * VH * vScale + vOY}));
  const palm = d2(P[0], P[9]) || 1;

  // Pinch: thumb tip to index tip in real centimetres (world landmarks), so it works near or far from the camera.
  // Two thresholds stop it flickering; it must agree for two frames before it changes.
  let on, off;
  if (world) { const d = d3(world[4], world[8]); hand.pd = d; on = d < 0.026; off = d > 0.042; }
  else { const r = d2(P[4], P[8]) / palm; hand.pd = r; on = r < 0.3; off = r > 0.45; }

  // Fist: all four fingertips curled in toward the wrist, and not pinching.
  const W = world || lms;
  const curled = [8, 12, 16, 20].every(i => d3z(W[i], W[0]) < d3z(W[i - 3], W[0]) * 1.08);
  const fist = curled && !hand.pinch && performance.now() - hand.pinchEnd > 600 && (!world || d3(world[4], world[8]) > 0.03);

  const want = fist ? false : hand.pinch ? !off : on;
  if (want !== hand.pinch) {
    if (++hand.flipN >= 2) {
      hand.pinch = want; hand.flipN = 0;
      evq.push(want ? 'down' : 'up');
      if (!want) hand.pinchEnd = performance.now();
    }
  } else hand.flipN = 0;

  // Aim from the knuckles: they hardly move when you pinch, so the cursor doesn't jump.
  hand.x = hand.fx.filter((P[5].x + P[9].x) / 2, t);
  hand.y = hand.fy.filter((P[5].y + P[9].y) / 2, t);
  if (evq[evq.length - 1] === 'down') { hand.px0 = hand.x; hand.py0 = hand.y; hand.moved = false; }
  hand.vis = true; hand.t = performance.now();
  if (fist) { if (!hand.fistT) hand.fistT = performance.now(); } else { hand.fistT = 0; hand.fistDone = false; }
  if (S.handLook !== 'off') drawMask(P, palm); else clearMask();
}
const d3z = (a, b) => Math.hypot(a.x - b.x, a.y - b.y, (a.z || 0) - (b.z || 0));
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

let handsLoading = false;
async function enableHands() {
  hands.on = S.hands;
  if (!S.hands) { hand.vis = false; clearMask(); return; }
  if (hands.ready || handsLoading) return;
  handsLoading = true;
  toast('Loading hand tracking…', 10000);
  try {
    await hands.load();
    hands.start();
    toast(S.vr && S.aim === 'look' ? 'Hands ready: look at something and pinch to click' : 'Hands ready: point, then pinch to click', 4000);
  } catch (e) {
    console.warn(e);
    toast('Hand tracking unavailable. Look at a button for a second to click');
  }
  handsLoading = false;
}

/* ---------- pointer: look, hand, touch or mouse ---------- */
const ptr = {x: 0, y: 0, src: null};
let hoverEl = null, hotWin = null, pressEl = null, pressAt = null, drag = null;
let dwellEl = null, dwellT = 0, pending = null, touchPtr = null;
const DWELL = 1100, GAIN = 1.5, DEAD = 16;
let lastP = -1, lastCls = '';
const v3 = new THREE.Vector3();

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
    if (win?.__win) wm.setActive(win.__win);   // focus follows the pointer, like Hyprland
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
    if (kind) toast(kind === 'tile' ? 'Tiled' : 'Floating: drop it on the row to tile it again', 1600);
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

function updatePointer(now) {
  const handOn = S.hands && hand.vis && now - hand.t < 300;
  const look = S.vr && S.aim === 'look';
  if (touchPtr && (touchPtr.down || now - touchPtr.t < 1500)) { ptr.x = touchPtr.x; ptr.y = touchPtr.y; ptr.src = 'touch'; }
  else if (handOn && !look) {
    // Hand cursor with a little gain, centred a bit low: you can point at the whole view with your hand held low.
    ptr.x = clamp(EW / 2 + (hand.x - EW / 2) * 1.35, 0, EW - 1);
    ptr.y = clamp(EH / 2 + (hand.y - EH * 0.6) * 1.35, 0, EH - 1);
    ptr.src = 'hand';
  } else if (S.vr) {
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
  const showCur = ptr.src === 'hand' || ptr.src === 'touch' && S.vr || ptr.src === 'look' && hand.moved && hand.pinch;
  const cls = `${showCur ? 'on' : ''} ${hand.pinch && handOn ? 'pinch' : ''} ${fisting ? 'fist' : ''}`;
  const tf = `translate3d(${ptr.x}px,${ptr.y}px,0)`;
  const rcls = `${ptr.src === 'gaze' || ptr.src === 'look' ? 'on' : ''} ${ptr.src === 'look' ? 'hand' : ''} ${ptr.src === 'look' && hand.pinch ? 'pinch' : ''}`;
  if (cls + rcls !== lastCls) {
    lastCls = cls + rcls;
    for (const c of cursors) c.className = 'cursor ' + cls;
    for (const r of reticles) r.className = 'reticle ' + rcls;
  }
  for (const c of cursors) c.style.transform = tf;

  // Fist held = apps
  if (fisting && !hand.fistDone) {
    const p = (performance.now() - hand.fistT) / 800;
    for (const c of [...cursors, ...reticles]) c.style.setProperty('--p', Math.min(1, p));
    lastP = -1;
    if (p >= 1) { hand.fistDone = true; apps.toggleHome(); buzz(15); }
  }

  if (!ptr.src) setHover(null, null);
  else if (!drag) { const {el, win} = hitTest(); setHover(el, win); }

  while (evq.length) {
    const e = evq.shift();
    if (ptr.src !== 'hand' && ptr.src !== 'look') continue;
    if (e === 'down') press();
    else { release(false); hand.moved = false; }
  }

  // Pinch on a button inside a scroll list, then move: turn it into a scroll.
  if (pressEl && !drag && pressAt && Math.abs(ptr.y - pressAt.y) > 28) {
    const box = pressEl.closest('[data-scroll]');
    if (box) { pressEl.classList.remove('press'); drag = beginScroll(box, pressAt.y); pressEl = box; }
  }
  drag?.move(ptr);

  // Dwell: with no hand in view, hold the dot on a button to click it.
  checkArm();
  const dwellOn = !drag && ptr.src === 'gaze' && S.dwellGaze && arm.on;
  let p = 0;
  if (dwellOn && hoverEl?.dataset.act) {
    if (dwellEl !== hoverEl) { dwellEl = hoverEl; dwellT = now; }
    p = (now - dwellT) / DWELL;
    if (p >= 1) { activate(hoverEl, false); dwellT = now + 700; p = 0; }
  } else dwellEl = null;
  const pp = clamp(p, 0, 1);
  if (pp !== lastP && !fisting) {
    lastP = pp;
    for (const c of [...cursors, ...reticles]) c.style.setProperty('--p', pp);
  }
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
  document.exitFullscreen?.().catch(() => {});
};
ctx.handStatus = () => !S.hands ? 'Off' : !hands.ready ? (handsLoading ? 'Loading…' : 'Not loaded')
  : `${hand.vis ? 'Hand seen' : 'No hand'} · ${Math.round(hands.fps)} fps · ${hands.delegate}${hands.mode === 'worker' ? ', background' : ''}`;

function apply(k) {
  if (k === 'vr' || k === 'ipd' || k === 'glass' || k === 'aim') layout();
  if (k === 'fov') updateFov();
  if (k === 'hands') enableHands();
  if (k === 'handLook') applyHandLook();
  if (k === 'res') startCam();
}

/* ---------- loop ---------- */
let last = performance.now(), started = false;
function frame(now) {
  requestAnimationFrame(frame);
  const dt = Math.min(0.05, (now - last) / 1000); last = now;
  head.update(dt);
  camera.quaternion.copy(head.q);
  camera.updateMatrixWorld();
  wm.head();
  wm.update(dt);
  updatePointer(now);
  renderer.render(scene, camera);
  twins.render(camera, !!(wm.get('home') || wm.get('kbd')));
}
setInterval(() => twins.syncAll([...wm.wins.values()]), 400);

/* ---------- start ---------- */
let wakeLock = null;
async function keepAwake() { try { wakeLock = await navigator.wakeLock?.request('screen'); } catch {} }
document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible' && started) keepAwake(); });

async function start(userTap) {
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
  if (started) return;
  started = true;
  await startCam();
  layout();
  requestAnimationFrame(frame);
  const src = await head.start();
  camera.quaternion.copy(head.q); camera.updateMatrixWorld(); wm.head();
  if (src === 'desktop') toast('No motion sensor: use the arrow keys or right-drag to look around', 4000);
  apps.openDefaults();
  apps.openShared(params);
  if (params.get('open')) apps.openApp(params.get('open'));
  enableHands();
}

/* start screen */
const mVr = $('#mVr'), mHand = $('#mHand'), ipd = $('#ipd'), aLook = $('#aLook'), aHand = $('#aHand');
function startUI() {
  mVr.classList.toggle('sel', S.vr); mHand.classList.toggle('sel', !S.vr);
  aLook.classList.toggle('sel', S.aim === 'look'); aHand.classList.toggle('sel', S.aim === 'hand');
  $('#vrOnly').hidden = !S.vr; ipd.value = S.ipd;
  $('#ipdVal').textContent = Math.round(S.ipd * 100) + '%';
  const n = ctx.mediaCount(), m = ctx.trackCount();
  $('#mediaCount').textContent = n || m ? `${n} photos and videos, ${m} songs ready` : '';
}
mVr.onclick = () => { S.vr = true; saveS(); startUI(); };
mHand.onclick = () => { S.vr = false; saveS(); startUI(); };
aLook.onclick = () => { S.aim = 'look'; saveS(); startUI(); };
aHand.onclick = () => { S.aim = 'hand'; saveS(); startUI(); };
ipd.oninput = () => { S.ipd = +ipd.value; saveS(); startUI(); };
$('#addMedia').onclick = () => $('#pickMedia').click();
$('#addMusic').onclick = () => $('#pickAudio').click();
$('#pickMedia').onchange = e => { ctx.addMedia(e.target.files); e.target.value = ''; startUI(); };
$('#pickAudio').onchange = e => { ctx.addAudio(e.target.files); e.target.value = ''; startUI(); };
$('#go').onclick = () => start(true);
if (params.get('url') || params.get('text')) { const n = $('#shareNote'); n.hidden = false; n.textContent = 'Your shared link opens when you tap Start'; }
let installEvt = null;
addEventListener('beforeinstallprompt', e => { e.preventDefault(); installEvt = e; $('#install').hidden = false; });
$('#install').onclick = async () => { if (!installEvt) return; installEvt.prompt(); await installEvt.userChoice; installEvt = null; $('#install').hidden = true; };
startUI();

if ('serviceWorker' in navigator && location.protocol === 'https:') navigator.serviceWorker.register('sw.js').catch(() => {});
if (params.has('test')) {
  window.__vb = {wm, apps, ctx, S, hands, hand, onHand, ptr, head, camera,
    toNorm: (x, y) => ({x: (x - vOX) / (VW * vScale), y: (y - vOY) / (VH * vScale)}), eye: () => ({eyeX, EW, EH})};
  start(false);
}
