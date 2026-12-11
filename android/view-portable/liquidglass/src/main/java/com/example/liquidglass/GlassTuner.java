/*
 * GlassTuner.java — 实时调参：adb 广播改值，界面立刻重绘
 *
 * 用途：把这套效果移植到别的 App 时，折射带宽、色散强度、按压放大、弹簧刚度都要
 * 按宿主的尺寸重调。逆向得到的那组值只是「微信/QQ 底栏尺寸下的解」。
 * 有了这个，改一个参数只需一条 adb 命令 + 一张截图，不用重编 APK。
 *
 * 用法（在 Application 或 Activity 里装一次）：
 *   GlassTuner.install(this);
 *
 *   adb shell am broadcast -a com.example.liquidglass.TUNE --es key aberration --ef value 1.0
 *   adb shell am broadcast -a com.example.liquidglass.TUNE --es dump 1
 *   adb shell am broadcast -a com.example.liquidglass.TUNE --es reset 1
 *   adb shell am broadcast -a com.example.liquidglass.TUNE --es save 1   # 写进 SharedPreferences
 *
 * 改完会 Log.i("LiquidGlassTune", cfg.dump())，脚本据此回读当前值。
 *
 * ⚠️ 它注册的是 exported 接收器，只应在可调试的包里有。install() 已内置守卫：
 *    先查宿主的 FLAG_DEBUGGABLE，release 包（不可调试）直接返回、不注册任何东西，
 *    所以调用方无需再手动判断或删除调用。
 */
package com.example.liquidglass;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.util.Log;

public final class GlassTuner {

    public static final String ACTION = "com.example.liquidglass.TUNE";
    public static final String TAG = "LiquidGlassTune";

    private static BroadcastReceiver sReceiver;

    private GlassTuner() {
    }

    public static void install(Context ctx) {
        if (!isDebuggable(ctx)) {
            Log.i(TAG, "skip install: 宿主为 release 构建（不可调试），不注册调参接收器");
            return;
        }
        if (sReceiver != null) {
            return;
        }
        sReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                handle(c, intent);
            }
        };
        IntentFilter filter = new IntentFilter(ACTION);
        if (Build.VERSION.SDK_INT >= 33) {
            ctx.getApplicationContext().registerReceiver(sReceiver, filter,
                    Context.RECEIVER_EXPORTED);
        } else {
            ctx.getApplicationContext().registerReceiver(sReceiver, filter);
        }
        Log.i(TAG, "tuner installed; try: adb shell am broadcast -a " + ACTION + " --es dump 1");
    }

    public static void uninstall(Context ctx) {
        if (sReceiver != null) {
            ctx.getApplicationContext().unregisterReceiver(sReceiver);
            sReceiver = null;
        }
    }

    private static void handle(Context ctx, Intent it) {
        GlassConfig cfg = GlassConfig.active(ctx);
        String key = it.getStringExtra("key");
        float value = it.getFloatExtra("value", Float.NaN);

        if (it.hasExtra("dump")) {
            Log.i(TAG, cfg.dump());
            return;
        }
        if (it.hasExtra("reset")) {
            ctx.getApplicationContext()
                    .getSharedPreferences("liquid_glass_tune", Context.MODE_PRIVATE)
                    .edit().clear().apply();
            GlassConfig fresh = new GlassConfig(ctx, null);
            GlassConfig.setActive(fresh);
            GlassConfig.notifyChanged();
            Log.i(TAG, "reset -> " + fresh.dump());
            return;
        }
        if (key != null && !Float.isNaN(value) && apply(cfg, key, value)) {
            if (it.hasExtra("save")) {
                cfg.save(ctx);
            }
            GlassConfig.notifyChanged();
            Log.i(TAG, key + " := " + value + " | " + cfg.dump());
            return;
        }
        if (it.hasExtra("save")) {
            cfg.save(ctx);
            Log.i(TAG, "saved | " + cfg.dump());
            return;
        }
        Log.w(TAG, "ignored broadcast: " + it.getExtras() + "; 未知 key 见 apply() 的 switch");
    }

    /** 支持的全部可调参数；返回 false 表示 key 不认识。 */
    private static boolean apply(GlassConfig cfg, String key, float v) {
        switch (key) {
            case "refractionDp":       cfg.refractionDp = v; return true;
            case "blurDp":             cfg.blurDp = v; return true;
            case "saturation":         cfg.saturation = v; return true;
            case "washAlpha":          cfg.washAlpha = v; return true;
            case "rimAlpha":           cfg.rimAlpha = v; return true;
            case "rimWidthDp":         cfg.rimWidthDp = v; return true;
            case "dropRefractionDp":   cfg.dropRefractionDp = v; return true;
            case "dropAmountRatio":    cfg.dropAmountRatio = v; return true;
            case "aberration":         cfg.aberration = v; return true;
            case "refractionFraction": cfg.refractionFraction = v; return true;
            case "tabZoom":            cfg.tabZoom = v; return true;
            case "innerShadowDp":      cfg.innerShadowDp = v; return true;
            case "innerShadowAlpha":   cfg.innerShadowAlpha = v; return true;
            case "dropBlurDp":         cfg.dropBlurDp = v; return true;
            case "dropSaturation":     cfg.dropSaturation = v; return true;
            case "pressedScale":       cfg.pressedScale = v; return true;
            case "focusScale":         cfg.focusScale = v; return true;
            case "stretchLimit":       cfg.stretchLimit = v; return true;
            case "settleFraction":     cfg.settleFraction = v; return true;
            case "pillGrowthDp":       cfg.pillGrowthDp = v; return true;
            case "cornerRadiusDp":     cfg.cornerRadiusDp = v; return true;
            case "barHeightDp":        cfg.barHeightDp = v; return true;
            case "bottomOffsetDp":     cfg.bottomOffsetDp = v; return true;
            case "sideInsetDp":        cfg.sideInsetDp = v; return true;
            case "dropletExtraDp":     cfg.dropletExtraDp = v; return true;
            case "valueDamping":       cfg.valueDamping = v; return true;
            case "valueStiffness":     cfg.valueStiffness = v; return true;
            case "velocityDamping":    cfg.velocityDamping = v; return true;
            case "velocityStiffness":  cfg.velocityStiffness = v; return true;
            case "pressDamping":       cfg.pressDamping = v; return true;
            case "pressStiffness":     cfg.pressStiffness = v; return true;
            case "scaleX_Damping":     cfg.scaleX_Damping = v; return true;
            case "scaleX_Stiffness":   cfg.scaleX_Stiffness = v; return true;
            case "scaleY_Damping":     cfg.scaleY_Damping = v; return true;
            case "scaleY_Stiffness":   cfg.scaleY_Stiffness = v; return true;
            case "depthEffect":        cfg.depthEffect = v != 0f; return true;
            case "night":              cfg.night = v != 0f; cfg.autoNight = false; return true;
            default: return false;
        }
    }

    /**
     * 宿主 App 是否为可调试构建。
     *
     * 用 FLAG_DEBUGGABLE 而非 BuildConfig.DEBUG：后者反映的是「库自己」的构建变体。
     * 宿主若把 AAR 手动放进 libs/ 依赖，拿到的永远是库的 release 变体，
     * BuildConfig.DEBUG 恒为 false —— 即使宿主本身是 debug 包也调不了参。
     * FLAG_DEBUGGABLE 读的是宿主安装包的真实标志，不受依赖方式影响。
     */
    private static boolean isDebuggable(Context ctx) {
        return (ctx.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }
}
