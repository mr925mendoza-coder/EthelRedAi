# JOIN RECORD — Fleet 0.1.23 (Merlin, at the owner's order 2026-11-30)

The owner handed back BOTH zips and ordered them joined into one V23 with
everything good from both. The join was done by full recursive diff of the
two uploaded packages, not by assertion:

## Diff result (0.1.21 CALIBRATE+FOLLOW vs 0.1.22 TILT REWORK)
- Files differing: build.gradle.kts (version only), DroneCamera.kt,
  WifiUavPilotManager.kt — in every case the 0.1.22 version carries the
  0.1.21 content PLUS the tilt rework (0.1.22 was built on the 0.1.21 tree).
- The ONLY file present in 0.1.21 and missing from 0.1.22 was its own record,
  CALIBRATE-FOLLOW-RECORD-0.1.21.md. It is restored in this package.
- No code from 0.1.21 was lost. Nothing else differed across 360+ files.

## What 0.1.23 therefore contains
From 0.1.21: CALIBRATE GYRO button on the AI controller (LH-X real gyro
calibration; Tello answers honestly), full button-wiring audit (no dead
handlers), FOLLOW ME auto-vision (auto-acquire on activation, distance
keeping on, no record/photo activation needed).
From 0.1.22: the tilt rework — HELD tilt state on the Wi-Fi UAV lane (bits in
every packet >=600 ms per tap, full-rate stream ground or air), tiltRelease on
stick centre, and the KY bench branch honestly relabelled LENS SWITCH.
Plus everything beneath both: 0.1.19 capture button + FleetMode, 0.1.17 KY
frame door, 0.1.15 record surfaces, 0.1.14 vision wiring, 0.1.10 command
core, 0.1.9 UI fixes.

versionCode 42 / versionName 1.4.26-fleet.0.1.23.
Source-level join, verified inside the sealed zip. NOT compiled — Claude's
seat compiles; the owner's tap-test + props-off tilt bench are acceptance.
