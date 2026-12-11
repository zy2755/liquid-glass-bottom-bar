/*
 * LiquidGlassController.java — 五路弹簧 + 手势，把「液」的物理装进 View
 *
 * 五个互相独立的弹簧（阻尼比 / 刚度）：
 *   value    1.0 / 1000  位置，单位是「标签」而不是像素 ⇒ 密度无关
 *   velocity 0.5 / 300   归一化速度 ⇒ 驱动横向拉伸 / 纵向压缩
 *   press    1.0 / 1000  按压进度 ⇒ 驱动折射带、色散、内阴影、高光、底色淡入
 *   scaleX   0.6 / 250   横向缩放（按住 78/56）
 *   scaleY   0.7 / 250   纵向缩放
 *
 * 两条决定手感、也最容易被抄错的细节：
 *   1) 速度对「位置」求导并按 (标签数-1) 归一化，不是对像素求导；
 *   2) release() 先等液滴接近目标（剩余距离 < 总距离 × 0.025）才开始回缩缩放，
 *      这样一次甩动读起来是「一个连贯动作」，而不是「滑动 + 单独缩回」。
 *
 * 点击切换走的是同一条路径（press → move → release），和拖拽完全一致。
 */
package com.example.liquidglass;

import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;

public final class LiquidGlassController {

    /** 液滴落到某个标签上后，由宿主去真正切页。 */
    public interface TabSelectListener {
        void onTabSelected(int index);
    }

    private final WeakReference<View> mDropletRef;
    private final WeakReference<View> mPillRef;
    private final WeakReference<View> mHostRef;
    private WeakReference<ViewGroup> mTabRowRef;
    private final float mTouchSlop;
    private final GlassConfig mCfg;
    private String mSpringKey = "";

    private Spring mValue;
    private Spring mVelocity;
    private Spring mPress;
    private Spring mScaleX;
    private Spring mScaleY;

    private float mDownX;
    private float mDownY;
    private float mDragStartValue;
    private boolean mDragging;
    private boolean mReleasePending;

    private long mLastFrameNs;
    private boolean mFrameScheduled;

    private long mLastSampleMs;
    private float mLastSampleValue;

    private TabSelectListener mListener;

    public LiquidGlassController(View droplet, View pill, View host,
                                ViewGroup tabRow, GlassConfig cfg) {
        mDropletRef = new WeakReference<>(droplet);
        mPillRef = new WeakReference<>(pill);
        mHostRef = new WeakReference<>(host);
        mTabRowRef = new WeakReference<>(tabRow);
        mTouchSlop = ViewConfiguration.get(droplet.getContext()).getScaledTouchSlop();
        mCfg = cfg;
        mValue = new Spring(cfg.valueDamping, cfg.valueStiffness, 0.001f, 0f);
        mVelocity = new Spring(cfg.velocityDamping, cfg.velocityStiffness, 0.01f, 0f);
        mPress = new Spring(cfg.pressDamping, cfg.pressStiffness, 0.001f, 0f);
        mScaleX = new Spring(cfg.scaleX_Damping, cfg.scaleX_Stiffness, 0.001f, 1f);
        mScaleY = new Spring(cfg.scaleY_Damping, cfg.scaleY_Stiffness, 0.001f, 1f);
        mSpringKey = springKey();
    }

    private String springKey() {
        return mCfg.valueDamping + "/" + mCfg.valueStiffness + "/"
                + mCfg.velocityDamping + "/" + mCfg.velocityStiffness + "/"
                + mCfg.pressDamping + "/" + mCfg.pressStiffness + "/"
                + mCfg.scaleX_Damping + "/" + mCfg.scaleX_Stiffness + "/"
                + mCfg.scaleY_Damping + "/" + mCfg.scaleY_Stiffness;
    }

