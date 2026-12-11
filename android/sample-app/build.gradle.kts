plugins {
    // AGP 9 起 Kotlin 支持内置,不再需要 org.jetbrains.kotlin.android
    // backdrop:2.0.1 依赖 Compose 1.12,要求 AGP 9.1+ 与 compileSdk 37
    id("com.android.application") version "9.1.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.10" apply false
}
