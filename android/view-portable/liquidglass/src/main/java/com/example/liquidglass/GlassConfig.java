/*
 * GlassConfig.java — 运行时可调的实例配置（XML 属性 + SharedPreferences + 广播热改）
 *
 * 为什么不是常量表：把这套效果移植到别的 App 时，底栏高度、圆角、折射带宽都要按
 * 宿主自己的尺寸重调；逆向得到的值只是「微信/QQ 那套尺寸下的解」，不是通用解。
 * 所以这里全部做成实例字段，配合 GlassTuner 可以 adb 广播实时改、边看边定。
 *
 * 单位约定：字段名带 Dp 的一律是 dp，内部用 density 换算成 px；
 *          不带 Dp 的是无量纲系数（饱和、色散、缩放、弹簧参数）。
 */
package com.example.liquidglass;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.util.AttributeSet;

import java.util.concurrent.CopyOnWriteArrayList;

public final class GlassConfig {

    private static final String PREFS = "liquid_glass_tune";

    /** 全局生效配置（Demo / 调参广播用）；每个 bar 也可以持有自己的实例。 */
    private static final CopyOnWriteArrayList<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    private static GlassConfig sActive;

    final float density;

    /* ---------------- 几何 ---------------- */
    public float barHeightDp = 56f;
    public float bottomOffsetDp = GlassParams.BAR_OFFSET_DP;   // 12
    public float sideInsetDp = GlassParams.HUG_PADDING_DP;     // 32
    public float dropletExtraDp = 8f;
    public float cornerRadiusDp = -1f;   // <0 ⇒ 用 h/2（全胶囊）

    /* ---------------- pill 玻璃 ---------------- */
    public float refractionDp = GlassParams.REFRACTION_DP;     // 24 折射带高与位移量
    public float blurDp = GlassParams.BLUR_DP;                 // 4
    public float saturation = GlassParams.SATURATION;          // 1.5
    public float rimWidthDp = 1f;
    public float washAlpha = 0.40f;                            // surfaceContainer.copy(0.4f)
    public float rimAlpha = 0.18f;                             // white@0.12 × 0.75 ≈ 0.09，实测偏淡时上调

    /* ---------------- 液滴 ---------------- */
    public float dropRefractionDp = GlassParams.DROP_REFRACTION_DP;   // 10
    public float dropAmountRatio = GlassParams.DROP_AMOUNT_DP / GlassParams.DROP_REFRACTION_DP; // 1.4
    public float aberration = GlassParams.ABERRATION;                 // 0.5
    public float refractionFraction = GlassParams.REFRACTION_FRACTION; // 0.18 折射带占比上限
    public float tabZoom = GlassParams.TAB_ZOOM;                      // 0.1
    public float innerShadowDp = GlassParams.INNER_SHADOW_DP;         // 8
    public float innerShadowAlpha = GlassParams.INNER_SHADOW_ALPHA;   // 0.15
    public float dropBlurDp = GlassParams.DROP_BACKDROP_BLUR_DP;      // 4
    public float dropSaturation = GlassParams.DROP_BACKDROP_SATURATION; // 1.5
    public boolean depthEffect = false;

    /* ---------------- 交互与弹簧 ---------------- */
    public float pressedScale = GlassParams.PRESSED_SCALE;   // 78/56
    public float focusScale = GlassParams.FOCUS_SCALE;       // 1.1
    public float stretchLimit = GlassParams.STRETCH_LIMIT;   // 0.2
    public float settleFraction = GlassParams.SETTLE_FRACTION; // 0.025
    public float pillGrowthDp = GlassParams.PILL_GROWTH_DP;  // 8
    public float valueDamping = GlassParams.VALUE.damping;
    public float valueStiffness = GlassParams.VALUE.stiffness;
    public float velocityDamping = GlassParams.VELOCITY.damping;
    public float velocityStiffness = GlassParams.VELOCITY.stiffness;
    public float pressDamping = GlassParams.PRESS.damping;
    public float pressStiffness = GlassParams.PRESS.stiffness;
    public float scaleX_Damping = GlassParams.SCALE_X.damping;
    public float scaleX_Stiffness = GlassParams.SCALE_X.stiffness;
    public float scaleY_Damping = GlassParams.SCALE_Y.damping;
    public float scaleY_Stiffness = GlassParams.SCALE_Y.stiffness;

