#!/usr/bin/env bash
# 无 Gradle 构建液态玻璃 Demo APK：aapt2 link → javac → d8 → zip → zipalign → apksigner
set -eu
cd "$(dirname "$0")"

# SDK 位置：优先环境变量，其次常见安装路径（不写死某一台机器）
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ] || [ ! -d "$SDK" ]; then
  for c in "D:/Program/Android/SDK" "$LOCALAPPDATA/Android/Sdk" "$HOME/Android/Sdk" \
           "/c/Users/$USER/AppData/Local/Android/Sdk"; do
    if [ -d "$c" ]; then SDK="$c"; break; fi
  done
fi
[ -n "$SDK" ] && [ -d "$SDK" ] || { echo "找不到 Android SDK，请先设置 ANDROID_HOME"; exit 1; }

# build-tools 取已装的最高版本（sort -V 按版本号排，不按字典序）
BT="$SDK/build-tools/$(ls "$SDK/build-tools" | sort -V | tail -1)"
# 平台 jar：优先 android-35，缺失则退到已装的最高平台
PLATFORM="$SDK/platforms/android-35/android.jar"
if [ ! -f "$PLATFORM" ]; then
  PLATFORM="$SDK/platforms/$(ls "$SDK/platforms" | grep -E '^android-[0-9]+$' | sort -V | tail -1)/android.jar"
fi
[ -f "$PLATFORM" ] || { echo "找不到 android.jar（需 android-35 或更高平台）"; exit 1; }

echo "SDK      = $SDK"
echo "build-tools = $BT"
echo "platform = $PLATFORM"

OUT=build
KEY=debug.keystore

# 源码按 Gradle 模块布局存放，脚本与 Gradle 共用同一份源码（不复制、不改包名）
SRC_LIB=liquidglass/src/main/java/com/example/liquidglass
SRC_DEMO=demo/src/main/java/com/example/liquidglass/demo
SRC_RES=liquidglass/src/main/res
MANIFEST=demo/src/main/AndroidManifest.xml

mkdir -p "$OUT/dex" "$OUT/classes"
rm -rf "$OUT/classes"/* 2>/dev/null || true

echo "[1/6] aapt2 compile + link"
# Gradle 8 起用 namespace 取代 manifest 里的 package 属性，但直接调 aapt2 时它必须要 package。
# 所以这里生成一份临时 manifest（只多一个 package），仓库里的原件保持 Gradle 规范。
TMP_MANIFEST="$OUT/AndroidManifest.xml"
python - "$MANIFEST" "$TMP_MANIFEST" <<'PY'
import sys, re
src, dst = sys.argv[1], sys.argv[2]
xml = open(src, encoding="utf-8").read()
if 'package=' not in xml.split('>', 1)[0]:
    xml = re.sub(r'<manifest\b',
                 '<manifest package="com.example.liquidglass.demo"', xml, count=1)
open(dst, 'w', encoding='utf-8').write(xml)
print('   manifest package injected ->', dst)
PY
if [ -d "$SRC_RES" ]; then
  "$BT/aapt2.exe" compile --dir "$SRC_RES" -o "$OUT/res.zip"
  RESARGS=("$OUT/res.zip")        # 位置参数 = 本包自己的资源；-R 是 overlay，新增资源会报错
else
  RESARGS=()
fi
"$BT/aapt2.exe" link -o "$OUT/base.apk" -I "$PLATFORM" --manifest "$TMP_MANIFEST" \
  "${RESARGS[@]}" --min-sdk-version 31 --target-sdk-version 35 \
  --version-code 1 --version-name 1.0

echo "[2/6] javac"
javac -nowarn -encoding UTF-8 -classpath "$PLATFORM" -d "$OUT/classes" \
  "$SRC_LIB"/*.java "$SRC_DEMO"/*.java

echo "[3/6] d8"
"$BT/d8.bat" --min-api 31 --lib "$PLATFORM" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class' | tr '\n' ' ')
ls -la "$OUT/dex"

echo "[4/6] inject classes.dex"
python - "$OUT/base.apk" "$OUT/dex/classes.dex" <<'PY'
import sys, zipfile, shutil, os
apk, dex = sys.argv[1], sys.argv[2]
tmp = apk + '.tmp'
shutil.copy(apk, tmp)
with zipfile.ZipFile(tmp, 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(dex, 'classes.dex')
shutil.move(tmp, apk)
print('   zip entries:', zipfile.ZipFile(apk).namelist())
PY

echo "[5/6] zipalign"
"$BT/zipalign.exe" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"

echo "[6/6] apksigner"
if [ ! -f "$KEY" ]; then
  keytool -genkeypair -keystore "$KEY" -alias demo -storepass android \
    -keypass android -dname "CN=Demo" -keyalg RSA -keysize 2048 -validity 10000
fi
"$BT/apksigner.bat" sign --ks "$KEY" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/liquid-glass-demo.apk" "$OUT/aligned.apk"
"$BT/apksigner.bat" verify --print-certs "$OUT/liquid-glass-demo.apk" | head -5
ls -la "$OUT/liquid-glass-demo.apk"
