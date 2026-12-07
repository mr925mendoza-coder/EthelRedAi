# Mission pilot (v1.4.7) — AI Corp flight department -> ETHELREDAI

NOT COMPILED, NOT FLOWN. Written without an Android SDK or Kotlin compiler. Build, then test props-off.

## What it is
New package `data/mission/` (3 new files) plus small hooks in `MasterDashboardActivity.kt`.
No existing flying code was replaced: `DroneHub`, the Tello / KY / LH-X managers, `PilotActivity`,
`GeminiIntentParser` and the AI CONFIRM path are unchanged.

- `MissionSpec.kt`  parses the flight-department mission JSON and applies ETHELREDAI's own limits.
- `MissionExecutor.kt`  runs a pilot-confirmed plan through the live drone's existing `setSticks` / `takeoff` / `land`.
- `MissionLook.kt`  the LOOK step: one small still to Gemini 3.5 Flash Lite via the existing `VisionFrameSource` (40-per-session cap).

## How to use
1. Connect the drone as usual (CONNECT).
2. In the AI command box, paste the reviewed mission JSON, or type `mission:` followed by the JSON.
3. A MISSION card shows the steps, limits and anything ETHELREDAI changed. Tap CONFIRM or REJECT.
4. While it runs the card shows ABORT MISSION. Abort zeroes the sticks and lands.

Example:
```
mission: {"mission":"short forward and back","steps":[{"action":"TAKEOFF","max_seconds":10},{"action":"MOVE","params":{"direction":"forward","meters":1.0},"max_seconds":10},{"action":"LOOK","max_seconds":5},{"action":"MOVE","params":{"direction":"back","meters":1.0},"max_seconds":10},{"action":"LAND","max_seconds":10}],"limits":{"max_altitude_m":3,"max_distance_m":10,"min_battery_percent":30},"abort_if":["link_lost","battery_low"]}
```

## Hard rules (a proposal can only tighten them)
Max 20 steps, 15 s per step, 3 m altitude (2 m on KY / LH-X), 10 m total path, battery floor 30%.
Must start with TAKEOFF and end with LAND (LAND is added if missing). No moves before TAKEOFF.
`link_lost` and `battery_low` are always added to abort_if. Descent below 0.5 m is rejected.

## Safety behavior
- Re-checks the drone before each step and every 100 ms: link, telemetry age, battery, height.
- Breach, ABORT, closing the screen, a gamepad stick push or button press, or the pilot landing by hand: sticks zeroed, then LAND.
- Mission refuses to start if the connected drone differs from the one it was planned for.
- Tello is monitored (battery, height). KY and LH-X report neither, so their limits are ESTIMATES: watch them.
- EMERGENCY and manual LAND always work and are never blocked.

## Must calibrate before trusting distances
`DroneProfile` speeds (1.2 m/s horizontal, 0.8 m/s vertical at 30% stick on Tello, 25% on KY / LH-X) are GUESSES.
Distance = time x assumed speed. Measure the real speed props-off / tethered / in an open field and edit the numbers.
If the real speed is higher than assumed the drone overshoots.

## Not done yet
- Handoff from the AI Corp app is paste only. A share-intent receiver is the next step.
- LH-X / KY stick directions are unverified (see v1.4.5 notes).
- LOOK is a description, not obstacle avoidance.
