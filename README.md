# VisionBox

Mixed reality for an Android phone and a cheap VR box (the kind with two lenses).
You see the real room through the phone's camera. App windows float in it, tiled around you like a
Hyprland desktop, and you control them by looking and pinching, like Apple Vision Pro.

**Open it on your phone:** https://kashyap-devansh.github.io/vision-box/

## Install on Android

1. Open the link above in **Chrome**.
2. Tap **Install as app** on the start screen, or Chrome menu ⋮ → **Add to Home screen** / **Install app**.
3. Open **VisionBox** from your home screen. Allow **camera**, **motion sensors** and **location** (for weather).

## Using it

1. On the start screen pick **VR box** or **In hand**, and how you want to point: **Fingertip cursor** (default) or **Look + pinch**.
2. (Optional) Tap **Add photos** and **Add music** to pick files from your phone. Do this before the phone goes into the box.
3. Tap **Start**, then put the phone in the VR box. **Open the box's front cover** so the camera can see.
4. The first time, a **tutorial** walks you through everything and checks each step works. It's in your apps
   (and on the start screen) any time.

### Fingertip cursor (default)

The round cursor sits **on your finger**, so what your finger is on is what you click:

- **Point** (index finger out, other fingers curled): the cursor is on the tip of your index finger.
- **Otherwise** it sits between your thumb and index tips, right where a pinch closes.
- **Click** by pinching, or by **pointing and holding still** on a button (a ring fills up, then it clicks).
- It fills in as your fingers come together, shrinks to a solid dot when you pinch, and grows when it's on
  something you can press. It's drawn on top of your hand and always stays on screen.
- No calibration needed. **Laptop webcam or selfie camera:** the picture is a mirror, so the cursor moves the way
  you see your hand move.
