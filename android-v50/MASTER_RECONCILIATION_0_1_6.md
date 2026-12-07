# ETHELREDAI Fleet — Cross-Package Reconciliation (v0.1.6)

**Date:** 2026-11-30  
**Inputs compared:** owner-uploaded `ETHELREDAI Fleet MASTER package.zip`; Userspace Wi-Fi Integration Update companion; USB Filter Correction Handoff companion.

## Outcome
The MASTER source is the base of this consolidated builder handoff. It includes the standalone Fleet source, 0.1.5 research/handoff documentation, the Userspace Wi-Fi companion documents, and the Aj library of 11 repository archives. The two companion packages were compared against the MASTER rather than blindly overlaid.

## What is retained
- Complete MASTER archive content, including all 89 files in `ETHELREDAI_Fleet/`.
- All 11 repository ZIPs in `AJ-LIBRARY/`, byte-for-byte as present in the MASTER.
- Existing userspace Wi-Fi companion: `README.md` and `UPSTREAM_REVIEW.md`, retained unchanged.
- Existing research matrix, USB compatibility notes, source tree, donor app features, and prior handoffs.
- USB filter correction companion files retained in `SUPERSEDED_HANDOFFS/` with an explicit superseded status.

## USB filter reconciliation — direct source verification
File: `ETHELREDAI_Fleet/app/src/main/res/xml/device_filter.xml`

Current XML entry:
```xml
<usb-device vendor-id="3315" product-id="37489" /> <!-- Atheros 0cf3:9271 AR9271 -->
```

- Vendor ID: decimal 3315 = hexadecimal `0x0CF3`.
- Product ID: decimal 37489 = hexadecimal `0x9271`.
- The expected entry was found exactly once.
- The filter file does not contain `vendor-id="3251"`.
- XML parser validation passed.

**Disposition:** the old USB-filter correction handoff says the correction is owed against an earlier v0.1.5 copy. That claim is **superseded for this uploaded MASTER package**: the correction is already present in the source. Do not re-edit this filter based on that stale handoff.

## Userspace Wi-Fi repository review — retained boundary
The Kismet userspace-wifi companion documents Linux userspace USB-driver code via libusb and Linux `mac80211_hwsim` integration. That Linux virtual-radio/kernel-module capability is not Android support. Android build/runtime, USB permissions/lifecycle, kernel-interface dependencies, and any virtual-network abstraction remain unverified. The companion is research/diagnostics documentation, not an operational radio integration.

## Evidence and verification limits
- Package archive integrity: checked.
- USB filter XML parse: passed.
- Atheros filter value: verified from source.
- All original MASTER entries: retained.
- Aj archive count: 11.
- Fleet source file count in the MASTER tree: 89.
- No Gradle compilation, APK build, installation, connected-device test, hardware test, or network test was performed.
- No operational drone control, mission, coordination, or radio/network integration was added.

## Changes made for v0.1.6
Documentation and package metadata only: changelog chronology/heading cleanup, updated package contents and builder README, and added this reconciliation report plus the consolidated builder handoff. Application code and filter XML are unchanged.
