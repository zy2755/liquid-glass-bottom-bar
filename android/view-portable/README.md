# 纯 View 版 · 液态玻璃底栏（零依赖 / 无 Gradle）

> 本仓库的**第三条技术路线**。另外两条是 Compose 路线（[`../compose-backdrop/`](../compose-backdrop/)、
> [`../compose-miuix/`](../compose-miuix/)、[`../haze-demo/`](../haze-demo/)、[`../sample-app/`](../sample-app/)）
> 和 Web 路线（[`../../web/`](../../web/)）。
> 原理与参数推导见 [`../../docs/08-Android-View.md`](../../docs/08-Android-View.md)。

## 这份代码解决什么问题

Compose 路线依赖 `io.github.kyant0:backdrop` 或 miuix blur 模块，接入前得先接受 Gradle + Compose 的整套前提。
这份是**纯 Android View 实现**：12 个类、零第三方依赖、不碰 Gradle，`aapt2 + javac + d8` 手工就能打出 APK。
适合两类场景：

- 存量 View 体系的老项目（Fragment + 自定义 View），不想为了一个底栏引 Compose；
- 只想读源码搞清楚"实时 backdrop 到底怎么捕获"的人 —— View 版把这件事摊开写了。

代码由 `io.github.qqglassnav.replica` v5.5.6 的逆向分析 + `liuran001/WeChat-LiquidGlass` 公开原型整理而来，
归属与许可见 [`../../NOTICE.md`](../../NOTICE.md)。

## 目录

| 路径 | 内容 | 状态 |
|---|---|---|
| `liquidglass/` | 纯 View 实现，12 个类，零第三方依赖 | **已编译通过**（javac + android-35） |
| `demo/DemoActivity.java` | 纯代码 Demo（无 XML、无资源） | 已编译，真机跑通 |
| `agsl/*.agsl` | 独立 AGSL 着色器（lens / lens_dispersive / inner_shadow / highlight / sdf_common） | 与 Java 常量同源，脚本自动抽取 |
| `res/values/attrs.xml` | `app:lgb_*` 属性声明（仅供 IDE 补全与 lint，非必需） | 已随 Demo 编译进 APK |
| `liquidglass/GlassConfig.java` | 实例级配置：XML 属性 → SharedPreferences → adb 广播热改 | 已编译 |
| `liquidglass/GlassTuner.java` | 调参广播接收器（仅 debug 构建安装） | Android 17 真机验证 |
| `tools/tune_scan.sh`、`tools/scan_grid.py` | 单参数扫描：改值 → 按住 → 截图 → 拼对比长图 | 已跑通 3 组 |
| `build_demo.sh` | 无 Gradle 构建：aapt2 → javac → d8 → zip → zipalign → apksigner | 可复跑 |
| `screenshots/` | 真机证据图（静止/按住/拖拽/落定、API 对比、内容跟踪） | Android 12 模拟器 + Android 17 真机 |

## 构建与运行

只需要 JDK + Android SDK（build-tools + 一个 `android-35` 或更高平台），**不需要 Gradle**：

```bash
./build_demo.sh
adb install -r build/liquid-glass-demo.apk
```

脚本会自动定位 SDK：优先 `ANDROID_HOME` / `ANDROID_SDK_ROOT`，其次 `D:/Program/Android/SDK`、
`%LOCALAPPDATA%\Android\Sdk`、`~/Android/Sdk`；build-tools 取已装最高版本，平台优先 `android-35`。
首次运行会自动生成 `debug.keystore`（`CN=Demo`，密码 `android`，已被 `.gitignore` 排除）。

## 接入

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

属性按 local name 读取，**不需要把 `R.styleable` 接进你的包**，整包源码直接拷就能用；
`res/values/attrs.xml` 只是为了 IDE 补全和 lint。

**C. 做成库模块**：把 `liquidglass/` 放进 `src/main/java/com/example/liquidglass/`、
`res/values/attrs.xml` 放进 `src/main/res/`，`minSdk 31`，即可 `implementation project(...)`。

> 包名 `com.example.liquidglass` 是示例值，接入自己的项目请替换；保留它是因为已发布的验证包
> 就是这个包名，改了就对不上溯源证据。

要求：`minSdk 31`（RenderEffect）；`33` 才有折射边缘带与色散。12 以下自动退化为
`CpuFrost`（需要你在 `LiquidGlassSurface` 外接线，见文档 §降级）。

## 实时调参

改一个参数只要一条命令，不用重编 APK：

```bash
# 装一次（Demo 的 onCreate 里已调 GlassTuner.install(this)；release 包请去掉）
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
