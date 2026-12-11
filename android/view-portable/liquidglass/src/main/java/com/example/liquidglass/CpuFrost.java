/*
 * CpuFrost.java — Android 12 以下（没有 RenderEffect）的降级磨砂
 *
 * 思路：把内容层按 0.4 倍缩采样进 Bitmap → 三次盒式近似高斯 → 提饱和 1.08 →
 * 以 BitmapShader 铺回胶囊。用 ClockThrottle 限到约 10Hz，否则每帧一次全屏采样
 * 会把低端机拖成幻灯片。
 *
 * 这不是「液态玻璃」，只是「看起来别太突兀」的兜底：没有实时折射，就没有边缘折弯。
 * 逆向目标里的原生模糊库不可用时也是退到同类纯 Java 实现。
 */
package com.example.liquidglass;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;

final class CpuFrost {

    /** 缩采样比例：越小越快，颗粒越粗。 */
    private static final float SAMPLE_SCALE = 0.4f;
    private static final float SATURATION_BOOST = 1.08f;
    private static final int PASSES = 3;

    private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final ColorMatrixColorFilter mSaturation;
    private final Rect mSrc = new Rect();
    private Bitmap mBuf;
    private Canvas mBufCanvas;
    private long mLastSampleMs;

    CpuFrost() {
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(SATURATION_BOOST);
        mSaturation = new ColorMatrixColorFilter(cm);
        mPaint.setColorFilter(mSaturation);
    }

    /**
     * 采样并绘制 content 在屏幕矩形 (left,top,w,h) 内的部分。
     *
     * @param throttleMs 两次采样最小间隔
     * @return 本帧是否画了内容（false 时调用方应画半透明底色）
     */
    boolean drawFrost(Canvas out, View content, int left, int top, int w, int h,
                      int radiusPx, long throttleMs) {
        if (content == null || content.getWidth() <= 0 || w <= 0 || h <= 0) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (mBuf == null || now - mLastSampleMs >= throttleMs) {
            if (!sample(content, left, top, w, h)) {
                return false;
            }
            mLastSampleMs = now;
        }
        int save = out.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(0, 0, w, h, radiusPx, radiusPx, android.graphics.Path.Direction.CW);
        out.clipPath(clip);
        out.drawBitmap(mBuf, null, new Rect(0, 0, w, h), mPaint);
        out.restoreToCount(save);
        return true;
    }

    private boolean sample(View content, int left, int top, int w, int h) {
        int sw = Math.max(1, Math.round(w * SAMPLE_SCALE));
        int sh = Math.max(1, Math.round(h * SAMPLE_SCALE));
        if (mBuf == null || mBuf.getWidth() != sw || mBuf.getHeight() != sh) {
            if (mBuf != null) {
                mBuf.recycle();
            }
            mBuf = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            mBufCanvas = new Canvas(mBuf);
        }
        int[] pos = new int[2];
        content.getLocationOnScreen(pos);
        mBufCanvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR);
        int save = mBufCanvas.save();
        mBufCanvas.scale(SAMPLE_SCALE, SAMPLE_SCALE);
        mBufCanvas.translate(pos[0] - left, pos[1] - top);
        try {
            content.draw(mBufCanvas);
        } catch (Throwable t) {
            mBufCanvas.restoreToCount(save);
            return false;
        }
        mBufCanvas.restoreToCount(save);
        boxBlur(mBuf, PASSES, Math.max(1, Math.round(4 * SAMPLE_SCALE * 3)));
        return true;
    }

    /** 三次盒式滤波 ≈ 高斯；整数实现、零依赖。 */
    static void boxBlur(Bitmap bmp, int passes, int radius) {
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        int[] cur = new int[w * h];
        int[] tmp = new int[w * h];
        bmp.getPixels(cur, 0, w, 0, 0, w, h);
        for (int p = 0; p < passes; p++) {
            boxH(cur, tmp, w, h, radius);
            boxV(tmp, cur, w, h, radius);
        }
        bmp.setPixels(cur, 0, w, 0, 0, w, h);
    }

    private static void boxH(int[] src, int[] dst, int w, int h, int r) {
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int a = 0, rr = 0, gg = 0, bb = 0, n = 0;
                for (int k = -r; k <= r; k++) {
                    int sx = clampi(x + k, 0, w - 1);
                    int c = src[row + sx];
                    a += (c >>> 24) & 0xFF;
                    rr += (c >> 16) & 0xFF;
                    gg += (c >> 8) & 0xFF;
                    bb += c & 0xFF;
                    n++;
                }
                dst[row + x] = (a / n << 24) | (rr / n << 16) | (gg / n << 8) | bb / n;
            }
        }
    }

    private static void boxV(int[] src, int[] dst, int w, int h, int r) {
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                int a = 0, rr = 0, gg = 0, bb = 0, n = 0;
                for (int k = -r; k <= r; k++) {
                    int sy = clampi(y + k, 0, h - 1);
                    int c = src[sy * w + x];
                    a += (c >>> 24) & 0xFF;
                    rr += (c >> 16) & 0xFF;
                    gg += (c >> 8) & 0xFF;
                    bb += c & 0xFF;
                    n++;
                }
                dst[y * w + x] = (a / n << 24) | (rr / n << 16) | (gg / n << 8) | bb / n;
            }
        }
    }

    private static int clampi(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
