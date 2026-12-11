#!/usr/bin/env bash
# probe-target.sh — 探测目标工程的技术栈、底栏位置与 SDK 约束
#
# 为什么需要它: Agent 面对陌生项目时靠 grep 猜容易漏, 需要一份确定性的机器可读结论,
# 才能决定走哪条路线。输出 JSON 供程序消费, --text 给人看。
#
# 用法:
#   ./probe-target.sh <项目根>            # JSON(默认)
#   ./probe-target.sh <项目根> --text     # 人类可读
#
# 退出码: 0 探测完成(结论可能为 unknown) / 2 参数错误
#
# 注: 这里刻意不用 `xargs grep` 也不用 `find -exec`。
#     Windows/Git Bash 下环境变量体积常超过 exec 上限, 两者都会报
#     "environment is too large for exec" 并静默返回空 —— 改用 while read
#     逐个文件调用 grep, 绕开 exec 限制。

set -uo pipefail

ROOT="${1:-}"
MODE="json"
case "${2:-}" in
  --text|-t) MODE="text" ;;
  --json|-j|"") MODE="json" ;;
  *) echo "未知选项: $2" >&2; exit 2 ;;
esac

if [ -z "$ROOT" ] || [ ! -d "$ROOT" ]; then
  echo "用法: $0 <项目根目录> [--json|--text]" >&2
  exit 2
fi

ROOT_ABS="$(cd "$ROOT" && pwd)"

# gradle 构建脚本(排除产物目录)
GRADLE_FILES="$(find "$ROOT_ABS" \( -name 'build.gradle' -o -name 'build.gradle.kts' \) \
  -not -path '*/build/*' -not -path '*/.gradle/*' -not -path '*/.git/*' 2>/dev/null)"

# 在所有 gradle 文件里 grep, 逐个调用以避免 exec 限制
grep_gradle() {
  local f
  while IFS= read -r f; do
    [ -z "$f" ] && continue
    grep "$@" "$f" 2>/dev/null
  done <<< "$GRADLE_FILES"
}

# ---------- 基础指标 ----------
# minSdk 取最小(多模块取最严), compileSdk 取最大
MIN_SDK="$(grep_gradle -hoE 'minSdk(Version)?[[:space:]]*[=:][[:space:]]*[0-9]+' \
  | grep -oE '[0-9]+$' | sort -n | head -1)"
[ -z "$MIN_SDK" ] && MIN_SDK="null"

COMPILE_SDK="$(grep_gradle -hoE 'compileSdk(Version)?[[:space:]]*[=:][[:space:]]*[0-9]+' \
  | grep -oE '[0-9]+$' | sort -n | tail -1)"
[ -z "$COMPILE_SDK" ] && COMPILE_SDK="null"

