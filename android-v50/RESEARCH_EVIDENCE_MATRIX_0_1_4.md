# Research Evidence Matrix — 0.1.4

| Project | README/wiki reviewed? | USB access/passthrough evidence | Status |
|---|---|---|---|
| liber80211 | Yes | Explicit Android userspace driver + OTG USB I/O for ALFA AWUS036H; README describes minimal receive demo | Historical proof; specific hardware; not integrated/tested |
| libusb Android | Yes | Android USB-host + permissions required; Android API guidance | Foundation library; no driver |
| Linux-For-Android | Yes | README describes USB enumerate/scan/attach bridge via Termux:API; proot cannot create device nodes and kernel drivers don't attach | Documentation evidence; no Fleet integration or handset test |
| Linuxify | Yes | No arbitrary USB passthrough documented in reviewed README | Runtime lead only |
| DroidNative | Yes | USB keyboard/mouse only described; no arbitrary USB Wi-Fi passthrough documented | Desktop environment lead |
| Podroid/OPX | Yes | README claims USB Wi-Fi passthrough/support, but source implementation and test details not audited | Unverified claim |
| Kismet userspace-wifi | Yes | Userspace driver project; Android-specific path not shown in reviewed README | Driver research lead |
| LibUsbManager | Wiki reference; own source not reviewed | Not established | Unverified |
| AWUS036AXM Monitor | No code audit | Prior WIP claim only | Unverified |
| MagicDesk | No code audit | Not established | Unverified |

**Review scope:** repository README/wiki-level only. This matrix must not be treated as source-code audit, build evidence, or hardware compatibility.
