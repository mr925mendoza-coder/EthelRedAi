# v1.4.9 LH-X70 Pro / WiFi-UAV lane fix (NOT COMPILED, NOT FLOWN)

Touched: data/wifiuav/WifiUavPilotManager.kt, ui/dashboard/MasterDashboardActivity.kt (new WifiUavLaneControls only).
Untouched: Tello lane, KY lane, DroneHub detection. v1.4.8 timing kept (25 Hz, 1000 ms command holds, 2000 ms idle heartbeat, 7099 keepalive, 500 ms lockout, live controls in frame requests).

## Implemented
1. CALIBRATE: calibrate() holds cmd bit 0x04 for 1 s (grounded only; refused when flying/landing). Test toggle CAL: STICKS sends both-sticks-lower-right instead. UI button. Acceptance = light fast flash -> solid.
2. Shaping roll/pitch/yaw: deadzone 0.12 -> expo 0.40 -> speed -> clamp 63..191 -> trim -> re-clamp. Yaw 104..152 -> 128.
3. Speed LOW 0.30 / MEDIUM 0.60 / HIGH 1.00, client-side, LOW on every connect. Throttle never scaled.
4. Trims pitch/roll +-31 counts after shaping, saved in SharedPreferences ("wifiuav_lane"), restored on connect. One saved set (the app cannot tell drones apart without an SSID permission).
5. Throttle: deadzone only, rate around 128, snaps to 128 on release. Not band-clamped, not speed-scaled.
6. Mode: avoidance ON at connect, UI toggle AVOID ON <-> HEIGHT SET. Wire byte unchanged by default (see below).

## Deviations / open items
- Yaw deadband is judged on the UNSCALED stick. Judged after the LOW 0.30 scale, max yaw byte is 147 and ALL yaw would be swallowed.
- Mode bits (turbodrone docs/research/wifi_uav.md): byte 7 bit 0x01 = headless, 0x02 = high/low = throttle-centered (baro hold) mode, 0x04 person-track, 0x80 hand-flow. No avoidance bit exists in this protocol, so avoidance is UI-only and the wire byte stays 0x02/0x03. The earlier MODE: FLAGS2 test toggle was wrong (0x01 is headless) and is removed.
- Bench toggles (reset each launch): PKT 124/88, ROLL-FIRST/YAW-FIRST (swaps first and last axis byte), CAL FLAG/STICKS.
- No separate unlock command added; one-key takeoff is unchanged.

## Props-off checks
Centered: roll/pitch/yaw 128, throttle 128 (grounded: throttle 0). Full throw band edge: LOW 108..147, MED 89..166, HIGH 63..191. Never 0/255 on roll/pitch/yaw.

## Turbodrone findings (v1.4.9 review)
- Calibration = command byte bit 0x04, confirmed. Takeoff/land share 0x01, stop 0x02. Speed scales 0.30/0.60/1.00 (+0.25 as a 4th index), confirmed.
- Axis order still OPEN: decompiled stock app builds 66 14 <yaw><pitch><throttle><roll> for FLOW_ SSIDs, but turbodrone only flew roll-first on K417 and lists "no FLOW hardware capture" as a gap.
- Stock xx.h scales around ~127.5 over the FULL 0..255 range (LOW = 128 +- 38). This build scales inside the 63..191 band (LOW = 128 +- 19). Decide which on the bench.

## v1.4.10 active-drone profile (NOT COMPILED)
- New data/drone/ActiveDrone.kt: family() = TELLO / LHX70 / NONE from live link state (WiFi-UAV door and KY door both = LHX70).
- AI prompt now built from ActiveDrone: vehicle line + per-drone knowledge card + per-drone flight rules + connect hint. Rebuilt on every command, so it follows the connected drone. Removed the Tello-only wording.
- Manual controller title shows the connected drone; ARM button hidden for LH-X70 Pro (Tello-only step).
- Not changed: DroneHub detection, Tello/KY managers, mission profile numbers (LH-X values are still placeholders), physical-gamepad routing (still Tello-only).

