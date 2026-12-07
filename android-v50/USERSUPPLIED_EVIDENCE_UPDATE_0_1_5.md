# ETHELREDAI FLEET — v0.1.5 Evidence Update

**Update basis:** Owner supplied a transcript/report stating that six project archives/repos were downloaded and read. This update incorporates those findings as owner-provided evidence; it is not a fresh independent source-code audit by this packager.

## Reported confirmations

- **liber80211:** Reported confirmed: historical Android userspace port of the ALFA AWUS036H Linux driver (RTL8187L), USB OTG, no root, monitor-mode/capture-focused. Specific hardware and early-stage project. This demonstrates the userspace USB-driver pattern, not general adapter compatibility or managed-client networking.
- **Kismet userspace-wifi:** Reported confirmed: Linux USB Wi-Fi driver implementations in userspace using libusb, with capture/transmit capabilities in its supported platform context. Its stated platforms are Linux/macOS; Android port/integration is separate work and not established by this report. This update intentionally does not expand on operational transmit/capture usage.
- **libusb:** Reported confirmed as canonical USB plumbing, subject to Android USB-host capability and permissions.
- **LibUsbManager:** Reported confirmed as a real Android helper/library for USB access (enumeration/hotplug); exact API fit, license, integration/build compatibility still require a source-level review.
- **DroidNative:** Reported confirmed as a no-root Linux runtime/environment; arbitrary USB Wi-Fi passthrough not established by this report.
- **Linux-For-Android:** Reported confirmed as a no-root Linux environment; its README-level USB-passthrough claim remains unconfirmed, so do not rely on it without reading implementation.

## Engineering boundary

The user-provided report narrows the unresolved engineering question to whether a userspace USB Wi-Fi implementation can support **managed/client-mode connectivity and an ordinary network service/interface**, rather than only monitor/capture-oriented functionality. No managed-client implementation is verified or included here.

Do not infer that a userspace driver automatically creates a normal Android Wi-Fi interface, joins a drone network, or makes a control connection possible. Keep the next phase at source review, compatibility mapping, and diagnostics; no compile/APK, hardware test, or operational fleet-control implementation is authorized by this research update.

## Evidence labels

- **Owner-reported source reading:** the claims above were supplied in the user's transcript.
- **Earlier package review:** README/wiki-level findings in `ANDROID_LINUX_USB_WIFI_RESEARCH.md` remain separately labeled; where claims conflict or exceed the earlier review, the owner report is not silently converted into independent verification.
- **Not verified in this package:** code-level USB transfer path for each runtime; managed/client mode; network-interface/service integration; Android permission lifecycle; specific chipset/revision/firmware compatibility; licensing and build integration for the helper library; actual hardware tests.

## Next builder checklist

1. Read the exact six source archives/repos cited by the owner; capture commit/release identifiers and licenses.
2. Verify LibUsbManager's supported API surface, Android SDK requirements, lifecycle/hotplug and permission handling.
3. Inspect liber80211's USB I/O, chipset-specific assumptions, limitations, and license; retain it as a historical feasibility exhibit, not a production dependency.
4. Inspect Kismet userspace-wifi platform abstraction and determine, at a high level, whether the relevant driver code can be separated from platform-specific plumbing; do not assume Android compatibility.
5. Determine whether any candidate supports managed/client connectivity and what network abstraction it exposes; record this as an unknown until source and test evidence exist.
6. Preserve the existing Fleet source and agent/config. Research only; no compile or APK until the owner explicitly authorizes it.

**Version:** 0.1.5 — documentation/handoff only.
