8# EthelRedAi
ETHELREDAI is a native Android drone ground control station with an AI agent built in. It pilots drones over MAVLink: live telemetry, satellite map, camera picture-in-picture, and real flight commands - takeoff, land, return to launch - plus a Follow Me mode at a 10-meter standoff. Voice in and out, swappable AI engines, 1 drone now, swarm ready.
# ETHELREDAI — what it is and exactly how it works

**What it is:** A native Android **MAVLink ground control station** — app label "Ai AntiGravity Master," package `com.aztlan.antigravity` — with an AI agent built into the loop. An Android phone talks to a flight controller through a telemetry radio, streams live telemetry, sends real flight commands, and carries the agent Ethyl Red, whose replies can dispatch flight commands through the intent bridge. Native Android only — no HTML, no WebView. The original apps and zips are reference material only; this is a new project built fresh (Mar's ruling, 2026-11-04).

## The link — how the phone reaches the flight controller

- The phone connects to a **USB telemetry radio (SiK-style, FTDI or CP210x chip)** using the usb-serial-for-android library at **57600 baud**. The manifest also carries network permissions for UDP/TCP MAVLink connections.
- A USB device filter (FTDI vendor 1027/product 24577; Silicon Labs CP210x vendor 4290/product 57603; plus a generic CDC/ACM class filter) makes plugging the radio in **wake the app and auto-connect** — the dashboard receives the `USB_DEVICE_ATTACHED` intent and connects on its own.
- Bytes flow serial → pipe → the **dronefleet MAVLink parser (v1.1.11)**; outbound messages go back down the same bridge to the serial port.

## Telemetry — what the station actually receives

The telemetry manager parses the MAVLink stream into one live `DroneState`, exposed as a StateFlow the dashboard reads:

- **Heartbeat** → connected + the vehicle's real flight mode, with ArduCopter custom-mode numbers decoded to names (STABILIZE, ALT_HOLD, AUTO, GUIDED, LOITER, RTL, LAND, POSHOLD, BRAKE…)
- **GlobalPositionInt** → relative altitude, ground speed (from the velocity vector), heading
- **GpsRawInt** → GPS satellites visible
- **Attitude** → pitch, roll, yaw

The dashboard header shows the vehicle's **reported** mode — not a label the buttons set. Four fields shown in the interface's telemetry bars have **no source in DroneState yet** and are placeholders until parser work lands: battery percent, distance, vertical speed, signal strength. They are not presented as live until they are real.

## Flight commands — real MAVLink, all seven params

Commands go out as MAVLink `COMMAND_LONG` with **all seven parameter slots** carried (the original transcript's two-parameter call was a compile-breaking defect — takeoff altitude genuinely lives in param7):

- **TAKEOFF** — `MAV_CMD_NAV_TAKEOFF` (22), altitude in param7 (15 m from the dashboard/intent bridge; 10 m manager default)
- **LAND** — `MAV_CMD_NAV_LAND` (21)
- **RTL** — `MAV_CMD_NAV_RETURN_TO_LAUNCH` (20)
- **Waypoint missions** — uploaded the way the flight controller actually accepts them: clear all, send mission count, then answer each `MISSION_REQUEST_INT` with exactly the item requested. (The transcript's version blasted all items at once and broke the protocol; fixed.)
- **Nothing in the app arms the vehicle.** Takeoff requires an armed vehicle, and the flight controller's own pre-arm checks apply.

## The brain plug — one identity, swappable engines

One plug, one call shape — `sendMasterCommand(prompt, key, callback)` — so the dashboard and the intent bridge never care which brain answered. Ethyl Red stays **one identity** regardless of which engine is active:

- **Gemini** — Gemini 3.5 Flash Lite (client model string in the book: `gemini-3.5-flash-light`), Google's generateContent endpoint
- **Muse** — Muse Spark 1.3, `https://api.meta.ai/v1/chat/completions`, Bearer key — the same provider Mar runs in Ai Super Vision
- **ChatGPT** — gpt-4o, OpenAI chat completions (the model Mar has actually run, not the draft's gpt-4o-mini)

All clients are async (OkHttp `enqueue`) — no network call ever blocks the main thread. The active brain is a plain setting, default Gemini. **Keys are never in the source:** they come from `local.properties` at build time into BuildConfig, and the in-app path (below) stores them encrypted. Claude joins later the same way — one client + one branch in the plug, nothing else changes.

## The interface — exactly what's on the screen

Landscape Compose dashboard (Material 3 dark):

- **Header:** "AntiGravity Master GCS" + the vehicle's real flight-mode readout
- **Chat & command log:** the running record of your commands and the agent's replies
- **Flight buttons:** TAKEOFF / RTL / LAND — these dispatch **real** commands through the telemetry manager (the v1 transcript's buttons only changed on-screen labels; fixed)
- **Agent input row:** type a command and hit Execute; the app sends the active brain your request **plus the live telemetry context** (current altitude, current mode), logs the reply, and feeds the reply to the intent bridge
- **AI Engine selector (Part III.1):** an "AI Engine" button opens the setup dialog — engine dropdown (Gemini / Muse / ChatGPT with their verified model IDs) + a password-masked key field. Keys and the selected engine are stored in an **encrypted repository** (AES-256-GCM, master key in the Android Keystore), one slot per engine
- **Telemetry bars (Part III.2):** a top bar — flight-mode badge, satellite count, signal, battery, AI status indicator (Ready / Thinking / Validating / Warning) and the engine-selector trigger — and a bottom metrics bar: altitude, distance, horizontal speed, vertical speed (subject to the live-fields truth table above)
- **Voice:** MIC in and SPEAK out, text-to-speech on by default — the station is built to be run by voice

## The intent bridge — how the agent's words become commands

This is the design Mar ruled on, kept faithful on purpose (**Decisions of Record #3**): the bridge **keyword-matches the agent's raw reply text**. If the reply contains "takeoff" or "take off" → TAKEOFF fires at 15 m. "Return to launch," "rtl," or "come home" → RTL fires. "Land" → LAND fires. Know it cold: **a reply that merely mentions "land" — even "do not land yet" — fires LAND.** That is this design, not a bug smuggled in. The structured, confirmation-gated action chain proposed in Part II §6 / Part III.4 was **declined by Mar** and sits in the book as a design record only — it does not govern this build.

## Keeping the link alive — foreground service

`DroneFlightService` runs the telemetry manager in a foreground service (connected-device type) with a persistent notification and a **partial WakeLock with a 3-hour safety timeout**, so a screen lock or a
# THE RADIO BRICK — Ham Radio Addition for ETHELREDAI

Copyright © 2026 Mario Ruiz Mendoza — Aztlan Digital Media

## What it is

The Radio Brick is the radio addition to ETHELREDAI / Ethel Red Eye. It gives the phone a radio the phone does not have.

A phone has cellular, Wi-Fi, and Bluetooth, but each of those is sealed to its own language. None of them can transmit an RC drone protocol. The Brick is the missing mouth: the phone is the brain, the Brick is the RF transmitter, and Ethel Red Eye is the pilot.

With the Brick, Ethel does not only fly MAVLink drones. She can bind to and fly toy drones and hobby drones — any drone whose receiver speaks one of the protocols the Brick's multi-protocol module carries.

In Mar's words for this build: "controller" means the radio, because the radio is the AI's controller — the hand the AI flies through.

## What it flies

The Brick's core is an existing open-source multi-protocol transmitter module — iRangeX IRX4 Plus class — not a new radio designed from scratch.

The module carries 4 RF chips in one unit:

- CC2500
- NRF24L01
- A7105
- CYRF6936

In serial mode it speaks 100+ RC protocols, including the families that cover the toy and hobby world:

- Bayang — the protocol family of the cheap toy quads (E010 / JJRC H36 class)
- FrSky D8 / D16 and S-FHSS
- DSM2 / DSMX
- FlySky AFHDS / AFHDS 2A
- And the rest of the DIY-Multiprotocol-TX-Module protocol list

That is the point of the Brick: one radio that speaks the languages the toy drones already listen to. A cheap $30 toy drone no longer needs its throwaway toy controller. Bind it to the Brick once, and the phone — and Ethel — fly it.

Honest limits, stated plain:

- It flies any drone that speaks a protocol on the module's list. That is the claim, and it is a big one.
- Closed drones that speak no RC protocol are a different lane. Wi-Fi drones (DJI Tello class) fly over the app's Wi-Fi lane, not the Brick. Closed brushed toys with no receiver protocol access (SkyRider class) are shells/practice mules only.
- MAVLink flight-controller drones (Pixhawk class) fly over the app's existing MAVLink lane — the SiK telemetry radio is itself a USB-serial brick on the same road, below.

## The two builds

The Brick is two builds, kept separate. This separation is the foundation of the spec (Radio Brick V1, ratified by Mar 2026-11-10).

### Build 1 — Software: the radio driver

- A driver added to the EXISTING Ethel Red Eye app. No app rewrite.
- The radio is a FEATURE
Done — the complete one, all the technical stuff in, nothing summarized away. One file, 3,519 lines:

- **Parts I–IV verbatim** — the full canonical book: all 11 chapters with every line of code (telemetry manager, brain plug, intent parser, dashboard, service, HUD, Room), Part II integration plan, Appendix A file manifest, Part III (key store, telemetry truth table, layout blueprint, the NOT ADOPTED drawer, capability report), Part IV (AGENT button, MIC/SPEAK, MapLibre, Follow Me code, owed parser list).
- **Part V — the Radio Brick, complete:** new **V.0 Bluetooth section** (Bluetooth carries the controller, Wi-Fi carries the camera, same ESP32-S3 does wired + Bluetooth, why nothing else can be the bridge), then verbatim: the **ratified V1 spec**, the **build sheet**, the **first verification note**, the **full IRX4 engineering verification** (pinout, inverted return, voltage, power math, the exact 26-byte frame, binding, firmware, all 11 unverified items with bench methods), and the **full shopping list**.

I checked it by machine before sending: the master book, the IRX4 sheet, and the spec are inside byte-for-byte, not retyped. SHA-256 starts `48522d60`.

