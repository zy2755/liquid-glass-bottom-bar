# 纯 View 版 · 液态玻璃底栏（零依赖 / Gradle 模块 / 也可无 Gradle 构建）

> 本仓库的**第三条技术路线**。另外两条是 Compose 路线（[`../compose-backdrop/`](../compose-backdrop/)、
> [`../compose-miuix/`](../compose-miuix/)、[`../haze-demo/`](../haze-demo/)、[`../sample-app/`](../sample-app/)）
> 和 Web 路线（[`../../web/`](../../web/)）。
> 原理与参数推导见 [`../../docs/08-Android-View.md`](../../docs/08-Android-View.md)。

## 这份代码解决什么问题

Compose 路线依赖 `io.github.kyant0:backdrop` 或 miuix blur 模块，接入前得先接受 Gradle + Compose 的整套前提。
这份是**纯 Android View 实现**：12 个类、零第三方依赖、不碰 Compose。
适合两类场景：

- 存量 View 体系的老项目（Fragment + 自定义 View），不想为了一个底栏引 Compose；
- 只想读源码搞清楚"实时 backdrop 到底怎么捕获"的人 —— View 版把这件事摊开写了。

代码由 `io.github.qqglassnav.replica` v5.5.6 的逆向分析 + `liuran001/WeChat-LiquidGlass` 公开原型整理而来，
归属与许可见 [`../../NOTICE.md`](../../NOTICE.md)。

## 工程结构

本目录是一个**独立 Gradle 工程**（自带 `settings.gradle.kts` 与 wrapper），两个模块：

```
view-portable/
├── settings.gradle.kts / build.gradle.kts / gradle.properties / gradlew*
├── liquidglass/                    ← library module：被依赖的就是它
│   ├── build.gradle.kts
│   ├── consumer-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml     （空清单，只承载 AGP 元数据）
│       ├── java/com/example/liquidglass/*.java     12 个类
│       └── res/values/attrs.xml    app:lgb_* 属性声明（仅供 IDE 补全/lint）
├── demo/                           ← application module：可运行 Demo
│   ├── build.gradle.kts
│   └── src/main/{AndroidManifest.xml, java/com/example/liquidglass/demo/DemoActivity.java}
├── agsl/*.agsl                     ← 独立 AGSL 着色器（参考件，不参与编译）
├── tools/                          ← 单参数扫描脚本
├── build_demo.sh                   ← 零 Gradle 路径：直接出签名 APK
└── screenshots/                    ← 真机证据图（静止/按住/拖拽/落定、API 对比、内容跟踪）
```

Gradle 版本：**AGP 8.13.0 + Gradle 8.13 + JDK 17**，`compileSdk 35` / `minSdk 31`，零第三方依赖
（连 AndroidX 都不需要）。依赖解析过一次之后 `--offline` 也能构建。

## 两条构建路径

| | Gradle（推荐） | `build_demo.sh` |
|---|---|---|
| 前提 | JDK 17 + Android SDK | 同左，**不需要 Gradle** |
| 命令 | `./gradlew :demo:installDebug` | `./build_demo.sh` 然后 `adb install -r build/liquid-glass-demo.apk` |
| 产物 | `demo/build/outputs/apk/debug/`、`liquidglass/build/outputs/aar/` | `build/liquid-glass-demo.apk`（41KB 单文件） |
| 适合 | 日常开发、给别人当依赖、CI | 快速验证、不想装 Gradle 的机器 |

两者**共用同一份源码**（脚本直接指向 `liquidglass/src/main/java`），不存在两边不同步的问题。
`build_demo.sh` 会自动定位 SDK（优先 `ANDROID_HOME` / `ANDROID_SDK_ROOT`，其次常见安装路径），
build-tools 取已装最高版本，首次运行自动生成 `debug.keystore`（`CN=Demo`，密码 `android`，已被 `.gitignore` 排除）。

## 接入（三种方式）

**A. 同仓 project 依赖**（把 `liquidglass/` 拷进你的工程）

```kotlin
// settings.gradle.kts
include(":liquidglass")

// app/build.gradle.kts
dependencies { implementation(project(":liquidglass")) }
```

**B. Maven 坐标**（本地仓库或 JitPack，同一个坐标）

```bash
./gradlew :liquidglass:publishToMavenLocal     # 装到 ~/.m2/repository
```

```kotlin
// 从 JitPack 拉（v1.0.0 tag 已构建通过）
repositories { maven { url = uri("https://jitpack.io") } }
dependencies { implementation("com.github.zy2755:liquid-glass-bottom-bar:1.0.0") }
```

坐标在 [`liquidglass/build.gradle.kts`](liquidglass/build.gradle.kts) 里配好
（`groupId=com.github.zy2755`、`artifactId=liquid-glass-bottom-bar`，含 sources jar）。
**刻意与 JitPack 的映射结果同名**，所以本地 `publishToMavenLocal` 和远端拉取是同一个坐标，
切换只换仓库地址、不用改依赖声明。

