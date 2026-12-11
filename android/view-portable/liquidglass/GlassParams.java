/*
 * GlassParams.java — 液态玻璃全部可调参数（数值来自逆向目标与其公开原型）
 *
 * 单位说明：dp 常量在构造期乘以 density 转成 px；弹簧参数无量纲。
 */
package com.example.liquidglass;

final class GlassParams {

    private GlassParams() {
    }

    /* ---------------- 玻璃 pill（底栏本体） ---------------- */

    /** RenderNode 捕获 + RenderEffect 模糊的最低要求：Android 12。 */
    static final int MIN_SDK = 31;
    /** AGSL 折射边缘带 + 交互高光的最低要求：Android 13。 */
    static final int LENS_MIN_SDK = 33;

    /** 折射带高度与折射位移量（KernelSU lens(24.dp, 24.dp)）。 */
    static final float REFRACTION_DP = 24f;
    /** 背景模糊半径（KernelSU blur(4.dp, 4.dp)）。 */
    static final float BLUR_DP = 4f;
    /** 提饱和（KernelSU vibrancy() → colorControls(saturation = 1.5)）。 */
    static final float SATURATION = 1.5f;

    /* ---------------- 液滴（选中指示器） ---------------- */

    /** 液滴静止折射带（KernelSU lens(refractionHeight = 10.dp × progress)）。 */
    static final float DROP_REFRACTION_DP = 10f;
    /** 折射位移（KernelSU refractionAmount = 14.dp × progress，传负值）。 */
    static final float DROP_AMOUNT_DP = 14f;
    /** 边缘色散强度（KernelSU chromaticAberration = 0.5）。 */
    static final float ABERRATION = 0.5f;
    /** 折射带最多占液滴高度的比例，避免啃到图标。 */
    static final float REFRACTION_FRACTION = 0.18f;
    /** 液滴 backdrop 的模糊与饱和，与 pill 保持同一材质。 */
    static final float DROP_BACKDROP_BLUR_DP = 4f;
    static final float DROP_BACKDROP_SATURATION = 1.5f;
    /** 液滴下那份「放大标签副本」的额外倍率：lerp(1, 1+TAB_ZOOM, progress)。 */
    static final float TAB_ZOOM = 0.1f;
    /** 内阴影半径（KernelSU InnerShadow(radius = 8.dp × progress, black@0.15)）。 */
    static final float INNER_SHADOW_DP = 8f;
    static final float INNER_SHADOW_ALPHA = 0.15f;

    /* ---------------- 交互与形变 ---------------- */

    /** 按住时液滴放大倍率（56dp 底栏 → 78dp）。 */
    static final float PRESSED_SCALE = 78f / 56f;
    /** 焦点标签放大倍率。 */
    static final float FOCUS_SCALE = 1.2f;
    /** 拖拽形变上限：velocity 归一化后按 ±0.2 截断。 */
    static final float STRETCH_LIMIT = 0.2f;
    /** 松手后要等液滴走完剩余距离的这个比例才开始回缩。 */
    static final float SETTLE_FRACTION = 0.025f;
    /** 按住时整条 pill 的额外增高（dp）。 */
    static final float PILL_GROWTH_DP = 8f;
    /** pill 每侧比内容多留的白（dp），用于贴合内容宽度。 */
    static final float HUG_PADDING_DP = 32f;
    /** 底栏离屏幕底部的抬升（dp）。 */
    static final float BAR_OFFSET_DP = 12f;

    /* ---------------- 弹簧（决定「液感」的五路独立弹簧） ---------------- */

    static final class SpringSpec {
        final float damping;
        final float stiffness;
        final float threshold;

        SpringSpec(float damping, float stiffness, float threshold) {
            this.damping = damping;
            this.stiffness = stiffness;
            this.threshold = threshold;
        }
    }

    /** 位置：以「标签」为单位，不是像素 ⇒ 不同密度手感一致。 */
    static final SpringSpec VALUE = new SpringSpec(1.0f, 1000f, 0.001f);
    /** 归一化速度：驱动横向拉伸 / 纵向压缩。 */
    static final SpringSpec VELOCITY = new SpringSpec(0.5f, 300f, 0.01f);
    /** 按压进度：驱动折射带、内阴影、高光、底色淡入。 */
    static final SpringSpec PRESS = new SpringSpec(1.0f, 1000f, 0.001f);
    /** 横向缩放弹簧。 */
    static final SpringSpec SCALE_X = new SpringSpec(0.6f, 250f, 0.001f);
    /** 纵向缩放弹簧。 */
    static final SpringSpec SCALE_Y = new SpringSpec(0.7f, 250f, 0.001f);

    /* ---------------- 颜色（浅/深色） ---------------- */

    /** surfaceContainer.copy(0.4f)：玻璃本体垫色，承载可读性。 */
    static final int SURFACE_LIGHT = 0x66F2F2F7;
    static final int SURFACE_DARK = 0x662C2C2E;
    /** 边缘高光描边 white@0.12, alpha 0.75。 */
    static final int RIM_LIGHT = 0x2EFFFFFF;
    static final int RIM_DARK = 0x1FFFFFFF;
    /** 液滴静止底色（10% 块；白色视觉更重，所以浅色只用一半）。 */
    static final int WASH_LIGHT = 0x0D000000;
    static final int WASH_DARK = 0x1AFFFFFF;
    /** 按压底色。 */
    static final int PRESS_TINT = 0x08000000;
    /** 页面兜底色（捕获框超出内容时用）。 */
    static final int PAGE_LIGHT = 0xFFF7F7F7;
    static final int PAGE_DARK = 0xFF111111;
}
