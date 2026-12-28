# Bluetooth remotes, and WebXR

Written December 2026 from the browsers' documentation and reports by others. **Nothing here has been tried on a phone yet**; where that matters it says so.

## Bluetooth remote or gamepad

| What it's switched to | What the page gets | Useful? |
|---|---|---|
| Gamepad mode | The Gamepad API: buttons and stick, asked for every frame. In Chrome on Android and in Safari on iPhone | Yes, the best one. A button has to be pressed once before the page sees it |
| Keyboard / "VR" / music mode | `keydown`, but for keys that aren't letters Chrome on Android may give no key name at all ([report](https://forum.playcanvas.com/t/solved-bluetooth-jostick-on-android/26592)), so buttons can't be told apart. Volume keys normally go to the phone, not the page | Maybe, as a single "click" |
| Mouse mode | Should act as a mouse; the same report says movement did not arrive | Try it |

Many cheap remotes change mode with a key combination held while switching on (it's in their leaflet).

**To find out for yours:** open `test/remote.html` on the phone and press every button in every mode.

**What it would do in VisionBox:** a button clicks what the cursor is on, with "Look + pinch" pointing (the ring in the middle), held = grab, stick = scroll, another button = everything back in front. `js/input.js` already takes presses from anywhere, so this is a small job once we know what the remotes send. Worth doing: it helps in the dark, where hands can't be seen.

## WebXR `immersive-ar` (walking around windows, "6DoF")

| Phone | Works? |
|---|---|
| Android with Google Play Services for AR, Chrome | Yes, `immersive-ar` starts |
| Other Android phones | No |
| iPhone | No: a WebKit developer said again in March 2026 that WebXR isn't supported on iOS ([bug 309550](https://bugs.webkit.org/show_bug.cgi?id=309550)) |

Even where it starts, it doesn't fit VisionBox:

- **One picture, not two.** On a phone, AR is made for holding in the hand: the browser draws the camera itself, full screen, for one eye. A VR box needs it twice, side by side. (From how the API is made; to confirm on a phone.)
- **Windows are web pages.** During a session a page can only be shown as one flat layer over everything ([DOM Overlays](https://www.w3.org/TR/webxr-dom-overlays-1/)), not once for each eye at its own depth. YouTube and websites can't be drawn into the 3D picture either.
- **The camera is taken.** Our hand tracking needs the pictures. Chrome on Android can hand them over ([raw camera access](https://groups.google.com/a/chromium.org/g/blink-dev/c/LoCH4tthbsI)), as WebGL textures, so hand tracking would have to be rebuilt around that. Whether the ordinary camera can stay on next to it isn't documented; probably not.

**Advice:** don't build on it now. It could suit a separate in-hand mode on Android. For moving your head in a VR box, working out small movements from our own camera picture is the more likely way, and a project of its own.
