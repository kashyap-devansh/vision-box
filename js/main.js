import * as THREE from 'three';
import {CSS3DRenderer} from 'three/addons/renderers/CSS3DRenderer.js';
import {$, toast, store, clamp, OneEuro} from './util.js';
import {Head} from './head.js';
import {Hands} from './hands.js';
import {WM} from './wm.js';
import {initApps} from './apps.js';
import {Twins} from './twins.js';

const DEF = {vr: true, ipd: 0.46, fov: 66, hands: true, occlude: true, dwellGaze: true, dwellHand: false, glass: false, res: 720};
const S = Object.assign({}, DEF, store.get('settings', {}));
const saveS = () => store.set('settings', S);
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
let EW = 1, EH = 1, eyeX = 0, EYE_T = 0;
function layout() {
  const W = innerWidth, H = innerHeight;
  document.body.classList.toggle('vr', S.vr);
  document.body.classList.toggle('handheld', !S.vr);
  document.body.classList.toggle('glass', S.glass);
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
  handc.width = Math.max(1, W >> 1); handc.height = Math.max(1, H >> 1);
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
      facingMode: {ideal: 'environment'}, width: {ideal: hi ? 1920 : 1280}, height: {ideal: hi ? 1080 : 720}, frameRate: {ideal: 30}}});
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
const BONES = [[0, 1], [1, 2], [2, 3], [3, 4], [0, 5], [5, 6], [6, 7], [7, 8], [5, 9], [9, 10], [10, 11], [11, 12],
  [9, 13], [13, 14], [14, 15], [15, 16], [13, 17], [17, 18], [18, 19], [19, 20], [0, 17]];
const PALM = [0, 1, 5, 9, 13, 17];
const hand = {vis: false, t: 0, x: 0, y: 0, pinch: false, fistT: 0, fistDone: false, fx: new OneEuro(1.1, 0.006), fy: new OneEuro(1.1, 0.006)};
let maskDirty = false;
const evq = [];
const dist = (a, b) => Math.hypot(a.x - b.x, a.y - b.y);

const hands = new Hands(video, (lms, t) => {
  if (!lms) {
    if (hand.vis) { hand.vis = false; if (hand.pinch) { hand.pinch = false; evq.push('up'); } hand.fx.reset(); hand.fy.reset(); hand.fistT = 0; }
    clearMask();
    return;
  }
  const P = lms.map(p => ({x: p.x * VW * vScale + vOX, y: p.y * VH * vScale + vOY}));
  const palm = dist(P[0], P[9]) || 1;
  const fist = [8, 12, 16, 20].every(i => dist(P[i], P[0]) < dist(P[i - 3], P[0]) * 1.12);
  const pr = dist(P[4], P[8]) / palm;
  // Aim with the point between thumb and index tip: it barely moves when you pinch.
  hand.x = hand.fx.filter((P[4].x + P[8].x) / 2, t);
  hand.y = hand.fy.filter((P[4].y + P[8].y) / 2, t);
  hand.vis = true; hand.t = performance.now();
  if (fist) { if (!hand.fistT) hand.fistT = t; } else { hand.fistT = 0; hand.fistDone = false; }
  const was = hand.pinch;
  if (fist) hand.pinch = false;
  else if (!was && pr < 0.3) hand.pinch = true;
  else if (was && pr > 0.45) hand.pinch = false;
  if (hand.pinch !== was) evq.push(hand.pinch ? 'down' : 'up');
  if (S.occlude) drawMask(P, palm); else clearMask();
});

