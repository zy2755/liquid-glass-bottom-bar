#!/usr/bin/env bash
# tune_scan.sh — 单参数扫描：改一个值 → 按住液滴 → 截图，最后拼成对比长图
#
# 用法：
#   ./tune_scan.sh <serial> <X> <Y> <key> <v1> [v2 ...]
# 例：
#   ./tune_scan.sh 390c985c 228 2540 aberration 0 0.5 1.0
#   ./tune_scan.sh 390c985c 228 2540 refractionDp 8 16 24 32
#
# 依赖：GlassTuner.install() 已在 debug 构建里调用。
set -u
cd "$(dirname "$0")"
ADB="${ADB:-/d/Program Files/Netease/MuMu/nx_main/adb.exe}"
export MSYS_NO_PATHCONV=1 MSYS2_ARG_CONV_EXCL='*'

S="$1"; X="$2"; Y="$3"; KEY="$4"; shift 4
ACT="com.example.liquidglass.TUNE"
PKG="com.example.liquidglass.demo"

"$ADB" -s "$S" shell "am start -n $PKG/.DemoActivity" >/dev/null 2>&1
sleep 2

for v in "$@"; do
  echo "--- $KEY = $v"
  "$ADB" -s "$S" shell am broadcast -a "$ACT" --es key "$KEY" --ef value "$v" \
      >/dev/null 2>&1
  sleep 0.5
  # 原地长按 2.6s：press 弹簧约 0.2s 收敛到 1，取中间时刻即稳态
  ( "$ADB" -s "$S" shell input swipe "$X" "$Y" "$X" "$Y" 2600 >/dev/null 2>&1 & )
  sleep 1.15
  "$ADB" -s "$S" exec-out screencap -p > "scan_${KEY}_${v}.png"
  sleep 1.8
done

echo "--- 回读当前生效值（logcat）"
"$ADB" -s "$S" logcat -d -s LiquidGlassTune 2>&1 | tail -3
python scan_grid.py "$KEY" "scan_${KEY}_grid.png" -- $(ls scan_${KEY}_*.png | grep -v grid | tr '\n' ' ')
echo "完成：scan_${KEY}_grid.png"
