# CALIBRATE + FOLLOW AUTO-VISION + BUTTON AUDIT — Fleet 0.1.21 (Merlin, owner's order 2026-11-30)

Built on Claude's 0.1.20 (checksums verified: APK e6c21e04, zip b2567128; his 0.1.20
added the ARM intent). Three orders from the owner:

## 1. CALIBRATE button on the AI controller
- BottomFlightPanel gains "◎ CALIBRATE GYRO" under the camera strip (shown when a
  link is up); its result lands in the panel's message line.
- ActiveDrone.calibrateGyro(): LH-X77PRO (either door) runs the drone's own
  gyro-correction command (WifiUavPilotManager.calibrate(), manual 5.2 — level, on
  the ground, fast-flash-then-solid; refused while flying/landing).
- Tello: DJI gave it NO IMU calibration command (the app's own TelloKnowledge card
  says so) — the button answers that honestly: land it, power-cycle on a level
  surface, it self-levels at boot. No fake calibration.

## 2. Button audit (owner: "make sure all the buttons are actually wired correctly")
Grepped every UI surface for empty handlers and traced the AI panel end to end:
- The ONLY empty onClick handlers in the whole UI are the two mode buttons in
  AgentSelectionDialog for the mode ALREADY selected (SOLO PILOT while solo,
  FLEET while fleet) — pressing the current mode's button is a no-op BY DESIGN;
  the other mode's button is live. Not dead buttons; left as-is and noted here.
- AI panel (BottomFlightPanel): LAND / EMERGENCY / RTL / ARM / TAKEOFF (tap when
  armed, hold otherwise) / PHOTO / REC / TILT / BENCH / mic / SEND / speaker /
  mission CONFIRM-REJECT-ABORT / action CONFIRM-REJECT — every one traced to a
  live handler at the call site; CALIBRATE now joins them, wired the same way.
- Dashboard rail: CAMERA / MAP / ROUTES / CONTROLLER / AI CONTROL / FOLLOW /
  LAYERS / SETTINGS / AI VISION — all bound to real handlers (the 0.1.8 dead-button
  class does not recur in this tree).
- Manual overlay and pilot seat: no empty handlers found.

## 3. FOLLOW ME brings the vision up by itself (owner's order)
Before: FOLLOW demanded the pilot open the CAMERA view first, made him TAP the
person to lock, and forward/back distance keeping was OFF unless he said
"follow distance on".
Now:
- The FOLLOW tap already opens the camera (dashboard sets cameraMain = true);
  every lane's frames flow through VisionFrameSource.liveFrame on their own —
  no record command, no photo command, no separate activation anywhere.
- begin() arms an auto-lock watcher (FollowMe.armAutoLock): it reads the live
  frames and the moment a person is in frame — found by a new conservative
  Spotter (largest upright foreground blob: taller than wide, person-sized,
  solid, not edge-hugging; two hits in a row required) — it locks on by itself
  through the same lock() the tap uses. The tap still works as the manual way.
  After 60 s with nobody in frame it says so and keeps the tap path open.
- distanceHold now defaults ON and begin() sets it every time: the follow turns
  left/right to centre the person AND moves forward/back to hold their size —
  walk up to it and it backs up. Voice "follow distance off" still turns it off.
- The stale KY refusal text in begin() is corrected (0.1.16 made the KY lane's
  frames readable); the remaining honest gates are safety only: connected,
  airborne, battery floor, no mission running.

Read-verified in source; NOT compiled. Claude's seat compiles; the owner's
tap-test (and a props-guarded first follow) is the acceptance check.
