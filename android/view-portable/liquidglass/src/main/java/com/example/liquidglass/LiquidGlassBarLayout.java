/*
 * LiquidGlassBarLayout.java — 把三层装在一起的「一行代码接入」容器
 *
 * 层次（自下而上）：
 *   ① LiquidGlassSurface   玻璃 pill（折射来源 = setBackdrop() 给的内容层）
 *   ② 宿主自己的标签行      背景被清空，红点/未读数/图标渐变/长按菜单完全不动
 *   ③ LiquidGlassDroplet   液滴，压在真实标签【之上】
 *
 * 这正是逆向目标里「布局手术」的等价物：模块版靠 Hook 把宿主的底栏搬进这个容器；
 * 自己的 App 直接用它就不需要任何 Hook。
 *
 * XML 接入（属性都是可选的，未写的走默认值）：
 *   <com.example.liquidglass.LiquidGlassBarLayout
 *       android:id="@+id/glass_bar"
 *       android:layout_width="match_parent"
 *       android:layout_height="wrap_content"
 *       android:layout_gravity="bottom"
 *       app:lgb_barHeight="56"
 *       app:lgb_bottomOffset="12"
 *       app:lgb_refraction="24"
 *       app:lgb_blur="4"
 *       app:lgb_saturation="1.5"
 *       app:lgb_dropRefraction="10"
 *       app:lgb_aberration="0.5"
 *       app:lgb_tabZoom="0.1"
 *       app:lgb_pressedScale="1.393"
 *       app:lgb_autoNight="true" />
 *
 * 代码接入：
 *   bar.setBackdrop(findViewById(R.id.pages));      // 玻璃折射谁
 *   bar.attachTabRow(findViewById(R.id.tabs));      // 哪一行是底栏
 *   bar.setOnTabSelected(i -> pager.setCurrentItem(i));
 *
 * 实时调参：GlassTuner.install(this) 之后用 adb 广播改值（见 GlassTuner 注释）。
 */
package com.example.liquidglass;

import android.content.Context;
import android.graphics.Color;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

public class LiquidGlassBarLayout extends FrameLayout {

    private LiquidGlassSurface mSurface;
    private LiquidGlassDroplet mDroplet;
    private LiquidGlassController mController;

    private View mBackdrop;
    private ViewGroup mTabRow;
    private GlassConfig mCfg;
    private LiquidGlassController.TabSelectListener mPendingListener;
    private boolean mFirstLayoutDone;

    public LiquidGlassBarLayout(Context ctx) {
        this(ctx, null);
    }

    public LiquidGlassBarLayout(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        mCfg = GlassConfig.active(ctx);
        if (attrs != null) {
            // XML 属性覆盖持久化值：宿主显式写的优先。
            mCfg = new GlassConfig(ctx, attrs);
        }
        setClipChildren(false);
        setClipToPadding(false);
        GlassConfig.addListener(mConfigListener);
    }

    private final Runnable mConfigListener = new Runnable() {
        @Override
        public void run() {
            applyConfig();
        }
    };

    /* ---------------- 对外配置 ---------------- */

    /** 拿到当前配置对象；改完记得调 applyConfig()。 */
    public GlassConfig config() {
        return mCfg;
    }

    /** 配置变更后重算几何、重绑三层（调参广播走的就是这条路）。 */
    public void applyConfig() {
        if (mSurface != null) {
            mSurface.rebind();
        }
        if (mDroplet != null) {
            mDroplet.rebind();
        }
        if (mController != null) {
            mController.rebind();
        }
        requestLayout();
    }

    /** 玻璃折射的内容层（页面容器）。attachTabRow 前后调用都可以。 */
    public void setBackdrop(View backdrop) {
        mBackdrop = backdrop;
        if (mSurface != null) {
            mSurface.setBackdropView(backdrop);
        }
        if (mDroplet != null) {
            mDroplet.setBackdropView(backdrop);
        }
    }

    /** 强制深/浅色（false=浅色）；默认跟随系统。 */
    public void setNight(boolean night) {
        mCfg.autoNight = false;
        mCfg.night = night;
        applyConfig();
    }

    /** 底栏高度与离底部抬升（dp）。 */
    public void setBarGeometry(float barHeightDp, float bottomOffsetDp) {
        mCfg.barHeightDp = barHeightDp;
        mCfg.bottomOffsetDp = bottomOffsetDp;
        requestLayout();
    }

    /**
     * 把宿主已有的标签行搬进玻璃层之上。
     *
     * <p>只清背景、只换父容器，子 View 一个不动 —— 红点、未读数、图标渐变、
     * 点击与长按都还是 App 原来那套。
     */
    public void attachTabRow(ViewGroup tabRow) {
        if (tabRow == null || tabRow == mTabRow) {
            return;
        }
        mTabRow = tabRow;
        ViewParent old = tabRow.getParent();
        if (old != this) {
            if (old instanceof ViewGroup) {
                ((ViewGroup) old).removeView(tabRow);
            }
            addView(tabRow, indexForTabRow());
        }
        tabRow.setBackgroundColor(Color.TRANSPARENT);
        ensureLayers();
    }

