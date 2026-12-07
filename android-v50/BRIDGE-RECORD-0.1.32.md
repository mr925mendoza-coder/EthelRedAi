# Bridge Record 0.1.32 — the two-phone split (Merlin, 2026-12-02)

Mar's order: update the current app with everything the morning taught,
and port a standalone second app so the two phones talk. Design source:
Gemini's two-phone split, graded by the checker and cut at the right
seam — the LOOKERS stay on the flight phone (the drone's camera lands
there; video cannot ride Bluetooth), only the THINKING moves.

## Phone A — this app, Fleet 0.1.32 (the flight phone)
- `data/bridge/BridgeProtocol.kt` (new, pure): the wire contract —
  newline-delimited JSON over Bluetooth RFCOMM; sticks, commands
  (takeoff/land/hover/emergency/calibrate), heartbeat. Liveness by
  timestamp (LINK_DEAD_MS 700), never by trusting the socket. Bench-
  verified 7/7 with the real Kotlin compiler.
- `data/bridge/FlightBridgeServer.kt` (new): a plain accept/read thread
  started from DroneHub.init at app launch. Everything it hears enters
  through the ladder's agent door: sticks → the connected lane's
  setSticksAgent (they expire in 800 ms; the pilot's fresh sticks refuse
  them); commands → the connected lane's own takeoff/land/emergency/
  calibrate. Link state published as a StateFlow. If Phone B dies, the
  server does nothing heroic — expiry and the floors are the catch.
- Manifest: legacy BLUETOOTH/BLUETOOTH_ADMIN added (maxSdk 30);
  BLUETOOTH_CONNECT was already there.

## Phone B — ETHELREDAI Bridge 0.1.0 (the brain phone, standalone app)
Separate project, package com.aztlan.ethelredai.bridge, no drone code:
- `BridgeClient.kt`: RFCOMM client; streams sticks at 10 Hz (the stream
  is the heartbeat), commands immediately, one explicit heartbeat/sec.
- `BridgeBrain.kt`: the brain seat v1 — a command parser. Spoken/typed
  words fly: takeoff, land, hover, calibrate, emergency, and timed
  directional pulses that return to hover. "Follow me" is answered
  honestly (it lives on Phone A). Heavier brains (local Gemma, the API)
  plug into this same seat later; nothing downstream changes.
- `MainActivity.kt` + `StickPad.kt`: the console — pair-name field,
  CONNECT, two spring-back stick pads (release = hover), the five
  command buttons, type-or-speak command box (system speech recognizer),
  and a log. Framework widgets only; the app is deliberately small.

## Field setup
1. Pair the two phones once in Android Bluetooth settings.
2. Phone A: open Fleet (the bridge listens from app start). Connect the
   drone as usual.
3. Phone B: open Bridge, CONNECT (blank name = first paired device).
4. Set both apps' battery to Unrestricted so Doze can't suspend the link.
5. Bench first: props off, kill Bridge mid-hover — A's floors must read
   the catch (agent sticks expire; floor falls to MANUAL/STREAM).

## Honest limits
- No Gradle compile on the checker's box (standing wall): Manus compiles
  both. A's glue was written against this tree's real lane APIs; B is a
  fresh minimal project on the same AGP/Kotlin/SDK versions as Fleet.
- RFCOMM is command-class bandwidth. Phone B never sees video; any
  future frame-hungry brain on B needs the USB-C lane, not this one.
- The UUID/service name live in both codebases by design — change them
  together or not at all.

## Files changed vs the 0.1.31 ladder tree
Modified: `app/build.gradle.kts` (0.1.32 / vc51), `data/DroneHub.kt`,
`app/src/main/AndroidManifest.xml`.
New: `data/bridge/BridgeProtocol.kt`, `data/bridge/FlightBridgeServer.kt`,
this record. Plus the separate ETHELREDAI_Bridge project (all new).
