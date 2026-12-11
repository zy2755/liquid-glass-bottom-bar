/*
 * LiquidGlassDroplet.java — 液态玻璃「液滴」：跟随选中项的那一颗
 *
 * 与 pill 的差异（也是「液态」观感的正片）：
 *   • 折射带随按压进度淡入：progress=0 时只是一块 10% 底色胶囊，按住才变成透镜；
 *   • 用带色散的 LENS_DISPERSIVE（7 段采样 ⇒ 边缘彩虹分离）；
 *   • backdrop 不是纯页面，而是「页面(已模糊) + pill 材质 + 一份放大 1.1× 的标签副本」
 *     —— 液滴下看到的图标被放大折弯，正是这份副本被折射后的样子。
 *     所以液滴必须压在真实标签【之上】，且真实标签保持原尺寸，否则缩放叠加两次；
 *   • 内阴影用同一条 SDF 求 smoothstep 衰减，而不是描边伪造；
 *   • 折射带宽按内容实际留白夹取（h×0.18 上限），否则扁平液滴会啃掉图标顶部。
 *
 * 液滴只做「绘制」，位移/形变/进度由 LiquidGlassController 每帧写入。
 */
package com.example.liquidglass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;

public final class LiquidGlassDroplet extends View {

    private WeakReference<View> mPagerRef;
    private WeakReference<ViewGroup> mTabRowRef;
    private WeakReference<View> mPillRef;
    private final GlassConfig mCfg;
    private int mPad;

    private final RenderNode mNode = new RenderNode("glassDroplet");
    /** 先模糊的页面层，清晰的标签副本叠在它上面。 */
    private final RenderNode mBackdropNode = new RenderNode("glassDropletBackdrop");
    private RenderEffect mBackdropEffect;
    private RuntimeShader mLens;
    private RuntimeShader mInnerShader;

    private final Paint mWash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPressTint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHighlight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mInnerShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPillSurface = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mClip = new Path();

    private final int[] mTmp = new int[2];
    private final int[] mSelf = new int[2];
    private final int[] mSrc = new int[2];

    private float mProgress;

    public LiquidGlassDroplet(Context ctx, View pager, ViewGroup tabRow, GlassConfig cfg) {
        super(ctx);
        mPagerRef = new WeakReference<>(pager);
        mTabRowRef = new WeakReference<>(tabRow);
        mCfg = cfg;
        mPad = Math.round(cfg.dropAmountDp() * cfg.density) + Math.round(cfg.density * 4f);

        if (Build.VERSION.SDK_INT >= GlassParams.LENS_MIN_SDK) {
            try {
                mLens = new RuntimeShader(GlassShaders.LENS_DISPERSIVE);
                mInnerShader = new RuntimeShader(GlassShaders.INNER_SHADOW);
            } catch (Throwable t) {
                mLens = null;
            }
        }
        rebuildBackdropEffect();
        setTheme(cfg.night);
        mPressTint.setColor(GlassParams.PRESS_TINT);
        mHighlight.setStyle(Paint.Style.STROKE);
        mHighlight.setStrokeWidth(cfg.density);
        mInnerShadow.setStyle(Paint.Style.FILL);
        setWillNotDraw(false);
    }

    /** 调参后重算派生量：外扩、模糊/饱和效果、描边色。 */
    public void rebind() {
        mPad = Math.round(mCfg.dropAmountDp() * mCfg.density) + Math.round(mCfg.density * 4f);
        rebuildBackdropEffect();
        mHighlight.setStrokeWidth(mCfg.px(mCfg.rimWidthDp));
        setTheme(mCfg.night);
        requestLayout();
        invalidate();
    }

    private void rebuildBackdropEffect() {
        if (Build.VERSION.SDK_INT < GlassParams.LENS_MIN_SDK) {
            return;
        }
        ColorMatrix sat = new ColorMatrix();
        sat.setSaturation(mCfg.dropSaturation);
        RenderEffect saturate = RenderEffect.createColorFilterEffect(
                new ColorMatrixColorFilter(sat));
        float blur = mCfg.dropBlurDp * mCfg.density;
        mBackdropEffect = RenderEffect.createBlurEffect(
                blur, blur, saturate, Shader.TileMode.CLAMP);
    }

