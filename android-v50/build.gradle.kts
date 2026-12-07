plugins {
    // v45: the toolchain comes home — these are the exact versions
    // Manus's working copy PROVED against this tree (his v44 build,
    // 2026-12-06), folded into the shipped build files so his next
    // build needs zero working-copy changes. AGP 8.12.0, Kotlin 2.4.0
    // (the 1.9.22 pin could not read the Kotlin 2.4.0 metadata the
    // resolved dependencies carry and stopped at kspDebugKotlin).
    id("com.android.application") version "8.12.0" apply false
    id("org.jetbrains.kotlin.android") version "2.4.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.0" apply false
}
