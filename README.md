# VisionBox

Mixed reality for an Android phone and a cheap VR box (the kind with two lenses).
You see the real room through the phone's camera, with floating app windows in it,
and you control them with your hands.

**Open it on your phone:** https://kashyap-devansh.github.io/vision-box/

## Install on Android

1. Open the link above in **Chrome**.
2. Tap **Install as app** on the start screen, or Chrome menu ⋮ → **Add to Home screen** / **Install app**.
3. Open **VisionBox** from your home screen. Allow **camera**, **motion sensors** and **location** (for weather).

## Using it

1. On the start screen pick **🥽 VR box** or **📱 Hold in hand**.
2. (Optional) Tap **Add photos & videos** and **Add music** to pick files from your phone. Do this before the phone goes into the box.
3. Tap **Start**, then put the phone in the VR box. **Open the box's front cover** so the camera can see.

| Do this | What happens |
|---|---|
| Pinch thumb + index finger | Click |
| Pinch and hold the bar under a window, then move | Move the window |
| Make a fist and hold it | Open / close your apps |
| Look at a button and hold still (gaze dot) | Click without hands |
| Tap the screen or the headset's button | Click where the cursor is |
| 📌 / 🚶 button under a window | Pinned in place / follows you |
| − / + under a window | Smaller / bigger |

**Fit to your box:** Apps → Settings → *Eye distance* until the two pictures merge into one.
If pinned windows slide when you turn your head, change *Camera angle*.

**YouTube:** in the YouTube app tap **Share → VisionBox**, and the video opens in VisionBox.

## Apps inside

YouTube, Photos & Videos (from your phone), Music (from your phone), Browser, Spotify, Wikipedia,
Maps, Weather, Clock, Cricket (Cricinfo), Amazon, Flipkart, News (BBC), IMDb, Free Movies (Internet Archive),
Calculator (Desmos), Draw (Excalidraw), Settings.

Websites can only appear inside VisionBox if they allow it. Instagram, WhatsApp, Netflix, Hotstar,
Google search, Reddit and X block it, so they can't be added. Normal Android apps can't run inside a web app.

## How it works

- **Two eyes from one page:** the left eye is the real page. A CSS double reflection (`-webkit-box-reflect`) copies it to the right eye for free.
  Pages from other sites (YouTube, websites) aren't copied by the reflection, so the right eye gets a second copy of just those (`js/twins.js`); the right-eye YouTube player is muted and kept in sync.
- **Windows:** HTML placed in 3D with three.js `CSS3DRenderer` (`js/wm.js`).
- **Head tracking:** `RelativeOrientationSensor` (gyroscope), falling back to `deviceorientation` (`js/head.js`).
- **Hands:** MediaPipe Hand Landmarker on the camera feed (`js/hands.js`). No skeleton is drawn: your real hand is cut out of the camera image and drawn above the windows, so it looks like your own hand in front of them.
- **App:** a PWA with offline cache (`sw.js`) and Android share target (`manifest.webmanifest`).

No build step. To run locally: `python3 -m http.server` and open `http://localhost:8000/` (camera needs `localhost` or `https`).
Add `?test=1&nohands` to skip the start screen on a desktop (arrow keys or right-drag to look around).