AGP="$(grep_gradle -hoE 'com\.android\.(application|library)["'\'']?[[:space:]]*\)?[[:space:]]*version[[:space:]]*["'\''][0-9]+\.[0-9.]+' \
  | grep -oE '[0-9]+\.[0-9.]+$' | sort -V | tail -1)"
[ -z "$AGP" ] && AGP="unknown"

# applicationId: 优先 manifest 的 package, 其次 gradle 的 applicationId
APP_ID=""
MANIFEST_FILES="$(find "$ROOT_ABS" -name 'AndroidManifest.xml' -not -path '*/build/*' 2>/dev/null | head -5)"
while IFS= read -r f; do
  [ -z "$f" ] && continue
  [ -n "$APP_ID" ] && break
  APP_ID="$(grep -hoE 'package="[a-zA-Z0-9_.]+"' "$f" 2>/dev/null | head -1 | sed -E 's/package="(.*)"/\1/')"
done <<< "$MANIFEST_FILES"
if [ -z "$APP_ID" ]; then
  APP_ID="$(grep_gradle -hoE 'applicationId[[:space:]]*=[[:space:]]*"[^"]+"' \
    | head -1 | sed -E 's/.*"(.*)"/\1/')"
fi
[ -z "$APP_ID" ] && APP_ID="unknown"

# ---------- 技术栈判定 ----------
HAS_COMPOSE="false"
if [ -n "$(grep_gradle -lE 'compose[[:space:]]*=[[:space:]]*true|androidx\.compose|composeOptions' | head -1)" ]; then
  HAS_COMPOSE="true"
fi

HAS_ANDROIDX="false"
if [ -n "$(grep_gradle -lE '"androidx\.|androidx\.(appcompat|core|fragment)' | head -1)" ]; then
  HAS_ANDROIDX="true"
fi

HAS_WEB="false"
if find "$ROOT_ABS" -maxdepth 2 -name '*.html' -not -path '*/build/*' 2>/dev/null | grep -q .; then
  HAS_WEB="true"
fi

HAS_SRC="false"
if find "$ROOT_ABS" \( -name '*.java' -o -name '*.kt' \) -not -path '*/build/*' -not -path '*/.git/*' 2>/dev/null | grep -q .; then
  HAS_SRC="true"
fi

HAS_MANIFEST="false"
[ -n "$MANIFEST_FILES" ] && HAS_MANIFEST="true"

if [ "$HAS_COMPOSE" = "true" ]; then
  TECH="compose"
elif [ "$HAS_SRC" = "true" ] && [ "$HAS_MANIFEST" = "true" ]; then
  TECH="view"
elif [ "$HAS_WEB" = "true" ]; then
  TECH="web"
else
  TECH="unknown"
fi

# ---------- 底栏候选文件 ----------
# 关键词: 常见底栏控件 + 本库入口类(用来识别"已经改过"的项目)
BAR_RE='BottomNavigationView|NavigationBar\(|BottomAppBar|BottomBar|bottom_navigation|BottomNav|TabLayout|LiquidGlassBarLayout|lgb_'

CANDIDATES="$(grep -rlE "$BAR_RE" \
  --include='*.java' --include='*.kt' --include='*.xml' \
  --exclude-dir=build --exclude-dir=.git --exclude-dir=.gradle \
  "$ROOT_ABS" 2>/dev/null | head -20)"

# ---------- 推荐路线 ----------
if [ "$TECH" = "compose" ]; then
  ROUTE="compose"; DOC="docs/02-Android-Compose.md"
  REASON="检测到 Compose 依赖, 走 backdrop 库路线, 30 行接入"
elif [ "$TECH" = "view" ]; then
  ROUTE="view-portable"; DOC="docs/08-Android-View.md"
  REASON="存量 View 体系, 用零依赖的 LiquidGlassBarLayout, 不必引 Compose"
elif [ "$TECH" = "web" ]; then
  ROUTE="web"; DOC="docs/03-Web.md"
  REASON="Web 项目, 用 SVG 位移贴图方案"
else
  ROUTE="unknown"; DOC="docs/01-通用架构.md"
  REASON="未识别出 Android/Web 工程结构, 先人工确认"
fi

# ---------- SDK 约束提示 ----------
if [ "$MIN_SDK" = "null" ]; then
  NOTES="未读到 minSdk, 请人工确认"
elif [ "$MIN_SDK" -lt 31 ]; then
  NOTES="minSdk=$MIN_SDK < 31: 无法用 RenderEffect, 只能 CpuFrost 兜底(见 docs/05)"
elif [ "$MIN_SDK" -lt 33 ]; then
  NOTES="minSdk=$MIN_SDK: 有磨砂(31+), 无 AGSL 折射带与色散(需 33+)"
else
  NOTES="minSdk=$MIN_SDK: 全效果可用(折射带+色散)"
fi

# ---------- 输出 ----------
esc() { printf '%s' "$1" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g'; }

if [ "$MODE" = "json" ]; then
  printf '{\n'
  printf '  "root": "%s",\n' "$(esc "$ROOT_ABS")"
  printf '  "tech": "%s",\n' "$TECH"
  printf '  "minSdk": %s,\n' "$MIN_SDK"
  printf '  "compileSdk": %s,\n' "$COMPILE_SDK"
  printf '  "agpVersion": "%s",\n' "$AGP"
  printf '  "applicationId": "%s",\n' "$(esc "$APP_ID")"
  printf '  "hasCompose": %s,\n' "$HAS_COMPOSE"
  printf '  "hasAndroidX": %s,\n' "$HAS_ANDROIDX"
  printf '  "recommend": {"route": "%s", "doc": "%s", "reason": "%s"},\n' "$ROUTE" "$DOC" "$(esc "$REASON")"
  printf '  "sdkNote": "%s",\n' "$(esc "$NOTES")"

  printf '  "bottomBarCandidates": ['
  FIRST=1
  if [ -n "$CANDIDATES" ]; then
    while IFS= read -r f; do
      [ -z "$f" ] && continue
      REL="${f#$ROOT_ABS/}"
      HITS="$(grep -ohE "$BAR_RE" "$f" 2>/dev/null | sort -u | tr '\n' ',' | sed 's/,$//')"
      [ $FIRST -eq 0 ] && printf ','
      FIRST=0
      printf '\n    {"file": "%s", "hits": "%s"}' "$(esc "$REL")" "$(esc "$HITS")"
    done <<< "$CANDIDATES"
  fi
  printf '\n  ]\n}\n'
else
  echo "工程:          $ROOT_ABS"
  echo "技术栈:        $TECH"
  echo "minSdk:        $MIN_SDK"
  echo "compileSdk:    $COMPILE_SDK"
  echo "AGP:           $AGP"
  echo "applicationId: $APP_ID"
  echo "Compose:       $HAS_COMPOSE      AndroidX: $HAS_ANDROIDX"
  echo ""
  echo "推荐路线:      $ROUTE  (详见 $DOC)"
  echo "理由:          $REASON"
  echo "SDK 约束:      $NOTES"
  echo ""
  echo "底栏候选:"
  if [ -n "$CANDIDATES" ]; then
    while IFS= read -r f; do
      [ -z "$f" ] && continue
      echo "  - ${f#$ROOT_ABS/}"
    done <<< "$CANDIDATES"
  else
    echo "  (未找到, 需要人工定位底栏所在文件)"
  fi
fi

exit 0
