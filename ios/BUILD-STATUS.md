# Build status — EthelRed AI v38 iOS FIX package

Date: 2026-12-03

## Counts against the supplied `iOS-project-as-returned` skeleton

- Files changed: 5
  - `ContentView.swift`
  - `EthelRedAiIOSApp.swift`
  - `Info.plist`
  - `EthelRedAiIOS.xcodeproj/project.pbxproj`
  - `README.md`
- Files added: 5
  - `EthelRedAiIOS/TCPBridge.swift`
  - `EthelRedAiIOS/BLEBridge.swift`
  - `EthelRedAiIOS/CrewState.swift`
  - `EthelRedAiIOS.xcodeproj/xcshareddata/xcschemes/EthelRedAiIOS.xcscheme`
  - `.github/workflows/ios.yml`
- Files removed: 0

## Local validation

- `Info.plist` XML parse: passed.
- Xcode source references: present for all six Swift files.
- Workflow file: present.
- `swiftc`: unavailable in the ARM64 Linux sandbox.
- `xcodebuild`: unavailable in the ARM64 Linux sandbox.
- macOS GitHub Actions workflow: prepared but not executed from this sandbox because no GitHub repository/runner was supplied or connected.

Therefore there is no honest local xcodebuild log and no CI-generated IPA in this package. The workflow is designed to generate `EthelRedAi-v38-iOS-unsigned.ipa` and `xcodebuild-archive.log` when run on GitHub's `macos-14` runner. Calling the project “compiled” before that run would be inaccurate.
