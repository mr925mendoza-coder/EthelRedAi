# ETHELREDAI Fleet changelog

## 0.1.1 — Manifest/package correction
- Manifest class names corrected to fully-qualified package names.
- App ID retained as `com.aztlan.ethelredai.fleet`.

## 0.1.2 — USB Wi-Fi compatibility discovery foundation
- Added chipset/VID:PID recognition profiles for several common USB Wi-Fi adapter families.
- Expanded USB attachment filter for known profiles; retained existing donor USB telemetry filters.
- Added USB Wi-Fi diagnostic helper to report recognized adapter and Android-visible wireless interfaces.
- Added attach-time diagnostics; recognition is not driver or network support.
- Added `USB_WIFI_COMPATIBILITY.md` documenting research and limitations.
- Driver installation and actual USB Wi-Fi networking remain unverified and device/kernel-specific.

## 0.1.3 — Android Linux-wrapper research handoff (no build)
- Added builder handoff with explicit no-compile/no-APK instruction until owner authorizes.
- Added research notes for Android Linux environments, USB passthrough, libusb, and userspace-driver capability gates.
- Wrapper/guest access, USB permission, driver, firmware, network capability, and host bridge remain separate unverified gates.
- Corrected custom-skylight reference warning and noted AR9271 VID decimal conversion (0x0CF3 = 3315).
- No source-code behavior changes; 0.1.2 USB-ID diagnostics remain heuristic recognition only.

## 0.1.4 — Android Linux USB research evidence update (2026-11-30)
- Reviewed README/wiki evidence for liber80211, libusb Android, Linux-For-Android, Linuxify, DroidNative, Podroid/OPX, and Kismet userspace-wifi.
- Recorded historical device-specific liber80211 Android userspace-driver evidence (ALFA AWUS036H via USB OTG).
- Recorded libusb Android USB-host/permission requirements and Linux-For-Android bridge claims/limitations.
- Marked passthrough claims as undocumented or README-only where implementation was not audited.
- Added evidence matrix and updated builder handoff. No integration, build, APK, or hardware testing.

## 0.1.5 — Owner-supplied userspace USB research update (2026-11-30)
- Added owner-provided findings from six repository/archive reads, labeled owner-supplied rather than independent audit.
- Narrowed the unresolved research question to managed/client-mode capability and usable network abstraction/service; Android support is not asserted.
- Updated handoff and research notes. No compilation, APK, driver integration, or hardware validation.

## 0.1.6 — Cross-package reconciliation and USB-filter record (2026-11-30)
- Reconciled the owner/Muse MASTER against the previous ChatGPT research companion and correction handoffs.
- Verified the current source XML includes AR9271 vendor ID 3315 (`0x0CF3`) and product ID 37489 (`0x9271`); the Kotlin compatibility profile uses the same IDs. The XML does not contain stale vendor ID 3251.
- Preserved the older correction handoff as historical/superseded material; do not reapply it to this source.
- Added consolidated reconciliation and builder-handoff documents, and updated package index/metadata.
- Documentation/package bookkeeping only; no application behavior, operational radio/network integration, build, APK, device, or hardware testing was performed.

## 0.1.7 — EthelRedAi logo branding (2026-11-30)
- New mascot logo (owner-supplied 72416.png) installed as the in-app logo: `app/src/main/res/drawable-nodpi/ethelredai_logo.webp` and `ethelredai-logo.webp` replaced (1024 px, WebP).
- Launcher icon replaced: adaptive icon (`mipmap-anydpi-v26/ic_launcher*.xml`, navy `#061028` background + cropped mascot foreground) with legacy `mipmap-*/ic_launcher*.webp` for all densities. Manifest `icon`/`roundIcon` now `@mipmap/ic_launcher` / `@mipmap/ic_launcher_round`. Old vector `drawable/ic_launcher.xml` left in place, unreferenced.
- `MasterDashboardActivity.kt`: logo shown at top of `LeftToolRail` (no other UI change).
- Source/asset change only. Not compiled, no APK, not run on a device.


## 0.1.8 — Wiring fix: BuildConfig package (2026-11-30)
- Cause: the v0.1.1 package correction set the Gradle namespace to `com.aztlan.ethelredai.fleet`, so the generated `BuildConfig` and `R` classes live in that package. Four references still pointed at `com.aztlan.antigravity.BuildConfig`, which would not resolve at compile time.
- Fixed: `ui/dashboard/MasterDashboardActivity.kt` (3 references, lines 339, 429, 715) and `data/brain/BrainPlug.kt` (import + use) now use `com.aztlan.ethelredai.fleet.BuildConfig`. Code packages (`com.aztlan.antigravity.*`) are unchanged.
- Static checks run on the 45 Kotlin files: manifest class names all resolve to declared classes; internal imports resolve; `@mipmap`/`@drawable`/`@color`/`@xml` references resolve; USB filter VID/PID decimals re-verified against hex (AR9271 = 3315/37489; no 3251).
- Version name `1.4.26-fleet.0.1.8`. Nothing removed from v0.1.6 or v0.1.7.
- NOT done: no Gradle build, no APK, no device test (no compiler/network in this environment).

