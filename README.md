# Swapnaut

Mixed reality for an Android phone and a cheap VR box (the kind with two lenses).
You see the real room through the phone's camera. App windows float in it and you control them with your hands.

There are two versions in this repository:

| | [Android app](#the-android-app) | [Website](#the-website) |
|---|---|---|
| Where | `android/` (Kotlin, OpenGL ES) | the rest (`index.html`, `js/`) |
| Get it | build it yourself, there's no download yet | open a link, nothing to install |
| Websites | real ones, and you can press everything in them | only those that allow it; in a VR box for reading |
| Lenses | their bend and colour fringes are corrected | a trial only |
| Walking around your windows | yes, on phones with Google Play Services for AR | no, only turning |
| State | **where the work goes now** | works, no longer the main version |

## The Android app

Version 0.35.0, still being built and tested on one phone (OPPO K13 Turbo) in one box (IRUSU Monster VR). Other phones and boxes
may need the lens setup in the settings, or may not work well yet.

### What it does

- **Windows in your room:** several at once, each with a real website in it: YouTube, Spotify, WhatsApp, Instagram, Google Maps, Wikipedia,
  a browser and more. Move them, make them larger or smaller, bring them nearer. Keep your own websites in the menu.
- **They stay where you put them:** walk around them and through them. Or let one follow you. (New, and still being tested.)
- **Two looks:** the usual one, and **Minimal**: see-through pages with your room blurred behind them, like a glass terminal.
- **Cinema:** four halls with different seats, and the film's own light on the walls. 3D films, and 180° and 360° videos too.
- **Gallery:** the photos and videos on your phone.
- **Dinosaur world:** a storm night in a forest, and a T. rex.
- **Keyboard** in the air, with number pad, English and Hindi, and typing by voice.
- **Phone calls:** see who calls, answer, and call people without taking the box off.
- The app is in English and Hindi.

### Hand signs

Point with your index finger, and **pinch** (thumb and index finger) to press. Pinch and move to scroll or to drag. Each sign but the cinema's can be
switched off in Settings → Hand signs.

| Sign | What it does |
|---|---|
| Open palm | opens the apps |
| Fist, held for a second | closes the menu, or brings your windows in front of you |
| V with two fingers | hides and shows the windows; in the cinema or a place it shows your room |
| Crossed fingers | closes all windows |
| Three fingers | the cinema's controls |
| Index and little finger up | **walking view**: your room at its real size, windows only faint; the same again goes back |

No hand in view? Volume up opens the apps, volume down brings everything in front of you.

### Stay safe

Sit while the box is on, or walk slowly in a room where nothing can trip you. You see your room about a tenth of a second late, and the floor right before your feet
only when you look down. Never use it outside while walking, on stairs or in traffic. Stop if you feel unwell. Not for young children.

### What leaves your phone

- The camera's pictures, your hands, photos, contacts and calls stay on the phone. There's no account, no server of ours, and nobody counts what you do.
- Websites you open see what they'd see in any browser. They don't get your location: Google Maps only guesses your town.
- Where you are in the room is worked out on the phone by Google Play Services for AR. Settings → Windows → **Windows stay in the room** switches it off.

### Build it

You need JDK 21, the Android SDK, and a phone with a 64-bit ARM processor and Android 9 or newer.

```sh
cd android
./gradlew testDebugUnitTest    # the tests
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
```

Without a signing key of your own it's signed with the debug key. The shaders have a test too, from the top folder: `node test/run.mjs shaders`.

### How it's made

- `core/` is plain Kotlin without Android, so it can be tested on a computer: windows, hand signs, cursor, cinema, and where you are in the room.
- `render/` draws with OpenGL ES 3, once for each eye, and bends the picture against the lenses. `track/` has the camera, motion sensors, hand model and ARCore. `web/` has the websites.
- **Hands:** MediaPipe Hand Landmarker, on the phone.
- **Walking:** ARCore gives your place in the room, and each pinned window has an anchor of its own. Which way you look comes from the motion sensors, which are quicker; how
  fast they slide is learned from ARCore and taken away.

Models, sounds and libraries by others are listed in [android/CREDITS.md](android/CREDITS.md).

## The website

Everything from here on is about the website. Its look and controls follow [SK Vision](https://github.com/Sudhakaran7/SK-Vision): dark glass screens with
a cyan glow, a cursor on your fingertip (no lines drawn over your hand), and an app grid that opens when you show your open palm.

**Open it on your phone:** https://kashyap-devansh.github.io/vision-box/

## Install the website on Android

1. Open the link above in **Chrome**.
2. Tap **Install as app** on the start screen, or Chrome menu ⋮ → **Add to Home screen** / **Install app**.
3. Open **Swapnaut** from your home screen. Tap **Allow camera and motion**, then **Start**: nothing asks for anything after that. (The weather asks for your location when you open it.)

## Using it

1. On the start screen pick **VR box** or **In hand**, and how you want to point: **Fingertip cursor** (default) or **Look + pinch**.
   With the fingertip cursor, your hand's cursor is the only one: no ring in the middle of your view in a VR box
   (that ring is only there in Look + pinch mode). In a VR box the 📸, **Apps** and 🔊 buttons
   are in a small dock low in front of you: look down a little to reach them. It turns with you.
2. (Optional) Tap **Add photos** and **Add music** to pick files from your phone. Do this before the phone goes into the box.
3. Tap **Start**, then put the phone in the VR box. **Open the box's front cover** so the camera can see.
4. The first time you get just **YouTube** in front of you (clock, weather and the hand-controls card are in the
   apps grid if you want them). After that, Swapnaut **remembers your layout** (which screens are open and
   where) and puts it back: "Welcome back. Layout restored."
5. **Start with tutorial** on the start screen walks you through everything and checks each step works.

### Hand controls

- **Point** your index finger at a button and **hold still for about two thirds of a second** to click (the ring fills up first).
- **Small buttons are easy to hit:** the cursor snaps to a button when it's just beside one, and holds on to the
  button it's on until you clearly move off, so it doesn't jump between two neighbours. A pinch clicks the button it
  started on, even if your fingers pulled the cursor off it a little. After a click, hold-to-click waits until you
  move your finger, so it never clicks twice or clicks what appears behind.
- **Video controls** are big buttons right under the video (back 10 s, play/pause, forward 10 s, sound, cinema);
  the window's own controls are in the control bar under the window.
  Moving your finger starts the time again, so passing over buttons never clicks them.
- **Pinch** thumb + index also clicks.
- **Pinch + hold** on a screen to move it. **Pinch twice** to bring it right in front of you; twice again sends it back.
- **− / +** in a screen's control bar, like SK Vision's Bigger / Smaller: **+** brings the screen closer (bigger), **−** sends
  it further away (smaller). In a VR box you also *see* it come closer (3D depth, below).
- **3D depth in a VR box**, the way Meta Quest does it: Quest doesn't fake distance with size; it puts each window
  at a real place in 3D and draws a separate picture for each eye from that eye's position. The small left-right
  shift of a window between the two pictures (binocular disparity, bigger the nearer it is) is what your eyes use to
  judge distance. Swapnaut now does the same for every window: its right-eye copy is shifted by
  `focal length x eye distance (63 mm) / depth`, levelling off at 1° (about 6 px on a 915 px wide phone; more than that
  strains the eyes behind these lenses): a window 3 m away shifts 4 px, one brought to 1.7 m 5 px. The camera picture stays at no shift (the room looks far away, as it is); the on-screen
  buttons and messages float in front, at the full 1°; the cursor takes the depth of whatever it's on, so it sits *on*
  the window. Settings → **3D depth (VR box)**: Off / Normal / Exaggerated (up to 2°, may tire your eyes). (Quest also has a depth sensor and head
  position tracking, for placing windows on real walls and for parallax when you move; a phone in a box only
  knows which way you turn, so those two aren't possible here.)
- **Open palm, hold still** (either hand), or the **Apps** button (bottom right; in a VR box, look down a little): your **apps grid** opens in front
  of you and everything else fades back. Point at an app and hold, or pinch it. A **fist** closes it.
- **Fist, held still for a second**, or two quick taps with the headset's button: everything comes back in front of you.
  The phone's sense of direction creeps a little over minutes, and the windows with it; this puts them right.
- **⋮** in the apps grid opens the **menu**: every app, typing a website or a YouTube link, bring all screens here, show/hide the
  hand controls, clock and weather, show/hide hands, swap left/right, reset layout, sound test, VR box / in hand,
  settings, tutorial.
- **📸** (bottom left; in a VR box, look down a little) takes a snapshot of the room with your screens, drawings and hand. **🔊** turns YouTube's sound on.
- The **chip** at the top left shows the screen's frames per second, whether your hand is seen (L / R) with hand
  readings per second, and whether motion is on. Hand readings can't go past the camera's 30 a second.

- Settings → **Measurements** logs how smoothly it runs: every 10 seconds, the time between frames, dropped and long
  frames, hand and motion readings, battery and (where the browser tells) how hard the processor is pushed. It's
  kept on your phone and never sent anywhere; **Save as a file** there, or **Save measurements** on the start screen, gives you the JSON.

- Android's **Back** opens the menu; Back again goes to the start screen. If full screen ends by itself, tap **Tap to return to full screen**.
- The app says so when the camera sees nothing (is the box's front cover still on?) or when it's too dark to find your hand.
- If the phone can't keep up (busy, or slowed down by heat), Swapnaut gives things up one at a time: frosted glass, the size of the
  picture the hand model gets, the right eye's copies of web pages, every second hand reading. The chip says **Lighter 1–5**; they come
  back when it runs smoothly again. Your settings aren't changed.

### Fingertip cursor (default)

The round cursor sits **on your finger**, so what your finger is on is what you click:

- The cursor is on the **tip of your index finger**.
- While you **pinch**, it's on the **tip of your thumb** (where the two fingers meet).
- **Click** by pinching, or by **pointing and holding still** on a button (a ring fills up, then it clicks).
- It looks like SK Vision's: a white ring that turns cyan on something you can press, gets smaller when you
  pinch.
- No calibration needed. **Laptop webcam or selfie camera:** the picture is a mirror, so the cursor moves the way
  you see your hand move.
- Idea taken from [SK Vision](https://github.com/Sudhakaran7/SK-Vision): a direct fingertip cursor with light,
  quick smoothing feels much more natural with a phone camera than a cursor that moves further than your hand.

### Screens

- Screens look like **Meta Quest's windows**: a solid dark grey rounded panel that the app fills, and under it a
  separate floating **control bar** (Quest's pill bar): 📌 **pin** (stays here; turns blue when it's following
  you), **−** / **+** (further / closer), the **grab handle** in the middle (pinch it to move the screen), and
  **✕** close. The bar is dim until you point at that screen. Buttons are borderless and light up white when you
  point at them; the accent colour is Meta blue.
- New screens open **beside** the ones already open (in front of you if there's room, otherwise the nearest free
  spot to the right or left), never on top of one, like Quest.
- **Following you** works like a headset's "lazy follow": the screen holds still while you look around a little (so
  it doesn't swim with every small head or phone movement); once it's drifted ~11° out of its spot it glides back to
  where it sits in your view, keeps up while you turn, and settles without bouncing. Turning it on brings a screen
  that was off to the side in front of you.
  - **Stays here**: move the screen anywhere and it stays in that spot in the room.
  - **Following you**: it moves with your head and keeps its place in your view.
- New screens open **in front of you**, where you're looking.
- **Grab a screen anywhere**: pinch on it and hold still for a moment, or pinch and move. On a web page, pinch and
  move up/down still scrolls it; hold still or move sideways to grab the screen.
- The screen you point at gets a **soft white outline**, and a bright one while you hold or resize it.
- Each app remembers its size, distance and Following/Stays mode.
- **Resize with two hands** (turn on Settings → **Two hands**): point at a screen, pinch with both hands, and pull
  them apart or push them together (40% to 260%). Off by default because tracking two hands is slower: while only
  one hand is in view, the model keeps searching every frame for the second.
- **Widgets** like SK Vision's: **Hand controls**, a **clock** and **weather** with the next five hours.
- **YouTube's buttons** sit in a row under the video: Videos, −10s, Play/Pause, +10s, Sound, Cinema. **Cinema** makes the
  video bigger and darkens the room.
- **Air draw** (in your apps): pinch and move to draw glowing lines in the air (hand closer = nearer), or pinch on
  a screen to draw on it (the drawing moves with the screen). The bar at the top: colours, Free / Line, Undo,
  Clear, Done.
- **Stocks**: TradingView charts (market overview, Apple, Nvidia, Tesla, Bitcoin, Ethereum, USD/INR, gold, oil).
  Indian stocks can't be shown inside other apps, so they open in TradingView with a tap.

**YouTube:** looks and works like YouTube: a **search bar** (opens the keyboard), topic buttons (Music, Gaming,
News, Cricket, Comedy), a **home feed** of trending videos with thumbnails, titles, channels, views and length,
**Up next** after a video, and **Watched**. Point at a video and pinch to play it. You can still paste a link, or
in the YouTube app tap **Share → Swapnaut**.

Why not the real youtube.com in a window? YouTube refuses to be shown inside another page (`X-Frame-Options:
SAMEORIGIN`), and SK Vision has the same limit (it only plays links). So Swapnaut draws its own YouTube screen:
the video lists come from [Piped](https://github.com/TeamPiped/Piped), an open YouTube front end with a public
API (no key needed; several public servers are tried in turn, `js/ytfeed.js`), and videos play in YouTube's
official embedded player. If every Piped server is down, the screen says so, and links still work.

**Ads:** they come from YouTube's player, and its **Skip ad** button is inside YouTube's own page, which the hand
cursor can't press (browsers don't let one page click inside another). Holding the phone, **tap Skip with your
finger** on the screen. In a VR box you have to wait for it. Ad-free playback through Piped or Invidious was tried
(Dec 2026): YouTube now blocks those servers with a "confirm you're not a bot" check, so it isn't possible. If you
have YouTube Premium and are signed in to YouTube in Chrome, the player usually shows no ads.

**Ads in a VR box:** the right eye's video is a second YouTube player (the browser can't copy another site's video
into the other eye), and YouTube gives each player its own ads. One eye on an ad and the other on something else
is uncomfortable (the two pictures fight), so both eyes get the same thing: while either player shows an ad (it
reports the ad's length instead of the video's), the video is covered in both eyes by an **Ad playing** card with
how long is left, and the sound keeps going. **Skip ad** on the card reloads the player at the point you were at
(YouTube's own Skip button is inside YouTube's page, which a hand cursor can't press); YouTube may start another
ad after a reload. In a VR box YouTube's own controls are off (only the left eye's player would show them): the
red **timeline** under the video is Swapnaut's own, in both eyes; point and pinch on it to jump. Checked with a
simulated ad; real ads weren't served to the test browser.

## What leaves your phone

- The camera picture, your hands, photos, music and measurements stay on this phone.
- **YouTube** plays from youtube.com. Lists and searches come from public **Piped** servers, which see what you search for and which video you watch.
- **Weather** asks for your location when you open it and sends it rounded to about 1 km to open-meteo.com and bigdatacloud.net; **Maps** sends the same to openstreetmap.org.
- **Web searches** go to Wikipedia. Websites, Spotify and Stocks open the real sites, which can use cookies as in any browser.
- Swapnaut itself has no server, account or tracking: it's a static page, and your settings are kept in the browser.

## Apps inside

YouTube, Spotify, Browser, Photos & Videos (from your phone), Music (from your phone), Wikipedia, Maps,
Weather, Clock, Stocks, Keyboard, Air draw, Cricinfo, Amazon, Flipkart, NDTV News, IMDb, Free Movies (Internet
Archive), Desmos, Excalidraw, Photopea, Settings, Tutorial. Each one has its real logo.

Websites can only appear inside Swapnaut if they allow it. Instagram, WhatsApp, Netflix, Hotstar,
Google search, Reddit and X block it, so they can't be added. Normal Android apps can't run inside a web app.

## What was tested

Tested in Chromium on a computer with a fake camera:

- Both eyes show every window and its contents, each window at its own depth, including YouTube and websites
- Opening apps, moving, resizing and closing windows
- The whole tutorial, start to finish, with a simulated hand aiming the hand ray at the real buttons: pinch, three targets, scrolling, moving a window, opening apps (simulated because the fake camera has no real hand)
- Hand tracking runs in a background thread: with it running, the 3D view stayed at a steady 60 fps
- Hand-held mode in portrait and landscape

**Not tested on a real phone yet.**

## If something looks wrong

| Problem | Fix |
|---|---|
| You see two pictures instead of one | **Line up with the lenses** (start screen or Settings): change the spacing until the two crosses become one |
| The picture sits too high or too low in the lenses | The same screen: ↑ / ↓. Up to three headsets are remembered |
| Windows slide when you turn your head | Settings → **Check by turning**: set the camera angle until the rings stay on the same things |
| The whole room slides when you turn your head | The second step there: **World size** |
| Pinch doesn't click | Run the tutorial: it tells you whether the camera sees your hand and whether pinches register. Good light helps most. Settings → **Status** shows the tracking rate |
| Room or hands look too big | Settings → **World size** lower, or **Switch camera** to the wide one |
| You want lines drawn over your hand | Apps → ⋮ → **Show hand lines** |
| The L / R badge is on the wrong hand | Apps → ⋮ → **Swap left/right** |
| You want the first layout back | Apps → ⋮ → **Reset layout** |
| The app feels slow | 720p camera and no frosted glass are now the default. Close windows you're not using: each website is loaded twice in a VR box (once per eye) |
| The cursor jumps around | More light, keep your whole hand in view, and hold the phone steady |
| An app shows a blank or "Access denied" page | That site refuses to be shown inside other apps. Nothing Swapnaut can change |

## Known limits

- **YouTube in the right eye:** the mirror trick can't copy YouTube or websites, so the right eye gets its own copy. That YouTube copy is muted and re-synced to the left one every 1.5 seconds, but it can still be slightly out of time. Two players also use more battery and data. The copies are drawn above the right eye, so holes are cut in them wherever a nearer screen, its − / + buttons, or the on-screen controls (app ring, menu,
buttons) sit in front, worked out in 3D (`holes` in `js/twins.js`). Before this, things
in front of a web page showed in the left eye only, and the eyes disagreed, which looks like flicker in VR.
- **No lens correction:** the curve of the VR box lenses isn't corrected, so the edges of the view may look a bit bent.
- **Flat view:** one phone camera means no real depth. Use it sitting down, not walking around.
- **Websites in a VR box are for reading:** pinches can't press links or fill in forms inside other sites' pages (browsers don't allow it), so the
  Browser is called **Reader** there. Scroll with ▲ ▼ or by pinching and dragging, type an address in the bar. A page is shown down to 3200 px (about
  five screens); what's below that can't be reached. **Open in hand mode** switches over, and there you touch the page itself.
- **Picking files:** choosing photos, videos or music needs a real tap on the screen, so do it on the start screen or tap the screen when asked.

## How it works

- **Two eyes from one page:** the left eye is the real page. A CSS double reflection (`-webkit-box-reflect`) copies it to the right eye for free.
  Three layers, each copied at its own depth: the camera (`#stage`, copied straight across: far away), the windows
  (`#wst`: each window has its own double reflection in `js/flat.js`, shifted by its disparity; the two eyes are
  clipped with one `clip-path`), and the on-screen controls (`#stage2`, a little nearer). Chrome only draws a
  reflection of a reflection when the outer element reaches the second mirror line and reflects at its own edge
  (as `#stage` does); an eye-sized outer element with a large reflection gap shows nothing.
  Pages from other sites aren't copied by the reflection, so the right eye gets a second copy of just those (`js/twins.js`).
- **Windows:** `js/wm.js` places each screen on a sphere around your head (three.js objects), with spring animations for every move, resize and fade. `js/flat.js` draws them.
- **On-screen controls** (chip, menu, pen bar; phone in hand also Apps, 📸, 🔊: in a VR box those are a window, `dock()` in `js/wm.js`) are normal HTML inside the left eye, so the mirror copies them to the right eye and the hand cursor can press them.
- **Lens correction, a trial** (`js/lens.js`): open the page with `?lens` (or `?lens=k1,k2,colour`, as it is `0.34,0.55,0.006`, the Cardboard v2 lens) and the camera picture is drawn bent the other way, so the lenses straighten it.
- **Pressing, dragging, scrolling** (`js/input.js`): one state machine (idle, hover, pressed, held, scroll, seek, drag, draw, resize); `js/main.js` tells it where the cursor is and what's under it.
- **Head tracking:** `RelativeOrientationSensor` (gyroscope), falling back to `deviceorientation` (`js/head.js`).
- **Fingertip cursor** (`castRay` in `js/main.js`, `TipFilter` in `js/util.js`): the index fingertip, or the thumb tip while
  pinching. One filter at camera speed: heavy only while the finger rests (tracking jitter), next to none when it moves. Clicks use
  where the cursor was 120 ms before the pinch closed. Earlier versions used a 3D pointing ray and then a 2x-gain "Quest" cursor;
  both felt detached from the hand.
- **Prediction, kept short:** between two camera results the cursor moves on at your finger's speed, 33 ms at most and never past
  the finger in the camera picture you're looking at. (An earlier version led further, to hide the camera's delay; the cursor sat off your finger.)
- **No flicker: windows are flat layers** (`js/flat.js`, replacing three.js's `CSS3DRenderer`). With CSS3D, every
  window is a plane in one browser 3D scene: the phone depth-sorts them every frame, re-draws them as you turn and
  keeps huge layers in GPU memory, which flickered and left little GPU for hand tracking. Now each window is a plain
  2D layer: moved to where its centre projects, sized by distance, turned and squashed by how it faces you (one CSS
  `matrix()`). Turning your head only moves layers; z-index decides what's in front. The motion sensor's tiny
  jitter (under ~0.1°) is ignored and the view eases on smoothly above that, so a still phone gives a still picture.
- **Graphics memory:** each window sits in a wrapper the size it appears on screen and is shrunk into it with CSS
  `zoom` (laid out small, drawn sharp), and only the wrapper is a GPU layer. Shrunk with a transform instead, Chrome
  kept every window's layer at its full size: a big YouTube window shown at a third of that took ~9x the memory, and
  with a few big windows the phone ran out and kept throwing tiles away and re-drawing them (flicker). Measured in
  Chrome's compositor with four windows open: 111 tiles before, 12 after. Scroll lists are their own layer only
  while being scrolled.
  The camera picture is kept out of Android's video overlay (opacity 0.999): Chrome switching it in and out of the
  overlay under changing windows is a known source of flicker.
- **Cursor and canvas:** the fingertip cursor is a small element the GPU moves. The full-screen canvas is only
  drawn when there's something on it (air drawings, the palm-hold arc, hand lines if turned on).
- **Why hand tracking stays in a Web Worker** (SK Vision runs it on the main thread): measured on a laptop with
  a real hand video, the main thread made the screen drop to 17 fps because Swapnaut draws two eyes; the
  worker keeps a steady 60 fps for ~13 ms more delay. `?handsmain` in the URL switches to the main thread to compare.
- **Windows:** app windows sit well back in the room (`MAIN_FAR` in `js/wm.js`) and are drawn larger
  (`MAIN_BIG`) so text stays readable. Windows behind you (more than about 100° away) aren't drawn, which saves
  the phone's GPU. Each window's distance (− / +) is its own factor (`nudgeDist`, SK Vision's ×0.82 / ×1.22 steps) and glides.
- **Two hands:** MediaPipe tracks up to two. The cursor hand stays the same hand from frame to frame (the one
  nearest where it was). When both pinch, the distance between the two pinch points scales the window
  (`twoHands` in `js/main.js`, `scaleTo` in `js/wm.js`).
- **Hands, cursor and drawings** are drawn on one canvas on top of everything, every frame, once per eye (`drawHud` in `js/main.js`). Air drawings are 3D points (on a screen, in that screen's own coordinates) projected every frame.
- **Open palm → apps:** an open palm (all four fingers out, thumb away from the index) that stays within a third of a palm's size for 0.45 s opens the apps grid (`palmRing`). While it (or the tutorial) is open, other windows fade back and pages from other sites in them are hidden, so both eyes match.
- **Layout:** saved every 3 seconds and when you leave, relative to where you faced when the app started (`saveLayout` in `js/apps.js`).
- **Tutorial:** `js/tour.js`.
- **Hands:** MediaPipe Hand Landmarker in a Web Worker (`js/hands-worker.js`), fed small copies of camera frames. Pinch is measured in real centimetres (3D world landmarks), with two thresholds, a two-frame check and a short pause after letting go so it doesn't flicker (`js/pinch.js`). The L / R badge comes from MediaPipe's handedness (right as-is on the back camera, swapped for a selfie camera).
- **App:** a PWA with offline cache (`sw.js`) and Android share target (`manifest.webmanifest`).

### Why not Python?

Everything here has to run on the phone, inside the browser, 60 times a second. Python can't run there
natively. Pyodide (Python in the browser) adds about 10 MB and is far slower than JavaScript, and a Python
server would have to receive every camera frame over the network, which adds lag you'd feel in your hands.
The heavy parts already run as compiled native code: MediaPipe's hand tracking is C++ compiled to WebAssembly
on the GPU. The real step up is the native [Android app](#the-android-app), which also knows where you are in the room.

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

Tests drive the app in headless Chromium with a fake hand (`test/hand.mjs` makes 21 hand landmarks for point,
pinch, open palm and fist):

```sh
npm test                 # everything (about 2 minutes)
npm test -- reg pan      # only the tests whose name contains one of these words
```

It serves the app itself, runs each test in its own browser, prints PASS / FAIL per check and exits non-zero if any
fails. It needs Node 22+ and `chromium` (or set `CHROME=google-chrome`). `OUT=some/folder/` saves screenshots. GitHub
runs the same on every push (`.github/workflows/test.yml`).

| Test | Checks |
|---|---|
| `reg-handheld`, `reg-vr` | window controls with a fake hand, one eye and two |
| `stereo` | each window's shift between the eyes at its distance |
| `pointing` | finding what the cursor is on forces no extra layout, and picks the right button |
| `predict` | head tracking keeps up with a simulated head, evenly, on a 120 Hz screen |
| `cursor` | the fingertip cursor keeps up with the finger, without running ahead or wobbling |
| `stamps` | hand results carry the camera's own times |
| `pinch` | pointing isn't taken for a pinch; the pinch recorder and its scoring |
| `lens` | lining up with the lenses: every layer moves together and pointing still lands right |
| `turn` | windows stay on what the camera sees when you turn, if its angle is set right |
| `governor` | quality goes down step by step when the phone can't keep up, and comes back |
| `rest` | the right eye's copy of a video or page rests while you can't see it |
| `safety` | the safety notice, and cinema mode never hides the room |
| `camlock` | windows can be drawn for the moment the camera picture was taken |
| `dock` | Apps, snapshot and sound are in a dock low in front of you, within reach |
| `sizes` | in a VR box windows open 36–40° wide, a little below eye level, with readable text |
| `edges` | the darkened edge is centred on each lens; the camera picture fades out at its edges |
| `allow` | every permission is asked for before Start, none after |
| `privacy` | locations go out rounded to about 1 km; the privacy note is there |
| `reader` | in a VR box the browser says what it can do, and opens in hand mode |
| `back` | Back opens the menu, and full screen can be brought back |
| `hands2` | with both hands in view the cursor stays on the hand you chose |
| `main-thread` | hands on the main thread, without the internet |
| `recenter` | a held fist or a double tap brings everything back in front |
| `hints` | covering the camera says so; dark says so; clicks can be heard |
| `input` | what a press does, step by step, and that nothing is ever left held |
| `updown` | looking straight up or down doesn't swing the windows round |
| `late` | motion readings that come late still take over |
| `security` | pages of our own aren't opened inside, messages go to YouTube only, files are let go of |
| `garbage` | how much memory each frame uses up |
| `bend` | the trial lens correction (?lens): a grid comes out straight, and everything stays on its spot |
| `redraw` | windows are re-drawn once when a glide ends, never while you turn your head |
| `pan` | turning your head never blocks the page |
| `p0` | buttons in reach, head-tracking lag, hand worker recovery |
| `session` | Exit turns everything off, a lost camera comes back, the measurements log |
| `compat` | no VR box mode in a browser that can't show the right eye |
| `sync-push`, `sync-drift` | both eyes on the same video frame (skipped without YouTube) |
| `ads` | the ad card and our own timeline (skipped without YouTube) |
| `motion` | iPhone motion permission asked inside the tap |
| `look` | the + button is on screen and highlights |

How well pinches are recognised on a real hand: on the phone, Settings → Measurements → **Record my pinches** (only the points of
your hand are kept, never a picture), then `node test/pinch-eval.mjs swapnaut-hands-….json`.

The test browser is muted. What the checks are for is in [FIXES.md](FIXES.md).

The camera needs `localhost` or `https`. Add `?test=1&nohands` to skip the start screen on a desktop
(arrow keys or right-drag to look around, A or Esc opens the menu).
