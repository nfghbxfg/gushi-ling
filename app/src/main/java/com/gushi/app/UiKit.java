package com.gushi.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 统一的视觉语言：宣纸底、墨色字、朱红点缀。 */
public final class UiKit {

    public static final int PAPER = 0xFFF6F0E1;
    public static final int PAPER2 = 0xFFEFE6D2;
    public static final int CARD = 0xFFFFFCF4;
    public static final int INK = 0xFF23211E;
    public static final int INK2 = 0xFF6A6157;
    public static final int INK3 = 0xFF9A8F80;
    public static final int RED = 0xFF9C3A30;
    public static final int RED2 = 0xFFC0675A;
    public static final int JADE = 0xFF3C6659;
    public static final int GOLD = 0xFFAE8A50;
    public static final int LINE = 0xFFDDD1B8;

    private UiKit() {
    }

    private static float density = -1f;

    public static int dp(Context c, float v) {
        if (density <= 0f) density = c.getResources().getDisplayMetrics().density;
        return (int) (v * density + 0.5f);
    }

    /** 轻触反馈。 */
    public static void pressable(final View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, android.view.MotionEvent e) {
                int act = e.getAction();
                if (act == android.view.MotionEvent.ACTION_DOWN) view.setAlpha(0.72f);
                else if (act == android.view.MotionEvent.ACTION_UP
                        || act == android.view.MotionEvent.ACTION_CANCEL) view.setAlpha(1f);
                return false;
            }
        });
    }

    /** 页面淡入。 */
    public static void fadeIn(View v) {
        v.setAlpha(0f);
        v.animate().alpha(1f).setDuration(160).start();
    }

    public static Typeface serif() {
        return Typeface.create("serif", Typeface.NORMAL);
    }

    public static Typeface serifBold() {
        return Typeface.create("serif", Typeface.BOLD);
    }

    public static GradientDrawable round(int fill, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static GradientDrawable roundStroke(int fill, float radiusDp, int stroke, float strokeDp, Context c) {
        GradientDrawable g = round(fill, radiusDp, c);
        g.setStroke(dp(c, strokeDp), stroke);
        return g;
    }

    public static TextView tv(Context c, String s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setLineSpacing(dp(c, 5), 1f);
        return t;
    }

    public static TextView serifText(Context c, String s, float sp, int color) {
        return tv(c, s, sp, color, serif());
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams lpMargin(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(l, t, r, b);
        return p;
    }

    /** 主按钮：朱红实心。 */
    public static TextView button(Context c, String text, boolean primary) {
        TextView b = new TextView(c);
        b.setText(text);
        b.setTextSize(15);
        b.setTypeface(serifBold());
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 18), dp(c, 11), dp(c, 18), dp(c, 11));
        if (primary) {
            b.setTextColor(0xFFFFFBF2);
            b.setBackground(round(RED, 12, c));
        } else {
            b.setTextColor(INK);
            b.setBackground(roundStroke(CARD, 12, LINE, 1, c));
        }
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** 细分割线。 */
    public static View divider(Context c, int color) {
        View v = new View(c);
        v.setBackgroundColor(color);
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 1)));
        return v;
    }

    /** 竖排装饰线 + 诗句风格的分隔。 */
    public static View hline(Context c, int marginV) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 1));
        p.topMargin = dp(c, marginV);
        p.bottomMargin = dp(c, marginV);
        v.setLayoutParams(p);
        return v;
    }

    public static int blend(int a, int b, float t) {
        int ar = Color.red(a), ag = Color.green(a), ab = Color.blue(a);
        int br = Color.red(b), bg = Color.green(b), bb = Color.blue(b);
        return Color.rgb((int) (ar + (br - ar) * t), (int) (ag + (bg - ag) * t), (int) (ab + (bb - ab) * t));
    }

    /** 常见度 -> 颜色。 */
    public static int tierColor(int tier) {
        switch (tier) {
            case 0:
                return RED;
            case 1:
                return GOLD;
            case 2:
                return JADE;
            case 3:
                return INK3;
            default:
                return 0xFFB0A696;
        }
    }

    /** 带"名句"区分的显示名：tier0 里只有人工校准名句(famous)才叫"名句"，其余是"选本"。 */
    public static String tierLabel(int tier, boolean famous) {
        if (tier == 0) return famous ? "名句" : "选本";
        return tierName(tier);
    }

    public static int tierLabelColor(int tier, boolean famous) {
        if (tier == 0 && !famous) return GOLD;
        return tierColor(tier);
    }

    public static String tierName(int tier) {
        switch (tier) {
            case 0:
                return "名句";
            case 1:
                return "常见";
            case 2:
                return "一般";
            case 3:
                return "冷门";
            default:
                return "生僻";
        }
    }
}