## 0.1.8 — UNCOMPILED patch on the compiled 0.1.7 (2026-11-30)
- Removed the mascot logo from the left rail (it ate the screen). Logo file stays in res for later use as the app icon only.
- LAYERS button now opens a real base-map chooser (Liberty / Bright / Positron) that switches the live map and re-adds route + disc layers.
- SETTINGS button now opens the existing AI engine / key dialog (same as AGENT).
- Not compiled or device-tested by the assistant.

## 0.1.9 — UNCOMPILED: real core ported from Command app (2026-11-30)
- See COMMAND_CORE_PORT_0_1_9.md. Pure core + tests ported under com.aztlan.antigravity.command.*; not wired to any screen; no interface or simulator code brought over.

## 0.1.10 — UNCOMPILED patch on 0.1.9 (2026-11-30)
Checked against ETHELREDAI-v1_4_26-logo-updated-source.zip (newest original): Fleet contains every original file; the only differences are the intentional Fleet changes below. Nothing else was missing from the original.
- Logo: the mascot is now the APP ICON only (drawable-nodpi/ic_launcher_logo.png, downscaled to 512 px; manifest icon + roundIcon), as in the logo-updated original. It is not drawn anywhere in the UI. The old rail logo asset (ethelredai_logo.webp) is deleted.
- Fleet node tabs: four bottom tabs (data/fleet/FleetNodes.kt + FleetTabStrip). Only NODE 1 has a real radio (phone Wi-Fi to the connected drone); NODE 2-4 show NO RADIO and refuse manual control. Selecting a live node hands manual control over and zeroes the previous node's sticks (no landing). A link loss drops manual to AI/safe; reconnect never resumes manual. CONTROLLER / AI CONTROL buttons keep the same state. JUnit tests: FleetNodesTest.
- ADD waypoint by bearing + distance ported into the route planner panel (RoutePlanState.addByBearing): same disc fence and 20-pin cap as a map tap.
- Top bar battery was hard-coded "78%": now the real Tello battery, or a dash. "LINK: STRONG" claimed a strength that is never measured: now "LIVE".
- Not compiled or device-tested by the assistant.

## 0.1.11 (source only, not built)
- Fix: a physical gamepad could fly, take off, land and abort missions regardless of the Fleet handoff. Sticks and flight buttons now act only while node 1 is MANUAL; the emergency button always works. (data/fleet/FleetHub.kt, MasterDashboardActivity.kt, GamepadGateTest.kt)
- Not built or run: no Gradle in the authoring sandbox. Build with `./gradlew testDebugUnitTest assembleDebug`.

## 0.1.12 (source only, not built)
- Added TOPO AI 0.5.2 terrain engine as `data/terrain/` (package-renamed, logic unchanged): DemGrid (slope/aspect/relief), ContourTracer, SlopePathPlanner (least-steep route over a grid), SyntheticTerrain (demo grid), UsgsElevationClient (public USGS EPQS point elevations, fails whole rather than faking partial terrain).
- Ported TerrainUnitTest (9 tests). Needs `org.json:json:20240303` as a JVM test dependency (added); requires network on first Gradle build.
- Wired in 0.1.13 (below).
- Not taken from TOPO: its property/Census/Investigator code, Room database, blueprint editor and Manus-hosted agent URL (separate product). TOPO ships no bundled map data: its only data file is one hand-traced test parcel.
- Not built or run: no Gradle in the authoring sandbox.

## 0.1.13 (source only, not built)
- Terrain is wired into the route planner (ui/map/RoutePlanner.kt): when home is set, the panel fetches a 7x7 USGS ground-elevation grid around it (spacing sized to the drone's disc: 80 m Tello, 50 m LH-X77PRO), then shows ground at home, rise/fall and steepest grade along the drawn route, and warns when the ground rises toward the drone's assumed ~1 m takeoff height. Warnings also appear in the FLY THIS ROUTE confirmation.
- Warning only: never blocks a flight, never steers. Bare-earth data: trees, buildings, wires are not in it. USGS EPQS covers the US only; elsewhere the panel says terrain is unavailable.
- New: data/terrain/RouteTerrain.kt + RouteTerrainTest.kt (5 tests).
- Not yet: contour lines drawn on the map, SlopePathPlanner route suggestions, terrain in the AI brain's context.
- Not built or run: no Gradle in the authoring sandbox.
