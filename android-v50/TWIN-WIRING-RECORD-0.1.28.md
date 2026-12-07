# Shadow Twin 0.1.28 — WIRING RECORD (Merlin, final checker, 2026-12-02)

Base: Claude's 0.1.27-twin tree + ChatGPT's 0.1.28 source patch (compass tracker,
yaw-wrap fix, heading publication fix). This pass closes the loop both of them
left open, at Mar's order: lookers establish the relationship → the twin holds
the shadow → Ethel flies FROM the shadow, phone in pocket included.

## What was wired

1. **Look-back correction (the part that was math in a drawer).**
   `DroneTwin.tick()` now starts `PhoneEye` while airborne and feeds every
   fresh phone-end sighting (`VisualTether.phoneSighting()`, new accessor)
   through `TwinVision.observe()` into `DeadReckoner.correctBearing()` and,
   when the speck is big enough, `correctRange()`, anchored at the phone's
   live GPS. Gates: sighting fresh, GPS fresh (<15 s), compass fresh (<2 s),
   compass accuracy not "unreliable" — any gate fails, no correction lands
   and sigma keeps growing honestly. `TwinState` now publishes
   `visionCorrections` / `visionLive`.

2. **TwinVision.kt (new, pure Kotlin).** Pinhole geometry: bearing = phone
   heading + atan(errX · tan(hFov/2)); range = effective drone size /
   apparent angular size, bearing-only below sizeRatio 0.01, range sigma a
   fat 40% until calibrated. Compass sigma by OS accuracy (5°/8°/12°).

3. **Distance calibration.** "Calibrate the twin at 3 metres" (or feet) with
   the phone eye holding the drone at a known distance solves the range size
   scale (`TwinVision.solveSizeScale`), stored on DroneTwin across restarts.

4. **TwinPilot.kt (new) — closed-loop flight from the pin.** Voice commands:
   "hold the pin", "return on the pin", "stop pin". Modes: HOLD at the
   arming point, RETURN to the pin's start point. Stick maths is
   `TwinControl.sticksTo()` (pure): world error rotated into the body frame
   by the exact inverse of the twin's own step rotation; P-control, capped
   at 35% stick, 1.2 m/s max close, arrival radius 0.8 m, yaw held.

5. **The refusal gate (TwinControl.refusal).** Arming refuses — in words —
   when the pin is not running, the drone is not airborne, the pin is stale
   (>1.5 s), or sigma exceeds 6 m (8 m mid-flight). Per-tick gates also yield
   to missions, Follow Me, link/family change, Tello telemetry staleness,
   the 30% battery floor, and a 90 s run limit. Release zeroes sticks first.
   Dashboard hover and EMERGENCY paths now also release TwinPilot.

6. **Version bumped for real:** versionCode 47, versionName
   `1.4.26-fleet.0.1.28` (the 0.1.28 patch tree still called itself 0.1.27).

## Verified here (Merlin's bench)
- All new pure maths compiled with the real Kotlin 2.0.21 compiler and run:
  24/24 harness checks pass — bearing centre/edges/wrap, compass-refusal,
  calibration round-trip to a known 3 m, stick rotation in all four
  heading/target quadrants, arrival/cap behaviour, every refusal branch,
  and an end-to-end correction pulling a wandered pin (15 m east lie) back
  toward the truth with sigma shrinking. JUnit versions of these tests are
  in `app/src/test/.../TwinVisionTest.kt` for the Gradle run.

## NOT verified — read this before flying
- **No Gradle compile of the full app was possible on the checker's box**
  (same wall ChatGPT hit). The Android-touching files were written against
  the tree's real APIs and read back, but the first full compile belongs to
  the compile seat (Manus). Expect at most small import/typo fixes there.
- Tello speed units/axes and LH-X/KY stick gains are STILL unverified —
  the 10 m out-and-back log flight tunes them (twin_log.csv).
- Range-from-size is a close-in sense until calibrated; bearing is the
  long arm. Phone camera capture must be ON for the phone eye to see.
- Pilot stick override on the LH-X/KY lanes is not source-tagged in the
  lane managers, so TwinPilot cannot see a manual grab there — voice
  "stop pin" / hover / land and the gates are the guard on those lanes in
  v1. On Tello, telemetry staleness gates the loop.

## Files changed vs the 0.1.28 patch tree
Modified: `app/build.gradle.kts`, `data/nav/DroneTwin.kt`,
`data/vision/agent/VisualTether.kt`, `ui/dashboard/MasterDashboardActivity.kt`.
New: `data/nav/TwinVision.kt`, `data/nav/TwinControl.kt`,
`data/nav/TwinPilot.kt`, `app/src/test/.../TwinVisionTest.kt`, this record.
Nothing else touched.