## v1.4.11 ARM for LH-X70 Pro (NOT COMPILED)
- ARM button restored for the LH-X70 Pro (WiFi-UAV door). arm() sends ONE press of the one-key bit (1 s), sticks neutral, throttle MIN, sets armed=true, flying stays false. TAKEOFF then sends the second press. EMERGENCY / LAND clear armed.
- UNVERIFIED: if one press also lifts off the drone, the first ARM press IS the takeoff. Test ARM props-off first and watch whether motors idle or spool up.
- AI card/rules updated: the pilot arms, the app does not arm for the AI.

## v1.4.12 ARM / TAKEOFF / LAND sequence fix (NOT COMPILED, NOT FLOWN)
Symptom: TAKEOFF only idled the motors, LAND spooled to full and tried to lift, nothing landed. The one-key bit is a
3-step toggle (unlock -> lift off -> land) and the ARM press was not being counted, so every press landed one step early.
- ARM packet now identical in shape to the TAKEOFF packet (sticks and throttle 128 + bit 0x01); before it sent throttle 0.
- ARM press always finishes its 1 s hold; TAKEOFF waits for it plus a 300 ms released gap (new toggle edge).
- TAKEOFF ignored unless armed (button disabled until ARM). Control loop sends at full rate while armed (was 2 s heartbeat).
- Test props-off: ARM = idle spin, TAKEOFF = lift, LAND = descend. If ARM still does nothing, raise TOGGLE_RELEASE_GAP_MS / check axis bytes.
- AI agent paths (same fix): GeminiIntentParser CONFIRM and MissionExecutor WifiUavLink both call wifiUav.takeoff(), which now returns Boolean and refuses unless ARM was pressed. AI replies "not armed, press ARM first" instead of falsely reporting a takeoff.

## v1.4.14 ONE-KEY BIT IS A SINGLE PULSE (from turbodrone, not guessed)
Source: turbodrone backend/models/wifi_uav_rc.py + protocols/wifi_uav_rc_protocol_adapter.py + docs/research/wifi_uav.md.
- takeoff/land/stop are one-shot flags: set True, written into ONE control packet, then cleared (80 Hz loop).
- Takeoff and land are the SAME bit 0x01 (byte 6); stop is 0x02. Stock app: the button state is sampled by a ~50 ms loop.
- Manual (Drive/AAA, key 8): short press = unlock -> short press = lift off -> short press = land. Long press = emergency stop.
Bug in v1.4.8..13: the bit was held 400-1000 ms = 10-25 packets (also copied into every video ACK packet). The drone read that as a
long press / repeated presses: ARM spun up then stopped, TAKEOFF became the unlock, LAND became the takeoff.
Fix: ARM, TAKEOFF, LAND each queue exactly ONE pulse that rides in exactly ONE control packet (never in ACK/frame requests).
While armed on the ground the app streams neutral sticks (throttle centered) at 25 Hz so the unlock is not re-locked.
Removed the PRESS ms / ARM: STICK bench chips (they were guesses).
Still open (no hardware capture exists in turbodrone): axis order roll-first vs yaw-first (ROLL-FIRST chip stays).

## v1.4.15 AI agent: CONFIRM on the ground, no CONFIRM in the air (NOT COMPILED)
- On the ground: TAKEOFF and missions still wait for CONFIRM. One CONFIRM now covers unlock + takeoff (WifiUavPilotManager.armAndTakeoff, 1 s settle between the two pulses; the 1 s is NOT from a source).
- Airborne (app's flying flag): LAND / RTL typed or spoken go out immediately. A mission proposed in the air starts immediately. Hedged/negated wording ("don't land", "wait", "why", "should", "can you") falls back to the normal CONFIRM.
- Always live: ABORT MISSION, manual LAND, EMERGENCY, joystick takeover.
- AI prompt rules for LH-X updated to match.
