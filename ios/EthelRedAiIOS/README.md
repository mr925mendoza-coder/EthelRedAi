# EthelRed AI v38 iOS — updated build package

Bundle ID: `com.aztlan.ethelredai.v38ios`

This package contains the updated native SwiftUI project plus a macOS GitHub Actions workflow. It is not an Android wrapper.

## Included in this update

- Tello UDP command controller and 50 ms RC heartbeat.
- TCP NDJSON bridge on port `37642` using the unchanged packets:
  - `{"lr":0,"fb":20,"ud":0,"yaw":0}`
  - `{"cmd":"takeoff"}`
  - `{"hb":1}`
- CoreBluetooth central picker for BLE GATT service `7D4F2A10-9C3B-4E8A-B5D1-2F6A8C0E5D42`.
  - TX characteristic: `...2A11...` (write)
  - RX characteristic: `...2A12...` (notify)
- One-interface dashboard settings home with AGENT, LINK, SENSES, and pilot map-layer controls.
- Local Shadow/Light crew state model and offline command-status path; Gemini is not in the flight command path.
- Shared Xcode scheme and `.github/workflows/ios.yml` for a macOS-14 GitHub Actions runner.

## Build locally on a Mac

Open `EthelRedAiIOS.xcodeproj` in Xcode 15 or newer, select your Apple Developer Team under **Signing & Capabilities**, and build to an iPhone/iPad. The local Tello path requires a real device joined to the Tello Wi-Fi network.

## Build with GitHub Actions

1. Put the package in a GitHub repository.
2. Push the project and `.github/workflows/ios.yml`.
3. Open **Actions → Build EthelRed AI v38 iOS → Run workflow**.
4. The workflow runs `xcodebuild archive` on `macos-14` with signing disabled, saves the complete `xcodebuild-archive.log`, and packages `EthelRedAi-v38-iOS-unsigned.ipa` as an artifact.

The workflow is the build path, but it cannot execute from this Linux sandbox without being uploaded to a GitHub repository and run by GitHub's macOS service. An unsigned IPA is not installable as-is on an iPhone; after downloading it, the owner must sign it with their own Apple Developer identity using Xcode, AltStore, or Sideloadly.

## Scope boundary

The supplied specification describes additional production features such as clean Tello video decoding through VideoToolbox, AVFoundation camera capture, Speech framework Talker audio, MapLibre/tile-backed map layers, and local Follow Me tracking. The project now has the transport and local crew/settings foundations, but those hardware-dependent features still require implementation and validation on a real Apple device. This package does not falsely claim those parts are complete or flight-tested.