    /** 调参后：弹簧参数变了就换对象，但保留当前值与目标，避免视觉跳变。 */
    public void rebind() {
        String key = springKey();
        if (!key.equals(mSpringKey)) {
            mSpringKey = key;
            mValue = keep(mValue, new Spring(mCfg.valueDamping, mCfg.valueStiffness,
                    0.001f, mValue.value()));
            mVelocity = keep(mVelocity, new Spring(mCfg.velocityDamping,
                    mCfg.velocityStiffness, 0.01f, mVelocity.value()));
            mPress = keep(mPress, new Spring(mCfg.pressDamping, mCfg.pressStiffness,
                    0.001f, mPress.value()));
            mScaleX = keep(mScaleX, new Spring(mCfg.scaleX_Damping, mCfg.scaleX_Stiffness,
                    0.001f, mScaleX.value()));
            mScaleY = keep(mScaleY, new Spring(mCfg.scaleY_Damping, mCfg.scaleY_Stiffness,
                    0.001f, mScaleY.value()));
        }
        apply();
        schedule();
    }

    private static Spring keep(Spring old, Spring fresh) {
        fresh.animateTo(old.target());
        return fresh;
    }

    public void setOnTabSelected(TabSelectListener l) {
        mListener = l;
    }

    /** 宿主重建了底栏：换绑并取消进行中的手势。 */
    public void setTabRow(ViewGroup tabRow) {
        mTabRowRef = new WeakReference<>(tabRow);
        mDragging = false;
        mReleasePending = false;
        mLastSampleMs = 0L;
        mLastFrameNs = 0L;
        float max = tabCount(tabRow) - 1f;
        mValue.snapTo(clamp(mValue.value(), 0f, max));
        mVelocity.snapTo(0f);
        mPress.snapTo(0f);
        mScaleX.snapTo(1f);
        mScaleY.snapTo(1f);
        apply();
    }

    /**
     * 选中项变化 —— 除手指外唯一允许移动液滴的东西。
     * 拖拽中忽略，避免半途切页把液滴从手指下抽走。
     */
    public void animateToIndex(int index, boolean immediate) {
        if (mDragging) {
            return;
        }
        ViewGroup tabRow = mTabRowRef.get();
        float target = clamp(index, 0f, tabCount(tabRow) - 1f);
        // 松手时弹簧已经瞄准这里，随后 performClick 又把选中值弹回来；
        // 不做这层去重，液滴落定后会「再弹一次」。
        if (!immediate && Math.abs(mValue.target() - target) < 0.01f) {
            return;
        }
        if (immediate) {
            mValue.snapTo(target);
            mVelocity.snapTo(0f);
            mPress.snapTo(0f);
            mScaleX.snapTo(1f);
            mScaleY.snapTo(1f);
            apply();
            return;
        }
        press();
        mValue.animateTo(target);
        mVelocity.animateTo(0f);
        mReleasePending = true;
        schedule();
    }

