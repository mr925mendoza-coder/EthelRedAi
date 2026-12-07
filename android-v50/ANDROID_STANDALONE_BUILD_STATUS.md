# v38 Android standalone build status

The v38 source is independently installable. Its Android application ID is `com.aztlan.ethelredai.v38`, not the base package `com.aztlan.ethelredai.max`. VersionCode is 54 and versionName is `1.4.26-v38.0.1.34`.

## Build result

Built successfully in this environment with:

```bash
./gradlew --no-daemon -Dorg.gradle.java.home="$JAVA_HOME" \\
  -Pandroid.aapt2FromMavenOverride=/home/ubuntu/android-sdk/tools/aapt2 \\
  clean testDebugUnitTest assembleDebug
```

Result: **BUILD SUCCESSFUL**. All 47 Gradle tasks completed, including `testDebugUnitTest`. The APK is debug-signed with the standard Android debug key and passed `apksigner verify`.

APK: `app/build/outputs/apk/debug/app-debug.apk`
