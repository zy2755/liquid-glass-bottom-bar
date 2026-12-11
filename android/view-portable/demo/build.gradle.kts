// Demo 应用：applicationId 与逆向溯源的验证包保持一致（com.example.liquidglass.demo）
plugins {
    id("com.android.application")
}

android {
    namespace = "com.example.liquidglass.demo"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.liquidglass.demo"
        minSdk = 31
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = false
    }

    buildTypes {
        // Demo 只是验证用，不做混淆；GlassTuner 是调参用的广播接收器，
        // 正式接入时不要 install（见 README「实时调参」）
        release {
            isMinifyEnabled = false
        }
    }
}

dependencies {
    implementation(project(":liquidglass"))
}
