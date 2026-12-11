# 08 · Android View:零依赖实现与实时调参

本仓库另外两条 Android 路线都站在 Compose 上([02](02-Android-Compose.md) 的 backdrop 库 / NPatch 生产级)。
本篇是第三条:**纯 Android View、零第三方依赖、不需要 Gradle**。代码在
[`android/view-portable/`](../android/view-portable/),12 个类约 2900 行,已用
`aapt2 → javac → d8 → apksigner` 打出 APK,在 Android 12 模拟器与 Android 17 真机跑通。

适用场景很明确:**存量 View 体系不想引 Compose**,或者**想读源码搞清"实时 backdrop 到底怎么捕获"**。
如果你是从零起新项目,Compose 路线的接入成本更低,直接用 [02](02-Android-Compose.md) 就行。

## 一、View 版凭什么能实时采样背景

Compose 版靠 `rememberLayerBackdrop` 把内容登记成采样层;View 版没有这个 API,走的是更底层的路:

| 环节 | 做法 | 关键点 |
|---|---|---|
| 取内容 display list | 反射 `ViewGroup.drawChild(Canvas, View, long)`(protected,**非 hidden**,不算私有 API) | 在父容器的绘制流程里插一脚,拿到子 View 的绘制指令而不是像素 |
| 重放到离屏 | `RenderNode` + `Canvas.drawRenderNode` | 本帧内完成,不落 bitmap,不卡帧 |
| 挂效果链 | `RenderEffect.createBlurEffect` / `createColorFilterEffect` / `createRuntimeShaderEffect` | RenderEffect 是 API 31 起的能力,这是 `minSdk 31` 的由来 |
| 兜底 | 反射失败时退回 `view.draw(canvas)` 重绘 | 功能不丢,开销变大(多一次完整重绘) |

> 为什么 Compose 没有等价物:Compose 不对外暴露"把任意 composable 的 display list 交给我"的入口,
> backdrop 库是用 `GraphicsLayer` 做了同一件事。View 版能直接摸 `drawChild`,反而更简单。

## 二、五层管线在 View 版对应谁

[01](01-通用架构.md) 的五层模型在 View 版一一落位,没有缺层:

| 层 | Compose 版 | View 版实现 | 备注 |
|---|---|---|---|
| 1 背景采样 | `rememberLayerBackdrop` | `BackdropCapture` + `LiquidGlassSurface` | 捕获范围 = `setBackdrop()` 传入的容器 |
| 2 提饱和 | `vibrancy()` | `RenderEffect` + `ColorMatrix` saturation 1.5 | 数值与 KernelSU `colorControls` 对齐 |
| 3 磨砂 | `blur(4.dp)` | `RenderEffect.createBlurEffect(4dp)` | 与 pill 同一材质,液滴复用 |
| 4 边缘折射 | AGSL `lens()` | `GlassShaders`(AGSL `RuntimeShader`) + `ViewGeometry`(圆角矩形 SDF) | `33+` 才有;色散在 `lens_dispersive` |
| 5 表面处理 | `onDrawSurface` + `innerShadow` | `rim` 描边 + `wash` 底色 + `inner_shadow` | 浅/深色两套常量,见 `GlassParams` |

几何全部由 `ViewGeometry` 算 SDF,`LiquidGlassDroplet` 是选中指示器(液滴),`Spring` 是五路独立弹簧,
`LiquidGlassController` 管选中/拖拽/按压状态机,`LiquidGlassBarLayout` 是"一行接入"的容器外壳。

## 三、参数与默认值(`app:lgb_*`)

数值单位是 **dp**(组件内部乘 density),也可以写 `"12dp"`,解析器会剥后缀。
完整清单见 [`res/values/attrs.xml`](../android/view-portable/res/values/attrs.xml),常用项:

| 属性 | 默认 | 含义 | 调参提示 |
|---|---|---|---|
| `lgb_barHeight` | 56 | 底栏高度 | 与 `pressedScale` 联动:56→78 即 1.393 |
| `lgb_bottomOffset` | 12 | 离屏幕底部的抬升 | 悬浮胶囊感,配 `navigationBarsPadding` 使用 |
| `lgb_refraction` | 24 | 玻璃边缘折射带高度 | **带文字的底栏建议 12~16**,24 会让中心平坦区只剩 16dp |
| `lgb_blur` | 4 | 背景模糊半径 | 与 Compose 版 `blur(4.dp)` 同值 |
| `lgb_saturation` | 1.5 | 提饱和 | KernelSU `colorControls(saturation=1.5)` |
| `lgb_dropRefraction` | 10 | 液滴折射带 | 按压时按 `progress` 插值 |
| `lgb_aberration` | 0.5 | 边缘色散强度 | 只在 `33+` 生效 |
| `lgb_refractionFrac` | 0.18 | 折射带占液滴高度上限 | 防止啃到图标顶部,别调大 |
| `lgb_tabZoom` | 0.1 | 标签副本放大倍率 | 液滴下那份"放大标签"的 `lerp(1, 1.1, progress)` |
| `lgb_innerShadow` | 8 | 内阴影半径 | 按压时 `0→8dp`,是"下陷感"的来源 |
| `lgb_pressedScale` | 1.393 | 按住时液滴放大 | 78/56,换底栏高度记得同步 |
| `lgb_focusScale` | 1.2 | 焦点标签放大 | 与 `tabZoom` 不同:一个作用于副本,一个作用于真实标签 |
| `lgb_stretchLimit` | 0.2 | 拖拽拉丝上限 | 归一化速度按 ±0.2 截断 |
| `lgb_pillGrowth` | 8 | 按住时整条 pill 增高 | dp |
| `lgb_autoNight` | true | 跟随系统深浅色 | 也可用 `lgb_night` 强制 |