    /** 换绑折射来源（页面容器）。 */
    public void setBackdropView(View backdrop) {
        mPagerRef = new WeakReference<>(backdrop);
        invalidate();
    }

    /** 传入 pill 视图，液滴会把它的材质原样垫进自己的 backdrop 下方。 */
    public void setPill(View pill) {
        mPillRef = new WeakReference<>(pill);
    }

    /** 宿主重建底栏时换绑标签行。 */
    public void setTabRow(ViewGroup tabRow) {
        mTabRowRef = new WeakReference<>(tabRow);
        invalidate();
    }

    /** 0..1 按压进度，来自控制器的 press 弹簧。 */
    public void setProgress(float p) {
        if (mProgress != p) {
            mProgress = p;
            invalidate();
        }
    }

    /** translationX 位移不会触发重绘，需要显式重捕获，否则折射会冻住。 */
    public void refresh() {
        if (mProgress > 0.01f) {
            invalidate();
        }
    }

    public void setTheme(boolean night) {
        mPillSurface.setColor(mCfg.surfaceColor());
        mWash.setColor(mCfg.washColor());
        mHighlight.setColor(mCfg.rimColor());
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(
                MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY
                        ? MeasureSpec.getSize(widthSpec) : 0,
                MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY
                        ? MeasureSpec.getSize(heightSpec) : 0);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        mClip.reset();
        float r = h * 0.5f;
        mClip.addRoundRect(0, 0, w, h, r, r, Path.Direction.CW);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float radius = h * 0.5f;
        float p = mProgress;

        boolean drewLens = false;
        if (mLens != null && p > 0.01f && canvas.isHardwareAccelerated()) {
            try {
                drewLens = drawLens(canvas, w, h, radius, p);
            } catch (Throwable t) {
                mLens = null;
            }
        }
        if (!drewLens) {
            drawSurfaceTints(canvas, 0f, 0f, w, h, radius, p);
            drawRestingTab(canvas);
        }
        if (p > 0f) {
            mHighlight.setAlpha(Math.round(0x1F * p));
            float half = mHighlight.getStrokeWidth() * 0.5f;
            canvas.drawRoundRect(half, half, w - half, h - half,
                    radius - half, radius - half, mHighlight);

            float inner = mCfg.innerShadowDp * mCfg.density * p;
            if (inner > 0.5f && mInnerShader != null && canvas.isHardwareAccelerated()) {
                mInnerShader.setFloatUniform("size", w, h);
                mInnerShader.setFloatUniform("radius", radius);
                mInnerShader.setFloatUniform("blur", inner);
                mInnerShader.setFloatUniform("alpha", mCfg.innerShadowAlpha * p);
                mInnerShadow.setShader(mInnerShader);
                mInnerShadow.setAlpha(255);
                canvas.drawRoundRect(0, 0, w, h, radius, radius, mInnerShadow);
            }
        }
    }

    private void drawSurfaceTints(Canvas canvas, float left, float top,
                                  float right, float bottom, float radius, float p) {
        // 同等不透明度下黑色比白色更「重」，浅色 capsule 只用一半。
        int restingAlpha = mCfg.night ? 0x1A : 0x0D;
        int washAlpha = Math.round(restingAlpha * (1f - p));
        if (washAlpha > 0) {
            mWash.setAlpha(washAlpha);
            canvas.drawRoundRect(left, top, right, bottom, radius, radius, mWash);
        }
        int pressAlpha = Math.round(0x08 * p);
        if (pressAlpha > 0) {
            mPressTint.setAlpha(pressAlpha);
            canvas.drawRoundRect(left, top, right, bottom, radius, radius, mPressTint);
        }
    }

