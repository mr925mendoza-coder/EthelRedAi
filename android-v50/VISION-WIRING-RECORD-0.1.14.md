# VISION WIRING RECORD — Fleet 0.1.14 (Merlin, from the owner's order, 2026-11-30)

Owner's order: tie the AI's eyes together on the app side — the phone camera made
smart (identify / describe / read), the screen seeing, and the drone cameras —
bound to whichever pilot is active, on BOTH lanes (Wi-Fi UAV and DJI Tello).
Plus: photo + record from OUR side on every controller (manual and AI), saved
straight to the phone gallery. "Don't leave nothing not wired in."

Built ON Claude's 0.1.13 "vision" build — his seat's work, on the owner's
assignment: the AgentVision eyes, the terrain package, FleetHub, and the
compiled, checksum-verified APK. This record is the add-on layer on top of his
build, nothing in his layer changed or removed.

## What Claude's 0.1.13 layer already wires (verified in his source)
- Drone eyes: VisionFrameSource.latestJpeg() serves the Wi-Fi UAV frame or the
  Tello tile grab; the dashboard's look path calls
  GeminiCoreClient.sendMasterCommandWithImage (Gemini 3.5 Flash Lite, per-look
  stills, 40/session cap). MissionLook and FollowMe use the same source.
- Record/photo: DroneCamera PHOTO/REC chips sit on both the dashboard camera
  strip and the manual controller overlay; voice commands route through
  DroneCamera.handleCommand. CameraMedia saves via MediaStore to the shared
  gallery — Pictures/ETHELREDAI and Movies/ETHELREDAI (Android 10+). Our-side
  capture from the incoming feed; the drone's cooperation is not required.
- Phone camera + screen: the AgentVision module (from Ai Super Vision v2,
  scanned read-only per clone-only law — the original is untouched) captures
  phone camera (CameraCapture/CameraX) and screen (ScreenCaptureService /
  MediaProjection) into CaptureBus, reachable from the AI VISION rail button.

## The add-on wiring in 0.1.14 (Merlin's seat: add on, per the owner's ruling)
The one seam left open in 0.1.13: the pilot brain never read the phone/screen
frames in CaptureBus. Closed here:
1. NEW data/vision/PilotEyes.kt — a bridge that collects CaptureBus.frames for
   the life of the process and holds the newest phone-camera frame and newest
   screen frame. Started from the dashboard (LaunchedEffect).
