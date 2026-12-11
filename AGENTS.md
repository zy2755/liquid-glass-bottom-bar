# AGENTS.md — 把 App 的底栏改成液态玻璃

> 这份文件是给 **AI Agent** 的操作手册；人看 [README.md](README.md)。
> 目标：让一个从没见过本仓库的 Agent，能在陌生项目里独立完成「底栏 → 液态玻璃」的改造。

---

## 0. 任务边界

**做**：替换底部导航栏的视觉与交互 —— 玻璃材质、边缘折射、液滴指示器、按压回弹、降级策略。

**不做**：改业务逻辑、重做页面结构、动导航路由。

**唯一硬性原则**：

> 原底栏文件在「影子页面」跑通之前，**一行都不许改**。

理由：你不知道那个 `BottomNavigationView` 被多少页面共用、有没有自定义行为。先在新页面里跑通，出问题的回滚成本才是零。

---

## 1. 第一步永远是探测，不要靠猜

```bash
bash tools/probe-target.sh <项目根>
```

输出是 JSON（加 `--text` 给人看）。读这几个字段：

| 字段 | 用途 |
|---|---|
| `recommend.route` | 决定走哪条技术路线 |
| `recommend.doc` | 该读哪篇文档 |
| `sdkNote` | 降级路径约束 |
| `bottomBarCandidates` | 底栏最可能在哪些文件里 |

按 `route` 分流：

| route | 读这篇 | 一句话 |
|---|---|---|
| `view-portable` | [docs/08-Android-View.md](docs/08-Android-View.md) | 零依赖 Java View，不引 Compose |
| `compose` | [docs/02-Android-Compose.md](docs/02-Android-Compose.md) | backdrop 库，30 行接入 |
| `web` | [docs/03-Web.md](docs/03-Web.md) | SVG 位移贴图 |
| `unknown` | [docs/01-通用架构.md](docs/01-通用架构.md) | 结构没认出来，先人工确认 |

`sdkNote` 必须遵守：

- `minSdk < 31` → 只能 `CpuFrost` 兜底，**不要试图用 RenderEffect**
- `minSdk 31–32` → 有磨砂，没有 AGSL 折射带与色散
- `minSdk >= 33` → 全效果

---

## 2. 五步流程

### 第 1 步 · 探测

跑上面的脚本。若 `bottomBarCandidates` 为空，用这些关键词自己找：

```
BottomNavigationView | NavigationBar( | BottomAppBar | bottom_navigation | TabLayout
```

### 第 2 步 · 选路

按 `recommend.route` 走。**不要因为"Compose 更现代"就跨路线**——存量 View 项目引 Compose 会带来一整套工具链负担。

### 第 3 步 · 影子接入（关键）

新建一个独立 Activity 或 Fragment，**只放玻璃底栏**：

```java
// 最小可运行形态
LiquidGlassBarLayout bar = new LiquidGlassBarLayout(this);
bar.setBarGeometry(64f, 24f);   // 高度 dp / 距底 dp
setContentView(bar);
```

或者 XML：

```xml
<com.example.liquidglass.LiquidGlassBarLayout
    android:id="@+id/glass_bar"
    android:layout_width="match_parent"
    android:layout_height="wrap_content" />
```

**必须给底栏垫真实内容**（列表、图片、色块都行），否则看不出折射——玻璃下面什么都没有时，它看起来就是一块普通半透明色块。

跑通的判定：能启动 + 底栏可见 + 点击有反馈。到这一步再动原底栏。

### 第 4 步 · 参数标定（不要照抄）

**禁止直接把 `lgb_refraction` 设成 24** —— 那是 64dp 高底栏的解。目标底栏若是 56dp，24dp 折射会让中心平坦区只剩 8dp，文字整个泡在扭曲里。

```bash
python tools/derive-params.py --height <实测高度dp> --xml
```

常见高度：

| 控件 | 默认高度 |
|---|---|
| Material `BottomNavigationView` | 56dp |
| Material3 `NavigationBar` | 80dp |
| 本仓库参考实现 | 64dp |

量不准就读布局文件里的 `layout_height`；`wrap_content` 的话去查该控件源码的默认值。

脚本会顺带检查「中心平坦区」：`H − 2×折射带` 小于 20dp 时报警。**报警必须处理**，要么降折射，要么加高底栏。

### 第 5 步 · 验收

```bash
bash tools/verify-integration.sh <项目根> --apk <产物路径>
bash tools/verify-integration.sh <项目根> --build            # 额外验证编译(默认离线, 快)
bash tools/verify-integration.sh <项目根> --build --online    # 首次构建/依赖未缓存时加
```

