# Audit of Fleet 1.4.26-fleet.0.1.26 (static review, NOT compiled)

No Android SDK / Kotlin compiler was available, so every change below was made by reading the code and
matching the tree's own existing patterns, then checking brace/paren balance. Compile it and run the
unit tests; if anything errors, the edits are small and listed here.

## Fixed
1. Gamepad (DualShock 4) only drove the Tello manager. On the WiFi UAV / KY UFO lanes (LH-X77PRO class) sticks and
   START / L2 / L1 / SELECT / Y did nothing. Now lane-aware, same routing as the on-screen controls.
   Held sticks are refreshed every 100 ms (WiFi UAV expires held sticks after 500 ms and a pad only reports changes).
2. CONTROLLER tapped before CONNECT: the Fleet handoff was refused (node not LIVE) and the pad stayed blocked after
   connecting. First connection while MANUAL is showing now grants node 1. A link that dropped and returned is still
   NOT resumed by itself (rule kept).
3. USB attach handler tried to open every attached device (the Wi-Fi dongles) as a MAVLink serial radio, and a
   second attach could close a live telemetry link. Dongles are skipped; connectUsbRadio is idempotent.
4. Manifest allowBackup=true with EncryptedSharedPreferences: a restored backup cannot be decrypted and crashes
   at start. Now false.
5. App icon was the full poster (text unreadable at icon size) and bypassed the adaptive icon set already in res.
   Manifest now uses @mipmap/ic_launcher and @mipmap/ic_launcher_round (the cropped mascot). To go back, point the two
   attributes at @drawable/ic_launcher_logo.
6. Release build (minify on) had no rules for MediaPipe / MapLibre / Media3 / security-crypto. Added.
7. Two unused full-size images (1 MB) moved out of res/ into design_reference/ (nothing referenced them).

## Checked and fine
Every manifest class exists; all com.aztlan imports resolve; LAYERS (real style switch), ADD (bearing + distance pin),
node tabs, SOLO/FLEET switch, DroneHub lane routing are wired to real code. No fake/simulated paths in the flight path.

## Not changed, your call
- DroneFlightService is declared but never started anywhere (dead).
- BrainPlug is Gemini-only on purpose; MuseCoreClient / OpenAiCoreClient / MockProvider are unused code.
- Only node 1 has a radio; nodes 2-4 say NO RADIO. Nothing drives the other three dongles yet.
- LAYERS offers 3 OpenFreeMap styles, no satellite.
- Runtime permissions requested at start: RECORD_AUDIO and NEARBY_WIFI_DEVICES only (camera, location, notifications are asked by the screens that use them).

## Round 2: ONE EthelRed, ONE key (not compiled either)
Problem (screenshots): Ai Super Vision was a donor second agent with its own ChatGPT/Muse/Claude/Gemini picker, its own
in-memory key field (asked for an OpenAI key), its own chat and its own voice; light-theme text on the dark window made
the fields look cut off; the Agent dialog clipped its key field in landscape.
Changes:
- New data/brain/EthelRedBus.kt. Anything typed, spoken (Talk, continuous voice, bubble) on the Vision screen goes to the
  dashboard's EthelRed, which answers and speaks. Her newest line is mirrored on the Vision screen.
- AppScreen.kt rewritten as her EYES AND EARS: phone camera, screen share, continuous voice, floating bubble, ask box.
  No provider picker, no key field. The only key is the Gemini key under AGENT.
- Removed from the Vision screen: "Speak agent replies" (she speaks on the dashboard) and tap/type device actions (they only worked through
  the second agent; they need a device_action tool added to EthelRed, not done).
- Round 3: "Read screen text" is BACK as read-only context. Accessibility text of the app on screen (not our own dashboard) is kept
  for two minutes and added to EthelRed's prompt when the pilot asks about the screen. She never taps or types.
- Continuous mic now pauses while the dashboard voice speaks (no hearing herself).
- MainActivity uses a dark colour scheme + Surface (readable text).
- Agent dialog is scrollable and its key field says it is the one Gemini key.
Untouched: LocalVisionAgent / FollowMe / VisualTether (local, no API), the provider classes (now unused).
Not built: the crew idea (EthelRed orchestrating four Gemini pilot personas). Today there is one EthelRed; FLEET mode only changes her prompt and the node tabs.

## Round 3: she presses the controls, she can read
- AI flight controls: ARM and TAKEOFF run by her own voice/text command after a spoken countdown (1 s / 3 s) that "stop"/"cancel"
  or any button press cancels. EMERGENCY runs at once ("emergency stop", "kill the motors", or the bare word alone) through the same path as the red
  button (the agent lets go first). LAND/RTL already ran at once in the air. CALIBRATE (gyro, never in the air) and "calibrate vision" run on her word.
  Hedged wording ("can you take off?", "don't") is not a command and still queues the CONFIRM.
- Reading: the screen eye was captured at 720 px / quality 60 then shrunk again to 512 px (unreadable) and the look prompt forced one or two short
  sentences. Now: capture 1600 px / q85, screen stills 1600 px / q85, "read me this / read the page / what does it say" gets a faithful full read,
  spoken in chunks (TTS refuses very long text). Look budget raised from 40 to 120 per session.
- "Let her tap and type" switch on the Vision screen (off by default, needs the Accessibility service): "tap <button>", "go back", "go home", "type <text>".
  These are exact commands from you. She does not yet choose buttons by looking at the screen on her own.
