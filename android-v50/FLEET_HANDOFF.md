# ETHELREDAI FLEET — Standalone Upgrade Brief

## Starting baseline
- Forked source: ETHELREDAI v1.4.26 (provided source archive)
- This project is a separate Android app; original source archive and APK are not modified.
- New application ID: `com.aztlan.ethelredai.fleet`
- Original Kotlin packages/classes and feature modules are preserved in this fork at this stage.

## Fleet upgrade goals
- Master AI supervisor with four independent pilot slots.
- Four-node dashboard and four bottom tabs for selecting manual override target.
- Per-node connection, battery, telemetry and pilot state.
- Bluetooth gamepad input support and touchscreen manual controls.
- On selecting a node, manual control transfers only after a verified handoff; previous node returns to a validated safe state.
- Node disconnect, controller disconnect, low battery and stale telemetry states are explicit; reconnect does not trigger surprise takeoff or resume.
- Keep existing ETHELREDAI features: AI integrations/configuration, dashboard, pilot systems, mission tools, camera/media, maps/routes, telemetry/database and supported drone integrations.

## USB multi-radio proof-of-concept gate
A USB hub is only physical connectivity. Android support for multiple USB Wi-Fi adapters is not assumed. Before implementing multi-radio networking, test:
1. Android USB host permissions and power budget with the intended hub and power bank.
2. Exact adapter chipset and Android/kernel driver availability.
3. Whether interfaces can be enumerated, independently configured and kept associated concurrently.
4. Whether app-level sockets can be bound/routed to each intended interface reliably.
5. Compatibility and safe loss-of-link behavior on a single test aircraft before scaling.

A fifth adapter acting as an upstream bridge is not automatically a network solution; treat that as a separate router/bridge experiment.

## Safety and staged validation
- Begin with simulated node states and gamepad event mapping.
- Test a single aircraft in a controlled area before multi-node testing.
- Use only aircraft/protocols and control modes the operator is authorized to use.
- Do not claim autonomous hold, position control or loss-link behavior unless verified for that aircraft and protocol.
- No automatic takeoff, resume, or re-entry to manual control after reconnect without explicit operator confirmation.
- Preserve existing code; additions should be isolated in new Fleet packages/modules where practical.

## Current deliverable status
This ZIP is the **standalone Fleet foundation/fork**, not a finished multi-drone controller and not an installable APK. It has a separate Android identity and Fleet project name, while existing source remains carried forward. The Fleet UI, node manager, handoff state machine, gamepad mappings and USB adapter compatibility implementation remain future implementation work.

## Status update 0.1.10 (2026-11-30)
- Four bottom tabs and a node manager with a handoff state machine now exist (data/fleet/FleetNodes.kt, JUnit tests included). Only node 1 is backed by a real radio; nodes 2-4 report NO RADIO. No simulated node states.
- Still not done: multi-radio networking (needs the USB proof-of-concept gate above), Bluetooth gamepad mapping, per-node battery/telemetry beyond the Tello battery.
- The Command core ported in 0.1.9 (encrypted command<->pilot link, safety gate) is NOT used by the tabs: it is a link between separate devices, not between slots on one phone.
