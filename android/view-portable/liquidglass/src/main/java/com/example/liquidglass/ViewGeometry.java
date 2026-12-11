/*
 * ViewGeometry.java — 几何工具：拿到「布局意义」上的位置和累计缩放。
 *
 * 为什么不能直接用 getLocationOnScreen()：液滴按住时会被放大到 78/56，玻璃 pill
 * 整条也会被宿主 growth 放大。View.getLocationOnScreen 返回的是变换之后落在屏幕上
 * 的点，而我们要的是 layout() 给出的那个点 —— 否则折射采样会整块跑偏。
 * 正确做法是自底向上累加 left + translation − 父层 scroll，全程不碰 scale。
 */
package com.example.liquidglass;

import android.view.View;
import android.view.ViewGroup;

final class ViewGeometry {

    private ViewGeometry() {
    }

    /**
     * 未经任何 scale 的屏幕坐标。
     *
     * @return 取到坐标时 true（视图尚未 attach 到窗口时 false）
     */
    static boolean unscaledScreenPos(View view, int[] out) {
        if (view == null || view.getWindowToken() == null) {
            return false;
        }
        float x = view.getLeft() + view.getTranslationX();
        float y = view.getTop() + view.getTranslationY();
        View v = view;
        while (v.getParent() instanceof View) {
            View parent = (View) v.getParent();
            x += parent.getLeft() + parent.getTranslationX() - parent.getScrollX();
            y += parent.getTop() + parent.getTranslationY() - parent.getScrollY();
            v = parent;
        }
        // 根节点（DecorView）落在屏幕上的起点，把状态栏等偏移补回来。
        int[] root = new int[2];
        v.getLocationOnScreen(root);
        out[0] = Math.round(x + root[0]);
        out[1] = Math.round(y + root[1]);
        return true;
    }

    /** 自身与全部祖先的 scaleX / scaleY 乘积（等比缩放时即为放大倍数）。 */
    static float cumulativeScale(View view) {
        float sx = 1f;
        float sy = 1f;
        View v = view;
        while (v != null) {
            sx *= v.getScaleX();
            sy *= v.getScaleY();
            if (!(v.getParent() instanceof View)) {
                break;
            }
            v = (View) v.getParent();
        }
        return Math.max((sx + sy) * 0.5f, 0.0001f);
    }

    /** 到某个祖先为止的累计缩放的倒数，用于把内容层按原尺寸铺回捕获画布。 */
    static float inverseScaleUpTo(View scaled, View anchor) {
        float s = 1f;
        View v = scaled;
        while (v != null && v != anchor) {
            s *= v.getScaleX();
            v = (v.getParent() instanceof View) ? (View) v.getParent() : null;
        }
        return s <= 0f ? 1f : 1f / s;
    }

    static boolean isAncestorOf(View maybeAncestor, View child) {
        View v = child;
        while (v != null) {
            if (v == maybeAncestor) {
                return true;
            }
            v = (v.getParent() instanceof View) ? (View) v.getParent() : null;
        }
        return false;
    }

    static ViewGroup parentOf(View v) {
        return (v.getParent() instanceof ViewGroup) ? (ViewGroup) v.getParent() : null;
    }
}