    /** 兜底路径：把当前标签重画一层，避免胶囊改变图标/文字颜色。 */
    private void drawRestingTab(Canvas canvas) {
        ViewGroup tabRow = mTabRowRef.get();
        if (tabRow == null) {
            return;
        }
        View tab = selectedTab(tabRow);
        if (tab == null || tab.getVisibility() != VISIBLE
                || !ViewGeometry.unscaledScreenPos(this, mSelf)
                || !ViewGeometry.unscaledScreenPos(tab, mSrc)) {
            return;
        }
        int save = canvas.save();
        canvas.translate(mSrc[0] - mSelf[0], mSrc[1] - mSelf[1]);
        tab.draw(canvas);
        canvas.restoreToCount(save);
    }

    private static View selectedTab(ViewGroup row) {
        View fallback = null;
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            if (child.getVisibility() != VISIBLE) {
                continue;
            }
            if (child.isSelected()) {
                return child;
            }
            if (fallback == null) {
                fallback = child;
            }
        }
        return fallback;
    }

    private void recordBlurredBackdrop(int nw, int nh, int[] self) {
        View pager = mPagerRef.get();
        if (pager == null) {
            return;
        }
        mBackdropNode.setPosition(0, 0, nw, nh);
        RecordingCanvas c = mBackdropNode.beginRecording(nw, nh);
        try {
            BackdropCapture.draw(c, pager, mCfg.pageColor(),
                    self[0] - mPad, self[1] - mPad, nw, nh);
        } finally {
            mBackdropNode.endRecording();
        }
        mBackdropNode.setRenderEffect(mBackdropEffect);
    }

    /** 合成液滴的输入：模糊页面 → pill 材质 → 表面色 → 放大 1.1× 的标签副本。 */
    private void paintBackdrop(Canvas c, int nw, int nh, int[] self,
                               float p, float viewScale) {
        ViewGroup tabRow = mTabRowRef.get();
        int[] src = mSrc;

        // 尺度补偿放在「合成被效果处理过的节点」这一步，而不是录源的时候：
        // 否则液滴放大时 4dp 模糊会跟着变成 4dp×scale。
        int pageSave = c.save();
        if (Math.abs(viewScale - 1f) > 0.001f) {
            c.scale(1f / viewScale, 1f / viewScale, nw * 0.5f, nh * 0.5f);
        }
        c.drawRenderNode(mBackdropNode);
        c.restoreToCount(pageSave);

        float radius = (nh - mPad * 2) * 0.5f;
        c.drawRoundRect(mPad, mPad, nw - mPad, nh - mPad, radius, radius, mPillSurface);

        View pill = mPillRef.get();
        if (tabRow != null && ViewGeometry.unscaledScreenPos(tabRow, src)) {
            int save = c.save();
            if (Math.abs(viewScale - 1f) > 0.001f) {
                c.scale(1f / viewScale, 1f / viewScale, nw * 0.5f, nh * 0.5f);
            }
            c.translate(mPad - (self[0] - src[0]), mPad - (self[1] - src[1]));
            if (pill instanceof LiquidGlassSurface
                    && ViewGeometry.unscaledScreenPos(pill, mTmp)) {
                int ps = c.save();
                c.translate(mTmp[0] - src[0], mTmp[1] - src[1]);
                ((LiquidGlassSurface) pill).drawEmbedded(c);
                c.restoreToCount(ps);
            }
            c.restoreToCount(save);
        }

        // 表面色在标签副本之下：去掉「按下变深、松手变浅」的颜色跳变。
        drawSurfaceTints(c, mPad, mPad, nw - mPad, nh - mPad, radius, p);

        if (tabRow != null && ViewGeometry.unscaledScreenPos(tabRow, src)) {
            int save = c.save();
            if (Math.abs(viewScale - 1f) > 0.001f) {
                c.scale(1f / viewScale, 1f / viewScale, nw * 0.5f, nh * 0.5f);
            }
            c.translate(mPad - (self[0] - src[0]), mPad - (self[1] - src[1]));
            float scale = 1f + mCfg.tabZoom * p;
            for (int i = 0; i < tabRow.getChildCount(); i++) {
                View tab = tabRow.getChildAt(i);
                if (tab.getVisibility() != VISIBLE) {
                    continue;
                }
                int ts = c.save();
                // 每个标签围绕【自身中心】缩放。整行围绕同一点缩放会把远处标签推走、
                // 近处标签吹大 —— 那就是「用力过猛」的来源。
                c.scale(scale, scale,
                        tab.getLeft() + tab.getWidth() * 0.5f,
                        tab.getTop() + tab.getHeight() * 0.5f);
                c.translate(tab.getLeft(), tab.getTop());
                tab.draw(c);
                c.restoreToCount(ts);
            }
            c.restoreToCount(save);
        }
    }

    private boolean drawLens(Canvas canvas, int w, int h, float radius, float p) {
        View pager = mPagerRef.get();
        ViewGroup tabRow = mTabRowRef.get();
        if (pager == null) {
            return false;
        }
        int nw = w + mPad * 2;
        int nh = h + mPad * 2;
        mNode.setPosition(0, 0, nw, nh);

        int[] self = mSelf;
        if (!ViewGeometry.unscaledScreenPos(this, self)) {
            return false;
        }
        float viewScale = ViewGeometry.cumulativeScale(this);
        recordBlurredBackdrop(nw, nh, self);

        RecordingCanvas rc = mNode.beginRecording(nw, nh);
        try {
            paintBackdrop(rc, nw, nh, self, p, viewScale);
        } finally {
            mNode.endRecording();
        }

        mLens.setFloatUniform("size", w, h);
        mLens.setFloatUniform("offset", -mPad, -mPad);
        mLens.setFloatUniform("cornerRadii", radius, radius, radius, radius);

        // 折射带宽：以内容实际留白夹取，上限是原始 10dp 设定。
        float band = mCfg.dropRefractionDp * mCfg.density;
        float half = contentHalfHeight(tabRow);
        if (half > 0f) {
            float scale = ViewGeometry.cumulativeScale(this);
            float contentSafe = Math.max(0f,
                    h * 0.5f - half * (1f + mCfg.tabZoom * p) / scale);
            float preferred = Math.min(band, h * mCfg.refractionFraction);
            band = Math.min(band, Math.max(contentSafe, preferred));
        } else {
            band = Math.min(band, h * mCfg.refractionFraction);
        }
        mLens.setFloatUniform("refractionHeight", band * p);
        mLens.setFloatUniform("refractionAmount", -band * mCfg.dropAmountRatio * p);
        // depthEffect 会把 normalize(centeredCoord) 加进梯度；在这么扁的液滴上
        // 中间附近摆动过猛，会在折射带边界画出一圈可见环。原版也置 0。
        mLens.setFloatUniform("depthEffect", mCfg.depthEffect ? 1f : 0f);
        mLens.setFloatUniform("chromaticAberration", mCfg.aberration);
        mNode.setRenderEffect(
                RenderEffect.createRuntimeShaderEffect(mLens, "content"));

        canvas.save();
        canvas.clipPath(mClip);
        canvas.translate(-mPad, -mPad);
        canvas.drawRenderNode(mNode);
        canvas.restore();
        return true;
    }

    /** 标签行里最高的可见内容，用于把折射带限制在留白内。 */
    private static float contentHalfHeight(ViewGroup tabRow) {
        if (tabRow == null) {
            return 0f;
        }
        float max = 0f;
        for (int i = 0; i < tabRow.getChildCount(); i++) {
            View tab = tabRow.getChildAt(i);
            if (tab.getVisibility() != VISIBLE) {
                continue;
            }
            max = Math.max(max, measureContent(tab));
        }
        return max * 0.5f;
    }

    /** 取子树中最大的可见高度；QQ 首Child 可能是布局壳而非内容。 */
    private static float measureContent(View v) {
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            float best = 0f;
            for (int i = 0; i < g.getChildCount(); i++) {
                View child = g.getChildAt(i);
                if (child.getVisibility() == VISIBLE) {
                    best = Math.max(best, measureContent(child));
                }
            }
            if (best > 0f) {
                return best;
            }
        }
        return Math.max(0f, v.getHeight());
    }
}
