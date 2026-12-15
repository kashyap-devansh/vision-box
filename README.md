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

1. On the start screen pick **VR box** or **In hand**, and how you want to point: **Look + pinch** (best in a VR box) or **Hand cursor**.
2. (Optional) Tap **Add photos** and **Add music** to pick files from your phone. Do this before the phone goes into the box.
3. Tap **Start**, then put the phone in the VR box. **Open the box's front cover** so the camera can see.

### Look + pinch (default)

The dot in the middle of your view is where you point: turn your head to aim. Then pinch with your hand
anywhere the camera can see it. Your hand can stay low, out of the way, so it never covers the window you're using.

| Do this | What happens |
|---|---|
| Look at a button, pinch thumb + index finger | Click |
| Pinch, then move your hand | Scroll, drag a seek bar |
| Look at the bar under a window, pinch and move | Move the window |
| Make a fist and hold it | Open / close your apps |
| No hand in view: hold the dot on a button for a second | Click without hands |
| Tap the screen or the headset's button | Click where you point |

The dot shows what it sees: a thin ring means head only, a thick blue ring means your hand is ready,
and a small green dot means you're pinching.

### Windows (like Hyprland)

- New windows **tile** in a row around you, with gaps, and open where you're looking. The others slide aside.
- The window you look at gets the **cyan-to-green border** (focus follows where you point).
- **Drag a window off the row** and it floats. **Drop it back on the row** and it tiles there.
- Under each window: **×** close, **− / +** narrower / wider, **bar** to move, **float / tile**, **pin / follow**.
- **Follow** on a tiled window makes the whole row follow you when you turn. On a floating window, just that window.
- **Top bar** (look up): workspaces **1–4**, date and time, weather, battery, and a hand icon that turns green when your hand is seen.
- **Dock** (look down): apps button, your open windows (pick one to bring it in front of you), and **bring windows here**.
- **Cinema** in YouTube: the video floats big in front of you and the room goes dark.

**Fit to your box:** Apps → Settings → *Eye distance* until the two pictures merge into one.
If windows slide when you turn your head, change *Camera angle*.

**YouTube:** in the YouTube app tap **Share → VisionBox**, and the video opens in VisionBox.

## Apps inside

YouTube, Spotify, Browser, Photos & Videos (from your phone), Music (from your phone), Wikipedia, Maps,
Weather, Clock, Cricinfo, Amazon, Flipkart, BBC News, IMDb, Free Movies (Internet Archive), Desmos,
Excalidraw, Photopea, Settings. Each one has its real logo.

Websites can only appear inside VisionBox if they allow it. Instagram, WhatsApp, Netflix, Hotstar,
Google search, Reddit and X block it, so they can't be added. Normal Android apps can't run inside a web app.

## What was tested

Tested in Chromium on a computer with a fake camera:

- Both eyes show the same picture, including YouTube and websites
- Opening apps, tiling, floating and re-tiling windows, workspaces, the dock
- Look + pinch to click, pinch-drag to move a window (with simulated hand data, because the fake camera has no real hand)
- Hand tracking runs in a background thread: with it running, the 3D view stayed at a steady 60 fps
- Hand-held mode in portrait and landscape

**Not tested on a real phone yet.**

## If something looks wrong

| Problem | Fix |
|---|---|
| You see two pictures instead of one | Settings → **Eye distance**: change it until the two pictures merge |
| Windows slide when you turn your head | Settings → **Camera angle** |
| Pinch doesn't click | Look at the top bar: is the hand icon green? If not, the camera can't see your hand. Use good light and keep your hand in front of the camera. Settings → **Status** shows the tracking rate |
| Your hand hides the windows | Settings → **Your hand over windows**: *See-through* (default) or *Hidden* |
| The app feels slow | Use **720p** camera quality, turn off **Frosted glass** |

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
- **Hands:** MediaPipe Hand Landmarker in a Web Worker (`js/hands-worker.js`), fed small copies of camera frames. Pinch is measured in real centimetres (3D world landmarks), with two thresholds and a two-frame check so it doesn't flicker. Your real hand is cut out of the camera image and drawn over the windows. No skeleton lines.
- **App:** a PWA with offline cache (`sw.js`) and Android share target (`manifest.webmanifest`).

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
