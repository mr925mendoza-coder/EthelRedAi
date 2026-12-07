# ETHELREDAI FLEET — Builder Handoff (Evidence-Updated Research Phase)

**Project:** ETHELREDAI FLEET — standalone Android commander concept  
**Package/application ID:** `com.aztlan.ethelredai.fleet`  
**Baseline:** ETHELREDAI v1.4.26 donor source, standalone fork  
**Package version:** 0.1.5  
**Status:** Source + research update. No compilation or hardware validation.

## Owner's direction

Software integration research on the phone. Investigate Android Linux environments and userspace USB paths before proposing separate hardware. Preserve the donor and existing agent/configuration.

## Reviewed-source findings

- **liber80211:** README confirms an Android userspace port of a Linux driver for the specific ALFA AWUS036H, over Android USB OTG. It is a historical minimal proof of the pattern, not universal support.
- **libusb Android wiki:** confirms conditional Android USB-host support when OTG and permissions are available.
- **Linux-For-Android:** README documents `lfa usb` enumeration, permission/descriptor access, and a guest userspace USB bridge; says proot cannot create device nodes and kernel drivers do not attach.
- **Linuxify:** Linux proot environment confirmed by README; arbitrary USB passthrough not documented in reviewed README.
- **DroidNative:** Linux desktop/app environment confirmed; USB keyboard/mouse support is not arbitrary USB-device passthrough. Wi-Fi USB support not established.
- **Podroid/OPX:** README claims VM and USB Wi-Fi passthrough/support. Implementation and hardware tests are not verified; treat as a lead only.
- **Kismet userspace-wifi:** userspace Wi-Fi driver project; Android integration not established in README.
- **LibUsbManager, AWUS036AXM Monitor, MagicDesk:** references/leads; not audited beyond available project summaries/links in this pass.

Detailed evidence and confidence labels are in `ANDROID_LINUX_USB_WIFI_RESEARCH.md`.

## Builder instructions

1. Do not compile, create APK, flash, root, modify device/kernel firmware, or perform hardware validation unless owner explicitly authorizes that stage.
2. Preserve donor features, agent identity, AI configuration, app structure, and donor files. No wholesale replacement.
3. Existing USB-ID recognition is diagnostic-only. Recognition is not a driver, interface, or network connection.
4. Do not claim wrappers, USB passthrough, userspace drivers, or adapters are integrated/tested.
5. Keep future experimental code isolated, reversible, and diagnostics-only in this phase.
6. No automatic connection, launch, takeoff, mission, or resume behavior. Do not implement operational multi-drone command/coordination in this research stage.

## Research chain (hypothesis, not implementation)

Android USB host/OTG → permission/enumeration → reviewed USB transfer access in wrapper → exact device-specific userspace software/firmware → documented diagnostic/service output → local authenticated host/guest boundary.

Each stage is a gate. A Linux shell alone does not establish USB access, driver compatibility, network-interface availability, or Android-host networking.

## Required next evidence

For each candidate, researcher must inspect code—not just README—for USB handling, permission path, descriptor/transfer calls, guest bridge, interfaces, error handling, and license. For Podroid/OPX in particular, verify that claimed passthrough is implemented in source and distinguish chipset claims from actual tests. Record build prerequisites, status, exact test evidence, and confidence.

## Deliverables for research phase

1. Evidence table with direct links, license, Android requirements, USB transfer evidence, limitations, confidence.
2. Architecture/capability-gate diagram with unknown/unsupported gates visible.
3. Diagnostics-only proposal (USB enumeration, permission, descriptors, error state); no driver or connection claims.
4. Rollback/file map; donor source intact.
5. Test plan limited to simulation and authorized benign single-device bench checks; no field or fleet-control tests.

## Acceptance criteria for next patch

- File-level changes and regression-preservation plan.
- Unknown USB IDs remain unknown; never assert chipset certainty from VID/PID alone.
- Diagnostic output makes permission, descriptor and blockers explicit.
- No build/APK until owner authorizes it.
- Clearly report source-reviewed facts vs README claims vs hypotheses.

## Package state

This package carries source and research documents only. Existing USB-ID recognition code is unchanged and remains diagnostic. No Linux wrapper, userspace driver, guest networking, or USB passthrough integration is implemented. No compilation, APK build, phone test, adapter test, or aircraft connection test was performed.


## v0.1.5 owner-supplied evidence update

Read `USERSUPPLIED_EVIDENCE_UPDATE_0_1_5.md`. Owner reports having downloaded/read six repositories/archives and provides confirmation of liber80211, Kismet userspace-wifi, libusb, LibUsbManager, DroidNative, and Linux-For-Android. Treat this as owner-provided source-reading evidence, not an independent audit performed by this package builder. The key unknown remains managed/client-mode networking and what network abstraction/service the userspace implementation can expose. Do not compile or integrate yet.
