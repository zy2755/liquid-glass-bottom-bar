/*
 * DemoActivity.java — 纯代码 Demo：验证液态玻璃组件（不需要任何 XML/资源文件）
 *
 * 结构：满屏可滚动内容（玻璃的折射来源） + 底部 4 标签行（被搬进玻璃层）。
 * 看点：① 滚动时 pill 边缘折弯的内容跟着变；② 按住/横向拖动标签时液滴拉丝回弹。
 */
package com.example.liquidglass.demo;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.example.liquidglass.GlassTuner;
import com.example.liquidglass.LiquidGlassBarLayout;

public class DemoActivity extends Activity {

    private static final String[] TABS = {"首页", "联系人", "状态", "设置"};
    private static final int[] ACCENT = {0xFF07C160, 0xFF4F9DFF, 0xFFFF9F0A, 0xFFFF375F};
    private static final int[] SWATCH =
            {0xFF6FA8FF, 0xFFFF8FBF, 0xFF7BE0C0, 0xFFFFD77A, 0xFFB39DFF};

    private LiquidGlassBarLayout bar;
    private LinearLayout tabRow;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFFF2F3F5);

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        LinearLayout pages = new LinearLayout(this);
        pages.setOrientation(LinearLayout.VERTICAL);
        pages.setPadding(0, dp(24), 0, dp(140));
        for (int i = 0; i < 24; i++) {
            SwatchView v = new SwatchView(this, SWATCH[i % SWATCH.length],
                    "内容块 " + (i + 1) + " · 滚动时玻璃边缘折射跟着变");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(96));
            lp.setMargins(dp(16), 0, dp(16), dp(12));
            pages.addView(v, lp);
        }
        scroll.addView(pages);
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        bar = new LiquidGlassBarLayout(this);
        // 高度/抬升现在按 dp 给（组件内部乘 density）；也可以在 XML 里用 app:lgb_* 属性。
        bar.setBarGeometry(56f, 12f);
        // 调参广播（仅 debug）：adb shell am broadcast -a com.example.liquidglass.TUNE --es dump 1
        GlassTuner.install(this);
        root.addView(bar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(84), Gravity.BOTTOM));

        tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < TABS.length; i++) {
            tabRow.addView(makeTab(i));
        }
        bar.setBackdrop(scroll);
        bar.attachTabRow(tabRow);
        bar.setSelectedIndex(0, true);

        setContentView(root);
    }

    private View makeTab(int index) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        View icon = new View(this);
        col.addView(icon, new LinearLayout.LayoutParams(dp(22), dp(22)));

        TextView label = new TextView(this);
        label.setText(TABS[index]);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(2);
        col.addView(label, tlp);

        col.setSelected(index == 0);
        paint(col, index, index == 0);
        col.setOnClickListener(v -> select(index));
        return col;
    }

    /** 唯一真源：改选中态 → 重画标签 → 让液滴弹过去。 */
    private void select(int index) {
        for (int i = 0; i < tabRow.getChildCount(); i++) {
            View tab = tabRow.getChildAt(i);
            tab.setSelected(i == index);
            paint(tab, i, i == index);
        }
        bar.setSelectedIndex(index);
    }

    private void paint(View tab, int index, boolean selected) {
        if (!(tab instanceof ViewGroup) || ((ViewGroup) tab).getChildCount() < 2) {
            return;
        }
        ViewGroup g = (ViewGroup) tab;
        g.getChildAt(0).setBackgroundColor(selected ? ACCENT[index] : 0xFF9AA0A6);
        ((TextView) g.getChildAt(1)).setTextColor(
                selected ? ACCENT[index] : 0xFF6B7280);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** 一块渐变内容：玻璃折弯的就是它。 */
    private static final class SwatchView extends View {
        private final int mColor;
        private final String mText;
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        SwatchView(Context ctx, int color, String text) {
            super(ctx);
            mColor = color;
            mText = text;
            mTextPaint.setColor(Color.WHITE);
            mTextPaint.setTextSize(
                    14 * ctx.getResources().getDisplayMetrics().scaledDensity);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            mFill.setShader(new LinearGradient(0, 0, w, h,
                    mColor, darken(mColor), Shader.TileMode.CLAMP));
            canvas.drawRoundRect(0, 0, w, h, 22, 22, mFill);
            canvas.drawText(mText, 26, h * 0.55f, mTextPaint);
        }

        private static int darken(int c) {
            return Color.rgb((int) (Color.red(c) * 0.62f),
                    (int) (Color.green(c) * 0.62f), (int) (Color.blue(c) * 0.62f));
        }
    }
}
