import org.gradle.api.publish.maven.MavenPublication

// 纯 View 液态玻璃库：零依赖，只依赖 android.jar。
// AGP 8.13 + Gradle 8.13 + JDK 17，compileSdk 35（与本目录 build_demo.sh 的 android-35 对齐）。
plugins {
    id("com.android.library")
    `maven-publish`
}

android {
    namespace = "com.example.liquidglass"
    compileSdk = 35

    defaultConfig {
        // RenderEffect 是 API 31 的能力，这是本库的硬下限；
        // 折射边缘带 + 色散需要 33，运行期自行判断（见 GlassParams.LENS_MIN_SDK）。
        minSdk = 31
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = false
    }

    // 资源只有 attrs.xml（仅供 IDE 补全与 lint），属性实际按 local name 读取，
    // 所以下游即使不合并本模块资源也能工作。
    lint {
        abortOnError = false
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

// 坐标：com.github.zy2755:liquid-glass-bottom-bar:1.0.0
// 刻意与 JitPack 的映射结果同名（它按仓库名给单产物项目命名），
// 这样本地 publishToMavenLocal 和远端拉取用同一个坐标，切换时不用改代码。
publishing {
    publications {
        create<MavenPublication>("release") {
            groupId = "com.github.zy2755"
            artifactId = "liquid-glass-bottom-bar"
            version = "1.0.0"
            afterEvaluate { from(components["release"]) }
        }
    }
}