    public void setOnTabSelected(LiquidGlassController.TabSelectListener l) {
        mPendingListener = l;
        if (mController != null) {
            mController.setOnTabSelected(l);
        }
    }

    /** 选中项变化（App 自己的切页逻辑调用它，液滴就会弹过去）。 */
    public void setSelectedIndex(int index) {
        setSelectedIndex(index, false);
    }

    public void setSelectedIndex(int index, boolean immediate) {
        if (mController != null) {
            mController.animateToIndex(index, immediate);
        }
    }

    /* ---------------- 内部装配 ---------------- */

    private int indexForTabRow() {
        // 顺序：surface(0) → tabRow(1) → droplet(2)
        if (mSurface != null && indexOfChild(mSurface) >= 0) {
            return indexOfChild(mSurface) + 1;
        }
        return 0;
    }

    private void ensureLayers() {
        if (mSurface == null) {
            mSurface = new LiquidGlassSurface(getContext(), mBackdrop, mCfg);
            addView(mSurface, 0, new FrameLayout.LayoutParams(0, 0));
        } else {
            mSurface.setBackdropView(mBackdrop);
        }
        if (mDroplet == null) {
            mDroplet = new LiquidGlassDroplet(getContext(), mBackdrop, mTabRow, mCfg);
            addView(mDroplet);
            mDroplet.setPill(mSurface);
        } else {
            mDroplet.setTabRow(mTabRow);
            mDroplet.setBackdropView(mBackdrop);
        }
        if (mController == null) {
            mController = new LiquidGlassController(mDroplet, mSurface, this, mTabRow, mCfg);
            if (mPendingListener != null) {
                mController.setOnTabSelected(mPendingListener);
            }
        } else {
            mController.setTabRow(mTabRow);
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int hMode = MeasureSpec.getMode(heightSpec);
        int h = hMode == MeasureSpec.EXACTLY ? MeasureSpec.getSize(heightSpec) : 0;

        int barH = Math.round(mCfg.barHeightDp * mCfg.density);
        int rowW = Math.max(0, w - Math.round(mCfg.sideInsetDp * mCfg.density) * 2);
        if (mTabRow != null) {
            // 标签行与 pill 同宽（EXACTLY），行宽即 pill 宽。
            // 想「贴合内容宽度」就把 sideInsetDp 调大，或自行按内容测量后 setBarGeometry()。
            mTabRow.measure(
                    MeasureSpec.makeMeasureSpec(rowW, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(barH, MeasureSpec.AT_MOST));
            barH = Math.max(mTabRow.getMeasuredHeight(), barH);
        }
        int total = Math.max(h, barH + Math.round(mCfg.bottomOffsetDp * mCfg.density));
        setMeasuredDimension(w, total);

        if (mSurface != null) {
            mSurface.measure(
                    MeasureSpec.makeMeasureSpec(rowW, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(barH, MeasureSpec.EXACTLY));
        }
        if (mDroplet != null) {
            int count = Math.max(1, LiquidGlassController.tabCount(mTabRow));
            int dw = Math.round(rowW / (float) count)
                    + Math.round(mCfg.dropletExtraDp * mCfg.density);
            mDroplet.measure(
                    MeasureSpec.makeMeasureSpec(dw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(barH, MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int h = b - t;
        int w = r - l;
        int offset = Math.round(mCfg.bottomOffsetDp * mCfg.density);
        if (mSurface != null) {
            int sw = mSurface.getMeasuredWidth();
            int sh = mSurface.getMeasuredHeight();
            int left = (w - sw) / 2;
            int top = h - sh - offset;
            mSurface.layout(left, top, left + sw, top + sh);
        }
        if (mTabRow != null) {
            int tw = mTabRow.getMeasuredWidth();
            int th = mTabRow.getMeasuredHeight();
            int left = (w - tw) / 2;
            int top = h - th - offset
                    + (mSurface != null ? (mSurface.getMeasuredHeight() - th) / 2 : 0);
            mTabRow.layout(left, top, left + tw, top + th);
        }
        if (mDroplet != null) {
            int dw = mDroplet.getMeasuredWidth();
            int dh = mDroplet.getMeasuredHeight();
            int top = h - dh - offset;
            mDroplet.layout(0, top, dw, top + dh);
            if (!mFirstLayoutDone && mController != null) {
                // 首帧直接落位，不走弹簧（否则启动时能看到液滴从左边飞过来）。
                mController.animateToIndex(0, true);
                mFirstLayoutDone = true;
            }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        GlassConfig.removeListener(mConfigListener);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        GlassConfig.addListener(mConfigListener);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return mController != null && mController.onInterceptTouchEvent(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        return (mController != null && mController.onTouchEvent(ev))
                || super.onTouchEvent(ev);
    }
}