- Idea taken from [SK Vision](https://github.com/Sudhakaran7/SK-Vision): a direct fingertip cursor with light,
  quick smoothing feels much more natural with a phone camera than a cursor that moves further than your hand.

### Windows

- New windows **tile** in a row around you and open where you're pointing. The others slide aside.
- **Grab a window anywhere** (from SK Vision): pinch on it and hold still for a moment, or pinch and move.
  On a web page, pinch and move up/down still scrolls it; hold still or move sideways to grab the window.
- **Pinch twice** on a window to bring it right in front of you; pinch twice again to send it back.
- The window you point at gets a soft blue outline, and a bright one while you hold or resize it.
- Each app **remembers its size, distance and Following/Stays mode** for next time.
- **Drag a window off the row** and it floats. **Drop it back on the row** and it tiles there.
- Under each window: **×** close, **− / +** narrower / wider, **bar** to move, **float / tile**, and a
  **Stays here / Following you** button:
  - **Stays here**: move the window anywhere and it stays in that spot in the room.
  - **Following you**: it moves with your head and keeps its place in your view.
- **Closer / Further** (under each window): move that window nearer or further away.
- **Resize with two hands**, like Vision Pro: point the cursor at a window, **pinch with both hands**, and pull them
  apart to make it bigger or push them together to make it smaller (40% to 260%). Let go to keep the size. Both
  of your hands are shown over the windows.
- **Top bar** (look up): workspaces **1–4**, time, weather, battery, and a hand icon that turns green when your hand is seen.
- **Dock** (look down): apps, your open windows, and **bring windows here**.
- **Styles** (Settings): **Vision** (glass, round, the default) or **Hyprland** (dark tiles, gradient border on the active window).
- **Cinema** in YouTube: the video fills your view and the room goes dark.

**YouTube:** looks and works like YouTube: a **search bar** (opens the keyboard), topic buttons (Music, Gaming,
News, Cricket, Comedy), a **home feed** of trending videos with thumbnails, titles, channels, views and length,
**Up next** after a video, and **Watched**. Point at a video and pinch to play it. You can still paste a link, or
in the YouTube app tap **Share → VisionBox**.

Why not the real youtube.com in a window? YouTube refuses to be shown inside another page (`X-Frame-Options:
SAMEORIGIN`), and SK Vision has the same limit (it only plays links). So VisionBox draws its own YouTube screen:
the video lists come from [Piped](https://github.com/TeamPiped/Piped), an open YouTube front end with a public
API (no key needed; several public servers are tried in turn, `js/ytfeed.js`), and videos play in YouTube's
official embedded player. If every Piped server is down, the screen says so, and links still work.

## Apps inside

YouTube, Spotify, Browser, Photos & Videos (from your phone), Music (from your phone), Wikipedia, Maps,
Weather, Clock, Cricinfo, Amazon, Flipkart, NDTV News, IMDb, Free Movies (Internet Archive), Desmos,
Excalidraw, Photopea, Settings. Each one has its real logo.

Websites can only appear inside VisionBox if they allow it. Instagram, WhatsApp, Netflix, Hotstar,
Google search, Reddit and X block it, so they can't be added. Normal Android apps can't run inside a web app.

## What was tested

Tested in Chromium on a computer with a fake camera:

- Both eyes show the same picture, including YouTube and websites
- Opening apps, tiling, floating and re-tiling windows, workspaces, the dock
- The whole tutorial, start to finish, with a simulated hand aiming the hand ray at the real buttons: pinch, three targets, scrolling, moving a window, opening apps (simulated because the fake camera has no real hand)
- Hand tracking runs in a background thread: with it running, the 3D view stayed at a steady 60 fps
- Hand-held mode in portrait and landscape

**Not tested on a real phone yet.**

## If something looks wrong

| Problem | Fix |
|---|---|
| You see two pictures instead of one | Settings → **Eye distance**: change it until the two pictures merge |
| Windows slide when you turn your head | Settings → **Camera angle** |
| Pinch doesn't click | Run the tutorial: it tells you whether the camera sees your hand and whether pinches register. Good light helps most. Settings → **Status** shows the tracking rate |
| Room or hands look too big | Settings → **World size** lower, or **Switch camera** to the wide one |
| Your hand hides the windows | Settings → **Your hand over windows**: *See-through* (default) or *Hidden* |
| The app feels slow | 720p camera and no frosted glass are now the default. Close windows you're not using: each website is loaded twice in a VR box (once per eye) |
| The cursor jumps around | More light, keep your whole hand in view, and hold the phone steady |
| An app shows a blank or "Access denied" page | That site refuses to be shown inside other apps. Nothing VisionBox can change |

## Known limits

- **YouTube in the right eye:** the mirror trick can't copy YouTube or websites, so the right eye gets its own copy. That YouTube copy is muted and re-synced to the left one every 1.5 seconds, but it can still be slightly out of time. Two players also use more battery and data. The copies are drawn above the right eye, so holes are cut in them wherever a nearer window (or the dock,
launcher, keyboard, window buttons) sits in front, worked out in 3D (`holes` in `js/twins.js`). Before this, things
in front of a web page showed in the left eye only, and the eyes disagreed, which looks like flicker in VR.
- **No lens correction:** the curve of the VR box lenses isn't corrected, so the edges of the view may look a bit bent.
- **Flat view:** one phone camera means no real depth. Use it sitting down, not walking around.
- **Clicking inside websites:** pinches can't click links inside websites (browsers don't allow it). Use the ▲ ▼ buttons or pinch-drag to scroll, and the address bar to type. In **In hand** mode you can touch websites directly.
- **Picking files:** choosing photos, videos or music needs a real tap on the screen, so do it on the start screen or tap the screen when asked.

## How it works

- **Two eyes from one page:** the left eye is the real page. A CSS double reflection (`-webkit-box-reflect`) copies it to the right eye for free.
  Pages from other sites aren't copied by the reflection, so the right eye gets a second copy of just those (`js/twins.js`).