/* Your real hand, cut out of the camera image and drawn above the windows. */
function drawMask(P, palm) {
  const c = hctx;
  c.setTransform(1, 0, 0, 1, 0, 0);
  c.globalCompositeOperation = 'source-over';
  c.clearRect(0, 0, handc.width, handc.height);
  c.save();
  c.setTransform(0.5, 0, 0, 0.5, eyeX * 0.5, 0);
  c.beginPath(); c.rect(0, 0, EW, EH); c.clip();
  c.filter = 'blur(2px)';
  c.strokeStyle = c.fillStyle = '#fff';
  c.lineCap = c.lineJoin = 'round';
  c.beginPath();
  for (const [a, b] of BONES) { c.moveTo(P[a].x, P[a].y); c.lineTo(P[b].x, P[b].y); }
  c.lineWidth = palm * 0.36;
  c.stroke();
  c.beginPath();
  PALM.forEach((i, n) => n ? c.lineTo(P[i].x, P[i].y) : c.moveTo(P[i].x, P[i].y));
  c.closePath(); c.fill();
  c.beginPath(); // wrist and forearm
  c.moveTo(P[0].x, P[0].y);
  c.lineTo(P[0].x + (P[0].x - P[9].x) * 1.2, P[0].y + (P[0].y - P[9].y) * 1.2);
  c.lineWidth = palm * 0.8;
  c.stroke();
  c.filter = 'none';
  c.globalCompositeOperation = 'source-in';
  c.drawImage(video, vOX, vOY, VW * vScale, VH * vScale);
  c.restore();
  if (S.vr) { // same hand into the right eye
    const sx = Math.round(eyeX / 2), sw = Math.round(EW / 2), sh = handc.height;
    c.drawImage(handc, sx, 0, sw, sh, sx + Math.round(EYE_T / 2), 0, sw, sh);
  }
  maskDirty = true;
}
function clearMask() {
  if (!maskDirty) return;
  hctx.setTransform(1, 0, 0, 1, 0, 0);
  hctx.clearRect(0, 0, handc.width, handc.height);
  maskDirty = false;
}

let handsLoading = false;
async function enableHands() {
  hands.on = S.hands;
  if (!S.hands) { hand.vis = false; clearMask(); return; }
  if (hands.lm || handsLoading) return;
  handsLoading = true;
  toast('Loading hand tracking…', 8000);
  try {
    await hands.load();
    hands.start();
    toast('✋ Hands ready. Pinch to click, make a fist for apps', 3500);
  } catch (e) {
    console.warn(e);
    toast('Hand tracking unavailable. Look at buttons to click');
  }
  handsLoading = false;
}

/* ---------- pointer: hand, gaze, touch or mouse ---------- */
const ptr = {x: 0, y: 0, src: null};
let hoverEl = null, hotWin = null, pressEl = null, pressAt = null, drag = null;
let dwellEl = null, dwellT = 0, pending = null, touchPtr = null;
const DWELL = 1100;
let lastP = -1;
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
  if (win !== hotWin) { hotWin?.classList.remove('hot'); win?.classList.add('hot'); hotWin = win; }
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
  if (drag) { drag.end?.(); drag = null; pressEl = null; return; }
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

function activate(el, trusted) {
  const fn = acts[el.dataset.act];
  if (!fn) return;
  el.classList.add('flash');
  setTimeout(() => el.classList.remove('flash'), 200);
  if (fn.gesture && !trusted) {
    pending = {fn, el, t: performance.now()};
    toast('👆 Tap the screen (or headset button) to confirm');
    return;
  }
  fn(el, {trusted});
  setTimeout(() => twins.syncAll([...wm.wins.values()]), 0);
}

function updatePointer(now) {
  const handOn = S.hands && hand.vis && now - hand.t < 300;
  if (touchPtr && (touchPtr.down || now - touchPtr.t < 1500)) { ptr.x = touchPtr.x; ptr.y = touchPtr.y; ptr.src = 'touch'; }
  else if (handOn) { ptr.x = hand.x; ptr.y = hand.y; ptr.src = 'hand'; }
  else if (S.vr) { ptr.x = EW / 2; ptr.y = EH / 2; ptr.src = 'gaze'; }
  else ptr.src = null;

  const fisting = handOn && hand.fistT;
  const tf = `translate3d(${ptr.x}px,${ptr.y}px,0)`;
  for (const c of cursors) {
    c.classList.toggle('on', ptr.src === 'hand' || ptr.src === 'touch' && S.vr);
    c.classList.toggle('pinch', ptr.src === 'hand' && hand.pinch);
    c.classList.toggle('fist', !!fisting);
    c.style.transform = tf;
  }
  for (const r of reticles) r.classList.toggle('on', ptr.src === 'gaze');

  // Fist held = home
  if (fisting && !hand.fistDone) {
    const p = (performance.now() - hand.fistT) / 700;
    for (const c of cursors) c.style.setProperty('--p', Math.min(1, p));
    lastP = -1;
    if (p >= 1) { hand.fistDone = true; apps.toggleHome(); }
  }

  if (!ptr.src) setHover(null, null);
  else if (!drag) { const {el, win} = hitTest(); setHover(el, win); }

  while (evq.length) { const e = evq.shift(); if (ptr.src === 'hand') e === 'down' ? press() : release(false); }

  // Pinch on a button inside a scroll list, then move: turn it into a scroll.
  if (pressEl && !drag && pressAt && Math.abs(ptr.y - pressAt.y) > 28) {
    const box = pressEl.closest('[data-scroll]');
    if (box) { pressEl.classList.remove('press'); drag = beginScroll(box, pressAt.y); pressEl = box; }
  }
  drag?.move(ptr);

  // Dwell: hold the gaze dot (or a still finger) on a button to click it.
  const dwellOn = !drag && (ptr.src === 'gaze' ? S.dwellGaze : ptr.src === 'hand' ? S.dwellHand && !hand.pinch : false);
  let p = 0;
  if (dwellOn && hoverEl?.dataset.act) {
    if (dwellEl !== hoverEl) { dwellEl = hoverEl; dwellT = now; }
    p = (now - dwellT) / DWELL;
    if (p >= 1) { activate(hoverEl, false); dwellT = now + 700; p = 0; }
  } else dwellEl = null;
  const pp = clamp(p, 0, 1);
  if (pp !== lastP) {
    lastP = pp;
    if (!fisting) for (const c of cursors) c.style.setProperty('--p', pp);
    for (const r of reticles) r.style.setProperty('--p', pp);
  }
}

