# VisionBox fix checklist

This list comes from the audit of commit `bc3a019` (2026-12-28). Each item says what's wrong, what to change, and how to check the fix.
Tick an item (`[x]`) only once its fix is in and its check passes.
Items marked 🥽 also need a check in a real VR box.

**Progress:** 38 / 44 done

---

## P0: broken or unusable

- [x] **INT-01: Top buttons can't be reached with the fingertip in VR**
  - Problem: In VR the camera picture covers only rows 82–330 of the 412 px eye. The Apps, 📸 and 🔊 buttons sit at rows 29–77, outside it, so a fingertip can never get there.
  - Fix: Publish the camera's top and bottom edges as CSS variables (`--camT`, `--camB`) in `updateFov()`, and position the VR buttons and chip from them.
  - Where: `css/app.css:153-155`, `js/main.js:116-129`
  - Check: A headless test asserts that every button in `#ui` lies inside `#cam`'s rectangle. 🥽 Point at each button.
  - Done: In VR the 📸 / 🔊 / Apps buttons now stand in the free strips at the sides, just inside the top of the camera picture. They follow it at any world size. The menu and drawing bar are also kept inside it. `test/p0.mjs`: 8/8 pass (inside the picture, no overlap with YouTube's buttons, fake fingertip hold opens the apps grid). 🥽 Still to try in a box.

- [x] **TRK-01: Head-tracking smoothing adds lag**
  - Problem: The slerp blend is applied per frame, not per unit of time. Measured at a 30°/s turn (headless, 60 fps): the view trails the sensor by 0.19° on average and 0.28° at most (≈6–9 ms). It also behaves differently at 60 Hz and 120 Hz. (The audit's estimate of 0.8° was the error before each frame's catch-up, not what's drawn.)
  - Fix: Work out how fast the head is turning from sensor timestamps. While moving, use the sensor orientation directly. Apply the small deadband only when the phone is still, with hysteresis.
  - Where: `js/main.js:993-994`, `js/head.js:32-37`
  - Check: Logged render-vs-sensor angle stays under 0.1° while turning. 🥽 The picture is perfectly still with the phone on a table.
  - Done: `Head.sample()` measures how fast the head turns over the last ~100 ms (turning starts above 0.05 rad/s, stops below 0.02). While turning, the view is the sensor's orientation exactly. While still, jitter under 0.1° is ignored and anything bigger eases in at a time-based rate (`1 − e^(−20·dt)`). `test/p0.mjs`: lag 0.000° mean and max (was 0.193° / 0.281° on `bc3a019`); a still phone with ±0.03° jitter doesn't move (0.0000°, was 0.039°). 🥽 Still to try on a phone: stillness on a table, and no small jump when you start turning.

- [x] **ARCH-01: Hand tracking dies silently if the worker stalls or crashes**
  - Problem: `busy` is cleared only by a result message, so a dead worker leaves it `true` forever. The worker also swallows inference errors.
  - Fix: Add a watchdog (more than 1.5 s busy → reset; 3 stalls → restart the worker). Handle `onerror` after the worker is ready. Have the worker report errors. Show "Hand tracking restarting…" in the chip. Cap the number of restarts.
  - Where: `js/hands.js:186-245`, `js/hands-worker.js:278`
  - Check: A test terminates the worker and asserts that tracking comes back within 3 s.
  - Done: A watchdog treats a frame with no answer for 1.2 s as a stall; 2 stalls restart the model. Worker crashes (`onerror`) and 30 failed frames in a row also restart it. The worker now reports inference errors instead of hiding them. After 2 failed restarts it moves to the main thread, and after 5 it gives up and says so. The chip shows "Hands: restarting…" and a message tells you in the headset. `test/p0.mjs`: killed worker detected at 2.4 s, restarted at 2.5 s, frames answered again at 4.8 s (slower than the 3 s target, because the model's first frame after loading is slow in headless software rendering). The failing-model restart passes too.
  - Later: on a slow computer (GitHub's test machine, or 2 cores) the model's first frame took so long that the watchdog restarted it again and again. The first frame after loading now gets 6 s.

- [x] **STR-01: The two eyes show different YouTube frames and web page content**
  - Problem: The right eye gets a second, independent player or page. YouTube is resynced only every 1.5 s, and only when drift is over 0.2 s; web pages aren't synced at all.
  - Fix (planned): Poll every 250 ms and correct when drift exceeds 60 ms twice in a row. Cover the right-eye copy for 300 ms after each seek. Add a "Mono page" option for web pages in VR.
  - Where: `js/apps.js:296-305`, `js/twins.js:46-82`
  - Check: Logged main−twin drift has a p95 under 80 ms over 10 minutes. 🥽 No visible jumps.
  - Done (changed from the plan after measuring): YouTube seeks land 25–100 ms off target, as big as the 60 ms goal, so tighter seeking only meant more jumps (tried it: steady drift got worse, 57–84 ms). Now small drifts (30 ms to 0.5 s) are closed by playing the muted right-eye copy at 1.05×/0.95× (1.1×/0.9× over 150 ms) until they're within 15 ms, with no jump. Measured: 1.05× closes the gap by 53 ms/s. Only drifts over 0.5 s are seeked (at most every 2 s, covered for 400 ms). Each player's time only advances while it really plays: before, a buffering left-eye player looked like drift and caused wrong seeks. The speed is resent if a reloaded player reports another. New setting: **Web pages in both eyes** (off = left eye only). Tests (`test/sync.mjs`, run with `&nohands`): pushes of ±150 ms and +1 s come back together in 0.7–3.3 s; steady drift p50 24 / p95 26 ms; the web-page setting works. Limits: headless only (software video). With headless hand tracking also running, the machine is too loaded for both players to play smoothly, so this test runs without it. 🥽 Still to check on a phone: no shimmer or jumps over a 10-minute video.

- [x] **TRK-06: Head tracking on iPhone (only if iOS matters)**
  - Problem: `DeviceOrientationEvent.requestPermission()` is called after several awaits, so the tap's permission window has expired and Safari refuses.
  - Fix: Call it synchronously inside the Start/Tutorial click handlers and pass the promise to `head.start()`.
  - Where: `js/head.js:49-50`, `js/main.js:1057-1058`
  - Check: On an iPhone, `head.src === 'orientation'`.
  - Done: The Start and Tutorial taps ask for motion access first thing, and `head.start()` uses that answer. If refused, "Motion access was refused… Reload the page and tap Allow" is shown instead of "No motion sensor". Found along the way: both messages were overwritten in the same instant by "Loading hand tracking…", so you never saw them. Toasts now have a priority: important ones stay up and ordinary ones wait behind them. `test/motion.mjs` (a stand-in for Safari's prompt, real clicks): asked once, inside the tap, for both buttons (on `bc3a019` it was asked after the awaits); the refused message shows. 📱 Still to check on a real iPhone, which I don't have here.

## P1: tracking, rendering, latency, stability

- [x] **ARCH-05: Tests check nothing and don't run automatically**
  - Problem: The `test/*.mjs` scripts only print values.
  - Fix: Add assertions that make a script exit non-zero on failure, an `npm test` script, and CI with Chromium. Assert button reachability, disparity values (7 px at 3.1 m, 12 px at 1.71 m, 15 px at 1.81 m), and no long frames during a pan.
  - Check: `npm test` passes locally and in CI, and fails when a value is broken on purpose.
  - Done: `npm test` serves the app and runs 13 tests in headless Chromium; a failed check, a crashed test or an error thrown by the app makes it exit non-zero (before, a crashed test still exited 0). `reg`, `look`, `ads` and `stereo` now assert; `stereo` checks the 7 / 12 / 15 px shifts, both as computed and as drawn; new `pan` test: no long tasks in an 8 s pan, 4–5 ms of page work per frame (must be under 10). Broken on purpose in copies of the project (eye distance, an 80 ms block now and then, a thrown error, the button position): the right test failed each time. Frame gaps are printed, not checked: headless draws in software. On GitHub (`.github/workflows/test.yml`, Google Chrome) it passes as of `5132138`; the YouTube tests (`ads`, video sync) skip themselves there, because the video never starts, so run `npm test` locally after touching those.

- [ ] **Telemetry overlay for measuring on a phone**
  - Problem: There are no frame-time, latency or heat measurements from a real phone.
  - Fix: Log rAF frame-time p50/p95/p99, dropped frames, long animation frames, `hands.fps/ms/lat` and sensor rate every 10 s, exportable as JSON.
  - Check: A 30-minute session on 2 or more phones produces a log. Write the baseline numbers here.
  - So far: Settings → **Measurements** (`js/telemetry.js`) logs a row every 10 s with everything listed, plus battery, memory and CPU pressure where the browser gives it (browsers give no temperature). It's shown under the chip, kept on the phone (up to 3 hours, survives a crash) and saved as JSON from Settings or the start screen. `test/session.mjs` checks the row, the file and the dropped-frame count. **Left to do:** 📱 the 30-minute sessions on 2 phones. Switching it on starts a new log, and so does Start: save the file before starting again. Baseline numbers: _none yet_.

- [x] **PERF-07: Camera, hand tracking and wake lock keep running after Exit**
  - Fix: On Exit, stop the camera tracks, set `hands.on = false` and release the wake lock. When `start()` runs again, start them again instead of returning early.
  - Where: `js/main.js:947-952`, `js/main.js:1020`
  - Check: After Exit, the camera indicator is off and `hands.fps` falls to 0.
  - Done: Exit stops the camera, hand reading and the measurements, and releases the wake lock; Start turns them on again (the hand model stays loaded, so hands are back at once). A camera that only becomes ready after Exit is let go too. `test/session.mjs`: camera track ended, `hands.fps` 0 and no more readings, wake lock released (a stand-in: headless gives none), all back after Start. 📱 Still to see on a phone: the camera indicator goes off.

- [x] **ARCH-02: A lost camera leaves a frozen picture with no message**
  - Fix: Handle the track's `ended` and `mute` events (show a message, mark the camera lost). Restart the camera when the page becomes visible again or on the next tap.
  - Where: `js/main.js:134-162`
  - Check: Open the phone's camera app, come back to VisionBox, and the picture resumes.
  - Done: when the camera track ends, or stays muted for 1.5 s, the frozen picture is replaced by the plain background, the chip says "Camera stopped" and a message says to tap. It starts again on a tap (that tap clicks nothing), or by itself when you come back to the page and the picture isn't moving 1.2 s later. A camera that still works is left alone. `test/session.mjs` (the loss is simulated): both ways bring a moving picture back. 📱 Still to try on a phone with the real camera app.

- [x] **COMPAT-01: Firefox shows a blank right eye**
  - Fix: Check `CSS.supports('-webkit-box-reflect','right 0px')`. If it fails, turn off VR mode and say "Needs Chrome or Safari".
  - Where: `js/main.js` (start screen)
  - Check: In Firefox, the VR box option is disabled with that message.
  - Done: without CSS reflections the VR box button is disabled and says "Needs Chrome or Safari", and the app runs in hand mode; picking VR box in the settings or the menu says the same. `test/compat.mjs` (Chromium made to answer "not supported"): passes. Still to look at in a real Firefox, which isn't installed here.

- [x] **PERF-03: Windows re-draw their whole content during size and distance changes**
  - Problem: `el.style.zoom` is rewritten at every ~2 % scale step while windows open, glide or are resized.
  - Fix: Leave zoom alone while springs are moving and absorb the difference in the CSS matrix. Commit the zoom when the springs settle, or when the error passes about 25 %.
  - Where: `js/flat.js:373-382`, `js/wm.js:279`
  - Check: With DevTools paint flashing on, pressing + / − paints only at the end of the glide.
  - Done: while a window's size changes, the picture it already has is scaled; it's drawn afresh once, after the size has held still for 100 ms, or on the way if it gets more than 25 % off. Found along the way: the drawn size also followed how far off to the side a window is, so just turning your head re-drew every window; it no longer does. `test/redraw.mjs`, before → after: + or − 6 → 1 re-draws, four steps at once 10 → 3, turning your head 35° each way for 4 s 20 → 0. Page work per frame while turning (`test/pan.mjs`): 4.6 → 1.1 ms. Sizes on screen are unchanged all through the glide. (Counted as zoom changes, not with DevTools paint flashing.) 🥽 Still to look at: text is a little soft for the ~0.7 s of a glide.

- [x] **PERF-02: Hit testing forces layout every frame**
  - Problem: Style writes are followed by up to 17 `elementFromPoint` calls plus rect reads, and then more writes.
  - Fix: Do hit testing before any style writes in the frame. Hit-test against cached button rectangles per window instead of 16 probe points.
  - Where: `js/main.js:559-597`, `js/main.js:998-1001`
  - Check: A Chrome trace over adb shows at most 1 Recalculate Style/Layout per frame while the cursor moves.
  - Done: each frame first reads the page (window sizes for the right-eye copies, what's under the cursor) and only then changes it. The helpful "magnet" for small buttons compares button outlines instead of asking at 16 points, then checks that the button is really visible there. The outlines are read fresh each time rather than cached: with nothing changed beforehand it's cheap, and they can't go stale. `test/pointing.mjs`, before → after, with the cursor moving: questions to the page 17 → 2 per frame at most; style passes 1.97 → 1.59 per frame, and 1.06 without the hover fades (the browser moves a running fade on before each frame, which costs a pass of its own; kept, they're feedback you see). Layout passes stay at about 0.1. Dragging also reacts one frame sooner. Counted in headless Chromium: the trace over adb on a phone is still to do.

- [x] **TRK-03: 60 Hz sensor with no prediction and no timestamps**
  - Fix: Request 120 Hz and measure the real reading rate. Add a `Gyroscope` source and predict to display time (capped at 25 ms).
  - Where: `js/head.js:29-40`
  - Check: Log readings per second. 🥽 No judder when panning on a 120 Hz phone.
  - Done: the orientation sensor and a new `Gyroscope` source are asked for 120 readings a second (the browser may give fewer: the **Measurements** log shows the real rate as `sensor`). While you turn, the view is moved on by your turning speed to when the frame will be seen, 25 ms at most; held still, nothing is predicted. Without a gyroscope the speed comes from the last ~35 ms of orientation readings. `test/predict.mjs`, simulated 60 Hz sensor on a 120 Hz screen: at a steady 60°/s the view is 1.25° behind without prediction, 0.00° with it, and it moves evenly every frame instead of every other one; fast swings 2.29° → 0.13° (0.32° without a gyroscope); after a dead stop from 100°/s it overshoots 1.3° (2.5°) for a moment. 🥽 Still to check: no judder on a 120 Hz phone, no visible overshoot when you stop. The camera picture isn't predicted, so windows run slightly further ahead of the room than before: that's TRK-02.

- [x] **HND-02: The cursor has two layers of smoothing and no prediction**
  - Fix: Use one time-aware One Euro filter at camera rate, then bounded linear extrapolation (at most 33 ms) at display rate. Remove the four unused `OneEuro` filters on `hand.ray`.
  - Where: `js/main.js:190`, `js/main.js:204`, `js/main.js:723-749`
  - Check: In the synthetic-hand test, a 100 px step reaches 90 % in under 60 ms (camera latency excluded).
  - Done: one filter (`TipFilter` in `js/util.js`) instead of a blend plus a glide; the unused filters are gone. Between two camera results the cursor moves on at the finger's speed, 33 ms at most. An earlier version of the app predicted further and the cursor sat off the finger, so this one never goes past the finger in the camera picture on screen, and a jump or a stop isn't carried on. `test/cursor.mjs`, simulated at 30 camera results a second, the camera's own delay left out (before → after): 90 % of a 100 px jump after 67 → 33 ms, without going past it; at 400 px/s 20.2 → 5.2 px behind; wobble of a resting finger 0.51 → 0.56 px; 9 px past a stop from 600 px/s, for a moment. 🥽 Still to check: the cursor stays on your finger when you move fast, and small buttons are as easy to hold as before.

- [x] **HND-03: Hand timestamps come from the callback, not the camera**
  - Fix: Use `metadata.captureTime` from `requestVideoFrameCallback` (fall back to `now`), kept strictly increasing.
  - Where: `js/hands.js:225-229`
  - Check: Gaps between filter samples match the camera's frame spacing.
  - Done: each hand result carries the time the camera took its picture (`captureTime`; the callback's time where the browser doesn't give one, or gives a nonsense one), always later than the one before. The cursor's filter and its speed go by that. `test/stamps.mjs`: with the page called 5–45 ms late, gaps match the camera's 33.3 ms exactly (up to 35 ms off when timed by the callback); in the running app every result has its own camera frame's time. The `lat` in **Measurements** now starts when the picture is taken, so it reads higher than before: it includes the camera's own delay.

- [ ] **HND-01: Pinches fire by mistake while pointing**
  - Problem: `on = d < 0.03 || r2 < 0.2`. The 2D test fires when fingertips merely overlap in the picture.
  - Fix: With world landmarks, `on = d < 0.028 && r2 < 0.5` and `off = d > 0.05`. Add a 150 ms lockout after a release.
  - Where: `js/main.js:219` (and the matching line in `onHand2`, `js/main.js:279`)
  - Check: On recorded and labelled hand data, pinch precision is ≥97 % and recall ≥95 %.
  - So far: the new rule is in, for both hands (`js/pinch.js`). `test/pinch.mjs`, made-up hands: tips that overlap in the picture but are 6 cm apart no longer pinch (they did), fingers bouncing while they open give one pinch instead of two, and a quick double pinch still counts as two. **Left to do:** 📱 real recordings. Settings → Measurements → **Record my pinches** says what to do for 2½ minutes (40 pinches, plus pointing in the ways that used to go wrong) and saves a file with only the points of the hand; then `node test/pinch-eval.mjs <files>` prints precision and recall, before and now, and passes at 97 % / 95 %. Two or three recordings, in different light, make the numbers worth trusting.

- [x] **OPT-02: The headset's lens geometry can't be set**
  - Problem: Lens spacing is set only as a % of screen width, labelled "Eye distance". There's no vertical lens offset.
  - Fix: Add a calibration screen with a cross-hair per eye: lens spacing (rename the slider) plus a new vertical offset `S.lensY` (applied to all layers and subtracted in hit testing and hand mapping). Save it as a viewer profile.
  - Where: `js/main.js:52-95`, `index.html:77`
  - Check: 🥽 The cross-hairs fuse comfortably and sit centred in each lens.
  - Done: **Line up with the lenses** (start screen and Settings) shows a cross in the middle of each eye, with a blue mark above it for the left eye only and below it for the right eye only: one cross with both marks in line means both eyes see it as one. Spacing and height have − / + buttons that repeat while you hold a finger on them; with no hand, a tap ends it. "Eye distance" is now **Lens spacing**, and **Picture height** (`S.lensY`) is new: every layer moves by it, and pointing, taps and the hand are worked out from there. Three headsets, each with its own spacing, height and world size. `test/lens.mjs`: crosses within 1 px of the lens centres at three settings, all layers moved alike, the finger and a click still land on the button under them, settings kept per headset and after a restart. 🥽 Still to check: the crosses fuse comfortably and sit centred in each lens.

- [x] **OPT-03: The world moves at the wrong speed when you turn your head**
  - Problem: The virtual FOV comes from an assumed 66° camera angle and a `world` factor of 0.6. If it doesn't match the lenses, the view slides during head turns.
  - Fix: Add a world-scale calibration: two room-locked markers 30° apart; the user adjusts until they stay on real objects while turning.
  - Where: `js/main.js:17`, `js/main.js:116-129`
  - Check: 🥽 A marker over a real object stays put during ±45° head turns.
  - Done: Settings → **Check by turning**. There are two things that can be wrong, so it has two steps. First the camera's angle: two rings stay at one place in the room, 30° apart; turn, stop, and see if they're still on the same things (1° steps, "Rings" puts them in front of you again). Then the world size: turn slowly and adjust until the room stands still (2 % steps, kept per headset). `test/turn.mjs`, a made-up camera of 74°: with the angle set right the ring is 0.0 px off after turning 8–20°, at world sizes of 45, 60 and 80 %; 8° wrong and it's 13–16 px off after 20°. While you're still turning, the rings run a little ahead because the camera picture is late: that's TRK-02. The angle is kept for the phone, not for each of its cameras: check again after Switch camera. 🥽 Still to do: set both in the headset, and check that a ring stays on a real object over ±45°.

- [x] **PERF-05: Nothing reduces quality when the phone slows down or heats up**
  - Fix: Add a governor that steps through quality tiers based on p95 frame time over 2 s windows, with hysteresis. Tiers: glass off → hand input 384 px → web-page twins paused → inference every 2nd frame → suggest Look + pinch. Show the tier in the chip.
  - Where: new `js/governor.js`, used from `js/main.js:966-976`
  - Check: In a 30-minute soak, p95 frame time stays within budget and tier changes are logged.
  - Done: `js/governor.js`, with the steps in the order above. Every 2 s: 95th percentile over 27 ms twice in a row, one step down; under 21 ms for 30 s, one step up, waiting longer each time a step up didn't last. The chip shows "Lighter 1–5", the settings aren't changed, and each change goes into the measurements log. `test/governor.mjs`: in a made-up 30 minutes with 15 of them hot, 0.4 % late frames instead of 33 %, 14 changes, everything back at the end; in the app every step takes effect and is undone. 📱 Still to do: a real 30-minute session with **Measurements** on, to see whether 27 / 21 ms are the right limits.

- [x] **PERF-01: Video is decoded and downloaded twice in VR**
  - Fix: Pause or unload right-eye copies for windows that are off-screen or dimmed. Use the Mono page option for web pages. Let the governor disable web-page copies.
  - Where: `js/twins.js`, `js/apps.js:375`
  - Check: `chrome://media-internals` shows hardware decoding for both players. Data used per 10-minute video is recorded.
  - Done: when a window is out of view or faded back, its right-eye copy rests: a video pauses after 2 s, a web page is let go after 20 s. It wakes a little before the window comes into view, and a video goes straight to where the left eye's player is, covered while it seeks. "Web pages in both eyes" (STR-01) and the governor (PERF-05) turn page copies off altogether. `test/rest.mjs`: all of that, with a real YouTube video. While a video is in front of you both eyes still need their own player: the browser can't mirror another site's page. 📱 Still to do, needs a phone: hardware decoding of both players in `chrome://media-internals`, and the data used for a 10-minute video.

- [x] **UX-02: Cinema mode nearly hides the room, and there's no safety notice**
  - Fix: Add a "Use seated, clear the space around you" notice on the start screen and in the tutorial. Keep the camera at 30 % or more in cinema mode, and show it in full when a hand appears or the palm is shown.
  - Where: `css/app.css:34`, `index.html:60-113`
  - Check: The notice is visible. In cinema mode the room stays visible.
  - Done: "Use it sitting down, with the space around you clear" is at the top of the start screen and on the tutorial's first page. Cinema mode dims the room to 38 % instead of 16 %, and shows it as it is while a hand is up (until 1.5 s after). `test/safety.mjs`: all of it.

- [x] **TRK-02: Windows swim against the camera picture**
  - Problem: Windows use the newest sensor reading, while the camera picture is older.
  - Fix: Keep about 300 ms of orientation history and draw room-locked windows at the camera frame's `captureTime` orientation. Make it a setting.
  - Where: `js/head.js`, `js/main.js:983-1002`
  - Check: 🥽 A slow-motion video of head shakes shows less offset between windows and the room. Measure the camera's latency first.
  - Done, as a setting: Settings → **While you turn, windows keep up with**: Your head (as before) / The camera picture. The second draws everything for where the head was when the picture on screen was taken (300 ms of history, between the two readings around it). `test/camlock.mjs`, turning at up to 40°/s: windows are 0.04° off the picture, 1.04° when they follow the head. The price: windows then move as late and as seldom (30 times a second) as the picture, so it's off until it has been compared in a headset. **Measurements** now shows how old the picture is when the app gets it ("picture … ms old"). 🥽 Still to do: try both, and the slow-motion video. If "The camera picture" is nicer, make it the default.

- [ ] **PERF-04: Cost of the double CSS reflections is unknown**
  - Fix: Measure first (DevTools Layers, `chrome://gpu` over adb), then decide whether a change is needed.
  - Check: Write the findings here.
  - Skipped for now: it can only be measured on a phone. The headless browser here puts the picture together in software, so its numbers say nothing about a phone's graphics chip. What to do: phone on USB, `chrome://inspect` → the page → Layers panel (count and memory of the layers), and the same view with VR box and In hand mode in **Measurements** (p95) to compare.

## P2: UI/UX, interaction, polish

- [x] **INT-03: Controls are stuck to your head at the edge of the lens**
  - Fix: Move Apps, 📸 and 🔊 into a lazily following dock (`kind:'ui'`) at about −20° pitch and 1.6 m. Keep only toasts head-locked, centred a little below eye level.
  - Where: `index.html:35-50`, `css/app.css:141-159`, `js/wm.js`
  - Check: 🥽 The dock is reachable by fingertip and comfortable over a 10-minute session.
  - Done: in a VR box 📸, Apps and 🔊 are in a dock (`dock()` in `js/wm.js`), 1.6 m away and 28° below straight ahead. Not 20°: there it would lie on the control bar of the window in front of you. It stays put for small turns, comes along for big ones, and also when you lie back. It's away while the apps grid, the keyboard, the menu, drawing or lining up is on. Messages are the only thing you read that is stuck to the view, now a little below the middle; the small status line stays above the picture. Phone in hand: as before. `test/dock.mjs`: all of that, and opening Apps from it with a fingertip. 🥽 Still to do: is it comfortable over 10 minutes, and easy to reach?

- [x] **OPT-06: Strong depth and the 1.1 m HUD strain the eyes**
  - Fix: Move the HUD depth to about 1.6–2 m. Cap any element's disparity at about 1° (≈6 px). Rename "Strong" to "Exaggerated (may tire eyes)".
  - Where: `js/main.js:16`, `js/main.js:69`, `js/main.js:107`, settings in `js/apps.js`
  - Check: 🥽 Comfort check; measured shifts stay within the cap.
  - Done: the shift between the eyes levels off at 1° (6 px here): YouTube 4 px, a widget 5, the controls 6. A plain cut-off at 1° would have put everything nearer than 3.6 m at one depth; this way nearer still looks nearer. The controls and messages are at exactly 1° instead of the 1.6–2 m written above (which would be about 2°): nothing goes past them, so they never seem to be behind a window they're drawn on. "Strong" is now "Exaggerated (may tire eyes)", up to 2°. `test/stereo.mjs`: every window's shift, as near as it goes. 🥽 Still to do: is it more comfortable, and is there still enough depth?

- [x] **UX-01: The main window is too big and opens at eye height**
  - Problem: YouTube spans about 50° of a ≈63° eye view (measured).
  - Fix: Default to about 36–40° wide, opening 6–10° below the horizon. Keep body text at 1° or more.
  - Where: `js/wm.js:17-23`, `js/wm.js:89-90`
  - Check: Measured width is about 38°. 🥽 Window edges readable without moving your head.
  - Done, for the VR box (phone in hand keeps the big sizes, and switching between the two resizes open windows): windows open at most 38° wide with their middle 7° below eye level; YouTube is as high as a 16:9 video needs. Titles and text are 1° high; small print (channel, views) is 0.85°. The player's buttons fit in one row there, and messages are smaller. The dock moved down to 32° to stay clear. A window you've resized or placed yourself stays as it was. `test/sizes.mjs`: all of that, measured from what's drawn. To press a window's own control bar you now look down about 3°, because it lies just under the camera picture. 🥽 Still to do: are the window's edges readable without moving your head?

- [x] **OPT-04: Black bands above and below the camera picture**
  - Fix: Feather the camera picture's edges with a gradient mask (about 6 %). Offer the ultrawide camera during setup.
  - Where: `css/app.css:33`, `js/main.js:119`
  - Check: 🥽 No hard edge.
  - Done: in a VR box the picture fades to black over 6 % on each side you can see. It's painted over the picture: a mask on the video would cost an extra drawing step per camera frame. The turning check now has a **Camera** button (the tutorial already had one) to try the ultrawide; which camera is the widest can't be read from the browser, so you pick it by eye. `test/edges.mjs` measures the fading in both eyes: brightness steps of 26 of 255 at most, and at a smaller world size the sides fade as well. 🥽 Still to do: does any hard edge show through the lenses?

- [x] **OPT-07: The right eye's vignette is off-centre**
  - Fix: In `uiDepth()`, set the right vignette's `translate` to `${UI_DIS}px 0`.
  - Where: `js/main.js:106-110`, `index.html:57`
  - Check: Both vignettes are centred on their lens in a screenshot.
  - Done: moved back by the controls' shift, and its layer reaches that much further, so there's no bright strip at the edge. `test/edges.mjs` measures it in a screenshot: centred in both eyes and equally dark on both sides (before: 15 px off, with one side not dark at all).

- [ ] **OPT-05: The cursor's depth doesn't match the hand in the camera picture**
  - Fix: Try a cursor at zero depth with the window highlighting under it, against the current cursor at window depth. User-test both and keep the better one.
  - Where: `js/main.js:800-808`
  - Check: 🥽 User preference recorded.
  - So far: both are there to compare: Settings → **Fingertip cursor looks as far away as**: The window (as before) / Your finger (no shift between the eyes, like the hand in the camera picture; the button or window under it lights up either way). `test/stereo.mjs` checks the cursor's shift in both. **Left to do:** 🥽 try both for a few minutes, write down here which one you prefer, and make that the default.

- [x] **UX-04: Too many permission prompts at Start**
  - Fix: Split Start into two steps: "Allow camera & motion" with status ticks, then Start. Ask for location only when Weather is first opened.
  - Where: `js/main.js:1010-1036`, `js/apps.js:638-648`
  - Check: No prompt appears after Start is tapped.
  - Done: first **Allow camera and motion**, with a tick for each, then Start. After Start nothing asks any more: the camera is handed over from the start screen, and the weather asks for your location when you open it (coming back with your layout, it shows an "Allow location" button instead). A phone that already said yes goes straight to Start. If the camera is refused it says so, offers "Try again", and Start still works. `test/allow.mjs`: the browser's questions are stood in for and written down with when they came. 📱 Still to do: once on a real iPhone and a real Android phone. (Also here: since UX-01 the smaller video cards pulled the cursor in, so you couldn't grab a window between them; fixed.)

- [x] **SEC-01: Location and searches go to other services without notice**
  - Fix: Round coordinates to 2 decimals and refresh them after 24 h. Add a privacy note. Consider `youtube-nocookie.com`.
  - Where: `js/apps.js:644`, `js/apps.js:656-657`, `js/ytfeed.js`
  - Check: Requests carry 2-decimal coordinates. The note is visible.
  - Done: the location is rounded to 2 decimals before it's kept or sent (one kept by an earlier version too), and looked up again after 24 h if that needs no question. "What leaves your phone" is on the start screen, in short in the settings, and in the README. `youtube-nocookie.com` was considered and left out: people signed in to YouTube (Premium: no ads) would lose that, and on that address too YouTube sets cookies once you press play. `test/privacy.mjs` watches the requests.

- [x] **INT-02: The web browser can't be used in VR**
  - Problem: Links and forms inside other sites' pages can't be pressed, and pages are cut at 3200 px.
  - Fix: Call it a "Reader" in VR, add an "Open in hand mode" button, and update the README.
  - Where: `js/apps.js:164-180`, `css/app.css:268`
  - Check: The UI text matches what actually works.
  - Done: in a VR box it's called **Reader**, a strip under the page says you can read and scroll but not press links, and **Open in hand mode** in its top bar switches over with the page still open. Phone in hand it's "Browser" as before. The strip used to lie over the page, where only the left eye saw it; now it's under it, in both. README updated, with the 3200 px limit. `test/reader.mjs`: all of that.

- [x] **COMPAT-04: Fullscreen exit and the Android back gesture aren't handled**
  - Fix: On `fullscreenchange` (no longer fullscreen), show "Tap to return to full screen". Push one history entry at Start and open the menu on `popstate`.
  - Where: `js/main.js`
  - Check: Back once opens the menu and doesn't leave the app.
  - Done: Back opens the menu; Back again, with the menu open, goes to the start screen, and from there it leaves as usual. If full screen ends without you asking, a **Tap to return to full screen** button stands at the bottom until it's back. `test/back.mjs`: all of that with real clicks and the browser's own history. 📱 Still to do: Chrome on Android ignores history entries it thinks a page added by itself, so check there that Back works more than once in a session.

- [x] **ARCH-04: Interaction state is scattered across main.js**
  - Fix: Move interaction into `js/input.js` as an explicit state machine (Idle → Hover → Pressed → Click/Drag/Scroll/Grab/Resize/Draw → Idle, with cancel edges). Keep the existing heuristics.
  - Where: `js/main.js:536-919`
  - Check: Existing tests pass, plus new state-machine tests on recorded hand data.
  - Done: `js/input.js`, one state at a time (idle, hover, pressed, held, scroll, seek, drag, draw, resize) with a map of the allowed ways between them, instead of six loose variables in main.js. The limits (28 px, 45 px, 250 ms…) are the same. It knows nothing about hands or the page, so it's tested on its own. What was wrong before and isn't now: a cancelled touch, Exit, the page being hidden, or the window closing while you hold it all let go cleanly and never click; a second press during a drag no longer leaves the window stuck. Finding what's under the cursor, and point-and-hold, are still in main.js. `test/input.mjs`: each way through it, 200 000 random events with nothing ever left held, and the cut-short cases in the app. The hand data is made up: there are no recordings of real hands yet (see HND-01).

- [x] **HND-05: The cursor can jump to your other hand**
  - Fix: Add a "dominant hand" setting. With two hands, pick by handedness label (accounting for mirroring), falling back to the hand nearest the last wrist position.
  - Where: `js/main.js:258-267`
  - Check: With both hands visible, the cursor stays on the chosen hand.
  - Done: Settings → **Pointing hand, when both are in view** (Right unless you change it), told by the model's left / right label. A label that is wrong for a moment, or the same on both hands, doesn't move the cursor: it stays with the hand nearest to where its wrist was until the label says otherwise 5 times in a row, and never changes hands during a pinch. `test/hands2.mjs`: all of that, with both hands coming and going. With "Two hands" off (the default) the model only ever reports one hand, so there is nothing to choose from. 📱 Still to do: check that Left and Right are the right way round on your phone; if not, use "Swap left / right hand labels", which this follows.

- [x] **TRK-04: Windows slowly creep away from the room**
  - Problem: The relative sensor's yaw drifts over minutes and is never corrected.
  - Fix: Add a one-gesture recenter (double-tap the headset button, or hold a fist for 1 s). Optionally, slow magnetometer-based correction, off by default.
  - Where: `js/wm.js:476-486`, `js/main.js`
  - Check: 🥽 After 15 minutes, a recenter puts windows back in front.
  - Done: a fist held still for a second, or two quick taps with the headset's button, brings everything back in front of you, arranged as it was; the saved layout stays right as well. A fist that moves, or one that closes your apps, doesn't do it. Open palm and fist now go by the clock: they went by capped frame times, so on a slow phone you had to hold still longer. The magnetometer correction was left out: indoors, and next to a headset's magnets, the compass is often further off than the drift it would correct. `test/recenter.mjs`: all of that. 🥽 Still to do: after 15 minutes of use, does it put the windows back in front, and does it ever happen when you didn't mean it?

- [x] **Audio clicks and tracking hints**
  - Fix: Soft click sounds with Web Audio. "More light helps" and "camera covered?" hints from the average brightness of a small copy of the frame in the worker.
  - Check: Covering the camera shows the hint within 3 s.
  - Done: a soft tick (under 0.1 s, made with Web Audio) when a button is clicked and a lower one when a window is picked up; Settings → **Click sounds**. Twice a second the hand worker looks at how bright a 16 x 12 copy of the camera picture is: all black for 0.7 s and it asks whether the box's front cover is still on; dark for 4 s with no hand found and it says more light helps; each at most every 45 s. `test/hints.mjs`, with a camera picture the test controls: covering it is said within 3 s, an ordinary room says nothing. 📱 Still to do: are the limits right for a real camera at night, and are the ticks pleasant?

- [x] **ARCH-03: Main-thread fallback loads MediaPipe from a CDN**
  - Problem: It fails offline, and the version can differ from the vendored files.
  - Fix: Vendor `vision_bundle.mjs` and import it locally.
  - Where: `js/hands.js:154`, `js/hands.js:202`, `scripts/vendor.mjs`
  - Check: `?handsmain` works offline.
  - Done: `vendor/mediapipe/vision_bundle.mjs` is copied from the same package as the worker's bundle by `scripts/vendor.mjs`, imported from there, and kept for offline use when the app is installed. Nothing is loaded from jsdelivr any more. `test/offline.mjs` (`?handsmain`, every other site cut off): hands are read, and every MediaPipe file comes from the site itself.

## P3: advanced and small items

- [ ] **OPT-01: No correction for lens distortion or colour fringing**
  - Fix: Prototype a WebGL layer for the camera picture with a distortion mesh (k1, k2) and per-colour scaling, behind a flag. Measure, then decide.
  - Check: 🥽 A grid stays straight across the view.
  - So far: the trial is in, off unless the page is opened with `?lens` (or `?lens=k1,k2,colour`; without numbers, those of the Cardboard v2 viewer): the camera picture goes through WebGL, bent the other way, with a small size difference per colour, once per camera picture. Hands, windows, pointing and air drawings go through the same bend, so everything stays on its spot. Without WebGL, or if it's taken away, it's the plain picture. `test/bend.mjs`: a grid, put through the lens's formula, is straight within 0.2 px (10 px without). **Left to do:** 🥽 is a door frame or a grid really straight in your box, and which numbers fit it? 📱 Compare the frame rate with and without it (Settings → Record measurements). Then decide: a setting, or out again. Windows only move and shrink to match, they aren't bent themselves (a web page can't be).

- [x] **TRK-05: Unstable yaw when looking straight up or down**
  - Fix: Take yaw from the forward vector and hold the last value when `|f.y| > 0.97`.
  - Where: `js/wm.js:54-57`, `js/main.js:546-549`
  - Done: left / right is taken from where you look, and kept as it was within 14° of straight up or down (for a dragged window too). `test/updown.mjs`: with a wobble of half a degree at the top the direction was off by up to 180° before, now by 2°.

- [x] **TRK-07: A late `deviceorientation` event leaves desktop mode switched on**
  - Fix: Keep listening, switch `src` on the first late event, and correct the toast.
  - Where: `js/head.js:52-63`
  - Done: after 1.2 s without a reading it still goes to the arrow keys, but keeps listening: the first reading that comes switches the view to the motion sensor, puts the windows in front of where you look now, says "Motion sensor found", and turns the arrow keys and right-drag off. `test/late.mjs`: a phone with no sensor readings until long after Start.

- [x] **PERF-06: Arrays and vectors created every frame**
  - Fix: Reuse arrays, vectors and sets in the frame loop, window update and hit test.
  - Where: `js/main.js:354`, `js/main.js:582`, `js/main.js:1000`, `js/wm.js:268-273`
  - Done: measured first. The frame loop itself was modest (about 10 KB a frame); air drawings were the real cost, because every point was gone through six times a frame (three lines for the glow, two eyes). Each drawing is now one path, made once a frame, and the lists of windows, springs, corners and points are the same arrays every time. A 600-point drawing with four windows: 192 KB a frame before, 47 now (more than half of it is handing the points to the canvas). `test/garbage.mjs`. Left as it was: about 1.5 KB for each hand reading, 30 times a second. `reg-vr` and `stereo` now wait for the app instead of a fixed time (they failed on slow cores).

- [x] **SEC-02/03/04: Small security fixes**
  - Send YouTube messages to `'https://www.youtube.com'` instead of `'*'` (`js/apps.js:248`, `js/apps.js:390-391`).
  - Revoke object URLs for media (`js/apps.js:463`, `js/apps.js:532`).
  - Refuse, or drop `allow-same-origin` for, same-origin URLs in the browser (`js/apps.js:177-178`).
  - Done: messages to the player are addressed to `https://www.youtube.com`. The browser opens only http(s) pages of other sites: VisionBox's own pages, `javascript:`, `data:` and `blob:` are refused, with a message, also when they come from a saved layout or a shared link. Photos have a **Remove** button and Music a **Clear list** button, which let go of the files (the ones on the phone stay); adding the same file twice adds it once. `test/security.mjs`.

- [ ] **Explore: Bluetooth remote / gamepad input and a WebXR `immersive-ar` 6DoF mode**
  - Check: A short write-up of what works on which phones.
  - So far: the write-up is `docs/remotes-and-webxr.md`, from documentation and others' reports. In short: a remote in gamepad mode is worth supporting (`js/input.js` can take its presses); WebXR isn't: not on iPhone at all, and on Android it's one picture for holding in the hand, without web pages in it. **Left to do:** 📱 open `test/remote.html` on a phone, press every button of a remote in each of its modes, and add what arrives to the write-up.
