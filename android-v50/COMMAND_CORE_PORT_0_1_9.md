# Fleet 0.1.9 — real core ported from the Command app (com.redeye.command)

Source: DONOR_COMMAND_v1.0.2 (Command v1.0.x). Package renamed to `com.aztlan.antigravity.command.*`.
Code is copied as-is apart from the package rename. UNCOMPILED here (no Android SDK / javac in the build sandbox). NOT WIRED to any screen yet.

## Ported (real, no UI, no simulator)
- protocol/: RedEyeMessage, MessageType, MissionRequestPayload, PairingPayloads (HMAC-tagged message protocol)
- core/: CommandAgent, PilotAgent, WifiTransport, WifiPilotServer, WifiWireCodec (AES-GCM line protocol), KeystorePairingKeyStore, InMemoryPairingKeyStore, PairingKeyStore, LabPairingKey, LocateStateMachine, LocateStatus, LocationReport, EventLog, RedEyeConfig, Transport
- data/Repositories.java
- flight/: FlightSafetyGate (deterministic arm/takeoff/mission authorization gate), FlightActionDispatcher
- app/: OfflineMapPolicy (bounded offline map download limits), PhoneGpsFixPolicy
- tests (JUnit 4): RedEyeProtocolTest, FlightSafetyGateTest, FlightActionDispatcherTest, OfflineMapPolicyTest, PhoneGpsFixPolicyTest, WifiTransportTest, WifiWireCodecTest
- build: testImplementation junit 4.13.2

## Deliberately NOT ported
- MainActivity.java simulator UI, SimulatedTransport, five simulated pilots, "Simulated mission" buttons
- FleetViewModel demo coordinate generator + DEMO battery values, demo pilot map layers
- ComposeScreens / dashboard / login / SITL console UI, Ethyl Red voice UI
- ai/ PolicyEngine + StructuredIntent + LocalIntentProvider (hard-coded "simulation missions only" policy; Fleet has its own AI path)

## Held for owner decision (real, but need a toolchain or design choice)
- MavsdkReadOnlyTelemetryBridge / MavsdkSitlBridge: need io.mavsdk 3.11.2 which targets Kotlin 2.x; Fleet is on Kotlin 1.9.22.
- TelemetryWebSocketService / listener
- AuthStore / SecureSettings / SecureGeminiKeyStore (Keystore AES-GCM)
- CockpitPrefs / DirectLinkBridge / numeric RouteDisc + ADD-waypoint-by-bearing-distance (the ADD button lives in the Command Cockpit)

## Known limit in the ported code
WifiWireCodec key derivation is flagged LAB-ONLY in its own source. Not production crypto.
