#!/usr/bin/env bash
# verify-integration.sh — 分层验收: 判断"底栏是否真的接上了液态玻璃"
#
# 为什么需要它: Agent 看不到屏幕, 只能靠静态证据自证。这个脚本把"看起来像了"
# 变成可判定的检查项, 分三层:
#   L1 静态(必过)  代码引用 / minSdk / 参数是否在合理区间
#   L2 构建(应过)  产物存在 / attrs 是否真的合并进包
#   L3 视觉(人工)  截图对比 —— Agent 通常做不了, 必须显式降级交给人, 不许假装通过
#
# 用法:
#   ./verify-integration.sh <项目根>              # L1 + 已有的产物检查
#   ./verify-integration.sh <项目根> --build      # 额外跑一次编译(慢, 默认离线)
#   ./verify-integration.sh <项目根> --build --online   # 允许联网拉依赖(首次构建/缓存不全时)
#   ./verify-integration.sh <项目根> --apk <path> # 指定 APK 做 L2 资源检查
#
# 网络: 本脚本自身不联网。只有 --build 会调 gradlew, 且默认 --offline;
# 离线失败且判定为"依赖未缓存"时报 WARN 而非 FAIL —— 那不是使用者的代码问题。
#
# 退出码: 0 无 FAIL / 1 存在 FAIL

set -uo pipefail

ROOT="${1:-}"
shift || true
DO_BUILD=0
DO_ONLINE=0
APK_PATH=""

while [ $# -gt 0 ]; do
  case "$1" in
    --build) DO_BUILD=1; shift ;;
    --online) DO_ONLINE=1; shift ;;
    --apk) APK_PATH="${2:-}"; shift 2 ;;
    *) echo "未知选项: $1" >&2; exit 2 ;;
  esac
done

if [ -z "$ROOT" ] || [ ! -d "$ROOT" ]; then
  echo "用法: $0 <项目根目录> [--build [--online]] [--apk <路径>]" >&2
  exit 2
fi

ROOT_ABS="$(cd "$ROOT" && pwd)"

PASS=0; WARN=0; FAIL=0
ok()   { echo "  [PASS] $1"; PASS=$((PASS+1)); }
warn() { echo "  [WARN] $1"; WARN=$((WARN+1)); }
bad()  { echo "  [FAIL] $1"; FAIL=$((FAIL+1)); }
info() { echo "  [INFO] $1"; }

echo "验收目标: $ROOT_ABS"
echo ""

# ============ L1 静态 ============
echo "L1 静态检查"

# 1.1 是否引用了库入口
REF_HITS="$(grep -rlE 'LiquidGlassBarLayout|lgb_' \
  --include='*.java' --include='*.kt' --include='*.xml' \
  --exclude-dir=build --exclude-dir=.git --exclude-dir=.gradle \
  "$ROOT_ABS" 2>/dev/null | head -5)"
if [ -n "$REF_HITS" ]; then
  ok "引用了库入口($(echo "$REF_HITS" | wc -l | tr -d ' ') 个文件)"
else
  bad "没有找到 LiquidGlassBarLayout 或 lgb_ 属性 —— 底栏尚未接入"
fi

# 1.2 minSdk 约束
MIN_SDK=""
GRADLE_FILES="$(find "$ROOT_ABS" \( -name 'build.gradle' -o -name 'build.gradle.kts' \) \
  -not -path '*/build/*' -not -path '*/.gradle/*' 2>/dev/null)"
while IFS= read -r f; do
  [ -z "$f" ] && continue
  v="$(grep -hoE 'minSdk(Version)?[[:space:]]*[=:][[:space:]]*[0-9]+' "$f" 2>/dev/null | grep -oE '[0-9]+$' | head -1)"
  [ -n "$v" ] && MIN_SDK="$v"
done <<< "$GRADLE_FILES"

if [ -z "$MIN_SDK" ]; then
  warn "未读到 minSdk, 无法判断降级路径"
elif [ "$MIN_SDK" -lt 31 ]; then
  warn "minSdk=$MIN_SDK < 31: 只能走 CpuFrost 兜底, 确认这是预期"
else
  ok "minSdk=$MIN_SDK (>= 31, RenderEffect 可用)"
fi

# 1.3 参数合理性: 折射带不能吃掉中心区
PARAM_CHECKED=0
LAYOUT_FILES="$(grep -rlE 'lgb_barHeight' \
  --include='*.xml' --exclude-dir=build --exclude-dir=.git "$ROOT_ABS" 2>/dev/null | head -5)"
while IFS= read -r f; do
  [ -z "$f" ] && continue
  h="$(grep -oE 'lgb_barHeight="[0-9.]+"' "$f" 2>/dev/null | head -1 | grep -oE '[0-9.]+')"
  r="$(grep -oE 'lgb_refraction="[0-9.]+"' "$f" 2>/dev/null | head -1 | grep -oE '[0-9.]+')"
  [ -z "$h" ] && continue
  PARAM_CHECKED=1
  if [ -z "$r" ]; then
    info "$(basename "$f"): 未显式写 lgb_refraction, 走默认值(docs/08 建议显式声明)"
    continue
  fi
  # 中心平坦区 = H - 2×折射带, 应 >= 20dp(与 derive-params.py 的阈值一致)
  RESULT="$(awk -v h="$h" -v r="$r" 'BEGIN{flat=h-2*r; if(flat<20) print "narrow " flat; else print "ok " flat}')"
  case "$RESULT" in
    narrow*) bad "$(basename "$f"): 中心平坦区仅 ${RESULT#narrow }dp (H=${h}, refraction=${r}), 文字会落在弯曲带里" ;;
    ok*)     ok "$(basename "$f"): 参数合理 (H=${h}, refraction=${r}, 平坦区 ${RESULT#ok }dp)" ;;
  esac
