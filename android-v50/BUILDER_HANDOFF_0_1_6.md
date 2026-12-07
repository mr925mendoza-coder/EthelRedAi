# ETHELREDAI Fleet — Consolidated Builder Handoff v0.1.6

**Base:** owner-provided MASTER package (2026-11-30).  
**Application ID:** `com.aztlan.ethelredai.fleet`.  
**Status:** consolidated source and research handoff; documentation/package bookkeeping update only.

## Start here
1. `MASTER_RECONCILIATION_0_1_6.md` — cross-package comparison and resolved discrepancies.
2. `FLEET_CHANGELOG.md` — chronological version history.
3. `BUILDER_HANDOFF_0_1_5.md` — research-stage owner direction and limits.
4. `ANDROID_LINUX_USB_WIFI_RESEARCH.md` and `RESEARCH_EVIDENCE_MATRIX_0_1_4.md` — source evidence and confidence.
5. `ETHELREDAI_Fleet_UserspaceWiFi_Integration_Update/` — Kismet upstream review companion.
6. `AJ-LIBRARY/` — 11 repository/archive research artifacts.

## Builder direction
- Use this consolidated MASTER as the base; do not restart or discard prior research.
- Preserve existing app structure, donor features, agent identity/personality, settings, and configuration.
- Do not treat USB VID/PID recognition as a driver, network interface, or connection.
- Do not assume Linux `mac80211_hwsim` or Linux kernel-module requirements are available in Android userspace.
- Keep current stage research/compatibility diagnostics and source review only. Operational drone radio networking, fleet control, mission/coordination, or command/control integration is outside this handoff.
- No compile/APK/device/hardware testing has been performed in this package update.

## Reconciliation correction
The old `ETHELREDAI_Fleet_USB_Filter_Correction_Handoff` was created from a report of an earlier source copy. The current MASTER's actual `device_filter.xml` already has Atheros AR9271 vendor ID 3315 (`0x0CF3`) and product ID 37489 (`0x9271`). The old handoff is archived as superseded; do not apply the stale 3251 correction again.

## Expected next deliverable
A source-level, non-operational compatibility review with verified citations/links, code-vs-README distinction, dependency/licensing notes, Android platform gates, diagnostic-only scope, rollback map, and exact file inventory. Clearly state what is verified and what remains unknown.