    /* ---------------- 主题 ---------------- */
    /** true=深色；false=浅色；跟随系统时用 autoNight。 */
    public boolean night;
    public boolean autoNight = true;

    public GlassConfig(Context ctx, AttributeSet attrs) {
        density = ctx.getResources().getDisplayMetrics().density;
        if (attrs != null) {
            readStyleable(ctx, attrs);
        }
        night = autoNight ? isSystemNight(ctx) : night;
    }

    private static boolean isSystemNight(Context ctx) {
        int mode = ctx.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    /**
     * 从 XML 读覆盖值；未声明的属性保持默认。
     *
     * <p>刻意不用 obtainStyledAttributes + R.styleable：那样源码包必须能看见宿主 App 的
     * R 类，「整包拷进工程」就不成立了。这里按属性的 local name 直接取值，
     * 宿主用 app:lgb_blur="8" 这种命名空间写法也能读到。
     */
    private void readStyleable(Context ctx, AttributeSet attrs) {
        for (int i = 0; i < attrs.getAttributeCount(); i++) {
            String name = attrs.getAttributeName(i);
            String raw = attrs.getAttributeValue(i);
            if (name == null || raw == null || !name.startsWith("lgb_")) {
                continue;
            }
            switch (name) {
                case "lgb_barHeight":       barHeightDp = f(raw, barHeightDp); break;
                case "lgb_bottomOffset":    bottomOffsetDp = f(raw, bottomOffsetDp); break;
                case "lgb_sideInset":       sideInsetDp = f(raw, sideInsetDp); break;
                case "lgb_cornerRadius":    cornerRadiusDp = f(raw, cornerRadiusDp); break;
                case "lgb_refraction":      refractionDp = f(raw, refractionDp); break;
                case "lgb_blur":            blurDp = f(raw, blurDp); break;
                case "lgb_saturation":      saturation = f(raw, saturation); break;
                case "lgb_washAlpha":       washAlpha = f(raw, washAlpha); break;
                case "lgb_rimAlpha":        rimAlpha = f(raw, rimAlpha); break;
                case "lgb_dropRefraction":  dropRefractionDp = f(raw, dropRefractionDp); break;
                case "lgb_aberration":      aberration = f(raw, aberration); break;
                case "lgb_refractionFrac":  refractionFraction = f(raw, refractionFraction); break;
                case "lgb_tabZoom":         tabZoom = f(raw, tabZoom); break;
                case "lgb_innerShadow":     innerShadowDp = f(raw, innerShadowDp); break;
                case "lgb_pressedScale":    pressedScale = f(raw, pressedScale); break;
                case "lgb_focusScale":      focusScale = f(raw, focusScale); break;
                case "lgb_stretchLimit":    stretchLimit = f(raw, stretchLimit); break;
                case "lgb_pillGrowth":      pillGrowthDp = f(raw, pillGrowthDp); break;
                case "lgb_autoNight":       autoNight = b(raw, autoNight); break;
                case "lgb_night":           night = b(raw, night); break;
                default: break;
            }
        }
    }

    private static float f(String raw, float fallback) {
        try {
            // 容忍 "12dp" / "12" / "12.5" 三种写法
            String t = raw.trim();
            int cut = t.length();
            for (int i = 0; i < t.length(); i++) {
                char c = t.charAt(i);
                if (!(Character.isDigit(c) || c == '.' || c == '-' || c == '+')) {
                    cut = i;
                    break;
                }
            }
            return Float.parseFloat(t.substring(0, cut));
        } catch (Throwable e) {
            return fallback;
        }
    }

    private static boolean b(String raw, boolean fallback) {
        if ("true".equalsIgnoreCase(raw) || "1".equals(raw)) {
            return true;
        }
        if ("false".equalsIgnoreCase(raw) || "0".equals(raw)) {
            return false;
        }
        return fallback;
    }

    /* ---------------- px 换算 ---------------- */

    public float px(float dp) {
        return dp * density;
    }

    /** 液滴的折射位移量（px 前的 dp 值）：原版 14dp = 10dp × 1.4。 */
    public float dropAmountDp() {
        return dropRefractionDp * dropAmountRatio;
    }

    /** 圆角：显式值优先，否则全胶囊。 */
    public float cornerPx(int w, int h) {
        return cornerRadiusDp < 0f ? h * 0.5f : Math.min(px(cornerRadiusDp), h * 0.5f);
    }

    /** 深色/浅色对应的三组颜色。 */
    public int surfaceColor() {
        int c = night ? GlassParams.SURFACE_DARK : GlassParams.SURFACE_LIGHT;
        return withAlpha(c, washAlpha);
    }

    public int rimColor() {
        int c = night ? GlassParams.RIM_DARK : GlassParams.RIM_LIGHT;
        return withAlpha(c, rimAlpha);
    }

    public int pageColor() {
        return night ? GlassParams.PAGE_DARK : GlassParams.PAGE_LIGHT;
    }

    public int washColor() {
        return night ? GlassParams.WASH_DARK : GlassParams.WASH_LIGHT;
    }

    private static int withAlpha(int argb, float alpha) {
        int a = Math.round(255f * Math.max(0f, Math.min(1f, alpha)));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    public SpringSpec valueSpring() {
        return new SpringSpec(valueDamping, valueStiffness, 0.001f);
    }

    public SpringSpec velocitySpring() {
        return new SpringSpec(velocityDamping, velocityStiffness, 0.01f);
    }

    public SpringSpec pressSpring() {
        return new SpringSpec(pressDamping, pressStiffness, 0.001f);
    }

    public SpringSpec scaleXSpring() {
        return new SpringSpec(scaleX_Damping, scaleX_Stiffness, 0.001f);
    }

    public SpringSpec scaleYSpring() {
        return new SpringSpec(scaleY_Damping, scaleY_Stiffness, 0.001f);
    }

    /** 弹簧规格（阻尼比 / 刚度 / 收敛阈值）。 */
    public static final class SpringSpec {
        public final float damping;
        public final float stiffness;
        public final float threshold;

        SpringSpec(float damping, float stiffness, float threshold) {
            this.damping = damping;
            this.stiffness = stiffness;
            this.threshold = threshold;
        }
    }

    /* ---------------- 全局生效 + 持久化 + 变更通知 ---------------- */

    public static GlassConfig active(Context ctx) {
        if (sActive == null) {
            sActive = new GlassConfig(ctx, null);
            sActive.load(ctx);
        }
        return sActive;
    }

    public static void setActive(GlassConfig config) {
        sActive = config;
    }

    public static void addListener(Runnable r) {
        LISTENERS.addIfAbsent(r);
    }

    public static void removeListener(Runnable r) {
        LISTENERS.remove(r);
    }

    public static void notifyChanged() {
        for (Runnable r : LISTENERS) {
            r.run();
        }
    }

    void save(Context ctx) {
        SharedPreferences sp = ctx.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        sp.edit()
                .putFloat("refractionDp", refractionDp)
                .putFloat("blurDp", blurDp)
                .putFloat("saturation", saturation)
                .putFloat("washAlpha", washAlpha)
                .putFloat("rimAlpha", rimAlpha)
                .putFloat("dropRefractionDp", dropRefractionDp)
                .putFloat("aberration", aberration)
                .putFloat("refractionFraction", refractionFraction)
                .putFloat("tabZoom", tabZoom)
                .putFloat("innerShadowDp", innerShadowDp)
                .putFloat("innerShadowAlpha", innerShadowAlpha)
                .putFloat("dropBlurDp", dropBlurDp)
                .putFloat("dropSaturation", dropSaturation)
                .putFloat("pressedScale", pressedScale)
                .putFloat("focusScale", focusScale)
                .putFloat("stretchLimit", stretchLimit)
                .putFloat("settleFraction", settleFraction)
                .putFloat("pillGrowthDp", pillGrowthDp)
                .putFloat("cornerRadiusDp", cornerRadiusDp)
                .putFloat("barHeightDp", barHeightDp)
                .putFloat("bottomOffsetDp", bottomOffsetDp)
                .putFloat("sideInsetDp", sideInsetDp)
                .putBoolean("depthEffect", depthEffect)
                .apply();
    }

    boolean load(Context ctx) {
        SharedPreferences sp = ctx.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (sp.getAll().isEmpty()) {
            return false;
        }
        refractionDp = sp.getFloat("refractionDp", refractionDp);
        blurDp = sp.getFloat("blurDp", blurDp);
        saturation = sp.getFloat("saturation", saturation);
        washAlpha = sp.getFloat("washAlpha", washAlpha);
        rimAlpha = sp.getFloat("rimAlpha", rimAlpha);
        dropRefractionDp = sp.getFloat("dropRefractionDp", dropRefractionDp);
        aberration = sp.getFloat("aberration", aberration);
        refractionFraction = sp.getFloat("refractionFraction", refractionFraction);
        tabZoom = sp.getFloat("tabZoom", tabZoom);
        innerShadowDp = sp.getFloat("innerShadowDp", innerShadowDp);
        innerShadowAlpha = sp.getFloat("innerShadowAlpha", innerShadowAlpha);
        dropBlurDp = sp.getFloat("dropBlurDp", dropBlurDp);
        dropSaturation = sp.getFloat("dropSaturation", dropSaturation);
        pressedScale = sp.getFloat("pressedScale", pressedScale);
        focusScale = sp.getFloat("focusScale", focusScale);
        stretchLimit = sp.getFloat("stretchLimit", stretchLimit);
        settleFraction = sp.getFloat("settleFraction", settleFraction);
        pillGrowthDp = sp.getFloat("pillGrowthDp", pillGrowthDp);
        cornerRadiusDp = sp.getFloat("cornerRadiusDp", cornerRadiusDp);
        barHeightDp = sp.getFloat("barHeightDp", barHeightDp);
        bottomOffsetDp = sp.getFloat("bottomOffsetDp", bottomOffsetDp);
        sideInsetDp = sp.getFloat("sideInsetDp", sideInsetDp);
        depthEffect = sp.getBoolean("depthEffect", depthEffect);
        return true;
    }

    /** 打印当前值（调参广播用）。 */
    public String dump() {
        StringBuilder sb = new StringBuilder();
        sb.append("refractionDp=").append(refractionDp)
                .append(" blurDp=").append(blurDp)
                .append(" saturation=").append(saturation)
                .append(" washAlpha=").append(washAlpha)
                .append(" rimAlpha=").append(rimAlpha)
                .append(" dropRefractionDp=").append(dropRefractionDp)
                .append(" aberration=").append(aberration)
                .append(" refractionFraction=").append(refractionFraction)
                .append(" tabZoom=").append(tabZoom)
                .append(" innerShadowDp=").append(innerShadowDp)
                .append(" innerShadowAlpha=").append(innerShadowAlpha)
                .append(" pressedScale=").append(pressedScale)
                .append(" focusScale=").append(focusScale)
                .append(" stretchLimit=").append(stretchLimit)
                .append(" settleFraction=").append(settleFraction)
                .append(" pillGrowthDp=").append(pillGrowthDp)
                .append(" cornerRadiusDp=").append(cornerRadiusDp)
                .append(" barHeightDp=").append(barHeightDp)
                .append(" bottomOffsetDp=").append(bottomOffsetDp)
                .append(" sideInsetDp=").append(sideInsetDp)
                .append(" depthEffect=").append(depthEffect)
                .append(" night=").append(night);
        return sb.toString();
    }
}
