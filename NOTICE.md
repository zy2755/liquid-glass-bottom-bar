# NOTICE · 第三方组件与许可

本仓库混合了原创内容与第三方代码,各部分许可如下:

## android/compose-miuix/(GPL-3.0)
来源:[7723mod/NPatch](https://github.com/7723mod/NPatch) v1.0.7
`manager/src/main/java/top/nkbe/npatch/ui/`:
- `FloatingGlassBottomBar.kt` — 文件头注明 "Ported from WeKit ui/content/FloatingBottomBar.kt;
  Adapted from compose-miuix-ui example (IosLiquidGlassNavigationBar)",GPL-3.0-only,
  Copyright (C) 2025-2026 InstallerX Revived contributors / NPatch contributors;
- `liquid/{Lens,InnerShadow,Vibrancy,CombinedBackdrop}.kt` — 同仓库 GPL-3.0;
- `miuix/animation/{DampedDragAnimation,InteractiveHighlight}.kt`、
  `miuix/modifier/DragGestureInspector.kt` — 同仓库 GPL-3.0;
  其中 Lens 的圆角矩形 SDF 折射 shader 与 [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)
  (Apache-2.0)同源。

**使用注意**:若在你的项目中复用本目录代码,衍生作品需遵循 GPL-3.0 开源。
本目录附 [LICENSE](android/compose-miuix/LICENSE)(GPL-3.0 全文);根 LICENSE(MIT)不覆盖本目录。

## android/sample-app/(MIT)
完整 Gradle 工程(可一键运行),基于 [Kyant0/AndroidLiquidGlass backdrop 库](https://github.com/Kyant0/AndroidLiquidGlass)
(库本身 Apache-2.0,Maven `io.github.kyant0:backdrop:2.0.1`)。

## android/compose-backdrop/(MIT)
原创配方,调用 [Kyant0/AndroidLiquidGlass backdrop 库](https://github.com/Kyant0/AndroidLiquidGlass)
(库本身 Apache-2.0,Maven `io.github.kyant0:backdrop:2.0.1`)。

## android/view-portable/(Apache-2.0 + MIT,详见目录内说明)

纯 View 版实现(12 个类,零第三方依赖,无 Gradle)。来源与 compose 路线**同源但不同载体**:

- **AGSL 圆角矩形 SDF 透镜**(`liquidglass/GlassShaders.java`、`agsl/*.agsl`)来自
  [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) 的 Backdrop 库,**Apache-2.0**;
  与本仓库 `android/compose-miuix/liquid/Lens.kt` 内联的是同一份着色器,不是两套实现;
- **整体装配方式**(捕获 + 效果链 + 液滴 + 五路弹簧 + 参数值)取自
  [liuran001/WeChat-LiquidGlass](https://github.com/liuran001/WeChat-LiquidGlass) main 分支(v0.2.3),**MIT**;
  该原型自身致谢 `sjtt2/HeyBox-LiquidGlass`(MIT)、`tiann/KernelSU` 的 `FloatingBottomBar`、
  `libxposed/api`(Apache-2.0);
- **本目录新增**:`LiquidGlassBarLayout.java`(一行接入的容器 API)、`CpuFrost.java`(API<31 兜底)、
  `DemoActivity.java`、`build_demo.sh`、`tools/` 调参脚本 —— 为本次分析新写。

**使用注意**:再分发时请保留上述归属。逆向目标 `io.github.qqglassnav.replica`(v5.5.6)载荷加密,
本项目**未直接读取其代码**,只做互操作性研究;`docs/08` 有完整方法说明。

## web/bottombar-liquid-glass.html(MIT)
原创文件;折射算法思想来自:
- [shuding/liquid-glass](https://github.com/shuding/liquid-glass)(MIT)
- [xiaofangstudio/liquid-glass-web](https://github.com/xiaofangstudio/liquid-glass-web)(MIT)

## reference/调研报告-LiquidGlass-Android实现方案.md(MIT)
前次调研产物,引用了各开源仓库与官方文档,见 reference/sources.md。

## 参数与分级参考(仅思路,未复制代码)
[allenyelger-hash/LiquidDock](https://github.com/allenyelger-hash/LiquidDock)(Apache-2.0):
`docs/04` 的"底栏版"位移贴图写法、`docs/05` 的 31–32 模糊半径 `0.118 × H`、26–30 静态面板色值、
分数密度 `ceil` padding,以及"底座/标签两层采样"的架构描述,参考了该仓库公开的
`docs/ARCHITECTURE.md`、`docs/COMPATIBILITY.md`、`docs/CALIBRATION.md`。本仓库未复制其源码;
若后续移植其代码,需按 Apache-2.0 保留版权声明并注明改动。

## 商标与设计
"Liquid Glass" 为 Apple Inc. 的设计语言名称,本仓库仅为技术复刻研究,与 Apple 无关。