/* Real touches. VR box: a tap anywhere = click where the cursor is (works with the headset's button).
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

/* ---------- core actions ---------- */
acts.exit = () => {
  document.body.classList.remove('running');
  $('#start').hidden = false;
  document.exitFullscreen?.().catch(() => {});
};

function apply(k) {
  if (k === 'vr' || k === 'ipd' || k === 'glass') layout();
  if (k === 'fov') updateFov();
  if (k === 'hands') enableHands();
  if (k === 'occlude' && !S.occlude) clearMask();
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
  twins.render(camera);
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
  if (started) return;
  started = true;
  await startCam();
  layout();
  requestAnimationFrame(frame);
  const src = await head.start();
  camera.quaternion.copy(head.q); camera.updateMatrixWorld(); wm.head(); wm.centerYaw = wm.yaw;
  if (src === 'desktop') toast('No motion sensor: use arrow keys or right-drag to look around', 4000);
  apps.openDefaults();
  apps.openShared(params);
  if (params.get('open')) apps.openApp(params.get('open'));
  enableHands();
}

/* start screen */
const mVr = $('#mVr'), mHand = $('#mHand'), ipd = $('#ipd');
function startUI() {
  mVr.classList.toggle('sel', S.vr); mHand.classList.toggle('sel', !S.vr);
  $('#ipdRow').hidden = !S.vr; ipd.value = S.ipd;
  const n = ctx.mediaCount(), m = ctx.trackCount();
  $('#mediaCount').textContent = n || m ? `${n} photos/videos · ${m} songs ready` : '';
}
mVr.onclick = () => { S.vr = true; saveS(); startUI(); };
mHand.onclick = () => { S.vr = false; saveS(); startUI(); };
ipd.oninput = () => { S.ipd = +ipd.value; saveS(); };
$('#addMedia').onclick = () => $('#pickMedia').click();
$('#addMusic').onclick = () => $('#pickAudio').click();
$('#pickMedia').onchange = e => { ctx.addMedia(e.target.files); e.target.value = ''; startUI(); };
$('#pickAudio').onchange = e => { ctx.addAudio(e.target.files); e.target.value = ''; startUI(); };
$('#go').onclick = () => start(true);
if (params.get('url') || params.get('text')) { const n = $('#shareNote'); n.hidden = false; n.textContent = '▶ Your shared link opens when you tap Start'; }
let installEvt = null;
addEventListener('beforeinstallprompt', e => { e.preventDefault(); installEvt = e; $('#install').hidden = false; });
$('#install').onclick = async () => { if (!installEvt) return; installEvt.prompt(); await installEvt.userChoice; installEvt = null; $('#install').hidden = true; };
startUI();

if ('serviceWorker' in navigator && location.protocol === 'https:') navigator.serviceWorker.register('sw.js').catch(() => {});
if (params.has('test')) { window.__vb = {wm, apps, ctx, S, hands, hand, toNorm: (x, y) => ({x: (x - vOX) / (VW * vScale), y: (y - vOY) / (VH * vScale)}), eye: () => ({eyeX, EW, EH})}; start(false); }
