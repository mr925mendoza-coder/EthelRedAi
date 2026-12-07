# ETHELREDAI v1.4.21 "moves" (NOT COMPILED, NOT FLOWN)

Base: v1.4.20-follow. Copy over the v1.4.20 project at the same paths
(0 NEW files, 6 CHANGED files + this note), build as v1.4.21, fix only compile errors.
Changed: data/tello/TelloPilotManager.kt, data/tello/TelloKnowledge.kt,
ui/dashboard/MasterDashboardActivity.kt, data/follow/FollowMe.kt,
data/mission/MissionExecutor.kt, app/build.gradle.kts (versionCode 23,
versionName "1.4.21-moves").

## What it adds: the Tello signature moves, rebuilt from SDK go / curve

Up & Away, Circle and Bounce exist in NO SDK guide (checked 1.3 / 2.0 / 3.0 +
release notes) — they are official-app features with no command to call. This
version rebuilds them from `go` and `curve`, which ARE standard-Tello commands
(present since SDK 1.3). Palm landing, Throw & Go and 8D flips stay unbuilt:
palm landing and 8D flips have no SDK path, and `throwfly` / `motoron` /
`motoroff` exist only in the SDK 3.0 guide, which is titled RoboMaster TT
(Tello Talent hardware — the standard TLW004 is not listed as supporting them).

All three moves are new `suspend fun`s in TelloPilotManager on the existing
maneuver rail (maneuverRefusal + runManeuver, battery >= 50%), behind a new
MOVES: LOCKED / READY chip row in the dashboard's Tello lane panel, next to
FLIPS. Pilot taps only: no voice words, the agent never starts a move.

## The moves

- AXIS TEST (axisTest): three small `go` steps — forward, left, up, 50 cm each
  at 30 cm/s, 1.5 s apart, status line naming each step — so the pilot watches
  which way the airframe moves on each SDK axis. SDK 1.3 prints the ranges but
  no axis diagram, so every move command is built pilot-relative (forward,
  left, up) and translated through wireGo / wireCurve, which apply the
  companion signs AXIS_X_SIGN / AXIS_Y_SIGN / AXIS_Z_SIGN in exactly one place.
- UP & AWAY (upAndAway): one `go`, back 300 cm + up 150 cm at 50 cm/s,
  timeout 20 s. Start height >= 1 m. Space: 4 m clear behind, 3 m above,
  1 m each side.
- CIRCLE (circle): one orbit of the point 250 cm ahead of the nose as FOUR
  `curve` quarter arcs, radius 250 cm (inside the 0.5–10 m arc rule),
  30 cm/s, about 13 s each, timeout 20 s each. A half circle would run
  about 26 s — longer than the 15 s no-command auto-land the SDK promises —
  so the orbit is chained in quarters and link / telemetry / battery / in-air
  are re-checked between arcs (moveStillSafe). Quarter coordinates (mid,
  end), cm, relative to the drone at that quarter's start, forward/left:
  (73, 177) -> (250, 250); (177, -73) -> (250, -250); (-73, -177) ->
  (-250, -250); (-177, 73) -> (-250, 250). The nose does NOT track the
  centre during curve (no yaw channel inside an SDK maneuver); v1 flies
  the path only, and the status line says so. Space: 5.5 m clear ahead of
  the start point, 3 m to each side, 3 m above.
- BOUNCE (bounce): three cycles of `go` up 80 cm / down 80 cm at 40 cm/s,
  timeout 10 s per step, world re-checked between cycles. Start height
  >= 1 m; runs between about 1 m and 1.8 m. Space: 1 m all around,
  2.5 m above.

## The unlock is a code change on purpose

moveRefusal() refuses every move while AXES_CONFIRMED = false (companion
constant, ships false in this build). After the AXIS TEST flight, set the
three AXIS signs from what the pilot saw and flip AXES_CONFIRMED to true,
then rebuild. The AXIS TEST itself is not gated on the constant — it is
the confirmation — and it doubles as the first proof that this standard
Tello accepts `go` at all: an error reply there settles it before any
move is attempted.

## Abort and clash guards

- abortMove(): sets a volatile flag and sends `stop` at once (sendNow does
  not wait for the maneuver's reply slot). The waiting step wakes on the
  stop's reply, sees the flag, and reports the move as aborted, never as
  done. Called from the dashboard's pushSticks() on any real stick input,
  in the same place that already stops Follow Me and releases missions.
- A move refuses to start while Follow Me is active or a mission is
  running, and vice versa: FollowMe.begin() and MissionExecutor.start()
  both refuse while TelloPilotManager.isMoveRunning(). A second move
  refuses while one is running.
- LAND and EMERGENCY keep their existing paths and never wait for a move.

## Agent knowledge (TelloKnowledge.kt)

The CARD no longer lists Bounce / Circle / Up & Away as missing; it names
them as the app's own go / curve rebuilds, pilot-started from the MOVES
chips, needing 50% battery and confirmed axes. The SPECIAL MOVES topic
keeps the manual's official numbers and adds the app's versions with
their space requirements. Palm landing, Throw & Go and 8D flips remain
listed as official-app only.

## Still unknown — the first flights settle them

- Whether this standard Tello accepts `go` and `curve` (the AXIS TEST
  answers it; the paper says it should — both are in SDK 1.3).
- Whether the 15 s failsafe counts silence while a maneuver is executing
  (Circle's quarter chaining keeps every leg under it either way).
- The wire signs (the AXIS TEST answers them; defaults are +1/+1/+1).

## Test order

1. AXIS TEST (battery >= 50%, VPS healthy, small clear box).
2. Set signs + AXES_CONFIRMED, rebuild.
3. BOUNCE, then UP & AWAY (4 m behind clear), then CIRCLE (full box).

## Review fixes applied on top of the Muse build (Claude review)
1. HOVER / LAND / EMERGENCY / disconnect now set the abort flag. Before, their own `ok` reply would be read as the waiting step's ok and the chain would carry on (next Circle quarter after a HOVER, or after LAND).
2. A gamepad stick push did not abort a move (only the dashboard touch path called abortMove). The hook now sits in setManualSticks, which covers touch, gamepad and the Pilot screen.
3. The abort flag is checked BEFORE each step is sent, not only after its reply (a push between steps no longer lets one more step fly).
4. A silent timeout now sends `stop` (drone state unknown = hover).
5. abortMove no longer re-sends `stop` on every stick tick.
6. rc stream stays paused for the whole chain, not per step; moveStillSafe also fails on low-battery landing or abort.
