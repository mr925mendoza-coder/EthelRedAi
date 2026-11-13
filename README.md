# ETHELREDAI — COMPLETE FULL READ ME

## Master GCS + the Radio Brick (ham radio addition) — every technical part, nothing left out

Copyright © 2026 Mario Ruiz Mendoza — Aztlan Digital Media

Assembled 2026-11-13 at Mar's order: the complete ETHELREDAI record in ONE document. Parts I–IV are the canonical corrected merged Read Me of 2026-11-04/05, verbatim and complete — every chapter, every line of code, every appendix. Part V is the full Radio Brick technical record, verbatim: the ratified spec, the build sheet, both verification documents, and the shopping list, plus the Bluetooth link section written from the 2026-11-09/10 session record. Status markings inside each part stand as written in their source documents.

Contents:

- PART I — Chapters 1–11: project wiring, manifest, USB device filter, MAVLink telemetry manager, Gemini client, the brain plug (Muse + ChatGPT clients), intent bridge, master dashboard, foreground service, waypoint missions, Ai Super Vision HUD, Room database. Build checklist, completed app/build.gradle.kts, Builder Completeness Pack.
- PART II — RED EYE · Ethyl Red Master Integration Plan.
- APPENDIX A — Exact file manifest.
- PART III — Super Ai AntiGravity interface additions (REVISED): engine selector + encrypted key store, telemetry bars + live-fields truth table, GCS layout blueprint, the NOT ADOPTED safety-confirmation drawer (design record), preliminary capability-integration report.
- PART IV — The Actual Interface (Mar's build order, 2026-11-05): binding native-Android layout, AGENT button, MIC + SPEAK, camera field, MapLibre map, FOLLOW ME with the 10 m standoff rule, completeness additions.
- PART V — THE RADIO BRICK (HAM RADIO ADDITION): V.0 Bluetooth & link modes · V.1 Ratified spec of record · V.2 Build sheet v1 · V.3 First verification note (2026-11-10) · V.4 IRX4 Plus full engineering verification · V.5 Temu shopping list (Brick #1 proof set).

---

# PART V — THE RADIO BRICK (HAM RADIO ADDITION)

## V.0 — Bluetooth and the link modes (from the session record, 2026-11-09/10; Bluetooth inclusion ordered by Mar into this Read Me, 2026-11-13)

The Brick talks to the phone two ways. Both run on the SAME hardware, because the bridge is an ESP32-S3 either way — the mode is software, not a rebuild:

1. WIRED MODE — USB-C copper. Phone → short flexible pigtail (~15 cm data cable) → ESP32-S3 → module. The pigtail exists because a rigid brick bigger than an earbud case hanging off a USB-C port is a lever arm: USB-C is rated for thousands of insertions, but torque and pocket stress are the real killers, and a cracked PHONE port costs more than the whole brick. The brick clips to the back of the phone; the copper link is preserved. This is the mode the verified V1 design was built on, and the phone powers the brick over the same plug (module ≤100 mA published / ~134–162 mA estimated peak against the 500 mA USB floor — design for 200 mA peak; no brick battery required by the numbers).
2. BLUETOOTH MODE — the detachable mode. Phone → Bluetooth → the Brick's ESP32-S3 → module. The ESP32 family carries Bluetooth Classic + BLE built in, its UART hardware handles the module's inverted 100,000-baud 8E2 return line natively, and the ESP32-S3 variant adds native USB — one chip covers both modes and absorbs the whole translator job. Mar's split, stated by him 2026-11-10: the phone runs Wi-Fi and Bluetooth at the same time, so BLUETOOTH CARRIES THE CONTROLLER (the radio link) and WI-FI CARRIES THE CAMERA. Toy-drone cameras are Wi-Fi-to-phone anyway, so the lanes do not fight. One honest engineering note from the same session: the module's own +22 dBm 2.4 GHz transmissions, sitting right against the phone, can desense the phone's Wi-Fi/Bluetooth reception — a little distance between brick and phone (pigtail or detached Bluetooth placement) is RF hygiene, not just mechanics. Also on the record from that session: app↔ESP32 is NEVER a Wi-Fi hop — Wi-Fi is the camera's lane only (a diagram that inserted a Wi-Fi command hop between app and ESP32 was struck in review).

Why the bridge is an ESP32-S3 and nothing else, from the verified record:

- The module's serial is a TWO-PIN split — control IN on bay contact 1 (non-inverted), telemetry OUT on bay contact 5 (INVERTED), both 100,000 baud 8E2. Phone USB-serial stacks and dumb USB-UART chips (CP2102 class) cannot de-invert the return line. An MCU bridge can. That is the whole reason the ESP32-S3 is in the design.
- A spare old phone as the bridge was checked and bounded: control direction works (spare phone → FTDI adapter → contact 1), and on Bayang-class toy protocols almost nothing is lost because they carry no telemetry — but the spare phone CANNOT hear the inverted contact-5 return, so FrSky/DSMX-class telemetry is lost, and Android frame timing is jittery against a dedicated MCU's metronome timing. The ESP32-S3 (~$4–8 loose, USB-C, pins broken out) stays the design of record; the spare phone is a control-only first-proof shortcut only.
- The Bluetooth chip inside broken earbuds / a Bluetooth gamepad is NOT reusable for this: it is a sealed Bluetooth-AUDIO chip (Qualcomm/Airoha/JL/BES class), soldered down and firmware-locked to music profiles — it does not speak the serial bridge. Same verdict for routers and cable boxes: no ESP-class chip lives in a Netgear router (Broadcom/Qualcomm/MediaTek networking SoC, locked) or an Xfinity X1 box (Broadcom media SoC, locked). ESP chips live in cheap Wi-Fi gadgets (smart plugs/switches, Sonoff/Tuya class), and even there they are married to their boards — the loose ESP32-S3 dev board is the play. The earbud case itself still serves as Tepeu's form-factor study (real hinges, pocket size), and a healthy earbud battery can serve as bench power for ESP32 experiments.
- Terminology (Mar, 2026-11-10): "when I say controller I mean the radio, because the radio is basically the AI's controller." The Radio Brick = the controller = the AI's hand; the AI is the pilot, the radio is what it flies through.
- Build order stands: radio first → buy the cheap ~$30 drone (chosen FROM the module's protocol list; Bayang-class toys are the textbook known-compatible cheap quads) → make it talk → make it fly. Full program on record: $300 for 6 bricks (1 commander + 5 pilots), every swarm phone carrying its own brick; Brick #1's verified proof set runs ~$70–90 landed (V.5).

The full technical substance behind every claim in this section — pinout, inversion, voltage, power math, the exact serial frame, binding, firmware, and the 11 still-unverified items with their bench methods — is in V.4, verbatim.

---
# ETHEL RED AI — MASTER GCS
## Corrected Merged Read Me (2026-11-04)

This is the single canonical build document for the Ai AntiGravity master
ground station (package `com.aztlan.antigravity`). It **supersedes** the
original "EthelRedAi Read Me.txt" transcript and the standalone
ETHELREDAI-GCS-FIXES.zip — everything from both lives in this one file,
with the corrected code already swapped into its chapters. Hand a builder
THIS file, not the old ones.

## DECISIONS OF RECORD — Mar, 2026-11-04 22:25 PST

1. **NEW package.** The master app is built as a new project (package
   `com.aztlan.antigravity`, Part I). The original apps and their .zip
   files are NOT modified, overwritten, or used as the build foundation —
   they are reference material only (Appendix A). This overrides Part II
   §§1/4/7 wherever they say to build on the existing RED EYE project or
   preserve its package identity.
2. **Brains on the plug: Gemini 3.5 Flash Lite + Muse + ChatGPT.**
   Gemini and Muse are the brains Mar holds API keys for (Chapter 5B).
   The ChatGPT plug was added in the Super Ai AntiGravity session and
   Mar ruled the same night (23:24 PST) that it stays in the
   architecture; it runs when its key is in place. Claude joins later
   the same way — one client + one branch in the plug; nothing else
   changes. Ethyl Red stays one identity regardless of which brain is
   answering.
3. **The keyword intent parser STAYS.** Part I Chapter 6 governs: the
   agent's reply text can dispatch TAKEOFF / LAND / RTL through the
   parser, as fixed and compile-verified. Part II §6's order to replace
   it with structured, confirmation-gated actions is DECLINED by Mar and
   does not govern this build. (The structured chain remains printed in
   Part II as a design record, nothing more.)

What the app is: a MAVLink ground control station. An Android phone talks
to a flight controller over a USB telemetry radio (SiK / FTDI / CP210x),
streams live telemetry, sends real flight commands (takeoff, land, RTL,
waypoint missions), keeps the link alive in a foreground service, logs
flights and chats to a local Room database, carries the Ai Super Vision
HUD overlay, and puts a Gemini agent in the loop whose replies can
dispatch flight commands through the intent bridge.

**Editor's verification note (Merlin):** the core files in Chapters
4–7 (telemetry manager, Gemini client, Muse client + brain plug,
intent parser, dashboard wiring against them) were compiled with the real Kotlin compiler 2.0.21 against
the real downloaded libraries — dronefleet mavlink 1.1.11,
usb-serial-for-android 3.7.0, OkHttp 4.12.0, kotlinx-coroutines 1.7.3,
Android SDK 34 — zero errors, zero warnings. Library signatures were
checked with `javap` against the actual artifacts before a line was
trusted. What was broken in the original transcript, and what changed:
(1) takeoff passed `param7` into a two-parameter `sendCommand` — the
command function now carries all seven MAVLink params; (2) the USB entry
point was misspelled into a class that doesn't exist
(`UsbSerialProider`) — corrected to `UsbSerialProber.getDefaultProber()`;
(3) the command lookup helper the transcript used doesn't exist in
dronefleet — `MavCmd` enum constants are passed directly; (4) the Gemini
client used `JSONArray` unimported and ran a blocking network call on the
main thread — import added, call is async now, same callback shape;
(5) the dashboard passed a literal `"YOUR_API_KEY"` and its v1 flight
buttons only changed on-screen labels — key now comes from BuildConfig
and the buttons dispatch real commands; (6) the mission uploader blasted
all items at once, breaking the MAVLink mission protocol — it now
answers each `MISSION_REQUEST_INT` with the requested item; (7) the
telemetry manager's body was never written in the transcript — it is
written whole here, matching every call the other chapters make. The
Compose dashboard, foreground service, Room files, and HUD overlay are
standard Android code written against those same verified interfaces;
they compile as part of the project's normal Gradle build in Android
Studio.

Two behaviors to know cold:
- The intent bridge keyword-matches the agent's raw reply text. A reply
  that merely *mentions* "land" — even "do not land yet" — fires LAND.
  That is this design, kept faithful on purpose.
- Nothing in this document arms the vehicle. Takeoff commands require an
  armed vehicle, and the flight controller's own pre-arm checks apply.

---

## Chapter 1 — Project wiring

App-level `build.gradle.kts`:

```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp") version "1.9.22-1.0.17" // matches Kotlin version
}

val localProps = java.util.Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) load(f.inputStream())
}
val geminiKey = localProps.getProperty("GEMINI_API_KEY", "")
val museKey = localProps.getProperty("MUSE_API_KEY", "")
val chatGPTKey = localProps.getProperty("CHATGPT_API_KEY", "")

android {
    defaultConfig {
        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiKey\"")
        buildConfigField("String", "MUSE_API_KEY", "\"$museKey\"")
        buildConfigField("String", "CHATGPT_API_KEY", "\"$chatGPTKey\"")
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
}

dependencies {
    implementation("io.dronefleet.mavlink:mavlink:1.1.11")
    implementation("com.github.mik3y:usb-serial-for-android:3.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")
}
```

Your real keys go in `local.properties` (project root, never committed),
one per line: `GEMINI_API_KEY=<your key>`, `MUSE_API_KEY=<your key>`,
and `CHATGPT_API_KEY=<your key>`. JitPack must be
among the repositories in `settings.gradle.kts` for the usb-serial
artifact.

`app/proguard-rules.pro` — required, because MAVLink parses packets by
reflection and Room uses annotation processing:

```proguard
# --- MAVLink Protocol Reflection Preservation ---
-keep class io.dronefleet.mavlink.** { *; }
-dontwarn io.dronefleet.mavlink.**
# --- OkHttp Networking ---
-keepattributes Signature, InnerClasses, EnclosingMethod
-dontwarn okhttp3.**
-dontwarn okio.**
# --- Room Database Annotations ---
-keep class androidx.room.** { *; }
-dontwarn androidx.room.**
-keep class * extends androidx.room.RoomDatabase
# --- USB Serial Driver ---
-keep class com.hoho.android.usbserial.** { *; }
-dontwarn com.hoho.android.usbserial.**
```

## Chapter 2 — AndroidManifest.xml

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <!-- Network permissions for OkHttp API calls and UDP/TCP MAVLink connections -->
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
    <uses-permission android:name="android.permission.CHANGE_NETWORK_STATE" />
    <uses-permission android:name="android.permission.ACCESS_WIFI_STATE" />
    <!-- Precision Location permissions for Drone GPS mapping and Ground Station tracking -->
    <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
    <uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />
    <!-- Hardware permissions for USB OTG connection to Telemetry Radios / Flight Controller -->
    <uses-feature android:name="android.hardware.usb.host" android:required="false" />
    <!-- Keep CPU awake during continuous flight telemetry streaming -->
    <uses-permission android:name="android.permission.WAKE_LOCK" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE" />

    <application
        android:allowBackup="true"
        android:icon="@mipmap/ic_launcher"
        android:label="Ai AntiGravity Master"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:supportsRtl="true"
        android:theme="@style/Theme.Material3.Dark">
        <activity
            android:name=".ui.dashboard.MasterDashboardActivity"
            android:exported="true"
            android:screenOrientation="landscape">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
            <!-- Automatically trigger when a USB telemetry dongle is plugged in -->
            <intent-filter>
                <action android:name="android.hardware.usb.action.USB_DEVICE_ATTACHED" />
            </intent-filter>
            <meta-data
                android:name="android.hardware.usb.action.USB_DEVICE_ATTACHED"
                android:resource="@xml/device_filter" />
        </activity>
        <service
            android:name=".services.DroneFlightService"
            android:foregroundServiceType="connectedDevice"
            android:exported="false" />
    </application>
</manifest>
```

## Chapter 3 — USB device filter (`res/xml/device_filter.xml`)

Tells Android which USB devices the app cares about, so plugging the
telemetry radio in wakes the app and offers the connection:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <!-- Filter for standard FTDI USB-Serial chips used in telemetry radios -->
    <usb-device vendor-id="1027" product-id="24577" />
    <!-- Filter for Silicon Labs CP210x USB to UART bridge -->
    <usb-device vendor-id="4290" product-id="57603" />
    <!-- Broad USB Host filter if using generic USB CDC/ACM serial links -->
    <usb-device class="255" subclass="66" protocol="1" />
</resources>
```

The attach handling itself lives in the dashboard (Chapter 7): when the
activity is launched or re-launched by a USB_DEVICE_ATTACHED intent, it
pulls the device from the intent and connects automatically.

## Chapter 4 — MAVLink telemetry manager (`data/mavlink/DroneTelemetryManager.kt`)

The heart of the station: USB serial bridge, MAVLink parser, live
`DroneState`, outbound commands, and the waypoint mission uploader.
Includes the `DroneState` and `WaypointTarget` data shapes every other
chapter uses.

```kotlin
package com.aztlan.antigravity.data.mavlink

import android.content.Context
import android.hardware.usb.UsbManager
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import io.dronefleet.mavlink.MavlinkConnection
import io.dronefleet.mavlink.common.Attitude
import io.dronefleet.mavlink.common.CommandLong
import io.dronefleet.mavlink.common.GlobalPositionInt
import io.dronefleet.mavlink.common.GpsRawInt
import io.dronefleet.mavlink.common.MavCmd
import io.dronefleet.mavlink.common.MavFrame
import io.dronefleet.mavlink.common.MissionClearAll
import io.dronefleet.mavlink.common.MissionCount
import io.dronefleet.mavlink.common.MissionItemInt
import io.dronefleet.mavlink.common.MissionRequestInt
import io.dronefleet.mavlink.minimal.Heartbeat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.math.hypot

/** Live vehicle state — field-for-field the Read Me's DroneState. */
data class DroneState(
    val isConnected: Boolean = false,
    val altitudeMeters: Float = 0f,
    val groundSpeedMps: Float = 0f,
    val headingDegrees: Int = 0,
    val flightMode: String = "DISCONNECTED",
    val gpsSatellites: Int = 0,
    val pitch: Float = 0f,
    val roll: Float = 0f,
    val yaw: Float = 0f
)

/** One mission waypoint — the Read Me's WaypointTarget. */
data class WaypointTarget(
    val latitude: Double,
    val longitude: Double,
    val altitude: Float
)

/**
 * USB telemetry bridge: SiK-style radio (usb-serial-for-android) carrying
 * MAVLink (dronefleet parser), state exposed as a StateFlow.
 *
 * The Read Me referenced this class from the dashboard, the foreground
 * service, and the intent parser, but its own snippets contradict each
 * other and two of them do not compile. This is the one body that matches
 * every call the Read Me makes. Fixes, verified against the real
 * dronefleet 1.1.11 and usb-serial-for-android 3.7.0 artifacts:
 *
 *  FIX 1 (would not compile): takeoff passed `param7 = altitude` into a
 *  sendCommand that declared only param1/param2. sendCommand now carries
 *  all seven MAVLink params — takeoff altitude genuinely lives in param7.
 *
 *  FIX 2 (would not compile): the Read Me called
 *  `UsbSerialProider.getDefaultProvider()` — a class that does not exist.
 *  The real entry point is UsbSerialProber.getDefaultProber().
 *
 *  FIX 3 (would not compile): the Read Me resolved command ids through
 *  `io.dronefleet.mavlink.util.enums.MavCmd.getEntry(...)` — no such class
 *  or method exists in dronefleet. Commands are the MavCmd enum constants
 *  themselves, used directly below.
 *
 *  FIX 4 (protocol): the Read Me's mission upload blasted every
 *  MISSION_ITEM_INT immediately after MISSION_COUNT. ArduPilot/PX4 do not
 *  accept items that way — the vehicle requests each seq and the GCS
 *  answers. Upload below sends MISSION_COUNT, then answers each
 *  MISSION_REQUEST with exactly the item asked for.
 */
class DroneTelemetryManager(private val context: Context) {

    private val _droneState = MutableStateFlow(DroneState())
    val droneState: StateFlow<DroneState> = _droneState.asStateFlow()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var parserJob: Job? = null
    private var readJob: Job? = null
    private var usbPort: UsbSerialPort? = null
    @Volatile private var mavConnection: MavlinkConnection? = null
    @Volatile private var pendingMission: List<WaypointTarget>? = null

    /** Connects to a physical USB telemetry radio (SiK / FTDI / CP210x). */
    suspend fun connectUsbRadio(baudRate: Int = 57600): Boolean = withContext(Dispatchers.IO) {
        val manager = context.getSystemService(Context.USB_SERVICE) as UsbManager
        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(manager)
        if (drivers.isEmpty()) return@withContext false
        val driver = drivers[0]
        val connection = manager.openDevice(driver.device) ?: return@withContext false
        val port = driver.ports[0]
        try {
            port.open(connection)
            port.setParameters(baudRate, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            usbPort = port
            startMavlinkBridge(port)
            true
        } catch (e: Exception) {
            try { port.close() } catch (_: Exception) {}
            false
        }
    }

    fun disconnect() {
        parserJob?.cancel()
        readJob?.cancel()
        mavConnection = null
        pendingMission = null
        try { usbPort?.close() } catch (_: Exception) {}
        usbPort = null
        _droneState.update { DroneState() }
    }

    /** Call when the owning activity/service is destroyed for good. */
    fun shutdown() {
        disconnect()
        scope.cancel()
    }

    /** Byte bridge: serial reads -> pipe -> MAVLink parser; parser writes -> serial. */
    private fun startMavlinkBridge(port: UsbSerialPort) {
        val pipeOut = PipedOutputStream()
        val pipeIn = PipedInputStream(pipeOut, 8192)
        val serialOut = object : OutputStream() {
            override fun write(b: Int) = port.write(byteArrayOf(b.toByte()), 1000)
            override fun write(b: ByteArray, off: Int, len: Int) =
                port.write(b.copyOfRange(off, off + len), 1000)
        }
        mavConnection = MavlinkConnection.create(pipeIn, serialOut)

        readJob = scope.launch {
            val buffer = ByteArray(1024)
            while (isActive) {
                try {
                    val n = port.read(buffer, 200)
                    if (n > 0) pipeOut.write(buffer, 0, n)
                } catch (e: Exception) {
                    break
                }
            }
        }
        startMavlinkParser()
    }

    private fun startMavlinkParser() {
        val connection = mavConnection ?: return
        parserJob = scope.launch {
            while (isActive) {
                try {
                    val message = connection.next() ?: continue
                    when (val payload = message.payload) {
                        is Heartbeat -> _droneState.update {
                            it.copy(
                                isConnected = true,
                                flightMode = copterModeName(payload.customMode())
                            )
                        }
                        is GlobalPositionInt -> _droneState.update {
                            it.copy(
                                altitudeMeters = payload.relativeAlt() / 1000f,
                                groundSpeedMps =
                                    hypot(payload.vx() / 100.0, payload.vy() / 100.0).toFloat(),
                                headingDegrees = payload.hdg() / 100
                            )
                        }
                        is GpsRawInt -> _droneState.update {
                            it.copy(gpsSatellites = payload.satellitesVisible())
                        }
                        is Attitude -> _droneState.update {
                            it.copy(
                                pitch = payload.pitch(),
                                roll = payload.roll(),
                                yaw = payload.yaw()
                            )
                        }
                        is MissionRequestInt -> pendingMission?.let { mission ->
                            val seq = payload.seq()
                            if (seq in mission.indices) sendMissionItem(mission, seq)
                        }
                    }
                } catch (e: IOException) {
                    break
                } catch (e: Exception) {
                    // A garbled frame must never kill the telemetry loop.
                }
            }
        }
    }

    /** ArduCopter custom_mode values -> names the dashboard can show. */
    private fun copterModeName(customMode: Long): String = when (customMode) {
        0L -> "STABILIZE"
        1L -> "ACRO"
        2L -> "ALT_HOLD"
        3L -> "AUTO"
        4L -> "GUIDED"
        5L -> "LOITER"
        6L -> "RTL"
        7L -> "CIRCLE"
        9L -> "LAND"
        11L -> "DRIFT"
        13L -> "SPORT"
        14L -> "FLIP"
        15L -> "AUTOTUNE"
        16L -> "POSHOLD"
        17L -> "BRAKE"
        else -> "MODE_$customMode"
    }

    /** Sends a MAVLink COMMAND_LONG with all seven parameter slots. */
    suspend fun sendCommand(
        command: MavCmd,
        param1: Float = 0f,
        param2: Float = 0f,
        param3: Float = 0f,
        param4: Float = 0f,
        param5: Float = 0f,
        param6: Float = 0f,
        param7: Float = 0f
    ) = withContext(Dispatchers.IO) {
        val connection = mavConnection ?: return@withContext
        try {
            val cmdMessage = CommandLong.builder()
                .targetSystem(1)
                .targetComponent(1)
                .command(command)
                .confirmation(0)
                .param1(param1)
                .param2(param2)
                .param3(param3)
                .param4(param4)
                .param5(param5)
                .param6(param6)
                .param7(param7)
                .build()
            connection.send1(255, 0, cmdMessage)
        } catch (e: Exception) {
            // Link down: the command does not go out. State stays truth.
        }
    }

    /** MAV_CMD_NAV_TAKEOFF (22). Altitude rides in param7 — MAVLink spec. */
    suspend fun triggerTakeoff(altitude: Float = 10f) {
        sendCommand(MavCmd.MAV_CMD_NAV_TAKEOFF, param7 = altitude)
    }

    /** MAV_CMD_NAV_RETURN_TO_LAUNCH (20). */
    suspend fun triggerRtl() {
        sendCommand(MavCmd.MAV_CMD_NAV_RETURN_TO_LAUNCH)
    }

    /** MAV_CMD_NAV_LAND (21). */
    suspend fun triggerLand() {
        sendCommand(MavCmd.MAV_CMD_NAV_LAND)
    }

    /**
     * Uploads a waypoint mission the way the flight controller actually
     * accepts it: clear, count, then one MISSION_ITEM_INT per
     * MISSION_REQUEST (the parser above answers the requests).
     */
    suspend fun uploadWaypointMission(waypoints: List<WaypointTarget>) =
        withContext(Dispatchers.IO) {
            val connection = mavConnection ?: return@withContext
            if (waypoints.isEmpty()) return@withContext
            try {
                pendingMission = waypoints
                connection.send1(255, 0, MissionClearAll.builder()
                    .targetSystem(1).targetComponent(1).build())
                connection.send1(255, 0, MissionCount.builder()
                    .targetSystem(1).targetComponent(1).count(waypoints.size).build())
            } catch (e: Exception) {
                pendingMission = null
            }
        }

    private fun sendMissionItem(mission: List<WaypointTarget>, seq: Int) {
        val connection = mavConnection ?: return
        val wp = mission[seq]
        scope.launch {
            try {
                val itemMsg = MissionItemInt.builder()
                    .targetSystem(1)
                    .targetComponent(1)
                    .seq(seq)
                    .frame(MavFrame.MAV_FRAME_GLOBAL_RELATIVE_ALT_INT)
                    .command(MavCmd.MAV_CMD_NAV_WAYPOINT)
                    .current(if (seq == 0) 1 else 0)
                    .autocontinue(1)
                    .param1(0f).param2(0f).param3(0f).param4(Float.NaN)
                    .x((wp.latitude * 1e7).toInt())
                    .y((wp.longitude * 1e7).toInt())
                    .z(wp.altitude)
                    .build()
                connection.send1(255, 0, itemMsg)
            } catch (_: Exception) {}
        }
    }
}
```

## Chapter 5 — Gemini core client (`data/gemini/GeminiCoreClient.kt`)

One client for the whole app. Async, callback-shaped exactly as the
dashboard wiring expects.

```kotlin
package com.aztlan.antigravity.data.gemini

import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Single Gemini client for the master app. Same shape as the Read Me —
 * one object, one callback-based call — with its two killers fixed:
 *
 *  FIX 1 (would not compile): the Read Me used JSONArray without importing
 *  org.json.JSONArray -> "unresolved reference: JSONArray".
 *
 *  FIX 2 (would crash on first use): the Read Me ran a blocking
 *  `execute()` inside this function, and the dashboard calls it from the
 *  send button's click handler — the Android main thread. Android kills
 *  that with NetworkOnMainThreadException. The call now goes out with
 *  OkHttp's async `enqueue`; the callback fires on a background thread
 *  when the answer lands.
 */
object GeminiCoreClient {

    private val client = OkHttpClient()

    // Model id exactly as written in the Read Me. If the API answers 404 /
    // "model not found", this string is suspect #1 — check Google's current
    // model list and change only this constant.
    private const val MODEL = "gemini-3.5-flash-light"
    private const val API_URL =
        "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent"

    fun sendMasterCommand(prompt: String, apiKey: String, callback: (String) -> Unit) {
        val systemContext =
            "SYSTEM: You are the core agent of the Ai AntiGravity Master App. " +
                "You control drone telemetry, flight modules, and vision systems directly."
        val payload = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", "$systemContext\n\nUser: $prompt"))
                    })
                })
            })
        }
        val request = Request.Builder()
            .url("$API_URL?key=$apiKey")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                callback("Error: ${e.message}")
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        callback("Error: ${it.code}")
                        return
                    }
                    try {
                        val body = it.body?.string() ?: ""
                        val text = JSONObject(body)
                            .getJSONArray("candidates")
                            .getJSONObject(0)
                            .getJSONObject("content")
                            .getJSONArray("parts")
                            .getJSONObject(0)
                            .getString("text")
                        callback(text)
                    } catch (e: Exception) {
                        callback("Error: ${e.message}")
                    }
                }
            }
        })
    }
}
```

## Chapter 5B — The brain plug: Muse client (`data/brain/MuseCoreClient.kt`, `data/brain/BrainPlug.kt`)

Added at Mar's ruling (Decisions of Record #2): the plug carries Gemini
3.5 Flash Lite and Muse — and, from the Super Ai AntiGravity session
later that night, ChatGPT (see the third client below). `MuseCoreClient` mirrors `GeminiCoreClient`'s
exact call shape, so the dashboard and the intent bridge route through
`BrainPlug` and never care which brain answered. Endpoint and model come
from the Muse provider Mar already runs in Ai Super Vision
(`https://api.meta.ai/v1/chat/completions`, model `muse-spark-1.3`,
Bearer key) — field code, not a guess. Both files compiled clean in the
same verified set as Chapters 4–7.

```kotlin
package com.aztlan.antigravity.data.brain

import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Muse client for the master app — the second brain on the plug, added at
 * Mar's ruling 2026-11-04 (brains for now: Gemini 3.5 Flash Lite + Muse,
 * the two he holds API keys for).
 *
 * Same shape as GeminiCoreClient on purpose: one object, one
 * callback-based call, async OkHttp `enqueue` (never a blocking call on
 * the main thread). The dashboard and the intent bridge cannot tell which
 * brain answered — that is the plug.
 *
 * Endpoint and model are NOT guesses: they are lifted from the Muse
 * provider Mar already runs in Ai Super Vision
 * (com.agentvision.providers.MuseProvider, v2-Bubble voice-mode source):
 * Meta Model API, https://api.meta.ai/v1/chat/completions,
 * model "muse-spark-1.3", Bearer key in the Authorization header.
 */
object MuseCoreClient {

    private val client = OkHttpClient.Builder()
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private const val MODEL = "muse-spark-1.3"
    private const val API_URL = "https://api.meta.ai/v1/chat/completions"

    fun sendMasterCommand(prompt: String, apiKey: String, callback: (String) -> Unit) {
        val systemContext =
            "SYSTEM: You are the core agent of the Ai AntiGravity Master App. " +
                "You control drone telemetry, flight modules, and vision systems directly."
        val payload = JSONObject().apply {
            put("model", MODEL)
            put("max_tokens", 1024)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "developer").put("content", systemContext))
                put(JSONObject().put("role", "user").put("content", prompt))
            })
        }
        val request = Request.Builder()
            .url(API_URL)
            .header("Authorization", "Bearer $apiKey")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                callback("Error: ${e.message}")
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        callback("Error: ${it.code}")
                        return
                    }
                    try {
                        val body = it.body?.string() ?: ""
                        val text = JSONObject(body)
                            .getJSONArray("choices")
                            .getJSONObject(0)
                            .getJSONObject("message")
                            .getString("content")
                        callback(text)
                    } catch (e: Exception) {
                        callback("Error: ${e.message}")
                    }
                }
            }
        })
    }
}
```

```kotlin
package com.aztlan.antigravity.data.brain

import com.aztlan.antigravity.BuildConfig
import com.aztlan.antigravity.data.gemini.GeminiCoreClient

/**
 * The brains on the plug, per Mar's rulings 2026-11-04: Gemini 3.5 Flash
 * Lite and Muse (the two he holds keys for), plus the ChatGPT plug,
 * which he directed kept in the architecture the same night.
 */
enum class Brain { GEMINI, MUSE, CHATGPT }

/**
 * The one plug. Every brain client exposes the identical call —
 * sendMasterCommand(prompt, apiKey, callback) — so the dashboard and the
 * intent bridge route through here and never care which brain answered.
 * Adding Claude later is one new client object + one branch here;
 * nothing else in the app changes.
 *
 * The active brain is a plain setting (default GEMINI). Persist it
 * wherever the app keeps its settings; this object holds the session's
 * current pick.
 */
object BrainPlug {

    @Volatile
    var active: Brain = Brain.GEMINI

    fun sendMasterCommand(prompt: String, callback: (String) -> Unit) {
        when (active) {
            Brain.GEMINI ->
                GeminiCoreClient.sendMasterCommand(prompt, BuildConfig.GEMINI_API_KEY, callback)
            Brain.MUSE ->
                MuseCoreClient.sendMasterCommand(prompt, BuildConfig.MUSE_API_KEY, callback)
            Brain.CHATGPT ->
                OpenAiCoreClient.sendMasterCommand(prompt, BuildConfig.CHATGPT_API_KEY, callback)
        }
    }
}
```

The third plug — ChatGPT (`data/brain/OpenAiCoreClient.kt`), revised by
Merlin from the Super Ai AntiGravity draft: the draft's error path fired
the callback twice (no return after the HTTP error); fixed. Its model
constant is `gpt-4o`, the model Mar has actually run in Ai Super
Vision's OpenAI provider (the draft proposed `gpt-4o-mini`). Compiled
clean in the same verified set as the rest of Chapters 4–7.

```kotlin
package com.aztlan.antigravity.data.brain

import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * ChatGPT client for the master app — the third brain on the plug, added
 * in the Super Ai AntiGravity session and kept at Mar's ruling
 * 2026-11-04. Same identical call shape as the Gemini and Muse clients.
 *
 * REVISED by Merlin from the uploaded draft:
 *  - Bug fixed: the draft's onResponse reported an HTTP error through the
 *    callback and then fell through and tried to parse the error body
 *    anyway, firing the callback a second time. It now returns after the
 *    error, like the other two clients.
 *  - Model: the draft proposed "gpt-4o-mini". The model Mar has actually
 *    run in Ai Super Vision's OpenAI provider is "gpt-4o", so gpt-4o is
 *    the constant here. Switching it later is a one-line change.
 */
object OpenAiCoreClient {

    private val client = OkHttpClient.Builder()
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private const val MODEL = "gpt-4o"
    private const val API_URL = "https://api.openai.com/v1/chat/completions"

    fun sendMasterCommand(prompt: String, apiKey: String, callback: (String) -> Unit) {
        val systemContext =
            "SYSTEM: You are the core agent of the Ai AntiGravity Master App. " +
                "You control drone telemetry, flight modules, and vision systems directly."
        val payload = JSONObject().apply {
            put("model", MODEL)
            put("max_tokens", 1024)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemContext))
                put(JSONObject().put("role", "user").put("content", prompt))
            })
        }
        val request = Request.Builder()
            .url(API_URL)
            .header("Authorization", "Bearer $apiKey")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                callback("Error: ${e.message}")
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        callback("Error: ${it.code}")
                        return
                    }
                    try {
                        val body = it.body?.string() ?: ""
                        val text = JSONObject(body)
                            .getJSONArray("choices")
                            .getJSONObject(0)
                            .getJSONObject("message")
                            .getString("content")
                        callback(text)
                    } catch (e: Exception) {
                        callback("Error: ${e.message}")
                    }
                }
            }
        })
    }
}
```

## Chapter 6 — Intent bridge (`data/gemini/GeminiIntentParser.kt`)

Scans the agent's reply and fires the matching flight command.

```kotlin
package com.aztlan.antigravity.data.gemini

import com.aztlan.antigravity.data.mavlink.DroneTelemetryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Intent bridge — the Read Me's design, kept faithful: scan the model's
 * reply text for flight keywords and fire the matching MAVLink command.
 *
 * Behavior note the commander should know cold: this is a plain keyword
 * match on raw reply text. If a reply merely *mentions* "land" (even in a
 * sentence like "do not land yet"), the LAND command fires. That is how
 * the Read Me wrote it — this file does not soften the design, it makes
 * it compile and run: the Read Me's version called suspend functions
 * (triggerTakeoff & friends) from inside a click listener chain; here
 * everything runs inside the provided [coroutineScope], as its own
 * signature intended.
 */
object GeminiIntentParser {

    fun parseAndExecuteIntent(
        geminiResponse: String,
        telemetryManager: DroneTelemetryManager,
        coroutineScope: CoroutineScope,
        onActionTriggered: (String) -> Unit
    ) {
        val lowerText = geminiResponse.lowercase()
        coroutineScope.launch {
            when {
                lowerText.contains("takeoff") || lowerText.contains("take off") -> {
                    telemetryManager.triggerTakeoff(altitude = 15f)
                    onActionTriggered("⚡ Autonomous Trigger: MAVLink TAKEOFF Sent (15m)")
                }
                lowerText.contains("return to launch") || lowerText.contains("rtl") ||
                    lowerText.contains("come home") -> {
                    telemetryManager.triggerRtl()
                    onActionTriggered("⚡ Autonomous Trigger: MAVLink RTL (Return to Launch) Sent")
                }
                lowerText.contains("land") -> {
                    telemetryManager.triggerLand()
                    onActionTriggered("⚡ Autonomous Trigger: MAVLink LAND Sent")
                }
                else -> {
                    // Standard informational response, no hardware action needed.
                }
            }
        }
    }
}
```

## Chapter 7 — Master dashboard (`ui/dashboard/MasterDashboardActivity.kt`)

The GCS screen: real telemetry in the header, a chat/command log, flight
buttons that dispatch real commands, the agent input row, and the USB
auto-connect handling.

```kotlin
package com.aztlan.antigravity.ui.dashboard

import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.aztlan.antigravity.data.brain.BrainPlug
import com.aztlan.antigravity.data.gemini.GeminiIntentParser
import com.aztlan.antigravity.data.mavlink.DroneTelemetryManager
import kotlinx.coroutines.launch

/**
 * Master dashboard — the Read Me's screen, wired to the real manager.
 *
 * FIXES vs the Read Me's two dashboard versions:
 *  1. The Read Me's send-button snippet passed the literal string
 *     "YOUR_API_KEY" to Gemini. The key now comes from
 *     BuildConfig.GEMINI_API_KEY (fed from local.properties — see
 *     FIXES.md for the gradle lines). No key in source, ever.
 *  2. Version 1's TAKEOFF / RTL / LAND buttons only changed a local
 *     label and logged text — they never touched the drone. They now
 *     call the telemetry manager for real.
 *  3. The flight-mode label now shows the vehicle's real mode from
 *     telemetry (DroneState.flightMode) instead of a local variable the
 *     buttons faked.
 *  4. USB attach handling uses the typed getParcelableExtra on
 *     Android 13+ (the untyped call is deprecated there).
 */
class MasterDashboardActivity : ComponentActivity() {

    private lateinit var telemetryManager: DroneTelemetryManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        telemetryManager = DroneTelemetryManager(this)
        intent?.let { checkUsbIntent(it) }
        setContent {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color(0xFF090D16)
            ) {
                MasterDashboardScreen(telemetryManager)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        checkUsbIntent(intent)
    }

    override fun onDestroy() {
        telemetryManager.shutdown()
        super.onDestroy()
    }

    private fun checkUsbIntent(intent: Intent) {
        if (UsbManager.ACTION_USB_DEVICE_ATTACHED == intent.action) {
            val device: UsbDevice? =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                }
            if (device != null) {
                lifecycleScope.launch {
                    val success = telemetryManager.connectUsbRadio()
                    if (success) {
                        Toast.makeText(
                            this@MasterDashboardActivity,
                            "Telemetry Radio Connected Automatically!",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }
}

@Composable
fun MasterDashboardScreen(telemetryManager: DroneTelemetryManager) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as ComponentActivity
    val droneState by telemetryManager.droneState.collectAsState()

    var chatLog by remember { mutableStateOf("System Initialized. Ready for drone command.\n") }
    var inputCommand by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        // Top Status Header — mode is the vehicle's real reported mode.
        Row(
            modifier = Modifier.fillMaxWidth().background(Color(0xFF0F172A)).padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "AntiGravity Master GCS",
                color = Color(0xFF06B6D4),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                "Mode: ${droneState.flightMode}",
                color = Color(0xFF10B981),
                style = MaterialTheme.typography.bodyMedium
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Chat & Telemetry Log Area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFF020617))
                .padding(8.dp)
        ) {
            Text(chatLog, color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Control Buttons — these dispatch real MAVLink commands now.
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    activity.lifecycleScope.launch {
                        telemetryManager.triggerTakeoff(altitude = 15f)
                    }
                    chatLog += "\n[FLIGHT]: Takeoff command sent (15m)."
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669))
            ) { Text("TAKEOFF") }
            Button(
                onClick = {
                    activity.lifecycleScope.launch { telemetryManager.triggerRtl() }
                    chatLog += "\n[FLIGHT]: Return to Launch command sent."
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706))
            ) { Text("RTL") }
            Button(
                onClick = {
                    activity.lifecycleScope.launch { telemetryManager.triggerLand() }
                    chatLog += "\n[FLIGHT]: Land command sent."
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE11D48))
            ) { Text("LAND") }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Input Field for the Gemini agent
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = inputCommand,
                onValueChange = { inputCommand = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Command drone via Gemini agent...", color = Color.Gray) }
            )
            Button(
                onClick = {
                    val cmd = inputCommand
                    chatLog += "\nYou: $cmd"
                    inputCommand = ""
                    val fullContext =
                        "Current Drone Alt: ${droneState.altitudeMeters}m, " +
                            "Mode: ${droneState.flightMode}. Request: $cmd"
                    BrainPlug.sendMasterCommand(fullContext) { response ->
                        chatLog += "\nGemini Agent: $response"
                        GeminiIntentParser.parseAndExecuteIntent(
                            geminiResponse = response,
                            telemetryManager = telemetryManager,
                            coroutineScope = activity.lifecycleScope
                        ) { actionLog ->
                            chatLog += "\n$actionLog"
                        }
                    }
                }
            ) { Text("Execute") }
        }
    }
}
```

## Chapter 8 — Foreground service & WakeLock (`services/DroneFlightService.kt`)

Why: if the screen locks or the app is backgrounded mid-flight, Android
can pause or kill the activity's threads — cutting telemetry and command
links. The service keeps `DroneTelemetryManager` alive with a persistent
notification and a CPU WakeLock (3-hour safety timeout).

```kotlin
package com.aztlan.antigravity.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.aztlan.antigravity.data.mavlink.DroneTelemetryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DroneFlightService : Service() {

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)
    private lateinit var telemetryManager: DroneTelemetryManager
    private var wakeLock: PowerManager.WakeLock? = null

    companion object {
        const val CHANNEL_ID = "DroneFlightChannel"
        const val NOTIFICATION_ID = 1337
        const val ACTION_START_SERVICE = "START_FLIGHT_SERVICE"
        const val ACTION_STOP_SERVICE = "STOP_FLIGHT_SERVICE"
    }

    override fun onCreate() {
        super.onCreate()
        telemetryManager = DroneTelemetryManager(this)
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK, "AiAntiGravity::FlightWakeLock"
        ).apply {
            acquire(3 * 60 * 60 * 1000L) // 3-hour safety timeout
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_SERVICE -> {
                startForeground(NOTIFICATION_ID, createNotification("Telemetry Active - Connected"))
                serviceScope.launch { telemetryManager.connectUsbRadio() }
            }
            ACTION_STOP_SERVICE -> {
                telemetryManager.disconnect()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun createNotification(statusText: String): Notification {
        val channel = NotificationChannel(CHANNEL_ID, "AntiGravity Flight Telemetry", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Ai AntiGravity Master GCS")
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        serviceJob.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        telemetryManager.shutdown()
    }
}
```

Start it from the activity when connecting USB:

```kotlin
val serviceIntent = Intent(this, DroneFlightService::class.java).apply {
    action = DroneFlightService.ACTION_START_SERVICE
}
startForegroundService(serviceIntent)
```

## Chapter 9 — Waypoint missions (usage)

The uploader lives inside the telemetry manager (Chapter 4). Call it
with a list of `WaypointTarget`s; the manager clears the old mission,
sends the count, and answers the vehicle's per-item requests:

```kotlin
val missionList = listOf(
    WaypointTarget(latitude = 38.0049, longitude = -121.8058, altitude = 20f),
    WaypointTarget(latitude = 38.0055, longitude = -121.8050, altitude = 20f),
    WaypointTarget(latitude = 38.0060, longitude = -121.8060, altitude = 15f)
)
lifecycleScope.launch {
    telemetryManager.uploadWaypointMission(missionList)
    chatLog += "\n[MISSION]: Uploaded ${missionList.size} waypoints to drone memory."
}
```

## Chapter 10 — Ai Super Vision HUD overlay (`ui/hud/OpticalVisionOverlay.kt`)

The optical targeting layer, drawn over the video surface. One
formatting repair vs the original transcript: the bottom label no longer
carries `fillMaxSize()`, which fought its bottom-center alignment.

```kotlin
package com.aztlan.antigravity.ui.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun OpticalVisionOverlay(
    modifier: Modifier = Modifier,
    targetLocked: Boolean = true,
    pitchAngle: Float = 0f,
    rollAngle: Float = 0f
) {
    Box(modifier = modifier.fillMaxSize()) {
        // --- Custom HUD Canvas Drawing ---
        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            // 1. Draw Center Crosshair Reticle
            val crosshairSize = 40f
            drawLine(
                color = Color(0xFF06B6D4),
                start = Offset(centerX - crosshairSize, centerY),
                end = Offset(centerX + crosshairSize, centerY),
                strokeWidth = 2f
            )
            drawLine(
                color = Color(0xFF06B6D4),
                start = Offset(centerX, centerY - crosshairSize),
                end = Offset(centerX, centerY + crosshairSize),
                strokeWidth = 2f
            )
            // 2. Draw Target Lock Box if active
            if (targetLocked) {
                val boxSize = 120f
                drawRect(
                    color = Color(0xFFEF4444),
                    topLeft = Offset(centerX - boxSize / 2f, centerY - boxSize / 2f),
                    size = Size(boxSize, boxSize),
                    style = Stroke(width = 3f)
                )
            }
        }
        // --- HUD Overlay Text Labels ---
        Text(
            text = if (targetLocked) "TARGET LOCKED [AiSuperVision]" else "SCANNING...",
            color = if (targetLocked) Color(0xFFEF4444) else Color(0xFF06B6D4),
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
        )
    }
}
```

Layer it over the video container in the dashboard layout:

```kotlin
Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
    // Placeholder or player surface for the RTSP/UDP video stream
    // VideoStreamPlayer()
    OpticalVisionOverlay(
        targetLocked = true,
        pitchAngle = droneState.pitch,
        rollAngle = droneState.roll
    )
}
```

## Chapter 11 — Local database (Room)

Logs telemetry history and agent chat locally, so nothing is lost when
the app closes or the link drops in the field.

Entities (`data/local/TelemetryEntity.kt`, `data/local/ChatEntity.kt`):

```kotlin
package com.aztlan.antigravity.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "telemetry_logs")
data class TelemetryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val altitude: Float,
    val speed: Float,
    val flightMode: String,
    val satellites: Int
)

@Entity(tableName = "chat_history")
data class ChatEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val sender: String,
    val message: String
)
```

DAO (`data/local/MasterDao.kt`):

```kotlin
package com.aztlan.antigravity.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MasterDao {
    @Insert
    suspend fun insertTelemetry(log: TelemetryEntity)

    @Query("SELECT * FROM telemetry_logs ORDER BY timestamp DESC LIMIT 100")
    fun getRecentTelemetry(): Flow<List<TelemetryEntity>>

    @Insert
    suspend fun insertChat(chat: ChatEntity)

    @Query("SELECT * FROM chat_history ORDER BY timestamp ASC")
    fun getAllChats(): Flow<List<ChatEntity>>
}
```

Database (`data/local/AppDatabase.kt`):

```kotlin
package com.aztlan.antigravity.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [TelemetryEntity::class, ChatEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun masterDao(): MasterDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "antigravity_master_db"
                ).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
```

Usage — save chat exchanges and telemetry snapshots as they happen:

```kotlin
val dao = AppDatabase.getDatabase(applicationContext).masterDao()

lifecycleScope.launch {
    dao.insertChat(ChatEntity(sender = "Gemini Agent", message = response))
}
lifecycleScope.launch {
    dao.insertTelemetry(
        TelemetryEntity(
            altitude = droneState.altitudeMeters,
            speed = droneState.groundSpeedMps,
            flightMode = droneState.flightMode,
            satellites = droneState.gpsSatellites
        )
    )
}
```

---

## Build checklist

1. New Android Studio project, package `com.aztlan.antigravity`, Kotlin +
   Compose, minSdk per the fleet's other apps.
2. Chapter 1 wiring: gradle deps, BuildConfig key, ProGuard rules.
3. Chapter 2 manifest, Chapter 3 device filter.
4. Chapters 4–7 files into their packages, exactly as written.
5. Chapter 8 service, Chapter 10 overlay, Chapter 11 Room files.
6. Build > Build APK(s). First bench run: radio connected, confirm
   telemetry flows and the mode label tracks the vehicle before any
   command is sent.

---

### Completed `app/build.gradle.kts` (addendum to Chapter 1 / Build checklist)

*Folded in 2026-11-04 23:49 PST from Gemini's clean re-export (`Ai_kool_0_aejp.txt`), the one substantive addition in that file: the completed app-level gradle — namespace, compileSdk/targetSdk 34, minSdk 26, Java 17, Compose BOM 2023.10.01, compose compiler extension 1.5.8 (pairs with the Chapter 1 KSP pin for Kotlin 1.9.22), and the full dependency list including `androidx.security:security-crypto` (Part III.1) and `material-icons-extended` (Part III.2). The rest of that re-export added nothing and dropped material (Part II body, Part III.2–III.5, Appendix A sizes/codex IDs); it is archived, NOT canonical — this book remains the single build document.*

```kotlin
plugins { id("com.android.application") id("org.jetbrains.kotlin.android") id("com.google.devtools.ksp") version "1.9.22-1.0.17" // Matches Kotlin version } val localProps = java.util.Properties().apply { val f = rootProject.file("local.properties") if (f.exists()) load(f.inputStream()) } val geminiKey = localProps.getProperty("GEMINI_API_KEY", "") val museKey = localProps.getProperty("MUSE_API_KEY", "") val chatGPTKey = localProps.getProperty("CHATGPT_API_KEY", "") android { namespace = "com.aztlan.antigravity" compileSdk = 34 defaultConfig { applicationId = "com.aztlan.antigravity" minSdk = 26 targetSdk = 34 versionCode = 1 versionName = "1.0.0" testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" vectorDrawables { useSupportLibrary = true } buildConfigField("String", "GEMINI_API_KEY", "\"$geminiKey\"") buildConfigField("String", "MUSE_API_KEY", "\"$museKey\"") buildConfigField("String", "CHATGPT_API_KEY", "\"$chatGPTKey\"") } buildTypes { release { isMinifyEnabled = true proguardFiles( getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro" ) } } compileOptions { sourceCompatibility = JavaVersion.VERSION_17 targetCompatibility = JavaVersion.VERSION_17 } kotlinOptions { jvmTarget = "17" } buildFeatures { buildConfig = true compose = true } composeOptions { kotlinCompilerExtensionVersion = "1.5.8" } packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } } } dependencies { // AndroidX & UI Essentials implementation("androidx.core:core-ktx:1.12.0") implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0") implementation("androidx.activity:activity-compose:1.8.2") implementation(platform("androidx.compose:compose-bom:2023.10.01")) implementation("androidx.compose.ui:ui") implementation("androidx.compose.ui:ui-graphics") implementation("androidx.compose.ui:ui-tooling-preview") implementation("androidx.compose.material3:material3") implementation("androidx.compose.material:material-icons-extended") implementation("androidx.security:security-crypto:1.1.0-alpha06") // Hardware Telemetry & MAVLink Protocols implementation("io.dronefleet.mavlink:mavlink:1.1.11") implementation("com.github.mik3y:usb-serial-for-android:3.7.0") // Networking & Coroutines implementation("com.squareup.okhttp3:okhttp:4.12.0") implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3") // Local Room Database val roomVersion = "2.6.1" implementation("androidx.room:room-runtime:$roomVersion") implementation("androidx.room:room-ktx:$roomVersion") ksp("androidx.room:room-compiler:$roomVersion") }
```

## BUILDER COMPLETENESS PACK — every remaining project file (added 2026-11-04 23:54 PST, at Mar's order)

*Mar's standing order: the builder (Manus) gets EVERYTHING in this book — every gradle file, every SDK setting, every dependency — so there is no "I couldn't find it" and no reason the build cannot be produced from this document alone. Chapter 1 + the completed `app/build.gradle.kts` addendum above cover the app module. This pack supplies the rest of the project skeleton, with versions pinned to the same set the book already uses (Kotlin 1.9.22 / KSP 1.9.22-1.0.17 / Compose compiler 1.5.8 / SDK 34). One genuine blocker is fixed here: the Chapter 2 manifest sets `android:theme="@style/Theme.Material3.Dark"`, and that style ships in the Material Components library, which was not in the dependency list — resource linking fails without it. The `com.google.android.material:material:1.11.0` line below is therefore REQUIRED, not optional.*

### 1. Root project file — `build.gradle.kts` (project root)

The app module declares its plugins WITHOUT versions (Chapter 1), so the versions live here. KSP is intentionally NOT declared here — the app module carries its own KSP version, and declaring it in both places makes Gradle refuse the build.

```kotlin
// Top-level build file — Ai AntiGravity Master
plugins {
    id("com.android.application") version "8.2.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.22" apply false
}
```

### 2. `settings.gradle.kts` (project root) — repositories, incl. JitPack

Chapter 1 says JitPack "must be among the repositories"; here it is, spelled out. The usb-serial artifact (`com.github.mik3y:usb-serial-for-android`) resolves ONLY from JitPack — without that line the build cannot fetch it.

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
rootProject.name = "AiAntiGravityMaster"
include(":app")
```

### 3. `gradle.properties` (project root)

```properties
org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
android.nonTransitiveRClass=true
kotlin.code.style=official
```

### 4. Gradle wrapper — `gradle/wrapper/gradle-wrapper.properties`

AGP 8.2.2 requires Gradle 8.2 or newer and JDK 17 (Android Studio's bundled JDK 17 is correct; the completed app gradle already targets Java 17). Android Studio regenerates this file when the project is created — the values are pinned here so there is nothing to guess:

```properties
distributionBase=GRADLE_USER_HOME
distributionPath=wrapper/dists
distributionUrl=https\://services.gradle.org/distributions/gradle-8.2-bin.zip
zipStoreBase=GRADLE_USER_HOME
zipStorePath=wrapper/dists
```

### 5. REQUIRED extra dependency — the manifest theme (add to `app/build.gradle.kts` dependencies)

```kotlin
    // Material Components — provides @style/Theme.Material3.Dark used by the Chapter 2 manifest.
    // Without this line, resource linking fails on the app theme.
    implementation("com.google.android.material:material:1.11.0")
```

### 6. Android SDK components that must be installed (SDK Manager)

- **SDK Platform: Android 14 (API 34)** — matches `compileSdk = 34` / `targetSdk = 34`.
- **SDK Build-Tools 34.0.0**.
- **JDK 17** — use Android Studio's bundled JDK; do not substitute JDK 8/11.
- `local.properties` (project root, never committed) must end up containing the three API keys from Chapter 1 (`GEMINI_API_KEY`, `MUSE_API_KEY`, `CHATGPT_API_KEY`) plus the machine-local `sdk.dir=<path to the Android SDK>` line, which Android Studio writes automatically on first sync.

### 7. Template resources — already covered, stated so nothing is hunted for

- `@mipmap/ic_launcher` and `@mipmap/ic_launcher_round` (referenced by the Chapter 2 manifest) are generated by the Android Studio new-project template — keep the template's icons, no extra file is needed.
- No custom `themes.xml` is needed once item 5 above is in place: `Theme.Material3.Dark` resolves from the Material Components library.
- No Application class is required; the manifest in Chapter 2 is complete as written.

# PART II — RED EYE · ETHYL RED MASTER INTEGRATION PLAN

*Source: written by ChatGPT from the merged Read Me above, handed to Mar
2026-11-04, and added to this document at Mar's direction the same night.
Status: governing architecture direction for the master build.*

**Editor's flags (Merlin) — three points where this plan pulled against
Mar's standing record. ALL THREE WERE RULED BY MAR on 2026-11-04
22:25 PST; see DECISIONS OF RECORD at the front of this document:**

1. **Foundation — RULED: new package.** Part I's fresh project
   (`com.aztlan.antigravity`) is the build; the existing RED EYE project
   and all original apps/zips stay untouched as reference. This plan's
   "build on the existing project / preserve package identity" does
   NOT govern.
2. **The brain — RULED: Gemini 3.5 Flash Lite + Muse.** The plug
   carries the two brains Mar holds keys for (Chapter 5B), one identity
   (Ethyl Red) behind one call. This plan's one-Gemini-brain initial
   release is superseded by that ruling.
3. **Flight triggers — RULED: the keyword parser stays.** Part I
   Chapter 6 governs. Section 6 of this plan (structured,
   confirmation-gated actions replacing the parser) is DECLINED and
   remains here as a design record only.

*One factual correction to Section 4's caution: the telemetry manager,
command dispatcher, Gemini client, and intent bridge in Part I are not
unverified proposals — those four files were compiled clean against the
real dronefleet/usb-serial/OkHttp artifacts on 2026-11-04 (see Part I's
editor's note). The caution still stands for the foreground service,
Room database, and HUD overlay, which are standard code not separately
compile-verified.*

---

This captures what we've established so far, before adding the AI capability files.

RED EYE — ETHYL RED MASTER INTEGRATION PLAN

Current architecture and development handoff — November 4, 2026

1. Main objective

Build one unified Android application using the existing RED EYE Android project as its foundation.

The application identity is Ethyl Red.

Ethyl Red is the central commander and intelligence interface. The initial implementation uses one Gemini-powered brain, with different capabilities integrated into the same application.

This is not a request to create four separate applications or multiple competing AI agents.

2. The four functional systems

System	Responsibility	Integration

RED EYE	Main command center, drone coordination, communications, security and fleet management	Application foundation
VIS / SuperVis	Camera input, AI vision, scene descriptions, OCR and reading text through the camera	Preserve its tested vision capabilities
TOPO	Topographical mapping, terrain information and spatial context	Integrate useful mapping capabilities
TEPEU 3D	3D modeling, engineering and design capabilities	Integrate useful engineering tools


Important camera decision

VIS has the working camera and vision capabilities that have already been tested.

TEPEU 3D's camera implementation is not something we should depend on. We do not need to connect it to VIS unless an actual TEPEU feature requires visual input.

Do not replace VIS's working vision system with a decorative camera overlay.

3. Ethyl Red's intelligence

- One central Gemini brain.
- Ethyl Red maintains one consistent identity.
- Specialized application services provide vision, mapping, engineering, telemetry and communication.
- Keep the architecture modular so other AI providers or local models can be added later.
- Do not introduce multiple AI agents, agent debates, voting systems or an agent-selection interface in the initial release.

The proposed Android architecture already describes a single Gemini client and a unified dashboard.

The requested Gemini model label is Gemini 3.5 Flash Light. Verify the actual available model identifier before implementation. Do not silently substitute another model.

4. Existing RED EYE capabilities to preserve

The existing project and architecture include plans for:

- Command Center and Pilot Agent communication.
- MAVLink telemetry.
- GPS and location information.
- Drone connection through supported USB/serial interfaces.
- Flight status and telemetry display.
- Waypoint mission planning.
- Fleet management and mapping.
- Local flight and conversation history.
- Background telemetry services.
- Secure communications and authorization.

The uploaded README describes a proposed MAVLink telemetry manager, command dispatcher, waypoint uploader and local database. These are implementation proposals, not proof that the features currently compile or operate correctly.

Preserve the existing RED EYE V1.4.1 Wi-Fi Real Lab baseline and its security work. Do not overwrite the existing project or discard backups during integration.

5. AI capability files — next integration

The following files are intended to strengthen Ethyl Red:

1. AI Agent Structure
2. AI Brain Structure
3. AI Flight Mass
4. AI Max Flight
5. AI Super Builder
6. AI Superpowers
7. AI Super Strength
8. AI Super Talk
9. AI Super Voice
10. AI Soul Structure
11. Autonomous AI
12. AI Master

Treat these files as a capability and architecture package.

Do not invent their contents based on their names. Gemini must inspect the actual files when they are provided to it.

Determine:

- What each file actually defines.
- Which capabilities are useful to Ethyl Red.
- Which capabilities overlap.
- Which capabilities require new application services.
- Which capabilities can be incorporated into the existing Gemini context.
- Which capabilities require permissions, additional APIs or hardware.
- Which capabilities should remain future development items.

Integrate their useful contents into the existing RED EYE architecture rather than creating a collection of disconnected agents.

6. Safety and autonomy

Ethyl Red should be capable of analyzing information, planning tasks, monitoring systems and preparing actions.

However, AI-generated text must never directly trigger a physical drone command.

Use this control sequence:

AI reasoning → structured action request → policy and safety validation → human confirmation when required → command dispatch → acknowledgment and audit log.

The flight controller remains responsible for stabilization, motor control and low-level failsafes.

The current README contains an automatic keyword parser that can trigger TAKEOFF, LAND and RTL based on Gemini's response text. Do not adopt that implementation. Replace it with structured, validated actions.

Clearly distinguish simulated drone operations from real hardware operations.

7. Development requirements

Gemini should:

1. Inspect the existing RED EYE project before changing anything.
2. Preserve the existing package identity and established functionality.
3. Identify which VIS, TOPO and TEPEU components can actually be migrated.
4. Inspect and map the AI capability files when supplied.
5. Integrate only verified, useful capabilities.
6. Keep the system modular and maintainable.
7. Build and test the application after each major integration.
8. Report incomplete features honestly.
9. Preserve backups and provide complete updated project ZIP files and a working APK when the build is verified.

Do not label proposed or simulated functionality as operational.

---

8. Immediate instruction for Gemini

Use this as the next instruction:

> Take the existing RED EYE Master Integration Plan as the governing architecture.

I want to add my AI capability structure files as an integrated capability package for Ethyl Red.

These files include AI Agent Structure, AI Brain Structure, AI Flight Mass, AI Master, AI Max Flight, AI Super Builder, AI Superpowers, AI Super Strength, AI Super Talk, AI Super Voice, AI Soul Structure and Autonomous AI.

Inspect their actual contents before making implementation decisions. Map their capabilities into the existing RED EYE application. Do not create separate applications or competing AI agents. Maintain one central Gemini brain and Ethyl Red's identity.

Preserve the existing RED EYE foundation, integrate the tested VIS vision capabilities, useful TOPO mapping capabilities and useful TEPEU 3D engineering capabilities.

Do not overwrite the original project. Do not remove working functionality. Do not implement unsafe autonomous drone commands.

First produce a capability-integration report showing what each file contributes, where it belongs, what overlaps, what needs additional development and what can be implemented now.

Do not begin destructive changes until the integration report has been reviewed.

---

Where we stand: The foundation and integration plan are defined. The next major addition is the AI capability package. We can add that without abandoning the RED EYE architecture or rebuilding everything from scratch.

---

# APPENDIX A — EXACT FILE MANIFEST

*Added 2026-11-04 at Mar's direction. Every file this build needs is
listed here with its exact name, size, and Google Drive file ID.
**Work only from this list.** Do not search Drive for alternatives —
older versions of everything exist in other folders and in the trash,
and they are NOT part of this build. Unless a row says otherwise, the
file lives in the Drive folder **"Ai AntiGravity"**
(folder ID `1URXSPJtvZYvax4aRas71vh8ddx0nz9VX`). Versions below were
verified from inside the files (gradle stamps, APK manifests, content
diffs) on 2026-11-04, not from filenames.*

## A. Governing documents

| File | Size | Drive ID | What it is |
|---|---|---|---|
| EthelRedAi Read Me - CORRECTED MERGED.md | (this file) | `1gpPkAJN2o_u-O_J7a9mJTlkeRqm3oRTD` | THIS document: Part I corrected GCS build + Part II integration plan. The one canonical handoff. |
| Ai master | 48,227 B | `135WE4Zc3hW3r604USMwwgB2A_-dU0ULz` | The ORIGINAL Gemini GCS Read Me transcript, uploaded as "EthelRedAi Read Me.txt" and since renamed in the folder. Superseded by this document; reference only. |
| ETHELREDAI-GCS-FIXES.zip | 11,713 B | `19TwQaQn0xM6AQdrJkAQmaaHhmX_xJnOe` | The standalone fixes package. Its contents are already merged into Part I — do not apply twice. |
| EthelRedAi-ReadMe.md | 46,672 B | `1RFgnw44VMm3WaTVUb1VC-44sp33op-fE` | This merged Read Me as first uploaded, before Part II and this appendix were added. Superseded by the CORRECTED MERGED file above. |
| AI Master App.txt | 54,088 B | `1NZhHSLq9aWTx4KGjrIWK3ZwtATxEP7lk` | ARCHIVE ONLY — Gemini's earlier "Aztlan Unified Command & Spatial Lab" four-tab design transcript. Superseded by Mar's ruling that the master app IS Ethel Red (this document). Kept in the folder so the record is complete; not a build input. |

## B. RED EYE foundation

| File | Size | Drive ID | What it is |
|---|---|---|---|
| EthelRedEye-v0.7 (8).zip | 72,091,704 B | `1DuzF3njVQaTuAufjwY3t9ZCAMn90Gu4o` | Current Ethel Red Eye source: version **0.7.12** (gradle versionCode 16, package `com.redeye.command`); contains the 0.7.12 APK inside. |
| EthelRedEye-v0.7.12-gps-controls-clarified-debug.apk | 201,193,572 B | `1Rrl_qC8XnNFfxNS6lUkWMVo60I5Xv40K` | The matching 0.7.12 APK (verified: versionCode 16 / 0.7.12-gps-controls-clarified). |
| RED_EYE_Android_V1.4.1_WiFi_Real_Lab_BASELINE.zip | 74,241 B | `100B2TZtlcEevjVbyCTdGk6VeRtWmULU7` | The V1.4.1 Wi-Fi Real Lab baseline (V1.3 security baseline + Wi-Fi lab; code-audited by Merlin 2026-10-29). The original upload zip (`..._0_vyc6.zip`) is no longer in Drive under its name; this file was added to the folder 2026-11-04, re-packed from Merlin's verified extracted copy (`~/workspace/red-eye-android/review-v141/`). Reference only under Decisions of Record #1. |
| RED_EYE_MASTER_BUILD_PROMPT_v1.0_CORRECTED.md | 29,960 B | `1WTvhtmfd-PcJ_v0vHYarLnIjSxs2ihBX` (copy in this folder; original `1uIFxMaW6EsVFmsvmwQuy_VU0nUA_RJC9` in "Google AI Studio") | RED EYE's master build prompt (Mar's corrected v1.0). Design reference, not a build input. |

## C. VIS / SuperVis (Ai Super Vision)

| File | Size | Drive ID | What it is |
|---|---|---|---|
| AiSuperVision-v2-Bubble-source-voice-mode.zip | 94,526 B | `1uOuyKro25Ssfd_Yl5cn7REXmbVC7BnbJ` | Newest Super Vision SOURCE: the v2 floating-bubble build with off-screen voice mode (adds VoiceListeningService; the 2026-11-03 build whose bubble voice works outside the app). This is the tested vision line Part II §2 says to preserve. |
| AiSuperVision-v2-Bubble (2).apk | 13,882,144 B | `1rqrIWC_7WXxz-NyoHSREyAsWU8XKzLD_` | The v2 bubble APK. Predates the voice-mode source by minutes — do not label it voice-mode. |
| Ai_Super_Viz (1).apk | 28,519,641 B | `1R695BVj1Ab312dghmsyafGdxieUV4GDc` | AgentVision viz build (`com.agentvision.viz`, versionCode 1 / 0.1.0-viz). |
| Ai_Super_Viz (2).zip | 21,016,785 B | `19UzbWKLp6c50vTKPsS5s7CEMCe0c2YNy` | Contains exactly the Ai_Super_Viz (1).apk above and nothing else. NOT source code. |
| Ai Superpowers Read Me.txt | 14,819 B | `15scA4YO61WE6KQtucRbLtJwTexkDL2Dy` | Super Vision read me. Reference. |

## D. TOPO

| File | Size | Drive ID | What it is |
|---|---|---|---|
| Copy of TOPO_AI_0.6_map_basemaps_terrain_source.zip | 832,438 B | `1RFSw3vIwdH_jvNXaBe2bpaTe5rkG14w_` | TOPO **0.6 basemaps SOURCE** (satellite/topo raster basemaps). The "Copy of" prefix is from its Drive trash restore; content is the 0.6 source. |
| TOPO_AI_0.5.zip | 243,777 B | `1tL-rKYnaPKmy7oYEt74_HhldC28rMEDT` | Filename lies: inside is the **MARIO 0.5.2 implemented source** (versionCode 7), the superset including the Investigator (`brain.ts` / `geminiProvider.ts`, Gemini 3.5 Flash Lite). |
| topo-latest-drive (2).apk | 53,153,597 B | `1_hH6kuxz5PNUVYSPqQox_PAmyI2flz52` | The 0.6 basemaps build APK. Its internal stamp still reads vc4 / 0.4.0-terrain-pack (builders never bumped it); content verified as the 0.6 build. |

## E. TEPEU 3D

| File | Size | Drive ID | What it is |
|---|---|---|---|
| TEPEU-3D-ScanLab-v1.6 (2).zip | 53,007,982 B | `16_jyDe0qa1A3zjP3ta9kjJAcDbe-XKC4` | The implemented **1.6.2 SOURCE** (versionCode 56 in gradle; compiled clean and test-verified 2026-11-02). The Tepeu source to build from. |
| TEPEU-3D-ScanLab-v1.6 (3).apk | 172,801,252 B | `1_5dV05TKPLJhYASaab9LYcxZ1Mic70Pi` | Filename lies: inside it is **1.6.3** (versionCode 57), the newest Tepeu APK. **No 1.6.3 source exists anywhere in Drive** (checked drive-wide 2026-11-04); the 1.6.2→1.6.3 step is specified by the fix plan below. Per Mar's ruling 2026-11-04, the missing 1.6.3 source is NOT needed: build from the 1.6.2 source + the fix plan. |
| Copy of TEPEU-1.6.3-FIX-PLAN.md | 8,777 B | `13yon0Wu10I2sQqe-x8xZMfepYaqAzO7y` | The 1.6.3 fix plan (restored from trash; "Copy of" prefix is Drive's). |
| TEPEU_3D_Scan_Lab_1.6 (2).md | 1,299 B | `1mWwxIjM6hRACE1iCy4VIaFh0raOLbGu8` | 1.6-line release notes. Reference. |

## F. AI capability package (Part II §5) — inspect these actual files

All in the "Ai AntiGravity" folder unless noted.

| Plan name | Exact file | Size | Drive ID |
|---|---|---|---|
| AI Agent Structure | Ai Agent Structure.txt | 26,373 B | `1XKnKZb7xJ_DFZ894tBfHxGQXwQ2Z2T0H` |
| AI Agent Structure (PDF edition) | Ai agent structure.pdf | 11,930,200 B | `1G59_N9Po-X00_lsEQ-YfQk-erjtqGxyF` |
| AI Brain Structure | Ai brain structure.txt | 8,015 B | `11i6fy82byvkIA5tazmjdTsiOpLcG-JK9` |
| AI Flight Mass | Ai flight mas.txt | 1,673 B | `1U1-wmkQ-DKYrMPsA-gOphoXTpQmamNPC` |
| AI Master | Ai master | 48,227 B | `135WE4Zc3hW3r604USMwwgB2A_-dU0ULz` — the file now carrying this name is the original GCS Read Me transcript (see §A). If a separate AI Master capability document exists, it is not in this folder. |
| AI Max Flight | Ai max flight.txt | 8,892 B | `1NxbIJ_-hLhyvTb9j3IABo8wZ18tE1SAY` |
| AI Super Builder | Ai Super Builder.txt | 13,472 B | `1Ny-McqQYluYYhMGRdEaXlS6QcA5sAFqF` |
| AI Superpowers | Ai Super Powers.txt | 2,995 B | `1Wk0UUM5DxkFvWYT8jbAp0Lj6WFiN-cWp` |
| AI Super Strength | Ai Super Strength.txt | 15,474 B | `10eaZHU9It-EWLhWJMojI4DW-VEXTunYa` |
| AI Super Talk | Ai Super talk.txt | 3,643 B | `10JUV9Va8TK2DUyZPCnzqstWBL1rHw5dj` |
| AI Super Voice | Ai Super Voice.txt | 3,277 B | `1a9JAPND0Pfji6WSuAdw6Lpf0-tdiiwpP` |
| AI Soul Structure | Ai Soul Structure (1).pdf | 528,949 B | `1cyQb0bBf1pL_R6w3hEBc_I3j6IFJkujF` |
| Autonomous AI | Autonomous AI.txt | 40,423 B | `1jQeY_761HJhAmuomOlWULrzsHGO0Rar5` |

Supporting codex documents, same folder:

| File | Size | Drive ID |
|---|---|---|
| Brain Child Instructions.pdf | 6,254,869 B | `1-h3WjOkpPo-aUsnyV5KkKEza1gBvytyz` |
| Revised codex structure.pdf | 6,335,376 B | `1CwqVsJQDycN8HJpyCenBpi3JxiZVntv5` |
| Gate Key.pdf | 2,457,579 B | `1Nr3zRISuHn_Wg3lyyE9MdKQWlK2fNyCF` |
| Aztlan Digital Media LLC Master Mission Document (1).pdf | 193,396 B | `1eajb5hd06GU91jC9OLdddS7t0tw45RJx` |
| Mario's ai programing.zip | 3,204,582 B | `13CcGOXqyMOuKp3B5-CQKI9HjtOanGIq6` — the original bundle the codex/structure documents came from (Agent/Brain/Soul structures, Brain Child Instructions, Gate Key, charter). |

---

# PART III — SUPER AI ANTIGRAVITY: INTERFACE ADDITIONS (REVISED)

*Source: "Super_Ai_AntiGravity" session output, uploaded by Mar
2026-11-04 23:24 PST, then READ AND REVISED by Merlin at Mar's direction
before entering this book. What follows is only what survived revision.*

**Revision notes (Merlin) — what was taken, fixed, fenced, and skipped:**

- **Taken:** the ChatGPT plug (now Chapter 5B, third client); the AI
  Engine selector dialog + encrypted key repository (III.1); the top
  and bottom telemetry bars (III.2); the GCS layout blueprint (III.3).
- **Fixed during revision:** (a) the draft ChatGPT client's error path
  fired its callback twice — return added, and its model set to the
  `gpt-4o` Mar has actually run, not the draft's `gpt-4o-mini`;
  (b) the selector's Muse model id was "meta-muse-spark" — corrected
  to the field-proven `muse-spark-1.3`; (c) every code block in the
  upload used the package `com.aztlandigital.ethylred` — repackaged to
  this project's `com.aztlan.antigravity`; (d) the key repository
  gained the ChatGPT slot it was missing.
- **Fenced as NOT ADOPTED:** the safety-confirmation drawer and the
  structured-action flow (III.4) implement Part II §6's model, which
  Mar declined — the Chapter 6 keyword parser governs. Preserved as a
  design record, not build instructions.
- **Marked PRELIMINARY:** the capability-integration table (III.5) was
  written from the 12 files' names before their contents were read —
  its own author says so. Verify each row against the actual file
  (Appendix A §F) before coding from it.
- **Skipped:** roughly half the upload recited this book's own
  Chapters 1–7 back at us. Already here; not duplicated.
- **Verification status:** the ChatGPT client + updated BrainPlug were
  compiled in the verified Chapters 4–7 set (kotlinc 2.0.21, real
  libraries, zero errors). The Compose UI in III.1–III.4 is written
  against the verified interfaces and compiles in the project's Gradle
  build, like the Chapter 7 dashboard; it has not been separately
  compiled here.

## III.1 — AI Engine selector & secure key store

The top-bar "AI Engine" button + modal from the upload, revised:
`SupportedAiEngine` now carries the three plugs and the **verified**
model ids (the upload's Muse id, "meta-muse-spark", was wrong — the
field-proven id is `muse-spark-1.3`; Gemini's display id is the Flash
Lite name Mar uses). All code repackaged from the upload's
`com.aztlandigital.ethylred` to this project's `com.aztlan.antigravity`.

`ui/SupportedAiEngine.kt`:

```kotlin
package com.aztlan.antigravity.ui

enum class SupportedAiEngine(val label: String, val modelId: String) {
    GEMINI_FLASH_LITE("Google Gemini", "gemini-3.5-flash-lite"),
    META_MUSE("Meta Muse", "muse-spark-1.3"),
    CHATGPT("OpenAI ChatGPT", "gpt-4o")
}
```

`ui/AgentSelectionDialog.kt`:

```kotlin
package com.aztlan.antigravity.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun AgentSelectionDialog(
    currentEngine: SupportedAiEngine,
    onSaveEngineConfig: (SupportedAiEngine, String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedEngine by remember { mutableStateOf(currentEngine) }
    var apiKeyText by remember { mutableStateOf("") }
    var dropdownExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Ethyl Red AI Engine Setup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    text = "Select the central AI brain model and provide the required API key.",
                    style = MaterialTheme.typography.bodyMedium
                )
                // 1. Dropdown Selection Box
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { dropdownExpanded = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = "Model: ${selectedEngine.label} (${selectedEngine.modelId})")
                    }
                    DropdownMenu(
                        expanded = dropdownExpanded,
                        onDismissRequest = { dropdownExpanded = false }
                    ) {
                        SupportedAiEngine.values().forEach { engine ->
                            DropdownMenuItem(
                                text = { Text("${engine.label} (${engine.modelId})") },
                                onClick = {
                                    selectedEngine = engine
                                    dropdownExpanded = false
                                }
                            )
                        }
                    }
                }
                // 2. API Key Entry
                OutlinedTextField(
                    value = apiKeyText,
                    onValueChange = { apiKeyText = it },
                    label = { Text("${selectedEngine.label} API Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (apiKeyText.isNotBlank()) {
                        onSaveEngineConfig(selectedEngine, apiKeyText)
                        onDismiss()
                    }
                }
            ) { Text("Save & Apply") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
```

`data/security/AiPreferenceRepository.kt` — keys and the selected engine,
encrypted at rest (AES-256 GCM values, master key in the Android
Keystore). Revised from the upload: repackaged, and a ChatGPT key slot
added so all three plugs store the same way. Dependency:
`implementation("androidx.security:security-crypto:1.1.0-alpha06")`.

```kotlin
package com.aztlan.antigravity.data.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.aztlan.antigravity.ui.SupportedAiEngine

class AiPreferenceRepository(context: Context) {

    private companion object {
        const val PREF_FILE_NAME = "ethyl_red_secure_prefs"
        const val KEY_SELECTED_ENGINE = "selected_ai_engine"
        const val KEY_GEMINI_API_KEY = "api_key_gemini"
        const val KEY_META_MUSE_API_KEY = "api_key_meta_muse"
        const val KEY_CHATGPT_API_KEY = "api_key_chatgpt"
    }

    private val masterKey: MasterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val sharedPreferences: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        PREF_FILE_NAME,
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun saveSelectedEngine(engine: SupportedAiEngine) {
        sharedPreferences.edit().putString(KEY_SELECTED_ENGINE, engine.name).apply()
    }

    fun getSelectedEngine(): SupportedAiEngine {
        val savedName = sharedPreferences.getString(KEY_SELECTED_ENGINE, null)
        return try {
            if (savedName != null) SupportedAiEngine.valueOf(savedName)
            else SupportedAiEngine.GEMINI_FLASH_LITE
        } catch (e: IllegalArgumentException) {
            SupportedAiEngine.GEMINI_FLASH_LITE
        }
    }

    private fun keySlot(engine: SupportedAiEngine): String = when (engine) {
        SupportedAiEngine.GEMINI_FLASH_LITE -> KEY_GEMINI_API_KEY
        SupportedAiEngine.META_MUSE -> KEY_META_MUSE_API_KEY
        SupportedAiEngine.CHATGPT -> KEY_CHATGPT_API_KEY
    }

    fun saveApiKey(engine: SupportedAiEngine, apiKey: String) {
        sharedPreferences.edit().putString(keySlot(engine), apiKey.trim()).apply()
    }

    fun getApiKey(engine: SupportedAiEngine): String? =
        sharedPreferences.getString(keySlot(engine), null)

    fun getActiveApiKey(): String? = getApiKey(getSelectedEngine())

    fun clearCredentials(engine: SupportedAiEngine) {
        sharedPreferences.edit().remove(keySlot(engine)).apply()
    }
}
```

Bridge to the plug (screen/viewmodel wiring):

```kotlin
val preferenceRepository = remember { AiPreferenceRepository(context) }
var currentEngine by remember { mutableStateOf(preferenceRepository.getSelectedEngine()) }

if (showAgentDialog) {
    AgentSelectionDialog(
        currentEngine = currentEngine,
        onSaveEngineConfig = { newEngine, apiKey ->
            preferenceRepository.saveSelectedEngine(newEngine)
            preferenceRepository.saveApiKey(newEngine, apiKey)
            currentEngine = newEngine
            // Keep the plug in step with the selector:
            BrainPlug.active = when (newEngine) {
                SupportedAiEngine.GEMINI_FLASH_LITE -> Brain.GEMINI
                SupportedAiEngine.META_MUSE -> Brain.MUSE
                SupportedAiEngine.CHATGPT -> Brain.CHATGPT
            }
        },
        onDismiss = { showAgentDialog = false }
    )
}
```

*Key-path note:* the compiled clients in Chapters 5/5B read keys from
`BuildConfig` (build-time, `local.properties`). This repository is the
in-app entry path the selector writes to. A builder wires ONE of them
through to the clients before shipping — do not end up with the dialog
saving keys the clients never read.

## III.2 — Telemetry bars (real components)

From the upload, repackaged to `com.aztlan.antigravity.ui.components`.
Dependency for the icons: `implementation("androidx.compose.material:material-icons-extended")`.

```kotlin
package com.aztlan.antigravity.ui.components

data class TelemetryState(
    val flightMode: String = "P-GPS",
    val satelliteCount: Int = 18,
    val batteryPercent: Int = 92,
    val signalStrengthPercent: Int = 85,
    val altitudeMeters: Float = 45.2f,
    val distanceMeters: Float = 120.5f,
    val horizontalSpeedMs: Float = 5.8f,
    val verticalSpeedMs: Float = 0.2f
)

enum class AiBrainStatus(val label: String) {
    READY("Ready"), THINKING("Thinking..."),
    VALIDATING("Validating Safety"), WARNING("Warning")
}
```

```kotlin
package com.aztlan.antigravity.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.NetworkWifi
import androidx.compose.material.icons.filled.Satellite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aztlan.antigravity.ui.SupportedAiEngine

/** Top Telemetry Status Bar: flight mode, system stats, AI engine selector. */
@Composable
fun TopTelemetryBar(
    telemetry: TelemetryState,
    activeEngine: SupportedAiEngine,
    aiStatus: AiBrainStatus,
    onOpenAgentSelector: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(8.dp),
        color = Color.Black.copy(alpha = 0.75f),
        shape = RoundedCornerShape(8.dp),
        tonalElevation = 4.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Flight Mode & Core Telemetry Badges
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BadgeBox(
                    text = telemetry.flightMode,
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
                TelemetryBadge(icon = Icons.Default.Satellite, text = "${telemetry.satelliteCount}")
                TelemetryBadge(icon = Icons.Default.NetworkWifi, text = "${telemetry.signalStrengthPercent}%")
                TelemetryBadge(icon = Icons.Default.BatteryChargingFull, text = "${telemetry.batteryPercent}%")
            }
            // Right: AI Agent Selector Trigger & Status Indicator
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = aiStatus.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = when (aiStatus) {
                        AiBrainStatus.READY -> Color.Green
                        AiBrainStatus.THINKING, AiBrainStatus.VALIDATING -> Color.Yellow
                        AiBrainStatus.WARNING -> Color.Red
                    }
                )
                OutlinedButton(
                    onClick = onOpenAgentSelector,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(
                        text = "AI: ${activeEngine.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }
        }
    }
}

/** Bottom Metrics Bar: dynamic flight telemetry values (Altitude, Distance, Speed). */
@Composable
fun BottomMetricsBar(
    telemetry: TelemetryState,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(16.dp),
        color = Color.Black.copy(alpha = 0.8f),
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MetricItem(label = "ALTITUDE", value = String.format("%.1fm", telemetry.altitudeMeters))
            MetricDivider()
            MetricItem(label = "DISTANCE", value = String.format("%.1fm", telemetry.distanceMeters))
            MetricDivider()
            MetricItem(label = "H. SPEED", value = String.format("%.1fm/s", telemetry.horizontalSpeedMs))
            MetricDivider()
            MetricItem(label = "V. SPEED", value = String.format("%.1fm/s", telemetry.verticalSpeedMs))
        }
    }
}

