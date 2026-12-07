# Ladder Record 0.1.31 — the floors, in code (Merlin, 2026-12-02)

Base: the 0.1.30 watchdog tree (WATCHDOG-RECORD-0.1.30.md).
Source of the design: Mar, 2026-12-02 — "Technically there's no reason
for the drone to fall out of the sky if the app crashes or the AI loses
connection, because we already have manual control built into it." He is
right; this pass makes the tree SAY so, in structure, not just in prose.

## The doctrine (FailsafeLadder.kt, new, pure)
She is flown by floors; each floor catches only what the floor above
drops. The lower the floor, the dumber and harder to kill:

  AGENT → MANUAL → WATCHDOG → LANDING → (STREAM is the alive-but-unheld
  state between them) → GROUND.

Verified on the bench: 10/10 boundary checks with the real Kotlin
compiler; JUnit twin in the tree (`FailsafeLadderTest.kt`).

## What changed vs 0.1.30

1. **The floor is published.** Each streaming lane's watchdog thread now
   computes the current floor every 100 ms and writes it to the lane
   state (`failsafeFloor`: GROUND / STREAM / AGENT / MANUAL / WATCHDOG /
   LANDING). The pilot can see who is flying her.

2. **Manual-over-agent, enforced at the lane door.** While the pilot's
   own sticks are fresh (600 ms window), `setSticksAgent()` writes are
   REFUSED in both streaming lanes — a grab can no longer fight an agent
   for the same rc fields, last-writer-wins. WifiUav reads the manual
   signal from `setSticksHeld` (the manual screen's expiring writes);
   KY reads it from plain `setSticks` (its pilot path).

3. **The agents yield out loud.** TwinPilot's gate now checks the floor:
   MANUAL → it releases with "you have the sticks, commander — the pin
   pilot let go." FollowMe's loop checks the same on the LH-X lane and
   finishes with "the pilot took the sticks." This closes the 0.1.28
   known limit (manual grabs on LH-X/KY were invisible to TwinPilot).

4. **The watchdog forwards the pilot, not just neutral.** 0.1.30 forced
   every watchdog packet neutral. Refined: while the watchdog holds the
   stream, packets carry whatever has a LIVE deadline — the pilot's held
   sticks if he is holding them, an agent's sticks until they expire —
   and never a never-expiring (stale) write. During a stall the floors
   collapse gracefully instead of freezing her mid-command.

## The floor no code here can build
If the whole app process DIES, nothing on the phone can send, and the
drone's own link-loss behaviour is the last floor. That is named by a
bench test, not software: hover her, kill the app, watch what she does.
Whatever she does is the last floor's name. (Still unrun — pilot's bench.)

## Files changed vs the 0.1.30 watchdog tree
Modified: `app/build.gradle.kts` (0.1.31 / vc50),
`data/wifiuav/WifiUavPilotManager.kt`, `data/kyufo/KyUfoPilotManager.kt`,
`data/nav/TwinPilot.kt`, `data/follow/FollowMe.kt`.
New: `data/nav/FailsafeLadder.kt`,
`app/src/test/.../FailsafeLadderTest.kt`, this record.
Tello lane untouched (self-hover + auto-land by design).
