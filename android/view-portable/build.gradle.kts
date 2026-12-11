// 顶层构建脚本：只声明插件版本，不 apply。
// AGP 8.13 + Gradle 8.13 + JDK 17：纯 Java 模块，无需 Kotlin 插件，也不需要 Compose。
plugins {
    id("com.android.application") version "8.13.0" apply false
    id("com.android.library") version "8.13.0" apply false
}
