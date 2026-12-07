import java.util.Properties
import org.gradle.api.tasks.compile.JavaCompile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    // v45: the Compose compiler is the Kotlin 2.4.0 plugin now (the old
    // composeOptions kotlinCompilerExtensionVersion pin is gone below).
    id("org.jetbrains.kotlin.plugin.compose")
    // v45: KSP 2.3.14 — the version Manus's working copy proved (the
    // 1.9.22-1.0.17 pin belongs to the retired Kotlin 1.9.22 toolchain).
    id("com.google.devtools.ksp") version "2.3.14"
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) load(f.inputStream())
}
val geminiKey = localProps.getProperty("GEMINI_API_KEY", "")
val museKey = localProps.getProperty("MUSE_API_KEY", "")
val chatGPTKey = localProps.getProperty("CHATGPT_API_KEY", "")

android {
    namespace = "com.aztlan.ethelredai.fleet"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.aztlan.ethelredai.v50"
        minSdk = 26
        targetSdk = 34
        versionCode = 64
        versionName = "1.4.26-v50.0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiKey\"")
        buildConfigField("String", "MUSE_API_KEY", "\"$museKey\"")
        buildConfigField("String", "CHATGPT_API_KEY", "\"$chatGPTKey\"")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true; compose = true }
    // v45: no composeOptions block — the Compose compiler comes from the
    // org.jetbrains.kotlin.plugin.compose plugin (Kotlin 2.4.0) above.
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
    // v40: the two bundled ELM brain models ship UNCOMPRESSED in
    // assets — the LiteRT-LM engine and the MediaPipe LLM API both
    // memory-map / offset-read their model files (the same pin
    // Tepeu 3D carries). ~593 MB of assets; the APK grows by that.
    // v41: the Shadow's Tepeu body adds its assets beside them —
    // reference_db.tsv.gz (~4.9 MB), the 51 reference/dictionary
    // tiles, and the bundled OpenSCAD runtime tree (~59 MB,
    // extracted by the Shadow doll on first render, the same way
    // Tepeu 3D extracts it). The APK grows by ~64 MB more.
    aaptOptions {
        noCompress += "litertlm"
        noCompress += "task"
    }
}

// =====================================================================
// v45 — THE FILTERED android.jar (the org.json classpath fix, codified)
//
// WHY: this app's Java sources are written against the REAL org.json
// library (org.json:json:20240303, an implementation dependency above),
// where JSONException is an UNCHECKED RuntimeException. android.jar also
// carries an org.json package — a stub whose JSONException is CHECKED.
// AGP puts android.jar at the FRONT of the Java compile classpath, so
// javac resolves org.json from android.jar even with the real library
// on the classpath, and the main compile dies with "unreported exception
// JSONException; must be caught or declared to be thrown" — first at
// ClayProfile.java:241, with 31 more files behind it (Manus's v44 build,
// 2026-12-06; his capture also showed that changing only the
// bootclasspath cannot override that front classpath entry).
//
// THE FIX (Manus's proven working-copy mechanism, now in the tree): a
// filtered copy of the compile SDK's android.jar with org/json/**
// stripped is produced into the build directory, and every JavaCompile
// task uses it IN PLACE OF the stock android.jar entry — on the compile
// classpath (the entry Manus replaced) and as the bootstrap classpath —
// so the Maven org.json supplies the JSON classes to javac, exactly as
// it already did to kotlinc (the Kotlin compile passed against the real
// jar in the same build). Nothing else about the jar changes; the
// runtime is untouched (the device uses Android's own org.json, and the
// real library is also packaged as a normal dependency).
// =====================================================================
val filteredAndroidJar = layout.buildDirectory.file("v45/filtered-android.jar")
val stockAndroidJar = File(android.sdkDirectory, "platforms/android-${android.compileSdk ?: 34}/android.jar")