五路弹簧(`value` / `velocity` / `press` / `scaleX` / `scaleY`)各有 `damping` + `stiffness` 两个属性。
**位置弹簧以"标签"为单位而不是像素**,所以不同屏幕密度手感一致——这是这套实现最值得抄的一个细节。

> 属性按 **local name** 读取,所以不需要把 `R.styleable` 接进你的包:整包源码拷走即可用,
> `attrs.xml` 只是给 IDE 补全和 lint 用的。

## 四、降级路径

| 档位 | 条件 | 表现 |
|---|---|---|
| 完整 | API 33+ | 折射边缘带 + 色散 + 交互高光 + 内阴影 |
| 磨砂 | API 31/32 | 有 RenderEffect 模糊与提饱和,**无折射带**(AGSL `RuntimeShader` 需 33) |
| 静态 | API 26–30 | 无系统模糊,`CpuFrost` 用 CPU 做降采样模糊(开销大,建议只在必要时接) |
| 无玻璃 | 更低 | 退化成普通底栏,选中与手势逻辑不变 |

三档**共用同一套布局、选中状态和手势路径**,降级只换表面,不换交互——这与 [05](05-降级与兼容.md)
里 Compose 版的三板斧是同一个原则。

## 五、实时调参:把"手感"变成可搜索的参数

这套实现最有用的部分不是代码,是**调参基础设施**:改一个参数不用重编 APK。

```bash
adb shell am broadcast -a com.example.liquidglass.TUNE --es key aberration --ef value 1.0
adb shell am broadcast -a com.example.liquidglass.TUNE --es dump 1     # 回读全部当前值
adb shell am broadcast -a com.example.liquidglass.TUNE --es save 1     # 写进 SharedPreferences
adb shell am broadcast -a com.example.liquidglass.TUNE --es reset 1    # 回默认
```

`GlassTuner` 只在 debug 构建安装(`DemoActivity.onCreate` 里 `GlassTuner.install(this)`),release 包记得去掉。
配置优先级:**XML 属性 → SharedPreferences → 广播热改**,后者覆盖前者,`reset` 清回默认。

配合 [`tools/tune_scan.sh`](../android/view-portable/tools/tune_scan.sh) 做单参数扫描:
自动"改值 → 原地长按 → 截图 → 拼对比长图",一次跑一组值,横向对比折射强度/色散/按压倍数。

**反推参考实现的参数**:拿一张目标效果的高清截图,用扫描长图逐格对齐四件事——
① 折射带占液滴高度的比例(`refractionDp` / `refractionFraction`);
② 边缘彩虹分离强度(`aberration`);
③ 按住时液滴相对底栏的放大倍数(`pressedScale`);
④ 拖拽拉丝上限(`stretchLimit`)。
四格对上,其余参数基本就落在同一组解里。这比"凭感觉调"快得多。

## 六、已知边界

- **反射依赖 `drawChild`**:它是 `protected`,不是 hidden API,但厂商 ROM 若改写了绘制流程可能失效;
  失效时自动退回 `view.draw(canvas)`,功能不丢、开销上升。
- **液滴的"1.1× 标签副本"要求标签行是普通 `ViewGroup`**(每个子 View = 一个标签)。
  宿主用 Compose 或自绘底栏时,要把"标签副本"换成你自己的绘制源。
- **折射带宽度按内容高度夹取**(上限 10dp,占比上限 `h × 0.18`)。底栏特别扁时边缘带会变窄,
  这是刻意的:不夹取就会啃掉图标顶部。
- **参数取自公开原型 v0.2.3**;样本 v5.5.6 的载荷未解密,可能已有微调。
- **包名 `com.example.liquidglass` 是示例值**,接入请替换;保留是为了对上已发布验证包的溯源证据。

## 七、选型建议

| 你的情况 | 走哪条 |
|---|---|
| 新项目,愿意上 Compose | [02 路线 A](02-Android-Compose.md):`io.github.kyant0:backdrop`,30 行搞定 |
| 存量 View 体系,不想引 Compose | **本篇**:整包拷 `liquidglass/`,零依赖 |
| 要生产级完整效果(拖拽跟手/交互高光/色散) | [02 路线 B](../android/compose-miuix/)(NPatch 同款,GPL-3.0 注意传染) |
| 想先看效果再决定 | [Web 演示](../web/bottombar-liquid-glass.html),双击浏览器打开 |

> 归属提醒:`liquidglass/` 的 AGSL 着色器与 `compose-miuix/liquid/Lens.kt` **同源**(均出自
> Kyant0/AndroidLiquidGlass,Apache-2.0),整体装配方式取自 `liuran001/WeChat-LiquidGlass`(MIT)。
> 再分发请保留 [`NOTICE.md`](../NOTICE.md) 中的归属声明。
