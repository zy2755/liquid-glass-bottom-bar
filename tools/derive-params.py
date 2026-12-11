#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
derive-params.py — 按目标底栏的实际尺寸, 换算出 app:lgb_* 参数初值

为什么需要它
------------
docs/04 里的「24dp 折射 / 4dp 模糊」是 **64dp 高底栏** 下的解。目标 App 的底栏可能是
56dp(Material BottomNavigationView)、80dp(Material3 NavigationBar)或任意自定义高度。
直接照搬会让弯曲带吃掉整个中心区 —— 64dp 面板用 24dp 折射, 中心平坦区只剩 16dp,
文字背后全是扭曲。所以参数必须按高度等比换算, 不能复制常量。

用法
----
    ./derive-params.py --height 64               # 人类可读
    ./derive-params.py --height 56 --json        # 机器可读(给 Agent 消费)
    ./derive-params.py --preset m3 --xml         # 直接产出可粘贴的 XML 片段
    ./derive-params.py --height 72 --icon-only   # 纯图标底栏, 折射带可以更厚

预设
----
    bnv  = 56dp   Material BottomNavigationView 默认高度
    m3   = 80dp   Material3 NavigationBar 默认高度
    ios  = 64dp   本仓库参考实现(与 docs/04 的 NPatch 列同源)