val filterAndroidJar by tasks.registering {
    description = "Writes a copy of the compile SDK's android.jar with org/json/** stripped (v45)."
    group = "build"
    inputs.file(stockAndroidJar)
    outputs.file(filteredAndroidJar)
    doLast {
        val outFile = filteredAndroidJar.get().asFile
        outFile.parentFile.mkdirs()
        java.util.zip.ZipFile(stockAndroidJar).use { zip ->
            java.util.zip.ZipOutputStream(outFile.outputStream().buffered()).use { out ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.name.startsWith("org/json/")) continue
                    out.putNextEntry(java.util.zip.ZipEntry(entry.name))
                    if (!entry.isDirectory) zip.getInputStream(entry).use { input -> input.copyTo(out) }
                    out.closeEntry()
                }
            }
        }
    }
}

tasks.withType<JavaCompile>().configureEach {
    dependsOn(filterAndroidJar)
    // Execution-time swap (doFirst): AGP finishes configuring these
    // tasks after this script runs, so the replacement is applied at
    // the last moment, immediately before javac executes — the same
    // entry replacement Manus's capture proved.
    doFirst {
        val filtered = filteredAndroidJar.get().asFile
        classpath = project.files(classpath.files.map { if (it.name == "android.jar") filtered else it })
        options.bootstrapClasspath = project.files(filtered)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2") // Command-app core tests (Fleet 0.1.9)
    // v45: org.json is a MAIN dependency now, not test-only. The main
    // sources are written against the real org.json library (where
    // JSONException is unchecked); through v44 it was declared
    // testImplementation only, so the main compile fell back to
    // android.jar's org.json (checked JSONException) and javac failed —
    // ClayProfile.java:241 was the first of 32 files. The filtered
    // android.jar wiring below completes the fix on the javac side.
    implementation("org.json:json:20240303")
    testImplementation("org.json:json:20240303") // TOPO terrain port: JVM org.json for UsgsElevationParser test
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.security:security-crypto:1.1.0-alpha06") // Bee key drawer, ported in 0.1.34
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation(platform("androidx.compose:compose-bom:2023.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("com.google.android.material:material:1.11.0")
    implementation("org.maplibre.gl:android-sdk:11.5.2")
    implementation("com.google.mediapipe:tasks-vision:0.10.14")   // Fleet 0.1.24: Local Vision Agent (on-device person detection)
    implementation("com.google.mediapipe:tasks-genai:0.10.14")    // v40: ELM talker (bundled Gemma 3 270M IT .task) via MediaPipe LLM Inference — same version as tasks-vision
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.19.1") // v40: ELM dispatcher (bundled Function Gemma .litertlm) via LiteRT-LM. PINNED 0.19.1 (Java 21 bytecode — the build MUST run JDK 21; 0.20.1 is Java 25 bytecode and this toolchain cannot read it). Same pin as Tepeu 3D v12.13.
    implementation("io.dronefleet.mavlink:mavlink:1.1.11")
    implementation("com.github.mik3y:usb-serial-for-android:3.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")
    // KY UFO / CooingDV RTSP video
    implementation("androidx.media3:media3-exoplayer:1.2.1")
    implementation("androidx.media3:media3-exoplayer-rtsp:1.2.1")
    implementation("androidx.media3:media3-ui:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    // v44 THE MEMORY BUNDLE: WorkManager carries the automatic
    // backup (periodic + after a gate commit) in the MAIN process;
    // Firebase Cloud Storage is one of the two upload targets
    // (runtime-configured from Settings -> BACKUP — no
    // google-services.json is baked into the APK); play-services-auth
    // supplies GoogleAuthUtil, which mints the Drive token AT
    // RUNTIME from the Google account Mar connects in Settings
    // (drive.file scope only — the token never rides WorkManager
    // input data, a file, or a log).
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("com.google.firebase:firebase-storage:21.0.0")
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    implementation("com.google.android.gms:play-services-auth-base:18.0.10") // GoogleAuthUtil lives here
    // v45: Room 2.8.5 — Manus's working copy proved it: Room 2.6.1's KSP
    // processor crashes on the Kotlin 2.4.0 signatures (IllegalState-
    // Exception "unexpected jvm signature V"); 2.8.5 is the current
    // stable and processes this tree clean.
    val roomVersion = "2.8.5"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")
}
