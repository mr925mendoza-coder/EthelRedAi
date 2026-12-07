# ETHELREDAI v1.3.5 — ARM network-thread fix

This archive uses the supplied `ETHELREDAI-v1.3.5-arm-fix.zip` from Google Drive's For Manus folder as the sole source baseline.

The latest crash was `android.os.NetworkOnMainThreadException` at `TelloPilotManager.sendAwait`, triggered by the ARM button after CONNECT succeeded. This source moves the Tello command socket send onto `Dispatchers.IO`, covering ARM, TAKEOFF, LAND, and AI-panel Tello actions. It also moves the emergency packet used by DISCONNECT and teardown off the main thread.

The source retains the MapLibre crash fix, startup orientation/permission fix, crash-screen protection, serialized Tello commands, and AI-to-Tello routing from the supplied project.

## Build

Copy `local.properties.template` to `local.properties`, set the Android SDK path, add optional API keys, and run `./gradlew assembleDebug`.

The archive excludes machine-local `local.properties`, generated Gradle/build directories, and logs.