done <<< "$LAYOUT_FILES"

[ "$PARAM_CHECKED" -eq 0 ] && info "布局里没有显式 lgb_* 属性(可能全走默认值或纯代码构造)"

# 1.4 可选: 编译
if [ "$DO_BUILD" -eq 1 ]; then
  if [ -x "$ROOT_ABS/gradlew" ] || [ -f "$ROOT_ABS/gradlew" ]; then
    info "编译中(可能耗时数分钟, 默认离线)..."
    BUILD_LOG="${TMPDIR:-/tmp}/lgb-verify-build.$$.log"
    : > "$BUILD_LOG" 2>/dev/null || BUILD_LOG="/tmp/lgb-verify-build.$$.log"

    if (cd "$ROOT_ABS" && bash ./gradlew :app:compileDebugJavaWithJavac --offline --console=plain -q) > "$BUILD_LOG" 2>&1 \
       || (cd "$ROOT_ABS" && bash ./gradlew compileDebugJavaWithJavac --offline --console=plain -q) >> "$BUILD_LOG" 2>&1; then
      ok "编译通过(离线)"
    else
      # 关键区分: "依赖没缓存" 与 "代码编不过" 是两件事。
      # 前者是环境问题, 报 FAIL 会把 Agent 引向改代码的错误方向。
      if grep -qiE "No cached version|offline mode|Could not resolve|Could not download|not available offline|Failed to resolve" "$BUILD_LOG"; then
        if [ "$DO_ONLINE" -eq 1 ]; then
          info "离线失败(依赖未缓存), 按 --online 联网重试..."
          if (cd "$ROOT_ABS" && bash ./gradlew :app:compileDebugJavaWithJavac --console=plain -q) >> "$BUILD_LOG" 2>&1 \
             || (cd "$ROOT_ABS" && bash ./gradlew compileDebugJavaWithJavac --console=plain -q) >> "$BUILD_LOG" 2>&1; then
            ok "编译通过(联网拉取依赖后)"
          else
            bad "编译失败(联网重试仍失败) —— 日志: $BUILD_LOG"
          fi
        else
          warn "依赖未缓存, 离线无法验证编译(不是代码问题)。加 --online 允许联网重试"
        fi
      else
        bad "编译失败 —— 先修编译, 其余检查无意义(日志: $BUILD_LOG)"
      fi
    fi
  else
    warn "未找到 gradlew, 跳过编译"
  fi
fi

# ============ L2 构建产物 ============
echo ""
echo "L2 构建产物"

if [ -z "$APK_PATH" ]; then
  APK_PATH="$(find "$ROOT_ABS" -name '*.apk' -path '*/outputs/*' 2>/dev/null | head -1)"
fi

if [ -z "$APK_PATH" ] || [ ! -f "$APK_PATH" ]; then
  warn "未找到 APK 产物, 跳过资源合并检查(可加 --apk <路径>)"
else
  ok "APK 产物: $(basename "$APK_PATH") ($(wc -c < "$APK_PATH" | tr -d ' ') 字节)"

  # 找 aapt2
  AAPT2=""
  if [ -n "${ANDROID_HOME:-}" ]; then
    AAPT2="$(ls -d "$ANDROID_HOME"/build-tools/*/aapt2* 2>/dev/null | sort -V | tail -1)"
  fi
  if [ -z "$AAPT2" ] || [ ! -x "$AAPT2" ]; then
    warn "找不到 aapt2(设 ANDROID_HOME 或手动检查), 跳过 attrs 合并校验"
  else
    ATTR_COUNT="$("$AAPT2" dump resources "$APK_PATH" 2>/dev/null | grep -cE 'attr/lgb_')"
    if [ "${ATTR_COUNT:-0}" -gt 0 ]; then
      ok "attrs 已合并进 APK ($ATTR_COUNT 个 lgb_* 属性)"
    else
      bad "APK 里没有 lgb_* 属性 —— 库资源没合并, XML 属性会失效"
    fi
  fi
fi

# ============ L3 视觉 ============
echo ""
echo "L3 视觉验收(人工)"
info "静态检查无法判断"玻璃看起来对不对", 必须真机截图对比:"
info "  1. 装 APK, 截静止态 —— 看背景在玻璃下是否连续、文字是否清晰"
info "  2. 按住 tab 截图 —— 看液滴放大与回弹"
info "  3. 拖拽截图 —— 看形变方向是否跟手"
info "  4. 滚动内容 —— 看折射是否随内容移动(这是"真折射"与"磨砂贴图"的分界)"
info "参考实现截图: android/view-portable/screenshots/"

# ============ 汇总 ============
echo ""
echo "----------------------------------------"
echo "结果: PASS=$PASS  WARN=$WARN  FAIL=$FAIL"
if [ "$FAIL" -gt 0 ]; then
  echo "结论: 未通过 —— 存在 $FAIL 项 FAIL, 任务不能算完成"
  exit 1
elif [ "$WARN" -gt 0 ]; then
  echo "结论: 静态通过, 有 $WARN 项需要人工确认"
  exit 0
else
  echo "结论: 全绿"
  exit 0
fi