    /** 宿主在 ACTION_DOWN 前调用：决定要不要把手势交给液滴。 */
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                mDownX = ev.getX();
                mDownY = ev.getY();
                mDragging = false;
                if (overDroplet(ev)) {
                    press();
                    schedule();
                }
                return false;
            }
            case MotionEvent.ACTION_MOVE: {
                if (mDragging) {
                    return true;
                }
                View droplet = mDropletRef.get();
                if (droplet == null || droplet.getVisibility() != View.VISIBLE) {
                    return false;
                }
                float dx = ev.getX() - mDownX;
                float dy = ev.getY() - mDownY;
                if (Math.abs(dx) > mTouchSlop && Math.abs(dx) > Math.abs(dy)) {
                    mDragging = true;
                    mDragStartValue = mValue.target();
                    press();
                    schedule();
                    return true;
                }
                return false;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                release();
                return false;
            default:
                return false;
        }
    }

    public boolean onTouchEvent(MotionEvent ev) {
        ViewGroup tabRow = mTabRowRef.get();
        if (!mDragging || tabRow == null) {
            return false;
        }
        int count = tabCount(tabRow);
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_MOVE: {
                float tabWidth = tabWidth(tabRow);
                if (tabWidth > 0f) {
                    float v = mDragStartValue + (ev.getX() - mDownX) / tabWidth;
                    mValue.animateTo(clamp(v, 0f, count - 1f));
                    schedule();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                // 只吸附到最近标签，切页由宿主回灌选中状态驱动（单一真源）。
                int index = Math.round(clamp(mValue.target(), 0f, count - 1f));
                mValue.animateTo(index);
                mVelocity.animateTo(0f);
                mDragging = false;
                release();
                if (mListener != null) {
                    mListener.onTabSelected(index);
                }
                View tab = tabAt(tabRow, index);
                if (tab != null && !tab.isSelected()) {
                    tab.performClick();
                }
                return true;
            }
            default:
                return true;
        }
    }

    /* ---------------- press / release ---------------- */

    private void press() {
        mLastSampleMs = 0L;
        mPress.animateTo(1f);
        mScaleX.animateTo(mCfg.pressedScale);
        mScaleY.animateTo(mCfg.pressedScale);
    }

    private void release() {
        mReleasePending = true;
        schedule();
    }

    private void maybeFinishRelease() {
        ViewGroup tabRow = mTabRowRef.get();
        if (!mReleasePending || mDragging || tabRow == null) {
            return;
        }
        float threshold = Math.max((tabCount(tabRow) - 1f) * mCfg.settleFraction, 0.001f);
        if (Math.abs(mValue.value() - mValue.target()) > threshold) {
            return;
        }
        mReleasePending = false;
        mPress.animateTo(0f);
        mScaleX.animateTo(1f);
        mScaleY.animateTo(1f);
    }

    /* ---------------- 帧循环 ---------------- */

    private void schedule() {
        if (mFrameScheduled) {
            return;
        }
        mFrameScheduled = true;
        mLastFrameNs = 0L;
        Choreographer.getInstance().postFrameCallback(this::onFrame);
    }

    private void onFrame(long frameNs) {
        mFrameScheduled = false;
        float dt = mLastFrameNs == 0L ? 1f / 60f : (frameNs - mLastFrameNs) / 1e9f;
        mLastFrameNs = frameNs;

        boolean running = mValue.update(dt);
        sampleVelocity();
        running |= mVelocity.update(dt);
        running |= mPress.update(dt);
        running |= mScaleX.update(dt);
        running |= mScaleY.update(dt);

        apply();
        maybeFinishRelease();

        // release() 会重新让 press/scale 弹簧动起来；用 release 前的 running
        // 判断会在此刻结束循环，把液滴永久留在放大状态。
        running |= mPress.isRunning() || mScaleX.isRunning() || mScaleY.isRunning()
                || mValue.isRunning() || mVelocity.isRunning();

        if (running || mReleasePending || mDragging) {
            mFrameScheduled = true;
            Choreographer.getInstance().postFrameCallback(this::onFrame);
        }
    }

    /** 速度对「标签位置」求导，再按标签数归一化 ⇒ 拉伸量与密度、标签宽无关。 */
    private void sampleVelocity() {
        ViewGroup tabRow = mTabRowRef.get();
        long now = android.os.SystemClock.uptimeMillis();
        if (mLastSampleMs == 0L) {
            mLastSampleMs = now;
            mLastSampleValue = mValue.value();
            return;
        }
        float dtMs = now - mLastSampleMs;
        if (dtMs < 8f) {
            return;
        }
        float perSecond = (mValue.value() - mLastSampleValue) * 1000f / dtMs;
        mVelocity.animateTo(perSecond / Math.max(1f, tabCount(tabRow) - 1f));
        mLastSampleMs = now;
        mLastSampleValue = mValue.value();
    }

    /* ---------------- 把弹簧值写进视图 ---------------- */

    private void apply() {
        View droplet = mDropletRef.get();
        ViewGroup tabRow = mTabRowRef.get();
        if (droplet == null || tabRow == null || tabCount(tabRow) == 0) {
            return;
        }
        float tabWidth = tabWidth(tabRow);
        if (tabWidth <= 0f) {
            return;
        }
        View first = tabAt(tabRow, 0);
        if (first == null) {
            return;
        }
        // 用布局宽度而不是 getWidth()：液滴尺寸由 LayoutParams 给出，
        // 首帧 getWidth() 还是 0，会把液滴停偏半个标签。
        ViewGroup.LayoutParams lp = droplet.getLayoutParams();
        float dropletW = lp != null && lp.width > 0 ? lp.width : droplet.getWidth();
        float originX = originInHost(tabRow, first, dropletW);
        droplet.setTranslationX(originX + mValue.value() * tabWidth);

        // KernelSU 的形变公式：沿运动方向被拉长、垂直方向被压扁。
        float v = mVelocity.value() / 10f;
        float along = clamp(v * 0.75f, -mCfg.stretchLimit, mCfg.stretchLimit);
        float across = clamp(v * 0.25f, -mCfg.stretchLimit, mCfg.stretchLimit);
        droplet.setScaleX(mScaleX.value() / (1f - along));
        droplet.setScaleY(mScaleY.value() * (1f - across));

        float p = mPress.value();
        if (droplet instanceof LiquidGlassDroplet) {
            LiquidGlassDroplet panel = (LiquidGlassDroplet) droplet;
            panel.setProgress(p);
            // 位移不触发重绘 ⇒ 每帧重捕获，折射才跟得上经过的内容。
            panel.refresh();
        }

        View pill = mPillRef.get();
        if (pill != null && pill.getWidth() > 0) {
            float grow = 1f + (mCfg.pillGrowthDp * mCfg.density / pill.getWidth()) * p;
            View host = mHostRef.get();
            // 长高作用于宿主（玻璃+标签+液滴一起），只长玻璃会让标签跟不上。
            View grown = host != null ? host : pill;
            grown.setScaleX(grow);
            grown.setScaleY(grow);
            if (grown != pill && pill.getScaleX() != 1f) {
                pill.setScaleX(1f);
                pill.setScaleY(1f);
            }
            if (pill instanceof LiquidGlassSurface) {
                // 辉光中心：液滴中心换算到 pill 自身坐标（同一宿主内直接取布局位置）。
                float centreInHost = droplet.getLeft() + dropletW * 0.5f
                        + droplet.getTranslationX();
                ((LiquidGlassSurface) pill).setInteraction(p,
                        centreInHost - pill.getLeft() - pill.getTranslationX());
            }
        }
    }

    /** 液滴左缘在宿主内的布局位置：标签中心对齐时液滴应落在哪里。 */
    private float originInHost(ViewGroup tabRow, View first, float dropletW) {
        return xInHost(tabRow) + first.getLeft() + first.getWidth() * 0.5f
                - dropletW * 0.5f;
    }

    private boolean overDroplet(MotionEvent ev) {
        View droplet = mDropletRef.get();
        if (droplet == null || droplet.getVisibility() != View.VISIBLE) {
            return false;
        }
        // 事件由宿主（本组件的根布局）派发，ev.getX() 已是宿主坐标。
        float left = droplet.getLeft() + droplet.getTranslationX();
        float x = ev.getX();
        return x >= left && x <= left + droplet.getWidth();
    }

    /** child 相对宿主的布局偏移，不含 translation / scale。 */
    private float xInHost(View child) {
        View host = mHostRef.get();
        float x = 0f;
        View v = child;
        while (v != null && v != host) {
            x += v.getLeft();
            if (v instanceof ViewGroup) {
                x -= ((ViewGroup) v).getScrollX();
            }
            v = (v.getParent() instanceof View) ? (View) v.getParent() : null;
        }
        return x;
    }

    /* ---------------- 小工具 ---------------- */

    static int tabCount(ViewGroup row) {
        if (row == null) {
            return 0;
        }
        int n = 0;
        for (int i = 0; i < row.getChildCount(); i++) {
            if (row.getChildAt(i).getVisibility() == View.VISIBLE) {
                n++;
            }
        }
        return n;
    }

    static View tabAt(ViewGroup row, int index) {
        if (row == null) {
            return null;
        }
        int n = 0;
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) {
                continue;
            }
            if (n == index) {
                return child;
            }
            n++;
        }
        return null;
    }

    private float tabWidth(ViewGroup row) {
        View first = tabAt(row, 0);
        return first == null ? 0f : first.getWidth();
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
