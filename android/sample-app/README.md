# sample-app · Liquid Glass 底栏可运行工程（Android · Jetpack Compose）

本仓库的**可一键运行示例**:在 Android 上复刻 Apple iOS 26「液态玻璃（Liquid Glass）」底栏
与可拖动玻璃透镜。基于开源库 [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)
（Maven Central 坐标 `io.github.kyant0:backdrop:2.0.1`，Apache 2.0）。
`app/src/main/java/com/example/liquidglassdemo/MainActivity.kt` 内的 `GlassBottomBar`
即 [../compose-backdrop/GlassBottomBar.kt](../compose-backdrop/GlassBottomBar.kt) 配方的原始出处。

## Demo 内容

| 组件 | 对应 iOS 26 风格 | 实现要点 |
|---|---|---|
| `DraggableGlassLens` 可拖动圆形透镜 | Clear 玻璃 | 低模糊 + 强边缘折射（`lens`）+ 色散（`chromaticAberration`）+ 深度效果（`depthEffect`） |
| `GlassBottomBar` 底部导航 | Regular 玻璃 | `vibrancy()` 提饱和 → `blur()` 磨砂 → `lens()` 边缘折射 → `onDrawSurface` 半透明白面保证可读性 |

壁纸为纯 Canvas 绘制的渐变色块，无需图片资源；玻璃组件实时对背后内容做折射采样，滚动/拖动时效果连续。

## 构建与运行

1. 用 **Android Studio**(需支持 AGP 9.1)打开本目录,等待 Gradle Sync(自动下载 Gradle 9.3.1 与依赖)。
   wrapper 三件套(`gradlew`、`gradlew.bat`、`gradle-wrapper.jar`)已随仓库提供,不需要额外修复。
2. 连接 **Android 8.0(API 26)及以上** 的设备即可运行;想要完整折射请用 **API 33+**。
3. 降级分三档,选中态与手势完全一致:
   - **33+**:`vibrancy + blur + lens` 真折射;
   - **31/32**:只有 RenderEffect 模糊,黑色 tint 0.24 压暗保证白字可读;
   - **26–30**:静态面板 `#373737` @0.92 + 画布选中胶囊。

- 工具链:JDK 17、AGP **9.1.0**、compileSdk **37**、Kotlin 由 AGP 内置(2.4.x)、Gradle **9.3.1**
- 注意:`backdrop:2.0.1` 依赖 Compose 1.12,因此不能再停留在 AGP 8.x/compileSdk 35;仓库放在中文路径下时靠 `android.overridePathCheck=true` 放行。

## 技术原理（五层合成）

iOS 26 的 Liquid Glass 本质是一块"实时采样背后内容的玻璃板"，Android 上按同样的分层模型复刻：

```
┌ 5. 表面处理：白面/着色 tint、内描边高光、按压高光（onDrawSurface / BlendMode.Hue）
├ 4. 边缘透镜折射：按圆角矩形 SDF(有向距离场) 构建高度场，
│    用 AGSL RuntimeShader 沿法线位移采样背景像素 → 边缘出现"液态"折射
│    （可选 RGB 三通道分别位移 → 色散 chromatic aberration）
├ 3. 磨砂模糊：RenderEffect.createBlurEffect（API 31+），配合饱和度提升 vibrancy
├ 2. 背景采样：库用 graphicsLayer/RenderNode 把背后内容离屏复制一份（LayerBackdrop）
└ 1. 内容与壁纸
```

对应 API 层级：

- **API 33+（Android 13）**：AGSL `RuntimeShader` —— 真正的折射/色散/深度模糊（本 demo 的 lens 效果）
- **API 31–32（Android 12）**：`RenderEffect` 模糊 —— 磨砂玻璃（模糊半径 = 面板高 × 0.118）
- **API 26–30**：静态深色面板 + 画布选中胶囊，交互路径与上面两档相同

## 相关资源（调研结论）

- Kyant0/AndroidLiquidGlass —— 本工程所用，Compose Multiplatform，文档 https://kyant.gitbook.io/backdrop
- QmDeve/AndroidLiquidGlassView —— View 体系实现（真实折射 + 色散）
- saratlse/LiquidGlassAndroid —— Compose 实验性复刻（折射/色散/弹性按压）
- chrisbanes/haze —— Compose 背景模糊库，正在跟进 Liquid Glass 式双输入渲染（issue #1009）
- Flutter：`liquid_glass_renderer`、`liquid_glass_widgets`
- React Native：`expo-glass-effect` / `callstack/liquid-glass`（均为 iOS 专属，Android 需自绘或用 expo-blur 近似）
- 官方资料：Android AGSL 文档、Window blurs 文档、Apple《Adopting Liquid Glass》

完整调研见 [../../docs/](../../docs/) 与 [../../reference/](../../reference/)。
