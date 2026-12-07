# Android Linux Wrapper + USB Wi-Fi Research Notes (v0.1.4)

## Owner's direction

Investigate software integration on the Android phone. Do not default to external OpenWrt/router hardware. Research only; no code integration or device validation is asserted.

## Repository reading results (README/wiki-level source review)

| Project | What the source says | USB passthrough evidence | Verdict / confidence |
|---|---|---|---|
| **liber80211** — https://github.com/brycethomas/liber80211 | README explicitly says Android userspace port of the Linux driver for the ALFA AWUS036H (RTL8187L family), communicating directly over USB OTG; its minimal demo receives bytes and parses a limited subset of 802.11 frames. It identifies `USBIO.java` as the USB wire-I/O layer. | **Confirmed for its named card and app**, in the project's own README. | Strong historical proof-of-pattern; old, limited, specific hardware; not general adapter support. |
| **libusb Android** — https://github.com/libusb/libusb/wiki/Android | Wiki says libusb works on Android when USB host/OTG is supported and correct user/system permissions are obtained; recommends current version and notes Android-specific API guidance. | **Confirmed library capability**, conditional on Android USB-host permissions. | Foundation, not a Wi-Fi driver or interface by itself. |
| **Linux-For-Android** — https://github.com/pdev-labs/Linux-For-Android | README describes `lfa usb` commands to enumerate Android-visible USB devices, scan/request permission, attach a guest-visible usbfs descriptor and sysfs shim, and bridge selected transfers; states proot cannot create device nodes and kernel drivers still do not attach. | **README claims real userspace USB access/transfer bridge** via Termux:API; guest-side libusb/PyUSB tools are described. | Most concrete wrapper USB path found; repository documentation reviewed, implementation/build/device validation not performed. |
| **Linuxify** — https://github.com/superz1402/linuxify | README presents rootless proot Ubuntu/local Linux environment on Android. | No USB passthrough documented in the README reviewed. | Linux runtime lead only; USB path unverified. |
| **DroidNative** — https://github.com/DroidNative/DroidNativeApp | README describes Linux apps/desktop on Android and peripheral access features; USB keyboard/mouse are described as input devices. | No arbitrary USB-device passthrough or USB Wi-Fi driver interface documented in README reviewed. | Desktop/runtime lead; not evidence for USB Wi-Fi integration. |
| **Podroid / OPX repository** — https://github.com/OPX-Aminul/Podroid | Repository README currently describes a Debian VM/QEMU and claims USB Wi-Fi support and passthrough, with broad chipset list and build targets. Repo metadata/title and README text appear inconsistent in places; claims require code-level review. | **README claim only**, not verified implementation or tested hardware. | Interesting VM lead; low confidence until code, release, chipset mapping, permissions, and tests are inspected. |
| **Kismet userspace-wifi** — https://github.com/kismetwireless/userspace-wifi | README describes cross-platform userspace Wi-Fi-driver implementations. Android-specific integration was not documented in the README reviewed. | Userspace driver project, but no Android USB-host integration established. | Driver research source; portability/integration unknown. |
| **AWUS036AXM Monitor** — https://github.com/Xsp3ctr3X/AWUS036AXM-Monitor | Previously surfaced WIP claim for a specific device; source-level audit not performed in this pass. | Unverified. | Research lead only. |
| **MagicDesk** — https://github.com/mekhontsev/magicdesk | Android Linux environment lead; USB/network specifics not established in README review. | Unverified. | Research lead only. |
| **LibUsbManager** — https://github.com/green-green-avk/LibUsbManager | Listed by libusb Android wiki as an alternative/helper. Its own README/code not independently inspected in this pass. | Wiki reference only; capabilities not audited. | Unverified lead. |

## What the reviewed evidence actually establishes

- The **liber80211 pattern is real**: an Android app implemented a specific Linux USB Wi-Fi driver in userspace, using Android USB OTG and app-level USB I/O. This is proof of feasibility for a particular card/driver, not generic Wi-Fi support.
- Android libusb support is real but requires USB-host capability and permission handling.
- Linux-For-Android documentation describes a userspace USB transfer bridge into its proot guest. Its documentation explicitly says proot cannot create device nodes and does not attach kernel drivers; this is USB transfer access, not a guest kernel driver.
- Linuxify and DroidNative are confirmed Linux-environment projects, but their reviewed README material does **not** establish arbitrary USB passthrough for Wi-Fi adapters.
- Podroid/OPX README claims VM USB Wi-Fi/passthrough. This remains **unverified at implementation level**; do not call it working compatibility.
- The key distinction remains: USB permission/transfer access ≠ chipset driver ≠ ordinary network interface ≠ usable network service.

## Safe architecture research gates

1. Phone supports USB host/OTG and sufficient accessory power.
2. Android enumerates device and app receives USB permission.
3. A reviewed wrapper/runtime provides documented device transfer access.
4. Exact chipset/revision and firmware are matched to a compatible, lawful userspace implementation.
5. The implementation's documented output is identified (raw USB operations, capture data, or a network service); do not assume it creates a normal Wi-Fi interface.
6. Android-side access to any guest service is documented, local, authenticated, and scoped to diagnostics/lab use.
7. Process lifetime, disconnect recovery, permission revocation, power/thermal limits, and rollback are assessed.

## Research links

- Linuxify: https://github.com/superz1402/linuxify
- DroidNative: https://github.com/DroidNative/DroidNativeApp
- Podroid/OPX: https://github.com/OPX-Aminul/Podroid
- Linux-For-Android: https://github.com/pdev-labs/Linux-For-Android
- libusb Android wiki: https://github.com/libusb/libusb/wiki/Android
- Kismet userspace-wifi: https://github.com/kismetwireless/userspace-wifi
- liber80211: https://github.com/brycethomas/liber80211
- AWUS036AXM Monitor: https://github.com/Xsp3ctr3X/AWUS036AXM-Monitor
- MagicDesk: https://github.com/mekhontsev/magicdesk
- LibUsbManager (wiki-linked): https://github.com/green-green-avk/LibUsbManager

**Audit scope:** README/wiki-level source review of the named repos and documentation, not a code audit, build, APK installation, or hardware test. Claims from project READMEs are identified as claims. No dependencies are imported into Fleet.

## Earlier compatibility note correction

The earlier `USB_WIFI_COMPATIBILITY.md` calls out `custom-skylight` as a reference. It is not a general USB Wi-Fi driver recipe and should not be presented as plug-and-play dongle integration. Treat the earlier chipset/VID:PID list as heuristic recognition profiles only. AR9271 VID `0x0CF3` is decimal 3315 (not 3251); conversions must be checked.


## v0.1.5 owner-provided transcript update

The owner supplied a report saying the six repos/archives were downloaded and read. According to that report: liber80211 is a 2012 no-root Android userspace port for ALFA AWUS036H/RTL8187L with OTG and monitor/capture focus; Kismet userspace-wifi is a libusb-based userspace driver framework for supported Linux/macOS contexts with capture/transmit capabilities; libusb and LibUsbManager are real USB plumbing/helper projects; DroidNative and Linux-For-Android are real no-root Linux environments. The report flags Linux-For-Android USB passthrough as unconfirmed by its README. This is owner-supplied evidence and is not independently re-audited here.

**Narrowed unknown:** managed/client-mode operation and the network abstraction/service exposed by a userspace driver. Do not presume a normal Android network interface, managed association, or app-level control-stream connectivity. No such integration is implemented or verified.
