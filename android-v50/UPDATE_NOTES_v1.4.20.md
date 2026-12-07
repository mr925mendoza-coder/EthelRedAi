# ETHELREDAI v1.4.20 "follow" (NOT COMPILED, NOT FLOWN)

Base: v1.4.19-camera. Copy over the v1.4.19 project at the same paths (3 NEW files, 7 CHANGED files + this note), build as v1.4.20, fix only compile errors.

## What Follow Me does now (it used to be an on/off flag that did nothing)
1. Take off. Tap FOLLOW on the left rail (or say "follow me"). The camera picture goes main.
2. Tap the person on the picture. A green box shows what the app tracks (orange = lost).
3. The drone TURNS to keep that person centred. It never climbs/descends, never moves sideways, never uses GPS.
Both drones: Tello, and LH-X70 Pro on the FLOW-WIFI door (the KY door's video is a player view the app cannot read).
Tracker = small on-phone colour + shape matcher. No network, no AI call per frame.

## Per-drone Follow Me (manuals: Tello User Manual v1.4, LH-X70 Pro manual + KY UFO app sheet)
NEW data/follow/FollowProfile.kt holds one profile per drone. The control loop and the AI agent text are generated from the SAME numbers.
- Tello: holds position with its vision sensors (so it only turns); turn max 28%; refuses start under 30% battery, ends under 20%; slow-yellow nose light = Attitude mode, land; no obstacle sensors.
- LH-X70: barometer height only, no position hold (drifts while turning); radar not readable by the app (do not rely on it); no battery/height; camera tilt is remote keys 4/5 only; turn max 25%.
- LH-X70 FIX: its driver multiplies sticks by speed tier (LOW 0.30), so a 25% turn arrived as 7.5%. Follow Me now divides the tier back out (capped at full stick). Tello path is unscaled, unchanged.
- FIX: lock message said "I keep this distance" while distance hold is off; now says it turns to keep you centred.
- FIX: LH-X70 start now refuses if there is no live picture yet.
- Pilot gets a drone-specific briefing when armed.
- The agent card (sent with every command) now carries the Follow Me rules for the connected drone, the prompt carries a live "FOLLOW STATE" line (OFF + last end reason / ARMED / TRACKING / LOST), and a detail paragraph is added when the pilot's words mention following.
- Design: the agent informs, it does not start or stop Follow Me. Start/stop stay on the pilot's own words and taps, like the rest of the app.
- LH-X70 on the KY door: the agent is told Follow Me is unavailable and to reconnect on FLOW-WIFI.

## Stops (sticks zeroed, drone hovers)
pilot touches a stick, taps FOLLOW again, says "stop following", LAND, HOVER, EMERGENCY, DISCONNECT, a mission starts,
drone not flying, link/telemetry stale, Tello battery < 20%, picture stops 1.5 s, person lost 4 s, 5 minutes elapsed.
Begin is refused on the ground, under 30% Tello battery, or with no video.

## Forward/back distance keeping: OFF by default
Synthetic test: the apparent-height cue read 0.7-0.87 when true size was 1.0 (bias toward "too far" = creep into the person).
Say "follow distance on" to enable (experimental), "follow distance off" to disable. Tune on real video, tethered, guards on.
Without it the drone turns to face you but does not walk after you.

## Files
NEW  data/follow/FollowMe.kt          state, tracker, control loop, safety gates, voice words
NEW  data/follow/FollowProfile.kt     per-drone numbers, pilot briefing, agent card + detail
NEW  ui/dashboard/FollowOverlay.kt    tap-to-lock layer + tracking box + status text
CHG  ui/dashboard/MasterDashboardActivity.kt  rail FOLLOW button, overlay, stick takeover, "follow me" words, events to status line
CHG  data/tello/TelloPilotManager.kt  land / emergency / disconnect / hover end Follow Me
CHG  data/wifiuav/WifiUavPilotManager.kt  land / emergency / disconnect end Follow Me
CHG  data/follow/FollowMe.kt           (profile use, LH-X70 tier compensation, statusLine)
CHG  data/tello/TelloKnowledge.kt, data/drone/ActiveDrone.kt  agent card + detail + live Follow state come from FollowProfile
CHG  app/build.gradle.kts  versionCode 22, versionName 1.4.20-follow

## NOT done (and why)
- LH-X70 camera tilt: still the unverified bench probe. Needs the real command from the maker's app (packet capture) or its screens.
- Tello palm landing, Bounce, Throw & Go, 8D flips, Circle, Up & Away: official-app features not exposed by the open Tello SDK as far as I know.
- GPS steering: the Tello reports no position and phone GPS is metres-accurate, so there is nothing to steer by.

## Test order (props OFF first)
1. Props off, Tello connected, video up: FOLLOW refuses on the ground. 2. Tethered low hover: FOLLOW, tap a person, walk left/right slowly: the nose should turn after you, box follows.
3. Touch a stick / say "stop following" / LAND: sticks zero at once. 4. Walk out of view: hover, orange box, ends after 4 s.
5. LH-X70 on FLOW-WIFI: same, expect more drift (no position hold). 6. Only then try "follow distance on", tethered.
