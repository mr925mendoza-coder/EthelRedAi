# v1.4.24 - NOT COMPILED, NOT FLOWN (props off for first test)
versionName 1.4.24, versionCode 27.

From the earlier v1.4.24 patch (kept):
1. CONTROLLER / AI CONTROL switch from MAP or ROUTES directly (they used to only set controlMode; controls draw only on the camera screen).
2. DashboardJoystick used pointerInput(Unit), which kept the FIRST onChange callback forever. Now rememberUpdatedState.
3. Sticks are zeroed when a joystick or the manual overlay leaves the screen (a latched stick kept the drone flying).

New in this build:
4. LIVE STICK READOUT on the manual screen (LH-X70 Pro / WiFi UAV lane). Amber line shows stick % sent, the actual bytes (128 = center) and the saved TRIM.
   Test: props off, release both sticks. Any byte not 128 means the app is sending a drift (look at TRIM first).
5. CAM TILT stick for the LH-X70 Pro: a tall vertical pad between the center panel and the right stick. Up = tilt up, down = tilt down, release = stop (one step per 400 ms while held).
   It is wired to DroneCamera.tilt(). That function still has NO verified Wi-Fi command for the tilt (manual: remote keys 4 / 5 only).
   The unverified probe is on the KY lane only and needs TILT BENCH: ON. On the WiFi UAV lane the pad shows a message instead of sending anything.

Still not found: why the right stick (forward/back) lost a direction on the LH-X70 Pro. Item 4 is there to find out.
The ~3 ft limit seen in manual is not set by the app (the app's 3 m cap is AI missions only).

RUNAWAY FIX (LH-X77PRO, WiFi UAV lane):
6. Trim is no longer saved or restored: it starts at 0 on every connect and any old saved trim is erased.
7. TRIM_MAX 31 -> 10. At LOW speed a full stick is only ~19 counts from center, so a trim near 31 beat the stick: released = still moving, pushed back = still moving the other way.
   Check the readout: with sticks released, P and R bytes must read 128 and TRIM must read 0.