三层，含义不同：

| 层 | 内容 | 能不能跳过 |
|---|---|---|
| L1 静态 | 代码引用 / minSdk / 参数区间 | **不能**，FAIL 即任务未完成 |
| L2 构建 | APK 产物 / attrs 是否合并 | 应通过，缺产物可跳过但要说明 |
| L3 视觉 | 真机截图对比 | Agent 通常做不了 → **显式交给人**，不许假装通过 |

**完成定义：`verify-integration.sh` 无 FAIL。** "看起来像了"不算完成。

关于 `--build` 的 WARN：如果输出「依赖未缓存，离线无法验证编译」，那是**环境问题不是代码问题**——
加 `--online` 重试（需代理可用），**不要**据此去改代码，也**不要**把这条 WARN 改写成 PASS。

---

## 3. 硬约束（违反必出问题）

| 约束 | 原因 |
|---|---|
| `minSdk < 31` 不要用 RenderEffect | 类不存在，运行期崩 |
| 项目本来没有 AndroidX 就别引入 | 本库零依赖，引了反而增加体积与冲突面 |
| 不要用 24dp 折射配 56dp 底栏 | 中心平坦区被吃光 |
| 内容必须垫到玻璃**下面** | 贴在底栏上方的话，采样到的永远是空白，折射失效（[docs/01 §2.2](docs/01-通用架构.md)） |
| backdrop 必须先填底色 | 否则折射出来是黑的（[docs/01 §2.3](docs/01-通用架构.md)） |
| 不要自己给 `GlassTuner.install()` 加 debug 判断 | 库内已用 `FLAG_DEBUGGABLE` 守卫，重复判断是多余的 |

---

## 4. 常见翻车点

| 现象 | 原因 | 处理 |
|---|---|---|
| 玻璃是死的，滚动内容不变 | 采样源没接对 | 检查 `setBackdrop()` 传入的是滚动容器 |
| 折射区域一片黑 | backdrop 没填底色 | 给采样视图加不透明背景 |
| 文字发虚、看不清 | 折射带太厚 / 缺可读性兜底 | 降 `lgb_refraction`，或加 tint |
| 底栏挡住列表最后一项 | 没有 bottom inset | 给内容加 `paddingBottom = 底栏高度 + navInset` |
| 低版本闪退 | 用了 31+ 的 API 没判断 | 走 `CpuFrost` 分支 |
| 装到手机上没变化 | 改的是影子页面，没替换原底栏 | 这是预期，下一步才替换 |

---

## 5. 调参：不要重编

装 `GlassTuner` 后可以 adb 实时改，改一个值一条命令：

```bash
adb shell am broadcast -a com.example.liquidglass.TUNE --es key aberration --ef value 1.0
adb shell am broadcast -a com.example.liquidglass.TUNE --es dump 1     # 回读全部
adb shell am broadcast -a com.example.liquidglass.TUNE --es save 1     # 持久化
adb shell am broadcast -a com.example.liquidglass.TUNE --es reset 1    # 回默认
```

批量扫描见 [android/view-portable/tools/tune_scan.sh](android/view-portable/tools/tune_scan.sh)。

---

## 6. 文档索引

| 文档 | 什么时候读 |
|---|---|
| [docs/01-通用架构.md](docs/01-通用架构.md) | 五层管线、底栏特有的 7 个坑 |
| [docs/02-Android-Compose.md](docs/02-Android-Compose.md) | Compose 项目 |
| [docs/03-Web.md](docs/03-Web.md) | Web 项目 |
| [docs/04-参数速查表.md](docs/04-参数速查表.md) | 三平台参数对照与观感取舍 |
| [docs/05-降级与兼容.md](docs/05-降级与兼容.md) | 低版本 / 无障碍兜底 |
| [docs/08-Android-View.md](docs/08-Android-View.md) | View 项目（含 `lgb_*` 完整属性表） |
| [android/view-portable/README.md](android/view-portable/README.md) | 三种接入方式与构建路径 |

---

## 7. 卡住了怎么办

1. **编译失败** → 回退影子页面，把完整报错贴出来，不要连续试错
2. **视觉不对** → 先用 `GlassTuner` 调参，不要改代码重编
3. **探测结果 `unknown`** → 停下来问，不要猜项目结构
4. **L3 视觉做不了** → 明确说"静态检查已过，视觉需人工确认"，附上 APK 路径

**不允许**：把 FAIL 解释成 WARN、把没跑过的检查写成"已通过"、用"应该可以"结案。
