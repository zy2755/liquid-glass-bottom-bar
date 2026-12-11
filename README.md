# Liquid Glass Bottom Bar — 底栏液态玻璃跨软件可复用方案

[![Release](https://img.shields.io/github/v/release/zy2755/liquid-glass-bottom-bar?label=release)](https://github.com/zy2755/liquid-glass-bottom-bar/releases/latest)
[![JitPack](https://jitpack.io/v/zy2755/liquid-glass-bottom-bar.svg)](https://jitpack.io/#zy2755/liquid-glass-bottom-bar)

![demo](docs/img/demo.gif)

> 上图:Web 演示实时录制 —— 底栏对滚动内容的**真折射**(SVG 位移贴图,非毛玻璃贴图),tab 弹簧切换。
> 从三个真实来源提炼、可直接落地的「底栏液态玻璃」处理方案:
> **① NPatch 管理器**(生产级 Android Compose 实现,APK 逆向 + 源码核对)·
> **② [xiaofangstudio/liquid-glass-web](https://github.com/xiaofangstudio/liquid-glass-web)**(Web 端 SVG 位移贴图折射)·
> **③ [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)** 路线的教学 Demo(配套可运行工程)。

iOS 26 的 Liquid Glass 底栏 = 一块**实时采样背后内容的玻璃胶囊**:
`背景采样 → 提饱和 → 磨砂 → 边缘折射 → 色散 → 表面高光/内阴影 → 交互动效`。
本仓库给出这条管线在 **Android Compose**、**Android 纯 View** 与 **Web** 上的三套完整实现、一份跨平台**参数速查表**、以及**分级降级策略**。

> **给 AI Agent**：直接读 [AGENTS.md](AGENTS.md) —— 五步改造流程、参数换算公式、可执行的探测/验收脚本都在里面，
> 不用先啃完 8 篇文档。

## 目录结构

```
├── README.md                        ← 你在这里:结论总览
├── AGENTS.md                        ← AI Agent 入口:五步改造流程 + 硬约束 + 完成定义
├── tools/
│   ├── probe-target.sh              探测目标工程(技术栈/底栏候选/minSdk),输出 JSON
│   ├── derive-params.py             按底栏高度换算 lgb_* 参数(含中心平坦区警告)
│   └── verify-integration.sh        分层验收:静态 → 构建 → 视觉
├── docs/
│   ├── 01-通用架构.md               ★ 五层分层模型 + 底栏特有处理(必读)
│   ├── 02-Android-Compose.md        NPatch 生产级 & Kyant0 教学级两条路线
│   ├── 03-Web.md                    liquid-glass-web 技术移植到底栏
│   ├── 04-参数速查表.md             ★ 三平台参数对照(核心资产)
│   ├── 05-降级与兼容.md             API 分级 / 浏览器兼容 / 无障碍兜底
│   ├── 06-厂商实践篇.md             ★ 酷安 v16 逆向 + Kuikly(QQ)/ROM 厂商做法
│   ├── 07-谱系考.md                 GitHub 液态玻璃项目谱系实测(Kyant0 是枢纽不是源头)
│   ├── 08-Android-View.md           ★ 纯 View 路线:零依赖捕获原理 + 参数 + 实时调参
│   └── img/                         演示 GIF 与截图
├── android/
│   ├── sample-app/                  ✅ 可一键运行的完整 Gradle 工程(Android Studio 直接 Run)
│   ├── haze-demo/                   ✅ Haze 磨砂 + AGSL 整栏折射的可运行工程(含调参面板/滚动彩卡/按压果冻)
│   ├── view-portable/               ✅ 纯 View 实现:12 类零依赖,Gradle 模块 + 手工脚本双路径
│   │   ├── liquidglass/               library module(可直接 implementation 依赖,minSdk 31)
│   │   ├── demo/                      可运行 Demo(applicationId 与溯源验证包一致)
│   │   ├── agsl/                      独立 AGSL 着色器(lens / 内阴影 / 高光 / SDF)
│   │   ├── tools/                     单参数扫描脚本(改值→长按→截图→拼对比长图)
│   │   └── build_demo.sh              零 Gradle 路径:aapt2→javac→d8→zipalign→apksigner
│   ├── compose-backdrop/
│   │   └── GlassBottomBar.kt        教学级:Kyant0 backdrop 库 30 行配方
│   └── compose-miuix/               生产级:NPatch 底栏完整源码(GPL-3.0,见目录内 README/LICENSE)
│       ├── FloatingGlassBottomBar.kt   ← 三层玻璃结构 + 阻尼拖拽指示器
│       ├── liquid/                     Lens / InnerShadow / Vibrancy / CombinedBackdrop
│       └── miuix/                      animation(DampedDragAnimation/InteractiveHighlight)+ modifier
├── web/
│   ├── bottombar-liquid-glass.html  ✅ 自包含演示:双击浏览器直接打开(Chromium)
│   └── ios26-liquid-glass-tabbar.html ✅ iOS 26 风格整栏液态玻璃演示(折射/滚动收缩/按压果冻/调参)
└── reference/
    ├── npatch-apk-逆向分析.md       APK 逆向证据链与分析方法论
    ├── 调研报告-LiquidGlass-Android实现方案.md   Android 生态全库调研
    └── sources.md                   全部来源链接
```

## 一分钟结论

**1. 所有平台共用同一条五层管线**(详见 [docs/01-通用架构.md](docs/01-通用架构.md)):

| 层 | 作用 | Android(Compose) | Web |
|---|---|---|---|
| 1 背景采样 | 离屏复制玻璃背后的内容 | `rememberLayerBackdrop` + `Modifier.layerBackdrop` | 无需(浏览器自动) |
| 2 提饱和 vibrancy | 内容透过玻璃更"鲜艳" | `colorControls(saturation=1.5)` | `saturate(1.1)` |
| 3 磨砂 blur | 半透明磨砂面 | `blur(4.dp)` | `blur(0.25px) + contrast/brightness` |
| 4 边缘折射 lens | 圆角矩形 SDF 高度场位移采样,色散 | AGSL `RuntimeShader`(见 `liquid/Lens.kt`) | `feImage` 位移贴图 + `feDisplacementMap` |
| 5 表面处理 | 白面 tint、顶部高光、内阴影 | `onDrawSurface` + `innerShadow` | `rgba(255,255,255,.08)` + inset box-shadow |

**2. 底栏 ≠ 普通玻璃按钮**,有 4 条专门规则:

- **悬浮胶囊**:底部留 `12dp + 导航栏 inset`,不贴边,全圆角(pill);
- **内容必须延伸到玻璃之下** —— 不能把 Scaffold 的 bottom padding 加在内容上,否则背景采样被裁剪、玻璃采到空白(NPatch 源码注释原话:"Applying Scaffold's bottom padding here clips the recorded backdrop above the navigation bar");
- **backdrop 先填底色**:`rememberLayerBackdrop { drawRect(surface); drawContent() }`,防止玻璃采样到透明像素;
- **指示器三层结构**(iOS 26 聚焦效果的关键):玻璃面板 → *不可见* 的 tab 内容副本(登记进第二个 backdrop)→ 移动的指示胶囊,其折射源 = `全局背景 + tab 内容` 的 CombinedBackdrop。

**3. 交互与光效的可复用参数**(详见 [docs/04-参数速查表.md](docs/04-参数速查表.md)):

- 面板玻璃:`blur 4dp` + `lens(24dp, 24dp)`;指示器按压时 `lens(10dp·p, 14dp·p)` + 色散 `0.5`(p = 按压进度);
- ⚠️ 观感取舍:`lens(refractionHeight)` 是"边缘弯曲带"厚度 —— 24dp 在 64dp 高的面板上意味着中心平坦区只剩 16dp,背景扭曲感强;**带文字的底栏建议 12~16dp 起步**(Kyant0 demo 的 16dp 更接近 iOS 26 观感);
- 按压联动:tab 缩放 `1→1.2`、内阴影 `0→8dp`、面板微膨胀 `+16dp/width`;
- 拖拽跟手:阻尼动画 + 橡皮筋 `4dp·EaseOut` + 速度挤压 `scaleX/=1-0.75v`、`scaleY*=1-0.25v`;
- 动态光:加速度计旋转镜面高光位置(双光源 BloomStroke)。

**4. 降级三板斧**(详见 [docs/05-降级与兼容.md](docs/05-降级与兼容.md)):
API 33+ 全效果 → 31/32 磨砂(模糊 = `0.118 × 面板高`,黑色 tint 0.24)→ 26–30 静态面板(`#373737` @0.92 + 画布选中胶囊);
Web 端仅 Chromium 支持 `backdrop-filter: url(#svg)`,Firefox/Safari 自动降级毛玻璃。三档共用同一套选中与手势逻辑。

## 快速开始

**① Web(30 秒看到效果)** —— 用 Chromium/Edge 打开 [`web/bottombar-liquid-glass.html`](web/bottombar-liquid-glass.html)
(或直接双击本地文件),滚动页面、点 tab:底栏对背后内容实时折射 + 指示器弹簧切换。
非 Chromium 自动降级毛玻璃;`prefers-reduced-motion` 下动画自动关闭。

**② Android(一键运行)** —— 用 **Android Studio**(需支持 AGP 9.1)打开 [`android/sample-app/`](android/sample-app),
等 Gradle Sync 完成后点 Run。三档自动分流:**33+** 完整折射、**31/32** 磨砂 + 黑色压暗、**26–30** 静态深色面板,
选中与手势三档完全一致。依赖只有一个 Maven 包:`io.github.kyant0:backdrop:2.0.1`
(该版本要求 compileSdk 37 / Gradle 9.1+;仓库放在中文路径下也没问题,已设 `android.overridePathCheck`)。

**③ Android(30 行接入自己的工程)** —— 复制 [`android/compose-backdrop/GlassBottomBar.kt`](android/compose-backdrop/GlassBottomBar.kt):

```kotlin
val backdrop = rememberLayerBackdrop { drawRect(surfaceColor); drawContent() }
Content(Modifier.layerBackdrop(backdrop))          // 页面内容登记进采样
GlassBottomBar(backdrop)                            // 底栏;列表尾部自己发 contentPadding
```

**④ Android(生产级参考)** —— [`android/compose-miuix/`](android/compose-miuix)(NPatch 同款,GPL-3.0):
含拖拽跟手指示器(`DampedDragAnimation`)、交互高光、内阴影下陷、光谱色散等完整源码。
注意:其依赖的 miuix blur 模块未发布 Maven,移植方式见该目录 README;**不要拿它当起点**,先跑 ②。

**⑤ Android(Haze 整栏折射 + 交互)** —— [`android/haze-demo/`](android/haze-demo):Haze 磨砂 + AGSL **整栏**边缘折射、滚动彩卡采样源、滚动让位收缩、按压果冻回弹、实时调参面板;API 33+ 全效果,低版本自动降级磨砂。Web 对应演示见 [`web/ios26-liquid-glass-tabbar.html`](web/ios26-liquid-glass-tabbar.html)。

**⑥ Android(纯 View,零依赖 / 两种构建)** —— [`android/view-portable/`](android/view-portable):12 个类、零第三方依赖
(连 AndroidX 都不用),`liquidglass/` 是可直接依赖的 library module:
`implementation(project(":liquidglass"))`,或 `./gradlew :liquidglass:publishToMavenLocal` 后走 Maven 坐标。
不想装 Gradle 也行 —— `./build_demo.sh` 只要 JDK + Android SDK 就能出 41KB 的签名 APK。
适合存量 View 体系,`app:lgb_*` 属性调参,`GlassTuner` 支持 adb 广播热改参数(改一个值不用重编,
内置 debug 守卫,release 包自动失效)。
捕获原理与参数推导见 [docs/08-Android-View.md](docs/08-Android-View.md)。

## 来源与许可

- `android/compose-miuix/` 来自 [7723mod/NPatch](https://github.com/7723mod/NPatch)(GPL-3.0,目录内附 LICENSE),文件头保留原始许可与移植说明;
- `android/compose-backdrop/` 与 `android/sample-app/` 基于 [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) API(Apache-2.0)编写;
- `android/view-portable/` 的 AGSL 着色器与 `android/compose-miuix/liquid/Lens.kt` **同源**(均出自 Kyant0,Apache-2.0),
  整体装配方式取自 [liuran001/WeChat-LiquidGlass](https://github.com/liuran001/WeChat-LiquidGlass)(MIT),详见 [NOTICE.md](NOTICE.md);
- Web 演示的折射引擎技术来自 [shuding/liquid-glass](https://github.com/shuding/liquid-glass)(MIT)与 [xiaofangstudio/liquid-glass-web](https://github.com/xiaofangstudio/liquid-glass-web)(MIT);
- 降级分级与部分标定数值(31/32 模糊 = `0.118 × H`、26–30 静态面板、分数密度 ceil padding)参考
  [allenyelger-hash/LiquidDock](https://github.com/allenyelger-hash/LiquidDock)(Apache-2.0)的公开文档,未复制源码,详见 [NOTICE.md](NOTICE.md);
- 本仓库原创文档与演示:MIT,**仅适用于未被单独标注许可的文件**(scope 见 [LICENSE](LICENSE) 顶部与 [NOTICE.md](NOTICE.md))。
