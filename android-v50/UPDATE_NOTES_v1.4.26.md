# v1.4.26 - NOT COMPILED, NOT FLOWN
1. AI panel, drone linked: the HOLD ▸ TAKEOFF fill bar used fillMaxHeight(), so it stretched the safety row to about half the screen and pushed the camera strip, MIC, text box, SPEAK and status line off the bottom. That is why talking to / hearing the agent "disappeared" only when connected. Fill bar is now a fixed 52 dp.
2. AI panel now scrolls if it is ever taller than the screen.
Not changed: camera tilt (no verified Wi-Fi command), HIDE CONTROLS behaviour.
3. CAMERA TILT, Wi-Fi UAV lane (LH-X77PRO). Real command, taken from turbodrone's tested wifi_uav adapter (the decompile this lane was ported from): the command byte (inner byte 6) carries tilt in its top two bits, 0x80 = UP (state 2), 0x40 = DOWN (state 1), one momentary pulse per packet. `WifiUavPilotManager.tiltPulse(up)` queues it; `DroneCamera.tilt()` calls it. Works on the ground (not gated on flying) and the grounded loop sends it at once instead of waiting for the 2 s heartbeat. The XOR byte already covers the tilt bits. The manual CAM TILT stick (re-fires every 400 ms while held) and the AI panel TILT buttons and the agent's "tilt up / tilt down" all go through this one function.
   NOT YET VERIFIED ON THIS AIRFRAME. First test props off: connect on the Wi-Fi UAV lane, hold CAM TILT up, then down, and watch the camera. If it moves the wrong way, swap TILT_UP_STATE and TILT_DOWN_STATE in WifiUavPilotManager. If it does not move at all, report that: then the bits do not apply to this model.
4. The earlier v1.4.26 "spare flag bit" probe is gone. It could send 0x08, which is the FLIP bit.
5. TILT BENCH now only shows on the KY lane (its 06 01 / 06 02 probe is the lens switch and stays unverified).
6. Mic: speech errors are now shown in the status line instead of being swallowed.
7. The agent's camera guidance no longer says tilt is impossible; it may only claim a tilt the app reported.
