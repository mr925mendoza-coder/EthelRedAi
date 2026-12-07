# ETHELREDAI FLEET — Builder Handoff (Research / Architecture Phase)

**Project:** ETHELREDAI FLEET — standalone Android commander concept  
**Package/application ID:** `com.aztlan.ethelredai.fleet`  
**Baseline:** ETHELREDAI v1.4.26 donor source, carried into a standalone fork  
**Package version:** 0.1.3 research handoff  
**Status:** Source package and research notes only. No compilation or hardware validation was performed in this handoff.

## Builder instructions — do not skip

1. **Do not compile, generate an APK, flash, root, or modify device/kernel firmware yet.** The owner is researching architecture and component compatibility first.
2. Preserve donor features, agent identity, AI configuration, existing app structure, and all donor files. Do not replace the app wholesale or “simplify” by deleting existing systems.
3. Treat `v0.1.2_USB_WiFi_Compatibility` as a diagnostic USB-ID recognition layer only. Its IDs and chipset labels are guesses until confirmed against real devices. Recognition is not driver support.
4. Do not claim that any Android Linux wrapper, proot environment, QEMU VM, USB passthrough, userspace driver, or adapter is integrated or working. This package contains research leads and evaluation criteria, not a working bridge.
5. Keep new work isolated, clearly labeled experimental, and easy to remove. No surprise changes to flight/mission behavior.
6. Scope this phase to source review, environment capability checks, USB enumeration/permission diagnostics, simulation, and single-device bench tests with authorized equipment. Do not implement or provide operational multi-aircraft control/coordination routines in this research phase.

## Research hypothesis being investigated

The owner is specifically asking whether an Android phone can use an existing Linux-on-Android wrapper/guest and a userspace USB Wi-Fi driver path, rather than assuming a separate router/radio appliance is the answer.

Potential chain to investigate (not yet proven or implemented):

**Android USB host/OTG → Android USB permission → wrapper/guest USB passthrough → Linux userspace stack + chipset-specific userspace driver/firmware → guest-side network capability → carefully bounded local bridge/API for Android app diagnostics.**

Every arrow is a capability gate. A Linux environment by itself does not imply kernel driver access, USB transfer access, firmware availability, a usable Wi-Fi network interface, or app-to-guest networking.

## Research leads (verify source code and current status before adoption)

- Linuxify: https://github.com/superz1402/linuxify — reported rootless proot Ubuntu environment on Android.
- DroidNative: https://github.com/DroidNative/DroidNativeApp — reported Linux desktop/apps environment on Android; investigate its actual USB/guest model.
- Podroid: https://github.com/OPX-Aminul/Podroid — search lead claiming Linux VM and USB Wi-Fi adapter passthrough; verify README, code, supported chipsets, build steps, licensing, and whether claims are implemented.
- Linux-For-Android: https://github.com/pdev-labs/Linux-For-Android — investigate USB access model and limitations of proot/guest.
- libusb Android guidance: https://github.com/libusb/libusb/wiki/Android — Android host API/permission constraints.
- Kismet userspace-wifi: https://github.com/kismetwireless/userspace-wifi — Linux userspace driver work for supported hardware; investigate portability and Android suitability, not assume app-ready.
- liber80211: https://github.com/brycethomas/liber80211 — historical device-specific Android userspace-driver proof-of-concept; check supported hardware and maintenance.
- AWUS036AXM Monitor: https://github.com/Xsp3ctr3X/AWUS036AXM-Monitor — reported WIP userspace implementation for specific hardware; verify repository claims and limitations.
- MagicDesk: https://github.com/mekhontsev/magicdesk — Linux environment on Android; evaluate USB/network capabilities separately.

These are research links, not endorsements, verified compatibility statements, or included dependencies. Recheck licensing, activity, build requirements, and claims from source.

## Architecture questions for the builder/researcher

For each candidate environment, document evidence for:

- Android version/device requirements, root requirement, and whether it is proot, container-like, or a VM.
- USB host/OTG support and how Android USB permissions are requested/retained.
- Whether the guest receives actual USB device access (descriptor visibility and data-transfer capability), not just device names.
- Whether the candidate has a chipset-specific userspace driver and matching firmware; list exact hardware and evidence.
- Whether it can provide ordinary network connectivity to the guest. Do not assume monitor/capture support equals a normal client network interface.
- Whether the Android host app can communicate with the guest via a documented, local, authenticated interface (socket/API), and whether that interface survives process restarts.
- License compatibility, repo maintenance, build prerequisites, size/resource use, and security posture.
- What is diagnostic-only, what is a proof-of-concept, and what has been tested on the actual phone.

## Deliverables requested from research phase

1. A short candidate comparison table with links, licenses, Android requirements, USB passthrough evidence, guest networking evidence, and confidence labels.
2. A capability gate diagram; mark unsupported/unknown gates honestly.
3. A minimal diagnostics-only integration proposal (if feasible): host app detects OTG device, requests permission, records descriptors, and displays clear status. No driver-install claims.
4. A rollback plan and file/module map. Donor code remains intact.
5. A test plan beginning with simulation and one benign, authorized USB device in a controlled bench setting. No field/multi-aircraft testing in this phase.

## Acceptance criteria for any next code patch

- No donor functionality or agent/configuration regressions by design; provide a file-level change list.
- No automatic connection, takeoff, mission launch, or resume behavior added.
- Unknown USB devices remain unknown; never label a chipset or support level as certain from VID/PID alone.
- Diagnostics show permission state, descriptor data, interface visibility, and unresolved blockers without falsely promising network support.
- No build or APK is produced until the owner explicitly authorizes the build stage.
- Report what is verified by source inspection vs what is merely a search snippet or hypothesis.

## Current package status

- This handoff ZIP preserves the project source and adds research/builder documents.
- The USB Wi-Fi profile recognition code from 0.1.2 is carried as-is; it is not a driver.
- Linux-wrapper/VM/userspace-driver integration is not implemented.
- No compilation, APK build, phone test, USB adapter test, or drone connection test has been performed for this package.
