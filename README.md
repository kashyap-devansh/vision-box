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

1. On the start screen pick **VR box** or **In hand**, and how you want to point: **Hand ray** (default) or **Look + pinch**.
2. (Optional) Tap **Add photos** and **Add music** to pick files from your phone. Do this before the phone goes into the box.
3. Tap **Start**, then put the phone in the VR box. **Open the box's front cover** so the camera can see.
4. The first time, a **tutorial** walks you through everything and checks each step works. It's in your apps
   (and on the start screen) any time.

### Hand ray (default)

A line comes out of your hand to a dot, like on Quest. The dot is what you point at; it grows when it's on something
you can press. Two small dots sit on your thumb and index fingertip and turn blue when you pinch.

- It works like **pointing with your whole arm**: only *where* your hand is matters, not how it's turned. Move
  your hand a little and the dot moves about twice as far, so your hand can stay low, under the windows.
- The tutorial's **Aim the line** step fits it to you: put the dot on the circle and pinch.
- **Laptop webcam or selfie camera:** the picture is shown as a mirror, and the dot moves like a mouse driven by
  your hand. A hand held up in front of your chest puts the dot in the middle of the screen.

| Do this | What happens |
|---|---|
| Point, then pinch thumb + index finger | Click |
| Pinch, move your hand, let go | Scroll, drag a seek bar |
| Point at the bar under a window, pinch and move | Move the window |
| Make a fist and hold it | Open / close your apps |
| No hand in view: hold the middle dot on a button for a second | Click without hands |
| Tap the screen or the headset's button | Click where you point |

**Look + pinch** instead aims with the dot in the middle of your view (turn your head), and you pinch anywhere.

### Size and fit

- **World size** (Settings, or the tutorial's first step): a phone camera image cropped to fill each eye and then
  magnified by the lenses makes the room and your hands look about 2× too big and too close. World size shows more of
  the camera picture so things look their real size. The default is 60%. Raise it if the picture feels too small.
- **Switch camera** (Settings): many phones have a wide camera, which shows more of the room.
- **Eye distance**: change it until the two pictures merge into one.
- **Camera angle**: change it if windows slide when you turn your head.

### Windows

- New windows **tile** in a row around you and open where you're pointing. The others slide aside.
- **Drag a window off the row** and it floats. **Drop it back on the row** and it tiles there.
- Under each window: **×** close, **− / +** narrower / wider, **bar** to move, **float / tile**, **pin / follow**.
- **Top bar** (look up): workspaces **1–4**, time, weather, battery, and a hand icon that turns green when your hand is seen.
- **Dock** (look down): apps, your open windows, and **bring windows here**.
- **Styles** (Settings): **Vision** (glass, round, the default) or **Hyprland** (dark tiles, gradient border on the active window).
- **Cinema** in YouTube: the video fills your view and the room goes dark.

**YouTube:** in the YouTube app tap **Share → VisionBox**, and the video opens in VisionBox.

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
| The line doesn't go where I point | Run the tutorial again (from your apps) and do the **Aim the line** step |
| An app shows a blank or "Access denied" page | That site refuses to be shown inside other apps. Nothing VisionBox can change |

## Known limits

- **YouTube in the right eye:** the mirror trick can't copy YouTube or websites, so the right eye gets its own copy. That YouTube copy is muted and re-synced to the left one every 1.5 seconds, but it can still be slightly out of time. Two players also use more battery and data. While the launcher or keyboard is open, the right-eye copies are hidden so they don't cover them.
- **No lens correction:** the curve of the VR box lenses isn't corrected, so the edges of the view may look a bit bent.
- **Flat view:** one phone camera means no real depth. Use it sitting down, not walking around.
- **Clicking inside websites:** pinches can't click links inside websites (browsers don't allow it). Use the ▲ ▼ buttons or pinch-drag to scroll, and the address bar to type. In **In hand** mode you can touch websites directly.
- **Picking files:** choosing photos, videos or music needs a real tap on the screen, so do it on the start screen or tap the screen when asked.

## How it works

- **Two eyes from one page:** the left eye is the real page. A CSS double reflection (`-webkit-box-reflect`) copies it to the right eye for free.
  Pages from other sites aren't copied by the reflection, so the right eye gets a second copy of just those (`js/twins.js`).
- **Windows:** HTML placed in 3D with three.js `CSS3DRenderer`. `js/wm.js` is the tiling window manager: a row of tiles per workspace, floating windows, and spring animations for every move, resize and fade.
- **Head tracking:** `RelativeOrientationSensor` (gyroscope), falling back to `deviceorientation` (`js/head.js`).
- **Hand ray** (`castRay` in `js/main.js`), built the way Ultraleap and Meta build theirs: not from how the hand is
  turned (shaky, and an open hand with fingers up points at the ceiling) but from an estimated shoulder, a bit
  toward the wrist, through the bottom of the palm, which hardly moves when you tilt your hand or pinch. The
  camera is at your eyes, so each pixel is a direction. The hand's distance comes from its real size
  (MediaPipe's 3D landmarks, in metres) against its size in pixels. A default offset makes a comfortably low
  hand point at the middle, with 2.2× gain because the phone camera sees so little. The tutorial replaces the
  offset with yours. The ray meets the sphere the windows sit on. It's computed at camera speed and drawn
  gliding at 60 fps. Clicks use where you pointed 120 ms before the pinch. A camera that faces you uses a mirrored
  air-mouse mapping instead (Ultraleap TouchFree's approach for screens).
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
