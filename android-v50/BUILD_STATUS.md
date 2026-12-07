# ETHELREDAI manual controller touch and Tello video build

## GPS map upgrade

The dashboard no longer draws the hard-coded dashed route and green waypoint
Canvas over the map. That placeholder was pinned to the Compose dashboard and
made part of the map look like a stuck overlay. The MAP view now renders one
full-screen native MapLibre `MapView`, using the phone's live GPS location
through MapLibre's native location component, matching the working pattern in
the supplied SuperTowCenter 1.5 reference app. The existing satellite/map
style toggle and dashboard controls remain available above the map.

The source was updated and verified by inspection. A new APK could not be
built in this sandbox because the Android SDK path in `local.properties`
(`/home/ubuntu/android-sdk`) is not installed here; the original uploaded APK
was not modified.

## Manual controller fix

The dashboard previously used an Android SurfaceView for the Tello video. A full-screen SurfaceView can sit above Compose content and intercept taps, making the manual Connect button appear to be a placeholder even though an onClick handler existed.

The video view is now a TextureView-backed H.264 surface. It displays the Tello video without blocking Compose controls.

The manual Connect button now:

- Receives taps above the video surface.
- Immediately changes to `CONNECTING…`.
- Disables itself while the real connection attempt is running.
- Shows the current handshake/network status.
- Changes to `DISCONNECT` only after a real Tello `ok` response.

The manual Tello session owns command UDP 8889, state UDP 8890, video UDP 11111, the SDK handshake, the RC joystick loop, and `streamon` video startup.

## Build result

Built successfully with:

```bash
./gradlew clean assembleDebug assembleRelease
```

All 84 Gradle tasks completed successfully. The debug APK is signed with the standard Android debug key. The release APK is optimized but unsigned because the original release keystore was not available.

Test on the phone while connected to `TELLO-xxxxxx`; verify the button visibly changes to `CONNECTING…` and the status reports the handshake result. Test with props removed or secured before flight.

## Dashboard CONNECT routes to Tello or LH-X70 (KY UFO)

The dashboard's manual CONNECT used to call the Tello manager only, so on the
LH-X70 Pro's Wi-Fi it timed out against 192.168.10.1. It now calls
`DroneHub.connectManual()`: 192.168.10.x -> Tello, 192.168.1.x -> KY UFO / LH-X70.
On any other Wi-Fi it shows the phone's actual address instead of guessing.
Sticks, takeoff, land and emergency follow whichever drone is live.
Not compiled in the authoring sandbox (no Android SDK): build and test on device.
KY video is still shown on the Pilot Seat screen, not the dashboard camera tile.

## WiFi UAV (FLOW-WIFI_xxxxx / LH-X70 Pro) support, v1.4.5

The LH-X70 Pro's Wi-Fi gives the phone 192.168.169.x, which is the "WiFi UAV" family,
not Tello (192.168.10.x) or KY UFO (192.168.1.x). New file
`data/wifiuav/WifiUavPilotManager.kt` is ported from turbodrone's `wifi_uav` code:
UDP 192.168.169.1:8800, START_STREAM `ef 00 04 00`, native ACK-shaped frame requests,
124-byte control packet at 50 Hz, JPEG fragment reassembly (0x93 0x01) with locally
rebuilt JPEG headers. `DroneHub` detects 192.168.169.x and the dashboard CONNECT,
sticks, TAKEOFF/LAND/EMERGENCY and camera tile follow the live drone.

Not compiled and not flown: no Android SDK or Kotlin compiler in the authoring sandbox.
Takeoff and land share one bit (one-key toggle). Stick directions follow turbodrone's
K417/D16 testing; verify props-off. AI Control (voice/text) still flies Tello/KY only.

## v1.4.6 — LH-X70 Pro in AI control + SuperViz-style "look" (NOT COMPILED)

- AI CONFIRM, the AI panel TAKEOFF/RTL/LAND buttons and the vehicle-state prompt now include the
  FLOW / LH-X (WiFi UAV) link. Takeoff/land share one toggle bit on this drone, so the AI path only
  sends it when the app's flying flag says the toggle goes the requested way.
- New `data/vision/VisionFrameSource.kt` + `GeminiCoreClient.sendMasterCommandWithImage`: when the
  pilot asks ("what do you see", "look ahead"...), ONE 512px JPEG still from the LH-X or Tello
  camera goes to gemini-3.5-flash-lite (always that model, regardless of the selected brain).
  Cap of 40 looks per session. Nothing is sent continuously. KY UFO has no dashboard frame source yet.
- Written without an Android SDK or network: build and test props-off on the phone.

## v1.4.7 — mission pilot (NOT COMPILED, NOT FLOWN)

- New `data/mission/` package (MissionSpec, MissionExecutor, MissionLook): AI Corp flight-department mission JSON ->
  ETHELREDAI clamps it -> pilot CONFIRM -> executor flies it with the existing stick / takeoff / land API.
- Dashboard: mission card with CONFIRM / REJECT / ABORT MISSION, gamepad takeover aborts, closing the screen aborts.
- See MISSION_PILOT.md for limits, safety behavior and what must be calibrated.

## v1.4.8 — FLOW-WIFI controller timing integration

- Integrated only the v1.4.8 `WifiUavPilotManager.kt` controller patch from the Manitas Drive archive.
- Tello controls, KY UFO controls, Gemini-only routing, and mission-pilot code were preserved separately.
- LH-X70 / FLOW-WIFI changes include live controls in frame requests, timed takeoff/land/emergency command holds, grounded throttle minimum with heartbeat, 7099 keepalive, and the existing 124-byte packet layout (`USE_FLOW88_PACKET = false`).
- Version metadata: versionCode 14, versionName `1.4.8-flowwifi`.
- Build completed successfully with `./gradlew clean assembleDebug`.
- Hardware behavior remains unverified: test props-off first, then tethered, and confirm LH-X70 stick axes, takeoff/land toggle, emergency behavior, and keepalive compatibility before flight.
