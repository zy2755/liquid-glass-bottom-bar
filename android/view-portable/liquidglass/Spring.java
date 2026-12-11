/*
 * Spring.java — 半隐式欧拉积分的弹簧，参数语义对齐 Compose 的
 * spring(dampingRatio, stiffness, visibilityThreshold)。
 *
 * 液态玻璃的「液」不在着色器里，而在动画里：位置/速度/按压/横缩/纵缩是五条
 * 互相独立的弹簧，形变由速度弹簧驱动，所以甩动时会拉丝、停手后回弹。
 * 用 OvershootInterpolator 之类的时长曲线模拟不出这个手感。
 */
package com.example.liquidglass;

final class Spring {

    private final float mStiffness;
    private final float mDampingRatio;
    private final float mThreshold;

    private float mValue;
    private float mVelocity;
    private float mTarget;
    private boolean mRunning;

    Spring(float dampingRatio, float stiffness, float threshold, float initial) {
        mDampingRatio = dampingRatio;
        mStiffness = stiffness;
        mThreshold = threshold;
        mValue = initial;
        mTarget = initial;
    }

    float value() {
        return mValue;
    }

    float target() {
        return mTarget;
    }

    boolean isRunning() {
        return mRunning;
    }

    void animateTo(float target) {
        if (mTarget != target) {
            mTarget = target;
            mRunning = true;
        }
    }

    void snapTo(float value) {
        mValue = value;
        mTarget = value;
        mVelocity = 0f;
        mRunning = false;
    }

    /** 前进 dt 秒；仍在运动时返回 true。 */
    boolean update(float dt) {
        if (!mRunning) {
            return false;
        }
        // 丢帧不能掀翻积分器：总时长夹住，再按 240Hz 子步推进。
        float remaining = Math.min(dt, 0.064f);
        float damping = 2f * mDampingRatio * (float) Math.sqrt(mStiffness);
        while (remaining > 0f) {
            float step = Math.min(remaining, 1f / 240f);
            remaining -= step;
            float accel = -mStiffness * (mValue - mTarget) - damping * mVelocity;
            mVelocity += accel * step;
            mValue += mVelocity * step;
        }
        if (Math.abs(mValue - mTarget) < mThreshold
                && Math.abs(mVelocity) < mThreshold * 10f) {
            mValue = mTarget;
            mVelocity = 0f;
            mRunning = false;
        }
        return mRunning;
    }
}
