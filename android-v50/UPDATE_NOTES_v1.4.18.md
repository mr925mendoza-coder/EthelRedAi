# ETHELREDAI v1.4.18 "tello-pro" (NOT COMPILED, NOT FLOWN)

Base: v1.4.16-agent-safety (compiled by Manus unchanged). This zip holds EVERYTHING from v1.4.17 plus the new work.
Overwrite these 7 files at the same paths, build as v1.4.18, fix only compile errors, do not change safety behavior.

## Kept from v1.4.17
LAND sends immediately (twice); inAir (height >= 40 cm) drives the panel, in-air LAND and missions; DISCONNECT / leaving the
screen while airborne sends LAND (not EMERGENCY); EMERGENCY zeroes sticks; panel ALTITUDE shows Tello height; Tello AI rules.

## New: Tello manual knowledge pack (AI agent)
- data/tello/TelloKnowledge.kt: CARD (sent with every command while a Tello is connected) + 12 keyword topics (LED colors, positioning /
  Attitude mode, battery, flips and special moves, Wi-Fi, speed and sticks, environment, props, failsafe, camera, firmware, takeoff).
  A topic is added to the prompt only when the pilot's words match it. Source: Tello User Manual v1.4 + SDK 2.0. The speed unit is left out (unverified).
- AI vehicle line now reports airborne (inAir), flight time, temperature, speed mode and any battery warning.
- AI rules: takeoff refused under 30%; "hover" and "take a photo" run at once; flips/360 are manual buttons only; return = land.

## New: official-controller features (manual controller overlay, dashboard)
- SPEED: SLOW (default, sticks scaled to 40%) / FAST (full range, needs a confirm dialog). Resets to SLOW on every connect.
  Applies to touch sticks and gamepad only. The AI agent and missions are not scaled.
- STICKS: MODE 1 / MODE 2 toggle (Mode 2 default, as before).
- HOVER button (sends "stop", zeroes sticks). Gamepad Y = hover.
- PHOTO button: saves a still from the live view to Pictures/ETHELREDAI (Android 10+) or the app's Pictures folder. Needs the CAMERA view showing the Tello.
- FLIPS: LOCKED/READY switch, then FLIP L / R / F / B and 360 (one use, locks again; locks on the ground).
  Refused unless airborne, telemetry fresh, battery >= 50%, height >= 1.0 m (0.5 m for 360). The stick stream pauses while one runs; LAND/EMERGENCY never wait.
- Status line under the readout now shows the Tello's own answers (takeoff refused, flip refused, touchdown...) and battery warnings.
- Agent panel: BATTERY readout and a low-battery warning (<= 20% low, <= 10% critical).

## New safety behavior
- Takeoff arms by itself (every caller) and is refused under 30% battery or with battery unknown, or when already flying.
- If takeoff gets no reply, the Tello's own height (4 s) decides, so a late takeoff is not reported as failed.
- Touchdown detection: flying flag clears after 6 s at <= 10 cm height (the drone landed by itself, by failsafe or by hand).
- Low-battery auto-land: at <= 10% while airborne the app sends LAND once (TelloPilotManager.AUTO_LAND_BATTERY_PERCENT, -1 turns it off).
- Manual controller: LAND is always enabled for a linked Tello; TAKEOFF no longer needs the ARM button first.
- Gamepad stick takeover now RELEASES a running mission (pilot flies) instead of landing it, same as the on-screen sticks. Gamepad buttons still abort + land.
- Gamepad sticks have an 8% deadzone.
- Pilot Seat screen (PilotActivity, not reachable from the menu): uses inAir, LAND always on for Tello, scaled sticks.

## Not done (not possible over the SDK, or not verified)
Palm landing, Bounce, Throw & Go, 8D flips, Circle, Up & Away, video recording, IMU calibration, VR mode, Tello speed unit readout.

## Test order
1. Props OFF: connect. Status line shows the Tello message, BAT, height, SLOW. Lift it by hand above 40 cm: LAND stays on, HOVER and FLIPS: LOCKED switch go live.
   Tap PHOTO with the CAMERA view up: check Pictures/ETHELREDAI. Toggle SPEED to FAST (dialog), MODE 1/2 (labels under the sticks change).
2. Props OFF: hold TAKEOFF 1.5 s in the agent panel; check the chat line says what the Tello answered. Try with battery under 30% if you can: it must refuse.
3. Tethered and low: takeoff, HOVER, LAND. Then DISCONNECT only while it is on the ground.
4. Last, tethered: FLIPS: READY, then FLIP L once (battery over 50%). Do NOT test flips untethered indoors.