> **接入实测（2026-12-11）**：另建空工程、**只配 JitPack 仓库且不配 `mavenLocal()`**，
> 跑 `:app:assembleDebug` 通过（26s）。证据链：
> ①依赖真从 jitpack.io 下载（构建前 Gradle 缓存里该坐标为空，构建后出现 aar/module/pom）；
> ②`dexdump` 从产物 APK 里列出 13 个 `com.example.liquidglass.*` 类（12 个类 + `R`）；
> ③`aapt2 dump resources` 显示 **38 个 `attr/lgb_*`** 已合并进 APK —— 也就是说
> `app:lgb_*` 在你自己的布局 XML 里能直接补全、直接生效，不只是 Java 类可用；
> ④manifest 合并无冲突（宿主 `minSdk` 需 ≥ 31）。
>
> 想要现成可安装的包，见 [Releases](https://github.com/zy2755/liquid-glass-bottom-bar/releases)：
> `liquid-glass-demo-1.0.0.apk` 是完整 demo（5 个 tab + 拖拽/按压/夜间，debug 签名仅供体验），
> `liquid-glass-bottom-bar-1.0.0.aar` 是库本体（不想用 JitPack 时直接下）。

**C. 完全不引 Gradle：拷源码**

把 `liquidglass/src/main/java/com/example/liquidglass/` 整包拷进你的工程即可。
`res/values/attrs.xml` 是可选的——属性按 **local name** 读取，不需要把 `R.styleable` 接进你的包。

> 包名 `com.example.liquidglass` 是示例值，接入自己的项目请替换；保留它是因为已发布的验证包
> 就是这个包名，改了就对不上溯源证据。

## 用法

**A. 纯代码**

```java
LiquidGlassBarLayout bar = findViewById(R.id.glass_bar);   // 或 new + addView
bar.setBarGeometry(56f, 12f);              // dp，不是 px（组件内部乘 density）
bar.setBackdrop(pageContainer);            // 玻璃折射谁（页面容器）
bar.attachTabRow(existingBottomTabRow);    // 把已有底栏搬进玻璃层，背景自动清空
bar.setOnTabSelected(index -> pager.setCurrentItem(index));
bar.setSelectedIndex(0, true);             // 首帧直接落位，不走弹簧
```

**B. XML 属性**（全部可选，未写的走默认值；数值单位 dp）

```xml
<com.example.liquidglass.LiquidGlassBarLayout
    android:id="@+id/glass_bar"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:layout_gravity="bottom"
    app:lgb_barHeight="56"
    app:lgb_bottomOffset="12"
    app:lgb_refraction="24"
    app:lgb_blur="4"
    app:lgb_saturation="1.5"
    app:lgb_dropRefraction="10"
    app:lgb_aberration="0.5"
    app:lgb_tabZoom="0.1"
    app:lgb_pressedScale="1.393"
    app:lgb_autoNight="true" />
```

要求：`minSdk 31`（RenderEffect）；`33` 才有折射边缘带与色散。12 以下自动退化为
`CpuFrost`（需要你在 `LiquidGlassSurface` 外接线，见文档 §降级）。

## 实时调参

改一个参数只要一条命令，不用重编 APK：

```bash
# 无需手动安装：Demo 的 onCreate 已调 GlassTuner.install(this)
# install() 内置守卫 —— release 包（不可调试）下自动跳过，不会注册接收器
adb shell am broadcast -a com.example.liquidglass.TUNE --es key aberration --ef value 1.0
adb shell am broadcast -a com.example.liquidglass.TUNE --es dump 1      # 回读当前全部值
adb shell am broadcast -a com.example.liquidglass.TUNE --es save 1      # 持久化到 SharedPreferences
adb shell am broadcast -a com.example.liquidglass.TUNE --es reset 1     # 清掉回到默认
```

单参数扫描（自动 改值 → 原地长按 → 截图 → 拼对比长图）：

```bash
./tools/tune_scan.sh <serial> <液滴X> <液滴Y> <key> <v1> <v2> ...
./tools/tune_scan.sh 390c985c 228 2540 refractionDp 8 16 24 32
./tools/tune_scan.sh 390c985c 228 2540 aberration 0 0.6 1.2
./tools/tune_scan.sh 390c985c 228 2540 pressedScale 1.0 1.393 1.8
```

## 已知边界

- `BackdropCapture` 反射 `ViewGroup.drawChild`（protected，非 hidden）。若被限制，会自动退回
  `view.draw(canvas)` 重绘路径，功能不丢、开销变大。
- 液滴的「1.1× 标签副本」需要标签行是普通 `ViewGroup`（每个子 View = 一个标签）。
  若宿主用 Compose/自绘底栏，需要把「标签副本」换成你自己的绘制源。
- 折射带宽度按内容高度自动夹取（上限 10dp，占比上限 h×0.18）。底栏特别扁时边缘带会变窄，
  这是刻意的：不夹取就会啃掉图标顶部。
- 参数取自公开原型 v0.2.3；样本 v5.5.6 的载荷未解密，可能已有微调。
