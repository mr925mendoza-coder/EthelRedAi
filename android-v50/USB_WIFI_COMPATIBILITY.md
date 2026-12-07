# Fleet USB Wi-Fi Compatibility Research & Integration (v0.1.2 source package)

## What is integrated

- A USB Wi-Fi compatibility profile registry for common adapter USB IDs (RTL8188EU/EUS, RTL8188FU, RTL8822BU, RTL8192DU, RTL8812AU, MT7601U, RT3070/RT5370 families, AR9271).
- USB attachment filters for the listed profiles while retaining donor serial-radio entries.
- `UsbWifiCompatibility` discovery/diagnostics code that recognizes listed IDs and reports Android-visible wireless interfaces.
- On recognized USB Wi-Fi adapter attach, Fleet shows a diagnostic toast with USB ID, chipset guess, driver caveat, and interface visibility.
- Existing donor USB telemetry path is retained; this integration does not change drone flight-command behavior.

## Important boundary: this is not a driver bundle

USB-ID recognition cannot load a kernel driver. The app cannot generically install a driver or turn a USB adapter into a Wi-Fi interface on stock Android. Adapter support depends on the device kernel, vendor Wi-Fi HAL/framework integration, chipset, firmware, OTG power, and sometimes root/custom kernel. Fleet reports what Android exposes; it does not promise arbitrary dongle compatibility.

## Research links and why they matter

- **custom-skylight**: https://github.com/paytonjewell/custom-skylight — NOT a general USB Wi-Fi dongle integration recipe. Do not cite it as plug-and-play driver guidance; it is an unrelated rooting/dashboard project per prior source review.
- **RTL8188EUS source**: https://github.com/Ki4wn/rtl8188eus — chipset-specific driver tree with Android-era material. Its README states Android 8 and older kernel compatibility; it is not a current universal Android module.
- **Android GKI Wi-Fi module research**: https://github.com/KareemAksh/android-gki-wifi-injection — device/kernel-specific module research. Fleet does not incorporate its packet-injection tools or disruptive functions.
- **USB serial library already in Fleet**: https://github.com/mik3y/usb-serial-for-android — serial-radio support; not a Wi-Fi driver.

## Initial supported-ID profile list (recognition only)

| USB VID:PID | Chipset/family guess | Driver family hint |
|---|---|---|
| 0bda:8179 | RTL8188EU/EUS | 8188eu / rtl8xxxu |
| 0bda:0179 | RTL8188EU variant | 8188eu |
| 0bda:f179 | RTL8188FU | 8188fu / rtl8xxxu |
| 0bda:b82c | RTL8822BU | 8822bu |
| 0bda:8194 | RTL8192DU | 8192du |
| 0bda:8812 | RTL8812AU | 8812au |
| 148f:7601 | MT7601U | mt7601u |
| 148f:3070 | RT3070 family | rt2800usb |
| 148f:5370 | RT5370 family | rt2800usb |
| 0cf3:9271 | AR9271 | ath9k_htc |

IDs can differ by rebrand/revision. A USB ID match is only a profile guess. For AR9271, VID `0x0CF3` converts to decimal `3315` (not 3251). Additional IDs should be added after testing the actual dongle and recording its VID/PID.

## One-dongle validation checklist

1. Phone supports USB host/OTG and adapter is powered adequately.
2. Plug in adapter and allow USB attachment/permission flow if Android presents it.
3. Fleet diagnostic identifies VID/PID (or marks it unknown).
4. Check Android Settings or system diagnostics for a new usable Wi-Fi interface.
5. If no interface exists, driver/HAL/kernel support is the blocker; Fleet cannot fix this from app code alone.
6. If Android exposes the interface, test ordinary Wi-Fi connectivity and then validate Fleet's network selection/binding behavior with a ground drone on a controlled bench.
7. Do not call an adapter supported until the actual device/kernel and network test pass.

## Next platform work (not included in this ZIP)

- Capture phone model, Android build, kernel version, and the exact dongle VID/PID.
- Determine whether the phone kernel already supports that chipset or if a compatible module/HAL exists for this exact build.
- If system-level changes are needed, document a separate device-specific path and recovery. Do not bundle or install kernel modules blindly.
- Once a USB interface is actually exposed, add explicit interface/network selection and connection validation in Fleet's network manager.


## Updated research direction (v0.1.3)

The owner requested investigation of Android Linux wrappers/environments, guest USB passthrough, and possible userspace-driver paths on the phone. This is not implemented. See `ANDROID_LINUX_USB_WIFI_RESEARCH.md` and `BUILDER_HANDOFF_0_1_3.md`. Do not treat the profile list as verified driver support or proceed to compilation without owner approval.