2. VisionFrameSource — new eyes: latestPhoneJpeg() / latestScreenJpeg(), and
   routing intents: wantsPhone() ("my camera", "around me", "through the
   phone"...) and wantsScreen() ("my screen", "read this", "on my screen"...).
   Unmarked look requests stay on the active pilot's drone camera, as before.
3. Dashboard look path — picks the eye the pilot's words mean; the drone-link
   gate no longer blocks phone/screen looks; a missing eye answers honestly
   ("Open AI VISION and start the camera/screen share") instead of failing
   silently; the look is labeled by eye in the prompt.
4. GeminiCoreClient.sendMasterCommandWithImage — new overload taking the eye
   name, so the model is told which eye it is looking through (drone camera /
   phone's own camera / phone's screen). The original signature delegates to it.
5. Version: 1.4.26-fleet.0.1.14, versionCode 33.

## Honest limits (read-verified, NOT compiled, NOT run)
- The phone/screen eyes run when the pilot starts them in AI VISION (Android
  requires the camera permission and the MediaProjection consent tap — the OS's
  taps, not app gates). Once started, frames flow to the pilot brain on their own.
- KY UFO door: its frames never reach the app (ExoPlayer view), so no look and
  no our-side record on that door — same limit as the 2026-11-29 record spec.
  Both ordered lanes (Wi-Fi UAV, Tello) are covered.
- Compile + the owner's tap-test are the acceptance checks, as always.

---

# ADDENDUM — 0.1.15: record/photo surface completion (owner re-stated the order)

The owner re-stated the record order: BOTH lanes (Wi-Fi UAV + DJI Tello), ALL
controllers (manual and AI), our-side capture regardless of the drone, saved
directly to the phone gallery. Surface-by-surface audit of 0.1.14:

- Engine (DroneCamera + CameraMedia): COMPLETE for both ordered lanes.
  takePhoto grabs the incoming feed (Tello live-view still / Wi-Fi UAV decoded
  frame); startVideo records the incoming stream our-side (Tello H.264 tap /
  LH-X frame recorder). Saves via MediaStore to the shared gallery:
  Pictures/ETHELREDAI, Movies/ETHELREDAI. The drone's say-so is never asked.
- Dashboard camera strip: PHOTO/REC present. AI panel (BottomFlightPanel):
  the same strip rides it whenever a link is up. Manual overlay
  (ManualControlOverlay): PHOTO/REC present.
- Pilot seat (PilotActivity): WAS MISSING — no camera buttons at all.
  FIXED in 0.1.15: PHOTO and ● REC / ■ STOP buttons in the top bar, wired to
  DroneCamera.takePhoto / toggleVideo, with the camera message line under the
  status. On the Tello lane this captures and records; on the KY lane the
  engine answers honestly (its frames never reach the app).
- KY door remains the one honest limit, as in the 2026-11-29 record spec.

Version: 1.4.26-fleet.0.1.15, versionCode 34. Read-verified, not compiled.

---

# ADDENDUM — 0.1.16: reconciliation with the 1.4.26 zip + eye fixes

- Reconciled Fleet-new against ETHELREDAI_Fleet-1_4_26 (0.1.13 vision). Fleet-new already
  contains all of it; the only differences were the 0.1.14/0.1.15 add-on files. Nothing to merge.
- PilotEyes now keeps raw JPEG bytes (no per-frame bitmap decode); decoded only on a look.
- Fixed: a switched-off phone camera / screen share kept serving its last frame, so the
  "eye is off" answer never fired. Frames now clear when CaptureBus reports the eye inactive.
- Removed an unused kotlinx.coroutines.flow.collect import.
- Version: 1.4.26-fleet.0.1.16, versionCode 35. Read-verified against CaptureBus/VisionFrame
  signatures. NOT compiled (no Android SDK/network in this environment), NOT run on a phone.

---

# ADDENDUM — 0.1.17: every lane readable from OUR side (KY lane closed)

Owner's rule: whatever drone/lane is connected, the app sees the feed, so photo, REC and
the AI look all happen on our side regardless of the drone. Original ETHELREDAI v1.4.26 source
reviewed: its KY lane was a PlayerView (frames unreachable) — the one gap.

- KyUfoVideo now draws ExoPlayer into our OWN TextureView (setVideoTextureView) and registers
  it as VisionFrameSource.kyGrab. The player lets go of the RTSP stream on ON_STOP and retakes
  it on ON_START (drone RTSP serves one viewer; dashboard and pilot seat both host the view).
- VisionFrameSource.liveFrame(): ONE door for the current picture from Wi-Fi UAV / KY / Tello.
  Used by the AI look (latestJpeg), DroneCamera photo + record, and Follow Me.
- DroneCamera: takePhoto and startVideo work on the KY lane (video recorded by sampling the
  TextureView ~15 fps into BitmapMp4Recorder; saved to the gallery like the other lanes).
  Link-loss auto-stop now counts the KY link.
- Dashboard main camera now shows the KY feed (it previously fell through to the Tello view).
- Limits: the KY video view must be on screen to grab/record (same rule as Tello's CAMERA view).
  Recording is silent video. NOT compiled, NOT run on hardware.
- Version: 1.4.26-fleet.0.1.17, versionCode 36.

---

# ADDENDUM — 0.1.18: capture button on every controller (tap = photo, hold = record)

Owner's order: every controller configuration, manual and AI, gets ONE button — tap takes the
picture, press-and-hold records until released.

- NEW ui/components/CaptureButton.kt: CaptureButton (touch) + CaptureHold (game controller).
  Tap (<450 ms) = DroneCamera.takePhoto. Hold = DroneCamera.startVideo; release = stopVideo
  (also stops cleanly if the screen is left mid-hold). If a recording is already running, a tap stops it.
- Placed in: CameraStrip (used by the MANUAL controller overlay AND the AI panel, BottomFlightPanel)
  and the PilotActivity top bar. Old PHOTO / REC chips kept beside it.
- Game controller: R1 = same tap / hold rule (MasterDashboardActivity onKeyDown/onKeyUp). Camera-only:
  bypasses the flight-button gate and does not abort a running mission.
- Works on all three lanes (Wi-Fi UAV, KY, Tello) through the 0.1.17 liveFrame() path.
- NOT compiled, NOT run on a phone. Hold-to-record on KY needs the KY video view on screen.
- Version: 1.4.26-fleet.0.1.18, versionCode 37.

---

# ADDENDUM — 0.1.19: SOLO PILOT / FLEET switch

Owner's order: fly a single drone from whichever lane is connected, and have a button to
activate the fleet (orchestrator) and one for solo pilot, in settings / the multi-pilot area.

- NEW data/fleet/FleetMode.kt: FlightMode {SOLO, FLEET}, remembered across launches, default SOLO
  (only one radio exists today). promptLine() tells the AI which mode is active.
- Dashboard: FlightModeBar (SOLO PILOT / FLEET buttons + lane label) sits above the node strip.
  SOLO hides the four node tabs; the one drone flies on whichever lane is connected (Wi-Fi UAV,
  KY, Tello) through the existing MANUAL / AI controls. FLEET shows the four node tabs.
- Settings (the SETTINGS rail button): "Flight mode" SOLO PILOT / FLEET at the top of the dialog,
  takes effect immediately.
- Switching to SOLO only zeroes the sticks of any hand-flown node other than node 1 (no landing).
- Honest limit: FLEET still has one real radio; nodes 2-4 stay NO RADIO. The mode switch does not
  create multi-drone flying by itself. NOT compiled, NOT run on a phone.
- Version: 1.4.26-fleet.0.1.19, versionCode 38.

---

# ADDENDUM — 0.1.20: AI controller ARM + takeoff, hands-free voice (from the owner's field test of 0.1.19)

Owner (0.1.19 compiled): AI controller has a takeoff button but no ARM button, takeoff did nothing,
and the mic / speaker needed tapping to talk. Fixes:

- ARM button on the AI panel (tap). Shows ARMED ✓ once armed. Once armed (or on the KY lane, which has
  no arm step), TAKEOFF is a plain tap; not armed yet, the old HOLD 1.5 s still arms + takes off in one go.
  (The old panel only had the hold button, so a quick tap did nothing and printed nothing.)
- New AI action ARM (FlightAction.ARM) for the AI's own words ("arm", "unlock the drone"): queued for
  the pilot's CONFIRM on the ground like takeoff. Tello = command mode, LH-X = unlock, KY / MAVLink say
  honestly that there is no separate arm step.
- Results of ARM / TAKEOFF / confirmed AI actions are shown AND spoken in AI mode.
- Hands-free voice in AI mode: she listens on her own, answers out loud, stops listening while she talks
  (so she does not hear herself), and starts listening again. Mic button = mute / unmute the hands-free
  mic; speaker button = mute her voice. Entering AI mode turns her voice on. Silence is not an error.
  After 3 real recognizer errors (for example the drone Wi-Fi has no internet) it pauses and says so.
- Limits: Android's speech recogniser needs internet; the system "listening" beep may sound on each restart.
  NOT compiled, NOT run on a phone. Version: 1.4.26-fleet.0.1.20, versionCode 39.