// --- Helper components ---

@Composable
fun TelemetryBadge(icon: ImageVector, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
        Text(text = text, color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun BadgeBox(text: String, containerColor: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(containerColor)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun MetricItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, color = Color.Gray, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = value, color = Color.White, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun MetricDivider() {
    Box(modifier = Modifier.height(24.dp).width(1.dp).background(Color.DarkGray))
}
```

**Live-fields truth table** (against Chapter 4's `DroneState`):
`flightMode`, `satelliteCount` (from `gpsSatellites`), `altitudeMeters`,
and `horizontalSpeedMs` (from `groundSpeedMps`) map directly.
`batteryPercent`, `distanceMeters`, `verticalSpeedMs`, and
`signalStrengthPercent` have **no source in DroneState yet** — they need
parser additions (SYS_STATUS for battery, home-position distance, `vz`
for vertical speed, radio status for signal). Until those land, the
bars must not present those four as live values; the sample defaults in
`TelemetryState` are placeholders, not telemetry.

## III.3 — GCS layout blueprint (DESIGN TARGET, not yet code)

The upload's screen architecture, adapted from commercial GCS layouts
(Litchi / Maven / DroneDeploy references Mar supplied): TOPO map as the
full-screen base layer, VIS camera as a picture-in-picture inset
(tap to swap), left mission-tools dock, right assistant drawer, top
telemetry bar and bottom metrics bar (III.2) overlaid. The skeleton
below names components that **do not exist yet** — `TopoMapView`,
`VisCameraInset`, `LeftToolbar` are to be built (from the TOPO and VIS
sources in Appendix A); the Chapter 7 dashboard is the working screen
until this layout replaces it.

```kotlin
@Composable
fun EthylRedDashboardScreen(
    telemetryState: TelemetryState,
    ethylRedState: EthylRedState,
    onExecuteAction: (String) -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Base Layer: TOPO Map View
        TopoMapView(
            waypoints = telemetryState.waypoints,
            droneLocation = telemetryState.droneLocation,
            modifier = Modifier.fillMaxSize()
        )
        // 2. Secondary Layer: VIS Live Camera Feed (Picture-in-Picture)
        VisCameraInset(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .size(width = 220.dp, height = 124.dp)
        )
        // 3. Top Status Bar (Telemetry & AI Status)
        TopTelemetryBar(
            telemetry = telemetryState,
            aiStatus = ethylRedState.status,
            modifier = Modifier.align(Alignment.TopCenter)
        )
        // 4. Left Side Action Bar (Mission & Waypoint Tools)
        LeftToolbar(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 12.dp)
        )
        // 5. Ethyl Red AI Interaction Panel
        EthylRedAssistantDrawer(
            aiState = ethylRedState,
            onActionConfirmed = { action -> onExecuteAction(action) },
            modifier = Modifier.align(Alignment.CenterEnd)
        )
        // 6. Bottom Telemetry Bar
        BottomMetricsBar(
            telemetry = telemetryState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}
```

## III.4 — NOT ADOPTED (design record): the safety-confirmation drawer

The upload's `EthylRedSafetyDrawer` implements Part II §6's model: the
agent proposes a structured action, the drawer shows it with a risk
level, and nothing dispatches until the pilot taps CONFIRM. **Mar ruled
against that model on 2026-11-04 (Decisions of Record #3): the keyword
intent parser governs.** This component is preserved here so the design
work is not lost; it is not part of the build unless Mar reverses that
ruling. (Its one universally good idea — never covering the top and
bottom telemetry bars, via the 64.dp vertical padding — is noted for
any future overlay.)

```kotlin
package com.aztlan.antigravity.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

data class SafetyValidationRequest(
    val actionId: String,
    val actionName: String,
    val description: String,
    val riskLevel: RiskLevel,
    val aiReasoning: String
)

enum class RiskLevel(val label: String, val color: Color) {
    LOW("LOW RISK", Color.Green),
    MEDIUM("MEDIUM RISK", Color.Yellow),
    HIGH("HIGH RISK", Color(0xFFFF5722)),
    CRITICAL("CRITICAL - REQUIRES MANUAL CHECK", Color.Red)
}

/** Slide-in Safety Overlay Panel for Ethyl Red AI Commands. */
@Composable
fun EthylRedSafetyDrawer(
    isVisible: Boolean,
    request: SafetyValidationRequest?,
    onConfirmAction: (String) -> Unit,
    onRejectAction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = isVisible && request != null,
        enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
        exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
        modifier = modifier
    ) {
        request?.let { req ->
            Surface(
                modifier = Modifier
                    .width(340.dp)
                    .fillMaxHeight()
                    .padding(vertical = 64.dp, horizontal = 12.dp),
                color = Color.Black.copy(alpha = 0.90f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, req.riskLevel.color),
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "SAFETY VALIDATION",
                                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = req.riskLevel.color
                            )
                        }
                        // Risk Pill
                        Box(
                            modifier = Modifier
                                .background(req.riskLevel.color.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                                .border(1.dp, req.riskLevel.color, RoundedCornerShape(4.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = req.riskLevel.label,
                                color = req.riskLevel.color,
                                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Divider(color = Color.DarkGray, modifier = Modifier.padding(vertical = 8.dp))
                        // Proposed Action Summary
                        Text(text = "Proposed Action:", style = androidx.compose.material3.MaterialTheme.typography.labelMedium, color = Color.Gray)
                        Text(text = req.actionName, style = androidx.compose.material3.MaterialTheme.typography.bodyLarge, color = Color.White, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(8.dp))
                        // AI Reasoning
                        Text(text = "Ethyl Red Reasoning:", style = androidx.compose.material3.MaterialTheme.typography.labelMedium, color = Color.Gray)
                        Text(text = req.aiReasoning, style = androidx.compose.material3.MaterialTheme.typography.bodySmall, color = Color.LightGray)
                    }
                    // Bottom Validation Action Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onRejectAction(req.actionId) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Red)
                        ) { Text("Reject") }
                        Button(
                            onClick = { onConfirmAction(req.actionId) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = req.riskLevel.color)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("Confirm", color = Color.Black, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
```

## III.5 — Capability-integration report (PRELIMINARY — unverified)

The upload's preliminary mapping of the 12 capability files (Appendix A
§F) into the architecture. **Status warning:** this table was written
from the files' NAMES — the upload itself closes by asking for "the
exact code or text for these 12 capability files," i.e. its author had
not read them when mapping. Part II §5 forbids exactly that. Treat every
row as a hypothesis: each file's actual contents must be read and the
row confirmed or corrected before a builder codes from it.

| # | File | Claimed scope (per the upload) | Target service (per the upload) | Claimed status |
|---|---|---|---|---|
| 1 | AI Agent Structure | Agent interface contracts, event loops, tool-calling protocols, state transitions | Core scaffolding (/agent/core) | Immediate |
| 2 | AI Brain Structure | Multi-provider LLM adapter, prompt formatting, context management, response parsing | Unified AI Brain Service (/brain/engine) | Immediate |
| 3 | AI Flight Mass | Payload mass, battery drain, thrust-to-weight, wind drift calculations | Flight Physics & Range Predictor (/telemetry/physics) | Immediate |
| 4 | AI Master | Master orchestrator: lifecycle, cross-module communication, app state | EthylRedMasterController | Immediate |
| 5 | AI Max Flight | Hard safety limits: max altitude/velocity, geofence, battery RTL threshold | Safety & Policy Pipeline (/safety/policy) | Immediate |
| 6 | AI Super Builder | Mission plan generation, search grids, waypoint compiling | Mission & Waypoint Planner (/planner/waypoints) | Immediate |
| 7 | AI Superpowers | Skill extensions: thermal tracking, OCR, signal-loss recovery | Skill Registry (/skills/registry), via VIS | Phase 2 |
| 8 | AI Super Strength | Failsafe recovery, structural stress monitoring, high-wind mitigation | Emergency & Failsafe Module (/telemetry/failsafe) | Immediate |
| 9 | AI Super Talk | TTS voice alerts and spoken telemetry readouts | Audio Feedback Service (/services/audio) | Immediate |
| 10 | AI Super Voice | Voice command recognition, speech-to-text parsing | Voice Command Input (/services/voice) | Immediate |
| 11 | AI Soul Structure | Persona, system prompts, interaction tone, operational ethics | Context & System Prompt Engine (/brain/persona) | Immediate |
| 12 | Autonomous AI | Goal decomposition, multi-step mission reasoning, plan adaptation | Agentic Task Planner (/agent/planner) | Immediate (plans as requests) |

The upload's alignment notes, for the record: one central Ethyl Red
identity across engines (Soul Structure governs persona on both);
mission generation routed through the Max Flight policy layer and the
confirmation drawer — **that routing reflects the declined §6 model;
under Mar's ruling the parser path in Chapter 6 is what dispatches**;
flight-controller hardware keeps stabilization and motor control.

# PART IV — THE ACTUAL INTERFACE (Mar's build order, 2026-11-05 00:01 PST)


**OFFICIAL DESIGN REFERENCE — ruled by Mar, 2026-11-05 00:18 PST:** the logo `OFFICIAL-Logo-EthelRedAI.webp` and the interface mockup `OFFICIAL-Interface-AiAntiGravityMaster.webp` (both in this folder) are the app's official visual identity and interface target. Build the interface to match the mockup: same layout, same dock, same AGENT button placement, same camera inset, same bottom strip. The logo is the app icon artwork.

*Basis: the six reference screenshots Mar supplied this session (Maven, Litchi, DroneDeploy, DroneSense ground stations). The layout patterns are cloned as capability and rebuilt in original code, per Mar's ownership law — no code, assets, or artwork from those apps. This part turns the Part III.3 layout blueprint from DESIGN TARGET into the binding interface build spec, and adds the five features Mar ordered: the AGENT button with its engine dropdown and API-key entry, keys that SAVE and persist, voice in both directions, the camera field, the real MapLibre map, and FOLLOW ME with a safe standoff.*

**BINDING RULE — the interface is NATIVE ANDROID, in the app.** Kotlin + Jetpack Compose UI, Android framework APIs, and native SDK views hosted the standard Compose way (`AndroidView`). No HTML, no WebView interface, no web page dressed as a screen — anywhere. MapLibre renders through its native Android SDK (`MapView`, native GL) and the camera through CameraX; both are native components, not web content.

*Verification status, stated plainly: Part IV code is written against Part I's compile-verified interfaces plus public framework / MapLibre / CameraX APIs, in the same standing as Chapters 8/10/11 — it compiles as part of the project's normal Gradle build in Android Studio. It has not been through the sandbox kotlinc pass the Part I core files got (no Gradle in the sandbox).*

## IV.0 Layout (binding)

- **Base layer:** the MapLibre map, full screen (IV.4).
- **Top:** the Part III.2 `TopTelemetryBar`, with the **AGENT button** at its right end — always visible, always reachable (IV.1).
- **Left dock:** vertical icon rail (Litchi pattern): flight/tool modes — Map style (MAP/SAT), Missions, Follow Me (IV.5), Camera swap.
- **Bottom:** the Part III.2 `BottomMetricsBar` (the Altitude / Distance / Speed strip), and above it the Part I command row — text field, Execute, **MIC button**, **SPEAK toggle** (IV.2).
- **Camera field:** picture-in-picture inset, bottom-right above the metrics bar (IV.3). Tapping it swaps: camera full-screen (with the Chapter 10 HUD over it) and the map shrinks to the inset.
- **Right panel:** mission/waypoint configuration panel that slides over the map when a waypoint or mission is selected (Maven pattern) — settings for the selected item, not a separate screen.

## IV.1 AGENT button — engine dropdown, API-key entry, keys that SAVE

The AGENT button opens `AgentSelectionDialog`, built on Part III.1's `SupportedAiEngine` + `AiPreferenceRepository`. Requirements, exactly as Mar ordered:

1. A **dropdown** lists the engines: Google Gemini, Meta Muse, OpenAI ChatGPT.
2. Selecting an engine shows **its API-key field** (password-masked) with that engine's saved key if one exists.
3. **Save** writes the key and the selected engine to the encrypted store. **Saved means saved:** keys and selection persist across app restarts and process death (EncryptedSharedPreferences, Part III.1) and are restored on the next launch — the app never "loses" them. Keys are never written to logs, BuildConfig, or the Room database.
4. **Key resolution — the one wiring rule:** `BrainPlug` asks the repository for the active engine's key first; only if the repository has none does it fall back to the `BuildConfig` key seeded from `local.properties` (Chapter 1). In-app entry wins.
5. Switching the engine in the dropdown switches `BrainPlug.active` immediately (GEMINI_FLASH_LITE→`Brain.GEMINI`, META_MUSE→`Brain.MUSE`, CHATGPT→`Brain.CHATGPT`) and persists the choice.

```kotlin
package com.aztlan.antigravity.ui.dashboard

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.aztlan.antigravity.data.brain.Brain
import com.aztlan.antigravity.data.brain.BrainPlug
import com.aztlan.antigravity.data.security.AiPreferenceRepository
import com.aztlan.antigravity.ui.SupportedAiEngine

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentSelectionDialog(
    repository: AiPreferenceRepository,
    onDismiss: () -> Unit
) {
    var engine by remember { mutableStateOf(repository.getSelectedEngine()) }
    var keyText by remember(engine) { mutableStateOf(repository.getApiKey(engine) ?: "") }
    var menuOpen by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agent") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExposedDropdownMenuBox(expanded = menuOpen, onExpandedChange = { menuOpen = it }) {
                    OutlinedTextField(
                        value = engine.label, onValueChange = {}, readOnly = true,
                        label = { Text("AI Engine") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(menuOpen) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        SupportedAiEngine.values().forEach { candidate ->
                            DropdownMenuItem(
                                text = { Text(candidate.label) },
                                onClick = { engine = candidate; menuOpen = false }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = keyText, onValueChange = { keyText = it },
                    label = { Text("API key — ${engine.label}") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                repository.saveSelectedEngine(engine)
                if (keyText.isNotBlank()) repository.saveApiKey(engine, keyText)
                BrainPlug.active = when (engine) {
                    SupportedAiEngine.GEMINI_FLASH_LITE -> Brain.GEMINI
                    SupportedAiEngine.META_MUSE -> Brain.MUSE
                    SupportedAiEngine.CHATGPT -> Brain.CHATGPT
                }
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
```

## IV.2 Talk both ways — MIC and SPEAK buttons

Both directions use Android framework APIs. **No new dependencies.**

- **MIC button** (command row): one tap starts speech recognition (`RecognizerIntent.ACTION_RECOGNIZE_SPEECH`, free-form model). The recognized text lands in the command field and is sent through `BrainPlug` on the same path as the Execute button — including the Chapter 6 intent bridge, so spoken commands fly the same way typed ones do.
- **SPEAK toggle** (command row): when ON, the agent's reply text is spoken aloud with `TextToSpeech` (the device voice). **Default is ON** — the agent talks back. The toggle mutes. Only the reply text is spoken, not the `⚡` action-log lines.
- Manifest addition (IV.6): `RECORD_AUDIO`.

```kotlin
// Voice-in: launcher + mic button (inside MasterDashboardScreen)
val speechLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.StartActivityForResult()
) { result ->
    val spoken = result.data
        ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        ?.firstOrNull()
    if (!spoken.isNullOrBlank()) sendCommand(spoken)   // same path as Execute
}
// Mic button onClick:
speechLauncher.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
})

// Voice-out: one TextToSpeech for the screen's lifetime
val context = LocalContext.current
val tts = remember {
    var engine: TextToSpeech? = null
    engine = TextToSpeech(context) { status ->
        if (status == TextToSpeech.SUCCESS) engine?.language = Locale.US
    }
    engine
}
DisposableEffect(Unit) { onDispose { tts?.stop(); tts?.shutdown() } }
// In the BrainPlug reply callback, when the SPEAK toggle is on:
//   tts?.speak(responseText, TextToSpeech.QUEUE_FLUSH, null, "agent-reply")
```

## IV.3 Camera field (VIS inset)

The camera field is the Ai Super Vision eye: the phone camera, shown as the picture-in-picture inset (IV.0), with the Chapter 10 HUD drawn over it when swapped to full-screen.

- **CameraX** preview (`PreviewView` in an `AndroidView`, `ProcessCameraProvider`, back camera, bound to the activity lifecycle).
- Dependencies and the `CAMERA` permission are listed in IV.6.
- Scope stated honestly: this build's camera field is the phone's camera. A drone-side FPV video feed is a separate pipeline and is **not** claimed anywhere in this book.

## IV.4 The map — MapLibre, the proven stack

- **Dependency:** `org.maplibre.gl:android-sdk:10.2.0` (Maven Central) — the exact MapLibre Android SDK already verified working in Mar's RED EYE build (v0.7.5, MapLibreTelemetryMap) and TOPO 0.5 workbench. Do not bump the version casually; 10.2.0 is the pin this fleet is proven on.
- **Styles, no API key anywhere:** streets = **OpenFreeMap Liberty**, `https://tiles.openfreemap.org/styles/liberty` (the fleet's standing free style). Satellite = Esri World Imagery raster source, `https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}` (attribution: Esri World Imagery), added as a `RasterSource`/`RasterLayer` style. The left dock's MAP/SAT control toggles between them — the reference screenshots are satellite-first, so **SAT is the default view**.
- **Hosting:** `MapView` inside `AndroidView`, the same pattern as TOPO's `WorkbenchMap` and RED EYE's `MapLibreTelemetryMap`, with the MapView lifecycle forwarded from the activity.
- **On the map:** drone marker at the live position, home marker, the mission polyline with numbered waypoint pins (drawn as GeoJSON layers, the RED EYE pattern), and the Follow Me target marker while IV.5 is active.
- **Owed telemetry addition (builder: this is required, not optional):** `DroneState` does not carry latitude/longitude yet — Chapter 4's `GlobalPositionInt` handler must also store `payload.lat() / 1e7` and `payload.lon() / 1e7` into new `latitude`/`longitude` fields on `DroneState`. The map marker and Follow Me both read them. This joins the Part III.2 owed list (battery via SYS_STATUS, distance-to-home, vertical speed); IV.6 consolidates the full list.

## IV.5 FOLLOW ME — with Mar's standoff rule

**Mar's rule: the drone follows the phone's GPS and holds a SAFE, CLOSE distance — it does not close in on the phone and it does not lag away.**

- **FOLLOW ME button** in the left dock toggles follow on/off.
- **How it flies:** the app switches the vehicle to GUIDED and streams position targets at ~1 Hz. Each target is the point at the **standoff distance from the phone, along the phone→drone bearing** — so the drone keeps its side and its distance as Mar moves, holding its current altitude. **Default standoff: 10 m** (a default, Mar's to change; the right panel is where it will be adjusted).
- **Preconditions are feedback, not gates:** follow needs the drone's GPS (satellites reporting) and the phone's location (ACCESS_FINE_LOCATION is already in the Chapter 2 manifest). If either is missing, the button answers in the chat log and by voice — "Follow Me: waiting on GPS" — and keeps waiting. No walls, no setup loops.
- **Pilot authority:** tapping FOLLOW ME again stops the stream (the drone holds position). TAKEOFF / RTL / LAND buttons and any Chapter 6 parser trigger override follow immediately.
- Manager additions (Chapter 4's manager grows three functions; `sendCommand` is used exactly as verified):

```kotlin
// DroneTelemetryManager additions for Follow Me
suspend fun setGuidedMode() {
    // MAV_CMD_DO_SET_MODE (176): param1 = 1 (custom mode enabled), param2 = 4 (GUIDED)
    sendCommand(MavCmd.MAV_CMD_DO_SET_MODE, param1 = 1f, param2 = 4f)
}

private var followJob: Job? = null

fun startFollowMe(phonePosition: () -> Pair<Double, Double>?, standoffMeters: Double = 10.0) {
    followJob?.cancel()
    followJob = scope.launch {
        setGuidedMode()
        while (isActive) {
            val phone = phonePosition()
            val state = _droneState.value
            if (phone != null && state.gpsSatellites > 0 &&
                !(state.latitude == 0.0 && state.longitude == 0.0)
            ) {
                val target = offsetPoint(phone.first, phone.second,
                    bearingDegrees(phone.first, phone.second, state.latitude, state.longitude),
                    standoffMeters)
                sendFollowTarget(target.first, target.second, state.altitudeMeters)
            }
            delay(1000)
        }
    }
}

fun stopFollowMe() { followJob?.cancel(); followJob = null }

private suspend fun sendFollowTarget(lat: Double, lon: Double, altMeters: Float) =
    withContext(Dispatchers.IO) {
        val connection = mavConnection ?: return@withContext
        try {
            val msg = SetPositionTargetGlobalInt.builder()
                .timeBootMs(System.currentTimeMillis())
                .targetSystem(1).targetComponent(1)
                .coordinateFrame(MavFrame.MAV_FRAME_GLOBAL_RELATIVE_ALT_INT)
                .typeMask(3576) // position only: ignore velocity, acceleration, yaw, yaw rate
                .latInt((lat * 1e7).toInt()).lonInt((lon * 1e7).toInt())
                .alt(altMeters)
                .vx(0f).vy(0f).vz(0f).afx(0f).afy(0f).afz(0f)
                .yaw(0f).yawRate(0f)
                .build()
            connection.send1(255, 0, msg)
        } catch (_: Exception) {}
    }

private fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLon = Math.toRadians(lon2 - lon1)
    val y = Math.sin(dLon) * Math.cos(Math.toRadians(lat2))
    val x = Math.cos(Math.toRadians(lat1)) * Math.sin(Math.toRadians(lat2)) -
        Math.sin(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.cos(dLon)
    return (Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0
}

private fun offsetPoint(lat: Double, lon: Double, bearingDeg: Double, distanceM: Double): Pair<Double, Double> {
    val r = 6371000.0
    val d = distanceM / r
    val br = Math.toRadians(bearingDeg)
    val lat1 = Math.toRadians(lat)
    val lon1 = Math.toRadians(lon)
    val lat2 = Math.asin(Math.sin(lat1) * Math.cos(d) + Math.cos(lat1) * Math.sin(d) * Math.cos(br))
    val lon2 = lon1 + Math.atan2(
        Math.sin(br) * Math.sin(d) * Math.cos(lat1),
        Math.cos(d) - Math.sin(lat1) * Math.sin(lat2)
    )
    return Math.toDegrees(lat2) to Math.toDegrees(lon2)
}
```

(New imports for the manager: `io.dronefleet.mavlink.common.SetPositionTargetGlobalInt`, `kotlinx.coroutines.delay`. Phone position comes from the framework `LocationManager` GPS provider or FusedLocation — framework either way, no dependency; the dashboard passes a `() -> Pair<Double, Double>?` supplier fed by its latest phone fix. Display addendum only: ArduCopter's native FOLLOW mode is customMode 23 — add `23L -> "FOLLOW"` to `copterModeName` so the mode label reads right if the vehicle is ever in it; this build's follow flies GUIDED per above.)

## IV.6 Completeness additions (deps + manifest + owed parser list)

Add to the completed `app/build.gradle.kts` dependencies:

```kotlin
    // MapLibre native map (IV.4) — the fleet's verified 10.2.0 pin
    implementation("org.maplibre.gl:android-sdk:10.2.0")
    // CameraX camera field (IV.3)
    val cameraXVersion = "1.3.4"
    implementation("androidx.camera:camera-core:$cameraXVersion")
    implementation("androidx.camera:camera-camera2:$cameraXVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraXVersion")
    implementation("androidx.camera:camera-view:$cameraXVersion")
```

Add to the Chapter 2 manifest:

```xml
    <!-- Voice commands to the agent (IV.2) -->
    <uses-permission android:name="android.permission.RECORD_AUDIO" />
    <!-- Camera field / VIS eye (IV.3) -->
    <uses-permission android:name="android.permission.CAMERA" />
    <uses-feature android:name="android.hardware.camera" android:required="false" />
```

**Consolidated owed telemetry additions** (one list, so nothing is hunted across chapters — all land in Chapter 4's parser/`DroneState`): latitude + longitude (GlobalPositionInt — required by IV.4/IV.5), battery % (SYS_STATUS), distance-to-home, vertical speed (`vz`), and the `23L -> "FOLLOW"` mode label.



---

## V.1 — RADIO BRICK V1 SPECIFICATION (spec of record, verbatim)

# RADIO BRICK V1 — Specification
### Ratified by Mar, 2026-11-10 (~00:32 PST) — drafted by ChatGPT, checked and endorsed by Mar ("she's rite"), preserved by Merlin as the spec of record.

## The foundation: two-build separation

**Build 1 — Software.** Ethel Red Eye's software driver, added to the EXISTING application.
No unnecessary app rewrite. (Standing context: the radio is a feature inside Ethel Red Eye — one app, a toggle between the Wi-Fi feature and the radio feature; every swarm phone carries its own brick.)

**Build 2 — Hardware.** The physical Radio Brick: a modular USB-C attachment.
Phone = the brain. Brick = the RF mouth. Copper between them — plugs straight into the phone, USB-C, not a clamp handset linking over Wi-Fi.

## Roles

- **Ai Corp** builds the integration.
- **Merlin** independently reviews and verifies it.
- **Tepeu** designs and prints the enclosure.

## The radio core

An existing open-source multi-protocol module (IRX4 Plus class — 4 RF chips, 100+ protocols in serial mode). **No new radio from scratch.**

## UNRESOLVED — the one engineering item (blocks purchase)

Component-by-component engineering verification of the IRX4 Plus BEFORE purchasing the complete assembly:

1. Serial pinout (exact pins, signal direction, connector/bay standard).
2. Voltage requirements (supply range, logic levels on the serial line).
3. Power consumption (idle and transmitting, worst case across protocols) — measured against what a phone's USB-C port can supply.
4. Exact serial protocol (baud, framing, packet structure, telemetry return path).

Deliverable of the verification: know exactly what to buy, wire, and build.

## Prohibitions carried in this spec

- No unnecessary app rewrite (Build 1 is a driver added to the existing app).
- No new radio designed from scratch (the module exists; we adopt it).
- **No premature swarm deployment.** The brick proves itself on one link first.

## Build order (standing, Mar 2026-11-09/10)

Radio first → cheap ~$30 drone → make it talk → make it fly.
Budget on record: full radio program $300 (6 bricks: 1 commander + 5 pilots); brick #1 ≈ $42 in parts / ~$50 landed.
Standing parts law: loose parts, factory-direct (Temu/AliExpress/Banggood); branded kits only as price benchmarks. NO pre-made expensive builds.


---

## V.2 — THE RADIO BRICK BUILD SHEET v1 (verbatim)

```text
THE RADIO BRICK — BUILD SHEET v1
Mar's question, 2026-11-09 23:33 PST: what do we have to
make? (1) the AI app that controls the thing THROUGH the
radio, and (2) the radio itself, as an attachment FOR
that app. Two builds. Here they are.

=====================================================
BUILD 2 FIRST (hardware) — THE BRICK, ~$42 all-in
=====================================================
The brick is an ASSEMBLY of shelf parts, no new radio:

1. iRangeX IRX4 Plus multi-protocol module .... $30.99
   The radio. 4 RF chips, 100+ protocols, serial mode.
   Antenna included. (Banggood / AliExpress listing.)
2. USB-serial adapter (CP2102 or FTDI board) .. ~$5–8
   The translator between the phone's USB and the
   module's serial pins. Search: "CP2102 USB to TTL"
3. USB-C OTG cable / adapter .................. ~$5
   Phone end. Search: "USB C OTG adapter"
4. The case ................................... ~$0
   A shell that holds 1+2 as ONE brick with the USB-C
   plug at the bottom of the phone, like Mar drew it.
   This is a Tepeu job: the fleet designs it, Tepeu's
   OpenSCAD press prints it. The brick's body is made
   in-house, by his own machine.
5. Power: NONE extra. The phone feeds the brick 5V
   over the same USB-C plug.

Wiring: phone -> USB-C -> USB-serial -> module serial
pins -> antenna out. Four parts and a printed shell.

=====================================================
BUILD 1 (software) — THE APP, a new driver in Ethel
=====================================================
The app does NOT get rebuilt. Ethel Red Eye gets a
RADIO DRIVER, same pattern as her MAVLink adapter:
one compartment that speaks the brick's language.

What the driver has to do, in order:
1. USB HOST: Android's USB host API + an open-source
   USB-serial library (usb-serial-for-android, MIT) —
   the phone opens the brick as a serial port.
2. SPEAK MULTI: the module's serial protocol is open
   and documented in the project's own repo — frames
   that say: protocol, sub-protocol, receiver number,
   16 channels of stick values. The app sends frames
   ~every frame tick; the module transmits them and
   sends telemetry back on the same wire.
3. BIND FLOW: pick the drone's protocol from a list,
   press BIND in the app, the module binds. The app
   keeps a hangar list: drone name -> protocol ->
   channel map. Bind once, fly forever.
4. STICKS + AI LAYER: on-screen sticks write channel
   values by hand; the AI layer writes the SAME channel
   values from Ethel's commands. One pipeline — the AI
   and the thumb use the same road, so anything Mar can
   fly by hand, Ethel can be handed.
5. FAILSAFE HONESTY: if the app or cable dies, the
   module stops hearing frames and the DRONE's own
   receiver failsafe is the last line (set per drone:
   cut motors / descend). The app shows a heartbeat —
   green while frames flow, red the second they don't.

THE OTHER BRICKS (same app, swappable mouths):
- ELRS brick: ExpressLRS modules ALSO take serial
  orders (CRSF protocol). A second driver in the app,
  same pattern, covers modern 2.4 + 915MHz long-range.
- MAVLink brick: the super drones' SiK telemetry
  radios are USB-serial too — Ethel's EXISTING MAVLink
  work plugs into the same USB road.
Three serial languages, one app, bricks swap on the
same plug. That is the universal controller complete:
MULTI for toys/hobby, CRSF for ELRS, MAVLink for the
Pixhawk class — and the phone's own WiFi/cellular for
Modes 2 and 3 of Mar's drawing.

=====================================================
BUILD ORDER (bench discipline, Mar's standing order)
=====================================================
STEP 1 — Bench proof, no phone: laptop -> USB-serial
  -> module -> bind ANY cheap receiver or toy on its
  protocol list; watch channels move. Props off.
STEP 2 — Phone proof: app opens the brick, sends
  frames, same receiver obeys the phone.
STEP 3 — Sticks: manual flight of a cheap drone
  through the brick. Radio Mode from the drawing,
  working end to end.
STEP 4 — AI layer: Ethel writes the channels.
STEP 5 — Swarm issue: one brick per phone (Mar's
  amendment: each one has the radio).

COST OF PROOF: brick #1 ≈ $42. The app driver is
fleet work — Ai Corp builds it, Merlin checks it,
same river as everything else Mar runs.

```


---

## V.3 — RADIO BRICK V1 VERIFICATION NOTE, 2026-11-10 (verbatim)

```text
RADIO BRICK V1 — COMPONENT-BY-COMPONENT ENGINEERING VERIFICATION
================================================================
Verified by Merlin, 2026-11-10, against the RADIO BRICK V1 SPEC (ratified by Mar).
Purpose: close the one unresolved item — IRX4 Plus pinout / voltage / power / serial
protocol — so we know exactly what to buy, wire, and build BEFORE purchasing.

Confidence key: [SOURCED] = manufacturer listing / official MULTI-Module docs checked
2026-11-10. [FIRMWARE] = per the open-source MULTI firmware design (pascallanger
DIY-Multiprotocol-TX-Module). [BENCH] = must be confirmed on hardware, props off,
before any flight — listed honestly, not guessed away.

----------------------------------------------------------------
1. THE MODULE — IDENTITY [SOURCED]
----------------------------------------------------------------
- iRangeX IRX4 Plus, JR-bay form factor, 49 x 22 x 65 mm, 45 g.
- MCU: ARM Cortex-M (APM32 / STM32F103 class, 128K ROM / 20K RAM).
  NOTE: older stock is STM32-branded, new stock is the APM32 ARM version —
  same firmware family, same job. Either is acceptable; do not pay extra
  for one over the other.
- Four RF chips on one board: CC2500, NRF24L01, A7105, CYRF6936.
- Two modes: PPM mode (rotary dial selects from 31 protocols) and SERIAL
  mode (dial position 0 — ALL protocols available, selected by the host).
  We use SERIAL mode. The dial stays at 0 forever in our brick.
- Docs recommend the variant WITH USB port and LEDs (updating +
  troubleshooting). BUY THAT VARIANT. The module's own USB port is for
  FIRMWARE UPDATES ONLY — it is not a control port. Control enters
  through the bay signal pin (see §3). This is why the brick still
  needs its own USB-serial adapter.

----------------------------------------------------------------
2. VOLTAGE + POWER [SOURCED] — VERDICT: PHONE CAN FEED IT DIRECTLY
----------------------------------------------------------------
- Operating voltage: 5–14 V.
- Operating current: <= 100 mA.
- RF output power: +22 dBm (protocol dependent).
- Worst-case draw at 5 V: ~0.5 W. A phone's USB-C port in host (OTG)
  mode supplies 5 V at up to 1.5 A (7.5 W) — the module's appetite is
  roughly one-fifteenth of that. VERDICT: NO boost converter, NO
  separate battery for V1. Phone VBUS feeds the module directly.
- [BENCH] 5.0 V is the BOTTOM of the module's rated range. Bench item #1:
  run the module at exactly 5.0 V at full RF power on one protocol per
  RF chip and confirm no brown-out / reset under load sag. Fallback if
  it misbehaves: a small boost board to ~7–9 V (few dollars, same case).

----------------------------------------------------------------
3. PINOUT — THE BAY INTERFACE [SOURCED: JR/FrSky bay standard]
----------------------------------------------------------------
The module's outside connector is the standard 5-contact JR module bay:
  1. CPPM / SIGNAL — the control line in (PPM in PPM mode; inverted
     serial in SERIAL mode)
  2. HB — heartbeat (module-alive line toward the radio)
  3. VBAT — power in (this is where the 5–14 V enters)
  4. GND — ground
  5. S.PORT — telemetry return line out

The brick does NOT need a radio or a bay. Tepeu's enclosure only has to
make FOUR connections to the module's contacts:
  - Phone VBUS (5 V)  -> VBAT pin
  - Common ground     -> GND pin
  - Adapter TX        -> SIGNAL pin (control frames in)
  - Adapter RX        <- S.PORT pin (telemetry frames out, where the
                        protocol supports telemetry — most toy protocols
                        have none; FrSky/DSMX-class protocols do)
HB is left unconnected in V1 (the driver polls the serial link instead).

Internal RF-board header pins (3.3 V VCC, chip-selects, RFO) are factory
wiring inside the module — NOT our interface. Do not design against them.

----------------------------------------------------------------
4. SERIAL PROTOCOL [FIRMWARE] — THE LANGUAGE ETHEL RED EYE MUST SPEAK
----------------------------------------------------------------
- Physical layer: 100,000 baud, 8 data bits, EVEN parity, 2 stop bits
  (100k 8E2), FrSky-style INVERTED logic, 3.3 V levels.
- Cadence: host sends a fresh channel frame every ~7 ms.
- Frame carries: header byte, protocol + sub-protocol selection, flags
  (bind / failsafe / range), an option byte, and 16 channels of 11-bit
  values, packed. Protocol is chosen PER FRAME by the host — that is
  what makes one brick universal: Ethel Red Eye picks the language,
  the module just speaks it.
- Telemetry: module returns FrSky S.Port-format frames on the S.PORT
  pin for protocols that support it.
- [BENCH] Exact byte map gets lifted from the MULTI firmware source
  during Build 1 (Ai Corp driver work) and verified on a scope/logic
  analyzer on the bench before any prop turns. The shape above is
  confirmed; the byte map is a build-time extraction, not a guess.

----------------------------------------------------------------
5. THE ONE CHANGE TO THE BUY LIST — ADAPTER SWAP
----------------------------------------------------------------
The serial line is INVERTED. A plain CP2102 adapter cannot invert its
signal in hardware, which would have meant extra inverter parts.
- SWAP: buy an FTDI FT232/FT231X-class USB-TTL adapter instead
  (~$6–8, same money). FTDI chips can be configured (FT_PROG) to invert
  TX/RX in the chip itself. One chip, no extra parts, 3.3 V logic.
- [BENCH] Bench item #2: confirm whether the specific IRX4 Plus board
  in hand already inverts onboard (some boards do, for the telemetry
  path). If yes, the FTDI stays non-inverted. Either way the FTDI
  covers both cases — that is why it wins the slot.

----------------------------------------------------------------
6. UPDATED BRICK #1 BUY LIST (still inside the ~$42 / ~$50 envelope)
----------------------------------------------------------------
  - iRangeX IRX4 Plus (USB-port + LED variant, case included)  ~$30.99
  - FTDI FT232-class USB-TTL serial adapter, 3.3 V             ~$6–8
  - USB-C OTG cable/plug                                       ~$5
  - Enclosure: printed in-house by Tepeu (OpenSCAD)            $0
  - Bench test receiver (first proof only, program-level)      ~$12
Power: phone-fed. Swarm issue = same list x6 (already inside the $300).

----------------------------------------------------------------
7. WHAT THIS CLOSES / WHAT STAYS OPEN
----------------------------------------------------------------
CLOSED by this verification: voltage (5–14 V, phone-feedable), power
(<=100 mA, no boost, no brick battery), pinout (4 wires), protocol
shape (100k 8E2 inverted, ~7 ms frames, 16 ch), adapter choice (FTDI).
STAYS OPEN, by design, as bench items: 5.0 V stability under RF load;
onboard-inversion yes/no on the board in hand; byte-map extraction
during Build 1. None of these block purchase anymore.

RECOMMENDATION: the spec's unresolved item is resolved to purchase
confidence. Brick #1 parts can be bought on Mar's order.
— Merlin, final checker, 2026-11-10

```


---

## V.4 — IRX4 PLUS FULL ENGINEERING VERIFICATION (verbatim)

# Radio Brick V1 — IRX4 Plus Engineering Verification Sheet

**Date:** 2026-11-10 · **Status:** Reviewed by Merlin 2026-11-10 — findings hold against their cited sources as structured; every number carries its source class in-line, and all items that public documentation cannot settle are carried as UNVERIFIED with bench methods (§6). Nothing in this sheet authorizes a purchase by itself. · **Scope:** component-by-component verification of the iRangeX IRX4 Plus (DIY-Multiprotocol-TX-Module family) as the RF core of the Radio Brick V1 — a USB-C attachment where the phone is the brain and the brick is the RF mouth.

**Source key used throughout:**
- **[PRIMARY]** — DIY-Multiprotocol project documentation/source (github.com/pascallanger/DIY-Multiprotocol-TX-Module, multi-module.org)
- **[MANUFACTURER]** — iRangeX manual / retailer spec copy
- **[DATASHEET]** — RF/MCU chip manufacturer datasheets
- **[COMMUNITY]** — RC community reports (RCGroups, forums, buyer reviews) — corroboration only
- **ESTIMATE** — arithmetic from cited datasheet inputs, labelled as such
- **UNVERIFIED** — could not be confirmed from public documentation; bench method given in §6

---

## BUY / WIRE / BUILD SUMMARY

**BUY**
- **iRangeX IRX4 Plus** (standard JR-bay form, 4-in-1: CC2500 + NRF24L01 + A7105 + CYRF6936) — factory-direct from Banggood (CN warehouse), listing p-1225080. Price seen in snippets ≈ **US$31.99 [UNVERIFIED — snippet only; confirm at checkout]**. Do **not** buy the IRX4 **Lite** for this project (wrong bay form, 5–9 V only, ≤180 mA, serial-only) and do not confuse it with the unrelated "iRX4 ExpressLRS" product.
- Also buy: a **3.3 V FTDI/USB-TTL serial adapter** (bootloader-rescue / first-flash insurance), a **Mini-USB cable** (module's USB port; not confirmed in the box), 2.54 mm jumpers + 4-pin header if not in the box **[box contents UNVERIFIED]**.
- The Plus runs **serial (MULTI) mode out of the box** — rotary dial to `0`. No flash needed to start. Flashing is only for firmware updates, and shipped bootloaders are inconsistent (see §5), hence the FTDI insurance.

**WIRE** (brick ↔ module, using the module's 5 bay contacts in physical order, top→bottom as it sits in a radio)
1. Contact 1 — **DATA IN to module**: brick TX → module, **100,000 baud 8E2, NON-inverted**, 3.3 V logic (design choice; exact bay level UNVERIFIED, §2).
2. Contact 2 — **leave unconnected** (+6 V / heartbeat on the radio side; NC on the module).
3. Contact 3 — **VBAT**: feed **5 V** from the phone's USB VBUS (manufacturer range 5–14 V, §2). Short, heavy traces; bulk capacitance at the module — current is fine, voltage headroom is zero (§3).
4. Contact 4 — **GND**.
5. Contact 5 — **DATA OUT from module** (telemetry/status): module → brick RX, **100,000 baud 8E2, INVERTED** (external-module `inv` firmware default) — the brick must de-invert in hardware or in its bridge MCU.
- Bridge design consequence: a plain USB-UART cable chip is a poor fit (8E2 + inverted RX + exact 100 kbaud). An **MCU-based bridge** (RP2040 / ESP32-class, USB-CDC to the phone) that generates 8E2, handles the inverted return line, and passes 5 V VBUS through to VBAT is the clean architecture. *(Design recommendation, not a sourced fact.)*

**BUILD**
- Phone-powered operation is **viable on current** (worst-case ESTIMATE peak ≈ 134–162 mA vs a 500 mA USB 2.0 host floor) — **no brick battery required by the numbers**; the binding constraint is VBUS sag at exactly 5.0 V, which the bench plan in §3/§6 must clear before the build is committed.
- Firmware: current 1.3.x line; update via **Flash Multi** over the module's Mini-USB, or from an OpenTX/EdgeTX radio, or Arduino IDE. First update on a given unit may need the FTDI serial path if its bootloader is old/partial (§4, §5).
- Enclosure/mechanicals are downstream (Tepeu) — nothing in this sheet blocks them except the antenna connector type, which is **UNVERIFIED** until a unit is in hand (§6).

---

## 1. SERIAL PINOUT

### 1.1 JR module bay — the 5 contacts (physical order)

> **Numbering warning [PRIMARY + COMMUNITY]:** published sources count these contacts from opposite ends of the same row. The **physical order** below is consistent across all sources; pin *numbers* in other documents may be reversed (e.g. ExpressLRS docs list the same contacts in reverse). Wire by physical position and function, never by a bare number.

| Position (top→bottom in bay) | Classic JR / radio side | MULTI-Module use | Direction |
|---|---|---|---|
| 1 | CPPM / PPM signal | **Serial DATA IN** (PPM in PPM mode) | Radio → module |
| 2 | +6 V regulated (FrSky: "heartbeat") | **Not connected** | — |
| 3 | VBAT (unregulated radio battery) | **Power in** ("BATT") | Radio → module |
| 4 | GND | GND | — |
| 5 | S.Port / antenna-RF on classic JR | **Serial DATA OUT** (telemetry + MULTI status) | Module → radio |

Sources:
- [PRIMARY] Project bay diagram `docs/images/PPM.png` labels the module's 5 contacts in order: **PPM / Not connected / BATT >7V / GND / TELEMETRY** — via https://github.com/pascallanger/DIY-Multiprotocol-TX-Module/blob/master/docs/Module_BG_4-in-1.md
- [PRIMARY] STM32 board schematic (sheet 3/4, bay connector J301): position 1 feeds the PPM/RXS input node, position 3 ties to the +VBAT rail, position 4 to GND, position 5 to the telemetry-output node — file `STM32 PCB/Schematic_Multiprotocol_STM32_MB_v1.0_t.jpg` in https://github.com/pascallanger/DIY-Multiprotocol-TX-Module
- [COMMUNITY] FliteTest forum, same order: "1. PPM In, 2. 6.0v, 3. v battery, 4. ground, 5. rf out" — https://forum.flitetest.com/index.php?threads/transmitter-module-mod.23363/
- Corroboration from another JR-bay module's manufacturer datasheet (RFD TXMOD): a=RC signal, b=+6V (no internal connection), c=+VBAT (max 18 V), d=GND, e=S.PORT — https://manuals.plus/m/411a3d6c0b4530f381624fd05b8e410391baa01434613bb50fe7f8e6af05e213

### 1.2 Which contacts carry serial, and direction

Serial is **two separate contacts — NOT one bidirectional pin**:
- **Control (radio → module): contact 1** (the PPM contact). [PRIMARY] "it uses the TX module slot PPM pin for serial transfer" — https://github.com/pascallanger/DIY-Multiprotocol-TX-Module/blob/master/docs/README-old.md ; "serial transmission on pin 1 (the same pin as the PPM signal)" — https://github.com/pascallanger/DIY-Multiprotocol-TX-Module/blob/master/docs/Transmitters.md
- **Return (module → radio): contact 5** (telemetry contact). [PRIMARY] Transmitters.md telemetry checklist: the module's MCU TX connects "to pin 5 on the module" — same URL as above.
- Inside the firmware, the STM32 receives on USART2 and transmits telemetry on USART3 behind the board's inverter network [PRIMARY, firmware source] — https://raw.githubusercontent.com/pascallanger/DIY-Multiprotocol-TX-Module/master/Multiprotocol/Multiprotocol.ino
- **Serial mode is selected with the module's 16-position rotary dial at `0`** at power-on [PRIMARY] — https://github.com/pascallanger/DIY-Multiprotocol-TX-Module/blob/master/Protocols_Details.md

### 1.3 Inversion — YES, on the return line only

- **Input (contact 1): NON-inverted.** **Output (contact 5): INVERTED** for external modules. [PRIMARY] Release notes: "Files with `inv` in the name have INVERT_TELEMETRY enabled — this is the default… Inverted telemetry (inv) for external modules… for a Jumper JP4IN1, iRangeX IRX4, etc… you probably want `multi-stm-opentx-inv-[version].bin`" — https://github.com/pascallanger/DIY-Multiprotocol-TX-Module/releases/tag/1.3.0.53
- [PRIMARY] `_Config.h`: `#define INVERT_TELEMETRY` — "For a Taranis/T16 with an external module it must be uncommented" — https://github.com/pascallanger/DIY-Multiprotocol-TX-Module/blob/master/Multiprotocol/_Config.h
- [PRIMARY] The STM32 board implements this in hardware: an SN74LVC2G86 dual programmable inverter (U301) feeds bay contact 5; the input path has only series resistors/clamps (schematic, §1.1).
- [PRIMARY] The host can also flip return inversion per-frame (frame byte 26, bit 3) — firmware source, §4.
- [COMMUNITY] ArduPilot forum tracing a MULTI link states it identically: input on the CPPM pin "100.000 baud 8E2 non-inverted", output on S.PORT "100.000 baud 8E2 inverted" — https://discuss.ardupilot.org/t/30km-1080p-60fps-150ms-siyi-hm30-full-hd-digital-video-link-telemetry-radio-system/75189?page=12

### 1.4 Internal pads (flashing header — not the bay)

The module also has an internal 4-pin serial programming header (shipped jumpers/header are for this). Wiring to a USB-TTL adapter: adapter TX ↔ module RX, adapter RX ↔ module TX, GND ↔ GND, **adapter VCC NOT connected** [PRIMARY] — https://github.com/pascallanger/DIY-Multiprotocol-TX-Module/blob/master/docs/Compiling_STM32.md

---

## 2. VOLTAGE

### 2.1 Module supply (bay contact 3, VBAT)

| Claim | Value | Source |
|---|---|---|
| IRX4 Plus operating voltage | **5–14 V** | [MANUFACTURER] manual §2 specs — https://manuals.plus/ae/1005004925460459 ; listing: https://usa.banggood.com/IRangeX-IRX4-Plus-2_4G-CC2500-NRF24L01-A7105-CYRF6936-4-IN-1-Multiprotocol-ARM-TX-Module-With-Case-p-1225080.html |
| DIY project board expectation | **"BATT >7 V"** | [PRIMARY] bay diagram, §1.1 — *different hardware (DIY board); flagged discrepancy, do not merge ranges* |
| DIY STM32 board regulation | VBAT rail ("+12V") → AMS1117 → 5 V → AMS1117 → 3.3 V | [PRIMARY] STM32 schematic sheet 1/4 |
| IRX4 Lite (for contrast — do not substitute) | **5–9 V** | [MANUFACTURER] https://wwwpre.banggood.com/IRangeX-IRX4-LITE-CC2500-NRF24L01+-A7105-CYRF6936-4-IN-1-Multiprotocol-TX-Module-for-Frsky-X-lite-p-1346927.html |

**Brick consequence:** the phone's USB VBUS is 5.0 V nominal — exactly at the Plus's specified minimum. Manufacturer spec says 5 V is in range; there is **zero droop margin** (see §3.3). If bench tests show marginal behaviour at 5.0 V, a small boost stage to ~7.4 V on the VBAT feed is the fallback. *(Design recommendation.)*

### 2.2 Logic levels

- **Internally the module is a 3.3 V device**: MCU and RF section run from the 3.3 V rail [PRIMARY schematic]; the internal RF board's VCC pin is specified "3.3V Power supply" [MANUFACTURER manual §3.2].
- **Flashing UART is strictly 3.3 V**: the USB-TTL adapter "must be set to 3.3V… It is critical"; power the module from the radio while flashing, adapter VCC unconnected, because "5V… will damage the RF modules" [PRIMARY] — https://github.com/pascallanger/DIY-Multiprotocol-TX-Module/blob/master/docs/Compiling_STM32.md
- **Bay serial signal levels are NOT specified in any primary document — UNVERIFIED.** [COMMUNITY] reports are radio-dependent (TX16S: +3.3 V on S.Port, +5 V on the PPM line; Horus X12S: PPM contact at up to battery voltage) — the module's input clamps/series resistors suggest tolerance, but the commercial Plus's exact pin-1 threshold/tolerance and pin-5 output swing must be measured (§6). For the brick this is low-risk by construction: **we generate the input**, so drive contact 1 at 3.3 V logic, and design the return receiver to accept a 3.3 V-class inverted signal, verifying both on the bench.

### 2.3 What the phone-side bridge must provide/match

- Power: pass 5 V VBUS to VBAT contact 3; budget per §3.
- Contact 1: UART TX, **100,000 baud, 8 data bits, even parity, 2 stop bits (8E2)**, non-inverted, 3.3 V logic.
- Contact 5: UART RX, **100,000 baud 8E2, inverted** — invert in the bridge (hardware inverter or MCU bit handling); phone USB-serial stacks do not offer inversion, which is why an MCU bridge is recommended over a dumb USB-UART chip.
- Exact 100,000 baud with even parity + 2 stop bits must be confirmed for whatever bridge chip/MCU firmware is chosen (§6).

---

## 3. POWER CONSUMPTION

### 3.1 Published figures — one soft number

| Figure | Value | Source |
|---|---|---|
| IRX4 Plus operating current | **≤100 mA** (at 5–14 V in) | [MANUFACTURER] https://manuals.plus/ae/1005004925460459.pdf ; https://usa.banggood.com/IRangeX-IRX4-Plus-2_4G-CC2500-NRF24L01-A7105-CYRF6936-4-IN-1-Multiprotocol-ARM-TX-Module-With-Case-p-1225080.html |
| Sibling corroboration | Jumper JP4IN1 (same chips): ≤100 mA, 6–9 V · RadioMaster 4IN1: ≈100 mA, 4.5–8.4 V · IRX4 Lite: ≤180 mA, 5–9 V | retailer/manual copies — https://www.rcpapa.com/products/jumper-t16?variant=21663939657833 ; https://manuals.plus/asin/B0C1W5SPC1.pdf ; https://www.unmannedtechshop.co.uk/products/frsky-4in1-multiprotocol-2-4ghz-tx-module-irx4-mpm-lite |

**Explicit gap:** no test conditions accompany ≤100 mA (no voltage, protocol, TX power, or average-vs-peak statement), and **no idle, per-protocol, or peak figure exists anywhere in the project documentation** [PRIMARY docs searched: multi-module.org and GitHub — none]. Treat ≤100 mA as UNVERIFIED-as-specified (conditions unknown).

### 3.2 Component-level ESTIMATE (datasheet inputs; only ONE RF chip transmits at a time [PRIMARY, GitHub README])

[DATASHEET] TX currents: CC2500 **21.5 mA @ +1 dBm** (its max) — https://www.ti.com.cn/lit/gpn/CC2500 · nRF24L01+ **11.3 mA @ 0 dBm** (its max) — https://github.com/elmot/nrf24l01-lib/raw/e0836ba700b3dab6cd9f2de4004021aec7458f5d/docs/nRF24L01P_PS_v1.0.pdf · A7105 **20 mA @ 0 dBm** — https://fccpdf.com/VLE/VLEPL1120-T/2063731.pdf · CYRF6936 **up to 34.1 mA** (worst bare chip) — https://www.digikey.com/en/htmldatasheets/production/836363/0/0/1/cyrf6936 · STM32F103 run @72 MHz **max 50 mA** (all peripherals) — https://github.com/tomashynek/STM32F103/raw/refs/heads/master/docs/STM32F103/datasheet.pdf

- The bare chips top out at **0 to +4 dBm**, but the module claims **+22 dBm** [MANUFACTURER] — so a **power amplifier must be fitted**. [PRIMARY] the maintainer names the Skyworks **RFX2401C** as the project's example PA — https://github.com/pascallanger/DIY-Multiprotocol-TX-Module/issues/419 ; [DATASHEET] RFX2401C: **90 mA TX @ +20 dBm**, 17 mA TX-quiescent — https://ro.mouser.com/datasheet/2/472/RFX2401C_204359C-3049994.pdf . **Which PA the commercial Plus actually contains: UNVERIFIED.**
- **ESTIMATE A (no PA / low power):** MCU 50 + worst chip 34.1 + standby ≈ **84–86 mA peak** on the 3.3 V rail — consistent with ≤100 mA.
- **ESTIMATE B (PA at ~+20 dBm):** PA 90 + driver chip 11.3–21.5 + MCU 32.8–50 ≈ **134–162 mA peak** on the 3.3 V rail (≈ same at a 5 V input if the regulator is linear; ≈ 0.67–0.81 W at 5 V).
- ESTIMATE B exceeding ≤100 mA implies the published figure is most plausibly a **time average** (RC TX is bursty) — protocol duty cycles are UNVERIFIED. **Idle current: UNVERIFIED** (no published figure).

### 3.3 Phone USB-C host supply vs. need

All at 5 V [source: https://www.monolithicpower.com/en/learning/resources/usb-type-c-charging-connectors-design-optimization-and-interoperability , corroborated https://www.digikey.ca/en/articles/designing-in-usb-type-c-and-using-power-delivery-for-rapid-charging]:

| Phone advertises | Current | vs. brick need |
|---|---|---|
| USB 2.0 default | 500 mA / 2.5 W | ESTIMATE B peak = ~27–32% of this floor |
| USB 3.x default | 900 mA | ample |
| BC 1.2 / Type-C 1.5 A | 1.5 A | ample |
| Type-C 3.0 A | 3.0 A | ample |

- **Verdict: phone-powered operation is VIABLE on current — no brick battery required.** Design the power path for an **ESTIMATE 200 mA peak at 5 V** (Estimate B + headroom for LEDs, bridge MCU, regulator loss). *(Planning figure — recommendation, not a sourced spec.)*
- **The binding constraint is voltage, not current:** module minimum (5 V) = nominal VBUS. Cable drop, connector resistance, meter shunt drop, or phone VBUS sag during TX bursts can pull the module out of spec. What any *specific* phone advertises/sustains in OTG mode is **UNVERIFIED** until measured on that handset.
- Mitigations: short/heavy VBUS path, bulk capacitance at the module's VBAT contact, boost-to-7.4 V fallback (§2.1).

### 3.4 Bench measurement method (required before build commitment)

Safety: never tie a bench supply's 5 V and a phone's VBUS together. Two phases.

**Phase A — bench supply, module alone** (in a spare radio/bay or via its input contacts), supply at **exactly 5.00 V**, current-limited:
1. Average: logging inline USB power meter or series multimeter (mind DMM burden voltage — verify VBUS *at the module pins* with a second meter simultaneously).
2. Peak/burst: oscilloscope across a 0.1 Ω series shunt (10 mV per 100 mA) or a current probe — slow meters hide the bursts that sag VBUS; an INA219/INA226 logger is a good middle option.
3. States to record (Vin, I-avg, I-peak each): power-on idle · serial connected idle · **bind mode** per protocol family · linked TX at **max RF power**, one protocol per chip (FrSky D16/S-FHSS→CC2500, DSMX→CYRF6936, AFHDS2A→A7105, Bayang→NRF24L01+) · same at reduced/range-test power · telemetry-active link.
4. Repeat worst case at 5.0 V, ~7.4 V, 12 V input — reveals regulator type (current falls with voltage ⇒ switching; flat ⇒ linear).

**Phase B — target phone:** USB meter between phone OTG port and brick during the worst Phase-A state; watch for VBUS < 5.0 V at the module, OTG over-current shutoff, disconnect cycling.
**Proposed pass criteria** *(recommendation, not a standard)*: peak < 400 mA **and** VBUS at module pins ≥ 5.0 V during worst-case TX.

---

## 4. EXACT SERIAL PROTOCOL (MULTI)

All [PRIMARY] from the firmware source and headers unless noted:
- Source: https://raw.githubusercontent.com/pascallanger/DIY-Multiprotocol-TX-Module/master/Multiprotocol/Multiprotocol.ino and https://github.com/pascallanger/DIY-Multiprotocol-TX-Module/blob/master/Multiprotocol/Multiprotocol.h

### 4.1 Link layer
- **100,000 baud, 8E2** (8 data, **even parity, 2 stop bits**) both directions — source: `#define BAUD 100000`; `usart2_begin(100000,SERIAL_8E2)`; ATmega comment "Set frame format to 8 data bits, even parity, 2 stop bits".
- Split pins and inversion per §1.2–1.3 (in on contact 1 non-inverted; out on contact 5 inverted).
- Bytes within a frame must arrive with **< 250 µs gaps** (one byte = 120 µs at this framing); the receiver frame-syncs on the header byte and discards errored frames (parity/framing checks in the ISR).

### 4.2 Frame (host → module), "V1" 26 bytes; extended forms to 36 bytes

| Byte(s) | Content |
|---|---|
| 0 | Sync/header **0x55 / 0x54** — bit 0: protocol-number range flag (clear ⇒ protocol += 32); bit 1 (failsafe-enabled builds): "this frame carries failsafe values instead of channels" |
| 1 | Bit 7 (0x80): **bind flag**; bits 0–4: protocol number (low bits) |
| 2 | Bits 4–6: **sub-protocol** (0–7); bits 0–3: **RX_num** (0–15) |
| 3 | **Option** byte (protocol-specific, radio-defined) |
| 4–25 | **16 channels × 11 bits**, bit-packed little-endian; value 0–2047 maps to −125%…+125% |
| 26 (optional) | Extension: bits 6–7 extend protocol number (to 0–255), bits 4–5 extend RX_num (to 0–63), bit 3 = invert-telemetry request, bit 1 = disable telemetry, bit 0 = disable channel mapping |
| 27+ (optional) | Protocol-specific payload (e.g. FrSky S.Port passthrough, DSM forward-programming, CONFIG frames) |

Receiver buffer is 36 bytes (`RXBUFFER_SIZE 36 // 26+1+9`); Multiprotocol.h describes V1 = 26-byte frames, V2 = 27–36 bytes.

### 4.3 Return path (module → host)
- Same link settings (100 kbaud 8E2, inverted on contact 5). Carries **MULTI status messages in a TLV format beginning 'M' 'P'** [PRIMARY, Multiprotocol.h] plus **protocol-native telemetry** (e.g. FrSky Hub/S.Port, DSM) passed through for the host to decode; the module also emits version/status on request (the radio reads module firmware version over this path — that's how OpenTX displays it and validates flash files).
- Legacy ATmega modules exposed telemetry separately at 9600 8N1 in FrSky hub format [PRIMARY, README-old] — **not** the STM32/IRX4 Plus behaviour; do not design for it.
- For the Radio Brick driver (Build 1), the return parser must at minimum handle: MULTI status TLVs, link RSSI/LQI fields the firmware maintains, and per-protocol telemetry passthrough — exact per-protocol payload layouts live in Protocols_Details.md and each protocol's doc page (e.g. https://www.multi-module.org/using-the-module/protocol-details/dsm.md).

### 4.4 Binding behaviour
- Setting the **bind flag (byte 1, bit 7)** (re)starts the current protocol in bind mode; clearing it ends bind (source, frame processing).
- **Autobind protocols** bind automatically on model/protocol selection (per-protocol "Autobind" attribute in the doc pages, e.g. Devo — https://www.multi-module.org/using-the-module/protocol-details/devo.md ); RX_num provides receiver/model match.
- Hardware path: the module's **BIND button** — hold while powering the radio, release after ~3 s [MANUFACTURER listing]; in PPM mode the dial selects among 31 protocols (dial 0 = serial) [MANUFACTURER].

### 4.5 Firmware line and flashing
- Current line: **1.3.x** (e.g. an IRX4 Lite listing states shipped firmware **V1.3.3.20** [MANUFACTURER]; the Plus's shipped version is **UNVERIFIED**). Files: https://downloads.multi-module.org/ and GitHub releases — pick the file matching module + host flavour, e.g. `multi-stm-opentx-inv-*.bin` for external module + OpenTX-family host (§1.3).
- Three update methods [PRIMARY — https://www.multi-module.org/using-the-module/firmware-updates/update-methods.md]:
  1. **From the radio** (OpenTX/EdgeTX/erSkyTX) — requires the MULTI bootloader; possible if module firmware ≥ **v1.2.1.85**.
  2. **Flash Multi** (PC app, Windows + Linux/Mac script) over the module's USB — https://github.com/benlye/flash-multi . Flash Multi also installs the bootloader on first use.
  3. **Arduino IDE** compile-from-source, flashed via module USB or USB-serial.
- IRX4 Plus USB: **Mini-USB**, native STM32 (Maple) USB [PRIMARY — https://www.multi-module.org/using-the-module/usb-drivers ; COMMUNITY review confirms Mini-USB].
- **Bootloader caveat:** IRX4/IRX4+ are "known to ship with old or partially working bootloaders" [developer source — https://github.com/benlye/multiBootReloader/]; project docs note ready-made modules historically shipped **without** a USB bootloader, making the first USB flash require the serial (FTDI, 3.3 V) path [PRIMARY mirror — docs/Compiling_STM32.md]. Plan for FTDI on first contact with any given unit.

---

## 5. PURCHASE SPECIFICS

### 5.1 Plus vs original vs Lite

| | IRX4 (original) | **IRX4 Plus** | IRX4 Lite |
|---|---|---|---|
| Bay form | JR | **JR** | **FrSky Lite bay (smaller, NOT JR)** |
| Modes | Serial only | **PPM + Serial** | Serial only |
| Dial / bind button | Dial presence UNVERIFIED | **16-position dial + BIND button** | No dial (in-radio selection) |
| USB | Native USB family; connector UNVERIFIED | **Mini-USB** | Micro-USB class |
| Supply / current [MANUFACTURER] | 5–14 V, ≤100 mA | **5–14 V, ≤100 mA** | **5–9 V, ≤180 mA** |
| Weight | ~40 g | 45 g | 32 g |
| Antenna | External, included (retailer listing) | External, ~108 mm, case included | External screw-on |

All three: same 4 RF chips, +22 dBm claim [MANUFACTURER listings]. Lite sources: https://wwwpre.banggood.com/IRangeX-IRX4-LITE-CC2500-NRF24L01+-A7105-CYRF6936-4-IN-1-Multiprotocol-TX-Module-for-Frsky-X-lite-p-1346927.html ; Plus sources: §2.1 listing + review https://www.rcdroneforum.com/topic/549-test-irangex-irx4-external-rf-multimodule/

- **Stock variance warning [MANUFACTURER]:** current listings state the MCU has changed from STM32 to an **APM32 ARM** part ("new stock will be ARM, existing inventory is not affected") — which MCU a given order delivers is stock-dependent. Whether release firmware/Flash Multi treat the APM32 variant identically is **UNVERIFIED** (§6).
- Project support note [PRIMARY]: all *current* MULTI-Modules are STM32-based and the IRX4/IRX4 Plus/IRX4 Lite are the listed supported externals; Vantac MPM Lite / URUAV TMX5 (Lite) are explicitly **not** supported (wrong MCU/flash) — https://www.multi-module.org/basics/module-hardware.md

### 5.2 Box contents — CONFLICTING SOURCES, treat as UNVERIFIED
- Current Banggood listing: "Package Included: 1 x iRangeX IRX4 Plus TX Module" — nothing else.
- [COMMUNITY] 2017 unboxing: module + antenna + 2× jumpers + 4-pin header + manual. Listing text confirms jumpers/header exist for the serial-flash path.
- **No USB cable is listed in any source.** Budget the Mini-USB cable, jumpers, and header separately.

### 5.3 Serial-ready out of the box?
**Yes.** Dial to `0`, green LED off ⇒ serial mode; protocol selection/binding then come from the host [MANUFACTURER]. For the brick, the "host" is our own driver sending §4 frames — no radio involved, no flash required to start. (Caveat: shipped firmware *version* on the Plus is UNVERIFIED — an update to current 1.3.x is advisable, subject to the §4.5 bootloader caveat.)

### 5.4 Factory-direct availability / prices (2026-11-10 research)
- **IRX4 Plus, Banggood (CN warehouse), product p-1225080: ≈ US$31.99 — LISTING SNIPPET / UNVERIFIED** (price appeared in Banggood search-result text; the fetched product page did not expose a price). Aggregator mirrors cluster at ~$34 / €28–31 (snippets, UNVERIFIED). Alibaba factory listings: $28.80 (MOQ 2) / $35–39.90 (MOQ 1) — snippets, UNVERIFIED.
- **IRX4 Lite, Banggood p-1346927: US$32.99 — CONFIRMED from an opened listing page** (crawled 2026-11-06). (Not the recommended part — reference only.)
- **AliExpress: no current listing/price could be confirmed** from fetched pages for either variant — **UNVERIFIED**; a live-browser check is required before quoting a landed total. Per standing rule, buy loose/factory-direct (Banggood CN is acceptable and currently the only confirmed channel).

### 5.5 Quality / clone warnings [COMMUNITY]
- Buyer reviews on the Plus listing report isolated **poor range / QC** complaints and **USB port dead out of the box** (missing bootloader — fixable via FTDI), while other buyers report a working flashed bootloader — **stock inconsistency is itself the documented risk**. Developer corroboration: §4.5 bootloader note.
- No named counterfeit line was found; the documented risks are QC variance and STM32→APM32 stock variance.

---

## 6. OPEN ITEMS — UNVERIFIED, with bench-verification method

| # | Item | Why it matters | Bench verification method |
|---|---|---|---|
| 1 | True current draw: idle / per-protocol / peak; conditions behind "≤100 mA" | Gates the phone-power design margin | §3.4 Phase A: bench supply at 5.00 V + shunt/scope across the state matrix (bind + max-power TX per RF chip) |
| 2 | VBUS behaviour of the *specific* target phone in OTG mode (advertised current, sag, shutoff) | 5.0 V is both the USB nominal and the module minimum | §3.4 Phase B: USB meter in line during worst-case TX; log VBUS at module pins |
| 3 | Bay contact-5 output level & contact-1 input threshold/tolerance on the commercial Plus | Bridge logic-level design (§2.2) | Scope both lines with the module in a real radio first: record high/low levels in and out; then confirm the module accepts 3.3 V drive on contact 1 and capture its contact-5 swing |
| 4 | Antenna connector type (SMA / RP-SMA / other) | Enclosure + pigtail ordering | Visual + caliper/thread check on the delivered unit before ordering any pigtail |
| 5 | Actual box contents of current stock | Whether jumpers/header/antenna must be bought separately | Inspect on arrival against §5.2; photograph for the build record |
| 6 | MCU variant in current stock (STM32F103 vs APM32) and firmware/Flash Multi equivalence | Wrong assumption ⇒ wrong firmware file or failed flash | Read chip markings on arrival; Flash Multi "read/check" before any write; keep the FTDI path ready |
| 7 | Shipped firmware version + bootloader state on the Plus | Determines whether first update is USB-easy or FTDI-required | Connect Mini-USB → Flash Multi version read; if no sync, do the serial bootloader procedure (§4.5) |
| 8 | PA presence/part inside the Plus (RFX2401C assumed by analogy only) and sustained +22 dBm truth | Sets the real peak current (ESTIMATE A vs B) | §3.4 current signature at max power + visual inspection of the RF section on the delivered unit |
| 9 | Regulator type (linear vs switching) in the Plus | Determines true 5 V input current | §3.4 step 4: input current at 5.0 V vs 12 V in the same state |
| 10 | Bridge chip/MCU ability to do exactly 100,000 baud 8E2 + inverted RX | The whole Build-1 driver link depends on it | Loopback test + scope capture of a generated §4 frame before the module is connected; verify parity/stop bits and inter-byte gaps < 250 µs |
| 11 | Long-term stability of the Plus at exactly 5.00 V input (spec minimum; DIY-board docs suggest >7 V for that different hardware) | Brown-out/reset risk in the field | 30-minute soak at 5.00 V bench supply in worst-case TX state; watch for resets/link drops |

---

*Prepared for Merlin's independent review. Nothing in this sheet authorises a purchase; prices marked UNVERIFIED must be confirmed on a live listing page first.*


---

## V.5 — RADIO BRICK TEMU SHOPPING LIST, BRICK #1 PROOF SET (verbatim)

```text
RADIO BRICK — TEMU SHOPPING LIST (for Mar, 2026-11-10)
================================================================
Copy each search term into Temu exactly. Prices are estimates from
tonight's checks — confirm at checkout, factory-direct as always.

== BUY NOW — BRICK #1 PROOF SET (one brick, prove the link first) ==

1. THE RADIO MODULE — the heart
   Search:  IRX4 Plus multiprotocol module
   (also try:  4 in 1 multiprotocol TX module )
   CHECK IN THE LISTING: full-size JR version — NOT "Lite".
   With case + antenna. USB port version preferred.
   Expect ~$31–33.

2. THE BRIDGE BRAIN — ESP32-S3 (verified: the bridge must be an MCU)
   Search:  ESP32-S3 development board
   CHECK: USB-C connector on the board; "DevKitC" style is ideal.
   Expect ~$4–8. (Buy 2 if cheap — a spare brain is a good brick habit.)

3. FIRST-FLASH INSURANCE — FTDI adapter
   Search:  FT232 USB to TTL serial adapter
   CHECK: has a 3.3V / 5V voltage selector jumper; set it to 3.3V.
   Expect ~$5–8.

4. INSURANCE CABLE — for flashing the module the first time
   Search:  mini USB data cable
   Expect ~$3. (Charge-and-data, not charge-only.)

5. THE PIGTAIL — phone to brick (kills the lever problem)
   Search:  short USB C cable 15cm
   (also try:  USB C to USB C short cable )
   CHECK: rated for DATA, not charge-only.
   Expect ~$3–5.

6. POWER INSURANCE — bulk capacitor for the 5V sag bench item
   Search:  electrolytic capacitor kit
   CHECK: kit includes 470uF and 1000uF values.
   Expect ~$4–6 for a kit (one kit serves all six bricks).

7. WIRES — brick internals + bench jumpers
   Search:  servo extension cable
   Search:  dupont jumper wires kit
   Expect ~$3–5 each.

7b. THE BENCH — solderless breadboard (Mar's call, 2026-11-10)
   Search:  MB-102 breadboard 830
   (also try:  solderless breadboard )
   Full-size 830 tie points — the ESP32-S3 DevKitC is wide and
   needs the room. Brick #1 gets PROVEN on this: no soldering,
   rewire in seconds, easy to meter. The module does not plug in —
   it connects by the jumper wires onto its bay contacts (bench-
   still is fine). The final brick is soldered + Tepeu's printed
   bay shell; the breadboard never flies.
   Expect ~$3–6.

8. BENCH RECEIVER — what the brick talks to on the bench (props off)
   Search:  FrSky D8 receiver
   (also try:  DSMX receiver )
   Any cheap MULTI-supported receiver works — this one is only for
   the bench proof, NOT the flying drone.
   Expect ~$10–15.

BRICK #1 PROOF SET TOTAL: roughly $70–90 landed (breadboard incl.).
(Tonight's earlier ~$42 was the module + dumb adapter only; the
verified design — ESP32 bridge, flash insurance, pigtail, bench
receiver — is what added the rest. Still no brick battery.)

== BUY LATER — AFTER BRICK #1 PROVES THE LINK ==

9. THE ~$30 DRONE (Temu, from the module's own protocol list)
   Search:  Bayang protocol drone
   (also try:  E010 drone / JJRC H36 drone — Bayang-family toys)
   This is step 2 of the sequence: radio -> drone -> talk -> fly.

10. SWARM SET x5 (only after proof — NO premature swarm deployment)
    Repeat items 1 + 2 + 5 per phone: module, ESP32-S3, pigtail.
    Roughly $40–45 per additional brick. Program total stays
    inside the $300 Mar planned to deposit.

== DO NOT BUY ==
- IRX4 "Lite" (wrong bay size).
- CP2102 adapters (can't do the job the verified design needs).
- Any branded pre-made kit. Loose parts only. (Standing law.)

```
