/*
 * BackdropCapture.java — 「玻璃背后到底是什么」的取材器。
 *
 * 液态玻璃之所以比毛玻璃贵，是因为它折射的是当前页面的真实内容：切页即变、
 * 滑动时液滴经过哪里就把哪里折弯。做法不是截图（截图会漏掉未提交的帧、也无法
 * 跟随滚动），而是在本帧把内容层重新「交」进一块离屏 RenderNode 的 display list。
 *
 * 两条路径：
 *   1) 反射 ViewGroup.drawChild —— 内容已经画过一遍，display list 还在，
 *      drawChild 只是把这份 list 交给画布，开销近乎为零（首选）。
 *   2) view.draw(canvas) —— 重新跑一遍内容的绘制代码（兜底）。
 *      宿主若有自定义 ViewGroup 在 dispatchDraw 里再录一个 RenderNode，
 *      路径 2 会让整屏被判为脏区，代价是全屏重绘；真机上遇到过这种坑。
 *
 * 先铺一层页面底色：捕获框比内容大（液滴会溢出到屏幕外），空白处若不填色，
 * 透明黑经 blur 会变成实心黑块。
 */
package com.example.liquidglass;

import android.graphics.Canvas;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Method;

final class BackdropCapture {

    private static Method sDrawChild;
    private static boolean sDrawChildResolved;

    private static final int[] sPos = new int[2];
    private static final Rect sVisible = new Rect();
    private static final Object[] sArgs = new Object[3];

    private BackdropCapture() {
    }

    /**
     * 把 {@code content} 中落在屏幕矩形 (left,top,width,height) 内的部分画到画布原点。
     *
     * @param fallbackColor 底色（0xFFRRGGBB）
     */
    static void draw(RecordingCanvas c, View content, int fallbackColor,
                     int left, int top, int width, int height) {
        c.drawColor(fallbackColor);
        if (!(content instanceof ViewGroup)) {
            redraw(c, content, left, top, width, height);
            return;
        }
        ViewGroup group = (ViewGroup) content;
        Method drawChild = drawChild();
        if (drawChild != null) {
            try {
                drawRecorded(c, group, drawChild, left, top, width, height);
                return;
            } catch (Throwable t) {
                sDrawChild = null;   // 反射失败一次就会一直失败
            }
        }
        redraw(c, group, left, top, width, height);
    }

    private static boolean drawRecorded(Canvas c, ViewGroup group, Method drawChild,
                                        int left, int top, int width, int height)
            throws ReflectiveOperationException {
        ViewGeometry.unscaledScreenPos(group, sPos);
        float ox = sPos[0] - group.getScrollX() - left;
        float oy = sPos[1] - group.getScrollY() - top;
        float cl = -ox;
        float ct = -oy;
        float cr = cl + width;
        float cb = ct + height;
        sArgs[0] = c;
        sArgs[2] = group.getDrawingTime();
        int save = c.save();
        try {
            c.translate(ox, oy);
            c.clipRect(cl, ct, cr, cb);
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child.getVisibility() != View.VISIBLE) {
                    continue;
                }
                float xl = child.getLeft() + child.getTranslationX();
                float yt = child.getTop() + child.getTranslationY();
                if (xl >= cr || yt >= cb || xl + child.getWidth() <= cl
                        || yt + child.getHeight() <= ct) {
                    continue;
                }
                if (child.getAnimation() != null) {
                    // drawChild 会顺带推进 legacy Animation，而本帧已经推进过了。
                    int s = c.save();
                    c.translate(xl, yt);
                    child.draw(c);
                    c.restoreToCount(s);
                } else {
                    sArgs[1] = child;
                    drawChild.invoke(group, sArgs);
                }
            }
        } finally {
            c.restoreToCount(save);
            sArgs[0] = null;
            sArgs[1] = null;
            sArgs[2] = null;
        }
        return true;
    }

    private static void redraw(Canvas c, View content, int left, int top,
                               int width, int height) {
        int save = c.save();
        c.translate(left * -1f, top * -1f);
        c.clipRect(0, 0, width, height);
        content.draw(c);
        c.restoreToCount(save);
    }

    private static Method drawChild() {
        if (!sDrawChildResolved) {
            sDrawChildResolved = true;
            try {
                Method m = ViewGroup.class.getDeclaredMethod("drawChild",
                        Canvas.class, View.class, long.class);
                m.setAccessible(true);
                sDrawChild = m;
            } catch (Throwable t) {
                sDrawChild = null;
            }
        }
        return sDrawChild;
    }
}