- **Windows:** HTML placed in 3D with three.js `CSS3DRenderer`. `js/wm.js` is the tiling window manager: a row of tiles per workspace, floating windows, and spring animations for every move, resize and fade.
- **Head tracking:** `RelativeOrientationSensor` (gyroscope), falling back to `deviceorientation` (`js/head.js`).
- **Fingertip cursor** (`castRay` in `js/main.js`): index tip when pointing (index out, others curled, checked
  two frames in a row), otherwise the thumb–index midpoint. Smoothed 55% of the way each hand frame (40% while
  pinching), then glided at 60 fps. Clicks use where the cursor was 120 ms before the pinch closed. Earlier
  versions used a 3D pointing ray and then a 2x-gain "Quest" cursor; both felt detached from the hand.
- **Less lag:** camera + model run ~60 ms behind your real hand. When the hand moves fast, the cursor is led
  along its motion to hide that (prediction, like Quest), and smoothing adapts to speed (steady when still,
  almost none when fast). Off when still or pinching, so clicks stay exact. Measured: a moving cursor trails
  the finger about a third less (46 → 31 px); a still hand shakes 0.3 px.
- **Why hand tracking stays in a Web Worker** (SK Vision runs it on the main thread): measured on a laptop with
  a real hand video, the main thread made the screen drop to 17 fps because VisionBox draws two eyes; the
  worker keeps a steady 60 fps for ~13 ms more delay. `?handsmain` in the URL switches to the main thread to compare.
- **Windows:** app windows sit well back in the room (`MAIN_FAR` in `js/wm.js`) and are drawn larger
  (`MAIN_BIG`) so text stays readable. Windows behind you (more than about 100° away) aren't drawn, which saves
  the phone's GPU. Each window's distance (Closer / Further) is its own factor (`nudgeDist`) and glides.
- **Two hands:** MediaPipe tracks up to two. The cursor hand stays the same hand from frame to frame (the one
  nearest where it was). When both pinch, the distance between the two pinch points scales the window
  (`twoHands` in `js/main.js`, `scaleTo` in `js/wm.js`).
- **Cursor drawing:** a small SVG moved with a CSS `translate3d`, so the compositor moves it without a repaint.
- **Tutorial:** `js/tour.js`.
- **Hands:** MediaPipe Hand Landmarker in a Web Worker (`js/hands-worker.js`), fed small copies of camera frames. Pinch is measured in real centimetres (3D world landmarks), with two thresholds and a two-frame check so it doesn't flicker. Your real hand is cut out of the camera image and drawn over the windows. No skeleton lines.
- **App:** a PWA with offline cache (`sw.js`) and Android share target (`manifest.webmanifest`).

### Why not Python?

Everything here has to run on the phone, inside the browser, 60 times a second. Python can't run there
natively. Pyodide (Python in the browser) adds about 10 MB and is far slower than JavaScript, and a Python
server would have to receive every camera frame over the network, which adds lag you'd feel in your hands.
The heavy parts already run as compiled native code: MediaPipe's hand tracking is C++ compiled to WebAssembly
on the GPU. The real step up would be a native Android app (Kotlin + ARCore), which could track position as
well as rotation.

### Libraries

Installed with npm and copied into `vendor/` and `js/icons.js` by `npm run vendor`, so the app loads from one place and works offline:

| Library | Used for |
|---|---|
| three.js | 3D placement of windows |
| @mediapipe/tasks-vision | hand tracking (model in `vendor/mediapipe/`) |
| simple-icons | real app logos |
| lucide-static | interface icons |
| @fontsource-variable/inter | the Inter font |

### Run it locally

```sh
npm install && npm run vendor   # only needed to update the libraries
python3 -m http.server 8000      # then open http://localhost:8000/
```

The camera needs `localhost` or `https`. Add `?test=1&nohands` to skip the start screen on a desktop
(arrow keys or right-drag to look around, keys 1–4 switch workspaces, A opens apps).
