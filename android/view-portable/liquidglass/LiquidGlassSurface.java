/*
 * LiquidGlassSurface.java — 液态玻璃「本体」（那颗 pill）
 *
 * 一个 View 里的完整管线（顺序即结论，不要重排）：
 *   ① 捕获：把内容层「本帧的 display list」录进一块超出自身 refractionAmount 的
 *      离屏 RenderNode（透镜要采样自己边界之外的像素，不放大捕获框就会在边缘出现
 *       Clamp 拉伸带）。
 *   ② 效果链：saturate(1.5) → blur(4dp) → runtimeShader(圆角矩形 SDF 折射)。
 *      注意 blur 的输入是 saturate，折射的输入是 blur —— createChainEffect 的
 *      第一个参数是「后画的」，写反会得到不折射的玻璃。
 *   ③ 表面：clip 到胶囊后叠一层 40% surfaceContainer 垫色（可读性靠它，不靠糊）。
 *   ④ 高光：1dp 白色描边（iosIndicatorSpecular）。
 *   ⑤ 交互高光：按压进度驱动的 PLUS 混合白 wash + 跟随液滴的 AGSL 辉光。
 *
 * 版本退化：
 *   Android 13+ 全量；Android 12 有 ①②③④（没有折弯边）；12 以下交给调用方的
 *   CPU 磨砂路径或纯半透明。任何一步抛异常都只关掉玻璃，保留半透明底。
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
import android.view.ViewTreeObserver;

import java.lang.ref.WeakReference;

public final class LiquidGlassSurface extends View {

    private WeakReference<View> mBackdropRef;
    private final GlassConfig mCfg;
    private int mPad;

    private final RenderNode mNode = new RenderNode("liquidGlass");
    /** 被液滴复用时的第二份显示列表，避免和自身绘制互相踩。 */
    private final RenderNode mEmbeddedNode = new RenderNode("liquidGlassEmbedded");

    private final int[] mSelf = new int[2];
    private final int[] mProbe = new int[2];
    private final int[] mCapturedAt = new int[2];
    private float mCapturedScale;
    private boolean mCaptured;
    private boolean mRecapturedLastFrame;

    private RuntimeShader mLens;
    private RuntimeShader mHighlightShader;
    private RenderEffect mChain;
    private String mChainKey = "";
    private RenderEffect mSaturate;

    private final Paint mSurfacePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBloom = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mWashPlus = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mClip = new Path();

    private boolean mSupported = true;
    private float mInteraction;
    private float mInteractionX;

    public LiquidGlassSurface(Context ctx, View backdrop, GlassConfig cfg) {
        super(ctx);
        mBackdropRef = new WeakReference<>(backdrop);
        mCfg = cfg;
        // 透镜在自身边界外采样，所以捕获框四周各放大一个折射量。
        mPad = Math.round(cfg.refractionDp * cfg.density);

        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(cfg.saturation);
        mSaturate = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(cm));

        if (Build.VERSION.SDK_INT >= GlassParams.LENS_MIN_SDK) {
            try {
                mLens = new RuntimeShader(GlassShaders.LENS);
                mHighlightShader = new RuntimeShader(GlassShaders.HIGHLIGHT);
            } catch (Throwable t) {
                mLens = null;   // 仍然是磨砂，只是边缘不折弯
            }
        }
        setTheme(cfg.night);
        setWillNotDraw(false);
    }

    /** 调参后重算与尺寸无关的派生量（折射外扩、饱和、垫色）。 */
    public void rebind() {
        mPad = Math.round(mCfg.refractionDp * mCfg.density);
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(mCfg.saturation);
        mSaturate = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(cm));
        mChainKey = "";
        setTheme(mCfg.night);
        requestLayout();
        invalidate();
    }

    /** 换绑折射来源（页面容器）。 */
    public void setBackdropView(View backdrop) {
        mBackdropRef = new WeakReference<>(backdrop);
        mCaptured = false;
        invalidate();
    }

    /** 深/浅色：垫色 + 边缘高光。 */
    public void setTheme(boolean night) {
        mSurfacePaint.setColor(mCfg.surfaceColor());
        mHighlightPaint.setStyle(Paint.Style.STROKE);
        mHighlightPaint.setStrokeWidth(mCfg.px(mCfg.rimWidthDp));
        mHighlightPaint.setColor(mCfg.rimColor());
        invalidate();
    }

    /** 按压进度与辉光中心（本视图坐标），由控制器每帧写入。 */
    public void setInteraction(float progress, float centreX) {
        if (mInteraction != progress || mInteractionX != centreX) {
            mInteraction = progress;
            invalidate();
        }
    }

    public boolean hasLens() {
        return mLens != null;
    }

    /** 作为液滴 backdrop 的一部分被绘制（KernelSU 的 embedded backdrop）。 */
    public void drawEmbedded(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        ViewGeometry.unscaledScreenPos(this, mSelf);
        drawPanel(canvas, w, h, h * 0.5f, mEmbeddedNode, mSelf, 1f);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        // 宿主按内容宽度给 EXACTLY；AT_MOST 时报 0，避免把宿主撑到全屏高。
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
        mCaptured = true;
        ViewGeometry.unscaledScreenPos(this, mCapturedAt);
        mCapturedScale = ViewGeometry.cumulativeScale(this);
        drawPanel(canvas, w, h, h * 0.5f, mNode, mCapturedAt, mCapturedScale);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnDrawListener(mStaleCheck);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnDrawListener(mStaleCheck);
        super.onDetachedFromWindow();
    }

    /**
     * 只在捕获真的过期时重录。
     *
     * <p>否则「静止页面」也会每帧 invalidate → 每帧要下一帧 → 满帧空转。
     * 脏标记由内容层每次 invalidate 抬起、每次绘制清零；但清零的人可能不是系统
     * （有人手工驱动绘制树），所以「本帧不是我们主动要来的」也算变化。
     */
    private final ViewTreeObserver.OnDrawListener mStaleCheck = () -> {
        if (backdropStale()) {
            invalidate();
        }
    };

    private boolean backdropStale() {
        View pager = mBackdropRef.get();
        if (!mSupported || pager == null || getWidth() <= 0 || getHeight() <= 0
                || !isShown() || getAlpha() == 0f || !pager.isShown()) {
            mCaptured = false;
            mRecapturedLastFrame = false;
            return false;
        }
        boolean stale = !mCaptured || !mRecapturedLastFrame || pager.isDirty();
        if (!stale) {
            ViewGeometry.unscaledScreenPos(this, mProbe);
            stale = mProbe[0] != mCapturedAt[0] || mProbe[1] != mCapturedAt[1]
                    || ViewGeometry.cumulativeScale(this) != mCapturedScale;
        }
        mRecapturedLastFrame = stale;
        return stale;
    }

    private void drawPanel(Canvas canvas, int w, int h, float radius,
                           RenderNode node, int[] self, float captureScale) {
        if (mSupported && canvas.isHardwareAccelerated()) {
            try {
                drawGlass(canvas, w, h, radius, node, self, captureScale);
            } catch (Throwable t) {
                mSupported = false;   // 出过一次问题就永久退回半透明
            }
        }
        // 垫色与描边盖在折射之上 —— 真正保证文字可读的是这两层。
        canvas.drawRoundRect(0, 0, w, h, radius, radius, mSurfacePaint);
        drawInteractiveHighlight(canvas, w, h, radius);
        float half = mHighlightPaint.getStrokeWidth() * 0.5f;
        canvas.drawRoundRect(half, half, w - half, h - half,
                radius - half, radius - half, mHighlightPaint);
    }

    private void drawInteractiveHighlight(Canvas canvas, int w, int h, float radius) {
        float p = mInteraction;
        if (p <= 0.01f) {
            return;
        }
        int save = canvas.save();
        canvas.clipPath(mClip);
        // Paint 颜色进 Skia 时已预乘，这里 alpha 直接按 6%×progress 给。
        mWashPlus.setColor(0xFFFFFFFF);
        mWashPlus.setAlpha(Math.round(0x0F * p));
        mWashPlus.setBlendMode(android.graphics.BlendMode.PLUS);
        canvas.drawRect(0, 0, w, h, mWashPlus);

        if (mHighlightShader != null) {
            mHighlightShader.setFloatUniform("size", w, h);
            mHighlightShader.setFloatUniform("alpha", 0.12f * p);
            mHighlightShader.setFloatUniform("radius", Math.min(w, h) * 1.2f);
            mHighlightShader.setFloatUniform("position",
                    Math.max(0f, Math.min(mInteractionX, w)), h * 0.5f);
            mBloom.setShader(mHighlightShader);
            mBloom.setBlendMode(android.graphics.BlendMode.PLUS);
            canvas.drawRect(0, 0, w, h, mBloom);
        }
        canvas.restoreToCount(save);
    }

    private void drawGlass(Canvas canvas, int w, int h, float radius,
                           RenderNode node, int[] self, float captureScale) {
        View pager = mBackdropRef.get();
        if (pager == null || pager.getWidth() <= 0) {
            return;
        }
        int nw = w + mPad * 2;
        int nh = h + mPad * 2;
        node.setPosition(0, 0, nw, nh);

        RecordingCanvas rc = node.beginRecording(nw, nh);
        try {
            // 除掉自身与全部祖先的缩放，否则捕获到的是「被放大过的屏幕内容」。
            if (Math.abs(captureScale - 1f) > 0.001f) {
                rc.scale(1f / captureScale, 1f / captureScale, nw * 0.5f, nh * 0.5f);
            }
            BackdropCapture.draw(rc, pager, mCfg.pageColor(),
                    self[0] - mPad, self[1] - mPad, nw, nh);
        } finally {
            node.endRecording();
        }

        // 着色器 uniform 每帧刷新（很便宜），效果链只在关键参数变化时重建。
        float refr = mCfg.refractionDp * mCfg.density;
        if (mLens != null) {
            mLens.setFloatUniform("size", w, h);
            mLens.setFloatUniform("offset", -mPad, -mPad);
            mLens.setFloatUniform("cornerRadii", radius, radius, radius, radius);
            mLens.setFloatUniform("refractionHeight", refr);
            // 原版这里传负值：位移沿梯度反方向。
            mLens.setFloatUniform("refractionAmount", -refr);
            mLens.setFloatUniform("depthEffect", mCfg.depthEffect ? 1f : 0f);
        }
        String key = w + "x" + h + "|" + refr + "|" + mCfg.blurDp + "|" + mCfg.saturation;
        if (mChain == null || !key.equals(mChainKey)) {
            float blur = mCfg.blurDp * mCfg.density;
            RenderEffect frost = RenderEffect.createBlurEffect(blur, blur, mSaturate,
                    Shader.TileMode.CLAMP);
            mChain = mLens != null
                    ? RenderEffect.createChainEffect(
                            RenderEffect.createRuntimeShaderEffect(mLens, "content"), frost)
                    : frost;
            mChainKey = key;
        }
        node.setRenderEffect(mChain);

        canvas.save();
        canvas.clipPath(mClip);
        canvas.translate(-mPad, -mPad);
        canvas.drawRenderNode(node);
        canvas.restore();
    }
}