比例系数的来源
--------------
以 64dp 为锚点, 从 docs/04 参数表与 GlassParams 默认值反推, 每条都在下方标注了锚点。
这些是**经验系数**, 用来给出合理初值; 真机观感仍需用 GlassTuner 微调(见 docs/08)。
"""

import argparse
import json
import sys

# ---------------- 比例系数(锚点均来自 64dp 高的底栏) ----------------

# 折射带占高度的比例。锚点: 带文字建议 12~16dp / 64dp = 0.19~0.25 (docs/04 观感提醒);
# 纯图标可以更厚, 24dp / 64dp = 0.375 是 GlassParams.REFRACTION_DP 的取值。
RATIO_REFRACTION_TEXT = (0.19, 0.25)
RATIO_REFRACTION_ICON = (0.30, 0.375)

# 模糊半径。锚点: GlassParams.BLUR_DP = 4f / 64dp = 0.0625。
RATIO_BLUR = 0.0625
MIN_BLUR_DP = 2.0          # 再小就看不出磨砂, 等于没做

# 内阴影半径。锚点: GlassParams.INNER_SHADOW_DP = 8f / 64dp = 0.125。
RATIO_INNER_SHADOW = 0.125

# 液滴静止折射带。锚点: GlassParams.DROP_REFRACTION_DP = 10f / 64dp ≈ 0.156。
RATIO_DROP_REFRACTION = 0.156

# 与尺寸无关的固定值(观感/物理量, 不随底栏高度缩放)。
SATURATION = 1.5           # GlassParams.SATURATION, 提饱和
ABERRATION = 0.5           # GlassParams.ABERRATION, 指示器边缘色散
PILL_GROWTH_DP = 8.0       # GlassParams.PILL_GROWTH_DP, 按住时整条增高
INNER_SHADOW_ALPHA = 0.15  # GlassParams.INNER_SHADOW_ALPHA

PRESETS = {"bnv": 56.0, "m3": 80.0, "ios": 64.0}


def round1(x):
    """保留一位小数, 去掉无意义的 .0"""
    v = round(float(x), 1)
    return int(v) if v == int(v) else v


def derive(height_dp, icon_only=False):
    """按底栏高度推导整套参数, 返回 dict。"""
    h = float(height_dp)
    if h <= 0:
        raise ValueError("底栏高度必须为正数")

    lo_r, hi_r = RATIO_REFRACTION_ICON if icon_only else RATIO_REFRACTION_TEXT
    ref_lo, ref_hi = h * lo_r, h * hi_r

    params = {
        "lgb_barHeight": round1(h),
        "lgb_cornerRadius": round1(h / 2.0),
        "lgb_refraction": round1((ref_lo + ref_hi) / 2.0),
        "lgb_blur": round1(max(MIN_BLUR_DP, h * RATIO_BLUR)),
        "lgb_saturation": SATURATION,
        "lgb_innerShadow": round1(h * RATIO_INNER_SHADOW),
        "lgb_innerShadowAlpha": INNER_SHADOW_ALPHA,
        "lgb_dropRefraction": round1(h * RATIO_DROP_REFRACTION),
        "lgb_aberration": ABERRATION,
        "lgb_pillGrowth": PILL_GROWTH_DP,
    }

    meta = {
        "heightDp": round1(h),
        "iconOnly": bool(icon_only),
        "refractionRange": [round1(ref_lo), round1(ref_hi)],
        # 折射带在上下边缘各一条, 所以平坦区 = H − 2×折射带。
        # 校验: 64dp 面板用 24dp 折射 → 16dp, 与 docs/04 的观感提醒一致。
        "centerFlatDp": round1(h - 2 * params["lgb_refraction"]),
    }
    return params, meta


def warn_if_too_thick(params, meta):
    """中心平坦区太窄时给出警告 —— 这是最常见的翻车点。"""
    flat = meta["centerFlatDp"]
    if flat < 20:
        return ("中心平坦区仅 %.1fdp(高度减去上下两条折射带), 文字/图标会落在弯曲带里。"
                "把 lgb_refraction 往下限 %.1f 调, 或加高底栏。"
                % (flat, meta["refractionRange"][0]))
    return None


def as_xml(params):
    """产出可直接粘贴进布局的 XML 片段。"""
    lines = [
        '<com.example.liquidglass.LiquidGlassBarLayout',
        '    android:id="@+id/glass_bar"',
        '    android:layout_width="match_parent"',
        '    android:layout_height="wrap_content"',
    ]
    for k, v in params.items():
        lines.append('    app:%s="%s"' % (k, v))
    lines.append('    />')
    return "\n".join(lines)


def as_text(params, meta, warning):
    out = []
    out.append("底栏高度 %sdp%s" % (meta["heightDp"], " (纯图标)" if meta["iconOnly"] else " (带文字)"))
    out.append("")
    out.append("  %-24s %-8s %s" % ("属性", "建议值", "依据"))
    out.append("  " + "-" * 62)
    rows = [
        ("lgb_barHeight", params["lgb_barHeight"], "目标底栏实测高度"),
        ("lgb_cornerRadius", params["lgb_cornerRadius"], "H/2 (胶囊)"),
        ("lgb_refraction", params["lgb_refraction"],
         "区间 %s~%s, 取中值" % tuple(meta["refractionRange"])),
        ("lgb_blur", params["lgb_blur"], "0.0625×H, 下限 2dp"),
        ("lgb_saturation", params["lgb_saturation"], "固定 (提饱和)"),
        ("lgb_innerShadow", params["lgb_innerShadow"], "0.125×H"),
        ("lgb_dropRefraction", params["lgb_dropRefraction"], "0.156×H"),
        ("lgb_aberration", params["lgb_aberration"], "固定 (指示器色散)"),
    ]
    for name, val, why in rows:
        out.append("  %-24s %-8s %s" % (name, val, why))
    out.append("")
    out.append("  中心平坦区 ≈ %sdp" % meta["centerFlatDp"])
    if warning:
        out.append("")
        out.append("  [WARN] " + warning)
    return "\n".join(out)


def main():
    ap = argparse.ArgumentParser(
        description="按底栏高度换算 app:lgb_* 参数初值",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog="例: ./derive-params.py --height 56 --xml")
    src = ap.add_mutually_exclusive_group(required=True)
    src.add_argument("--height", type=float, help="目标底栏高度(dp)")
    src.add_argument("--preset", choices=sorted(PRESETS), help="bnv=56 / m3=80 / ios=64")
    ap.add_argument("--icon-only", action="store_true", help="纯图标底栏(无文字), 折射带可更厚")
    ap.add_argument("--json", action="store_true", help="输出 JSON")
    ap.add_argument("--xml", action="store_true", help="输出可粘贴的 XML 片段")
    args = ap.parse_args()

    h = args.height if args.height is not None else PRESETS[args.preset]
    params, meta = derive(h, args.icon_only)
    warning = warn_if_too_thick(params, meta)

    if args.json:
        payload = {"params": params, "meta": meta}
        if warning:
            payload["warning"] = warning
        print(json.dumps(payload, ensure_ascii=False, indent=2))
    elif args.xml:
        print(as_xml(params))
        if warning:
            print("<!-- WARN: %s -->" % warning)
    else:
        print(as_text(params, meta, warning))
        print("")
        print("微调: 装 GlassTuner 后 adb broadcast 改单个值, 见 docs/08 第 6 节。")

    return 0


if __name__ == "__main__":
    sys.exit(main())
