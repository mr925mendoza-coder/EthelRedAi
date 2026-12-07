# Fleet 0.1.26 — THE STRING (visual tether)

**Version:** versionCode 45 / 1.4.26-fleet.0.1.26, package `com.aztlan.ethelredai.fleet`.
**Built on:** the 0.1.25 wired tree (itself the Manus-compiled 0.1.24 tree). Nothing
of Claude's removed or altered; the FollowMe edits are two marked additions on
top of the 0.1.21/0.1.24 behaviour.

## The owner's design (stated 2026-11-30, his words in substance)

The drone has a camera and follows the pilot; the phone has a camera too, and
when the pilot looks back at the drone, the phone watches the drone. Two
cameras watching each other across the same gap make two points — and two
points make a line: a tether, a string, a physical string besides the radio
links the system already has.

Display rule, same breath: **the pilot does not need to see what the phone
sees — only the computer does. The pilot's screen shows what the DRONE sees.
The AI is the one that needs both feeds.** The phone feed is therefore
machine-only in this build: measured in memory, never rendered.

## What was wired

1. **`VisualTether.kt` (NEW, pure Kotlin, no Android)** — the geometry of the
   string. Takes both ends' sightings (centre error + size ratio) and holds
   the tether state: BOTH / DRONE_END / PHONE_END / LOST, with a freshness
   window (1.5 s). In BOTH it CROSS-CHECKS: facing each other, the person's
   offset in the drone frame and the drone's offset in the phone frame must
   oppose (sum near zero within slack) — agreement means the string is true;
   disagreement is surfaced, not hidden. In PHONE_END it offers FollowMe a
   re-acquire yaw hint (the opposed phone-end error). Pure geometry,
   unit-testable, identity-free.

2. **`PhoneEye.kt` (NEW)** — the phone end of the string. Reads the phone's
   own camera through the existing PilotEyes door (AgentVision capture keeps
   the newest phone frame; its toggles are its own). ~5 Hz on a 160-px
   working copy; frames decoded in memory and dropped, never displayed.
   The drone-spotter is FollowMe's Spotter method turned around: connected
   high-contrast compact blobs in a drone size band against the frame median,
   then grey-template tracking between ticks (the built-in Tracker's method).
   Two hits in a row before the end counts as held — the auto-lock discipline.
   If the phone capture is off, the phone end simply never holds and the
   string runs drone-end only, exactly as 0.1.24 did.

3. **`LocalVisionAgent.kt` (additions only)** — `start()` resets the tether
   and starts PhoneEye; `stop()` stops PhoneEye and clears the drone end.
   `noteTetherDroneEnd()` publishes this agent's person sighting into the
   tether (bookkeeping only — steering untouched). `tetherLine()` and
   `tetherReacquireYaw()` expose the state to FollowMe.

4. **`FollowMe.kt` (two marked additions)** —
   (a) every loop tick publishes the drone end into the tether;
   (b) in the lost-the-pilot branch: when the drone eye has lost the pilot
   but the PHONE end still holds the drone, the follow no longer hovers
   blind — it yaws by the tether's re-acquire hint toward where the pilot
   must be standing (he is looking at the drone; that's how the phone sees
   it), and says so in the event line. The lost-clock still runs: if neither
   end re-locks, the follow ends exactly as before. No other behaviour
   changed; agent steering, blob steering, sweep, gates all as 0.1.24.

## Compile state — stated plainly

- `VisualTether.kt` + `ByteTracker.kt` + `CameraMotion.kt` +
  `GeoTemporalLog.kt` compiled CLEAN with the real Kotlin 2.0.21 compiler —
  zero errors, classes emitted.
- `PhoneEye.kt` and the `LocalVisionAgent.kt` / `FollowMe.kt` additions are
  Android-bound (Bitmap / PilotEyes / coroutines) and were NOT standalone
  compiled; they follow the tree's own existing patterns (Spotter blob scan,
  grey template, CaptureBus/PilotEyes reads). **This package is SOURCE.**
  Full app compile is the compiler seat's job, as with 0.1.25.

## Honest limits

- The phone end needs the AgentVision phone-camera capture ON (its own
  toggle on the dashboard) and the phone pointed at the drone. Pocketed
  phone = DRONE_END state = 0.1.24 behaviour. Nothing pretends otherwise.
- The drone-spotter is a contrast-speck hunter, not a learned detector —
  first wiring of the phone end. Busy backgrounds can fool it; the
  two-hit rule and the cross-check are the guards, and the tether reports
  disagreement out loud instead of steering on it.
- The re-acquire hint steers the SEARCH only. It never translates the
  drone, and it dies with the same lost-clock as before.
