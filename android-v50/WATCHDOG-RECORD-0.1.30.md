# Watchdog Record 0.1.30 — the dead man's switch (Merlin, 2026-12-02)

Base: the 0.1.29 wind-wired tree (Manus's compile of it verified by the
checker 2026-12-02: his returned project tree is BYTE-IDENTICAL to the
tree Merlin delivered; his SHA256SUMS lists the debug APK at
6a073daa… — the APK file itself was not inside the upload, so the APK's
own bytes were not independently hashed here).

Trigger: Mar's Follow Me flight, 2026-12-02. Everything switched on at
once, the phone overloaded, the app stayed alive, the battery stayed
alive, and the bird fell out of the sky. His diagnosis — a computing
overload, not power — is the one this pass is built on. On the streaming
toy lanes the drone stays up because a 20–25 Hz packet stream says so;
stall the stream and nothing holds her.

## What was wired

1. **ControlWatchdog.kt (new, pure)** — the decision brain: flying +
   last-send gap > 600 ms → HOVER; > 4 s → LAND; otherwise NONE.
   Verified on the bench with the real Kotlin compiler, 6/6 boundary
   checks; JUnit twin in the tree (`ControlWatchdogTest.kt`).

2. **WifiUav lane (LH-X)** — a PLAIN THREAD (not a coroutine: a stalled
   dispatcher cannot stall the watcher) watches the control loop's last
   successful send. On HOVER it streams neutral packets itself
   (`watchdogNeutral` forces liveControls to neutral) and says so in the
   state; on LAND it calls the lane's own land() and keeps streaming
   until the landing window passes; on recovery it stands down out loud.
   Events counted in `WifiUavState.watchdogEvents / watchdogHover`.

3. **KY lane** — the same thread, the same brain: neutral-forced
   buildPacket, the lane's one-shot land(), a 3 s landing stream.

4. **Agent sticks now expire (both streaming lanes)** — FollowMe and
   TwinPilot write through `setSticksAgent()` with an 800 ms TTL
   (FollowMe refreshes at 150 ms, TwinPilot at 200 ms). If an agent loop
   dies, its last command neutrals itself instead of flying forever.
   Manual held sticks already had this discipline (500 ms); agents were
   the hole.

5. **Vision load-shed (LocalVisionAgent)** — when one inference round
   overruns by more than a full period, the agent skips the next round
   on purpose (`shedRounds` in its state). A 2.5 Hz eye that leaves the
   CPU breathing beats a 5 Hz eye that starves the stream.

## Deliberately NOT touched
- **Tello lane:** a Tello hovers on its own when commands stop and
  auto-lands shortly after — this failure class cannot fall there.
- Thresholds are first-cut: 600 ms / 4 s / 800 ms. If the watchdog ever
  speaks in a real flight, its event count + the status line are the
  evidence to tune them with.

## Honest limits
- No full Gradle compile on the checker's box (standing wall); Manus
  compiles. The lane glue was written against the managers' real fields
  and packet builders, read from this tree.
- If the whole PROCESS dies (not just stalls), no in-app watchdog can
  send anything — that class is covered only by the drone's own link
  behaviour. This pass covers the observed failure: the app alive, the
  loop starved.

## Files changed vs the 0.1.29 wind tree
Modified: `app/build.gradle.kts` (0.1.30 / vc49),
`data/wifiuav/WifiUavPilotManager.kt`, `data/kyufo/KyUfoPilotManager.kt`,
`data/follow/FollowMe.kt`, `data/nav/TwinPilot.kt`,
`data/vision/agent/LocalVisionAgent.kt`.
New: `data/nav/ControlWatchdog.kt`,
`app/src/test/.../ControlWatchdogTest.kt`, this record.
