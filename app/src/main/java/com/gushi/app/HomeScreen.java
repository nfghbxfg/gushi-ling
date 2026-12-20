package com.gushi.app;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.gushi.game.Difficulty;
import com.gushi.game.Session;

/** 首页：三种玩法入口 + 难度选择。 */
public class HomeScreen {

    private final MainActivity a;
    private long lastNav = 0;

    public HomeScreen(MainActivity a) {
        this.a = a;
    }

    public View build() {
        LinearLayout page = UiKit.col(a);
        page.setBackgroundColor(UiKit.PAPER);

        LinearLayout head = UiKit.col(a);
        head.setGravity(Gravity.CENTER_HORIZONTAL);
        head.setPadding(UiKit.dp(a, 24), UiKit.dp(a, 46), UiKit.dp(a, 24), UiKit.dp(a, 8));

        TextView seal = new TextView(a);
        seal.setText("诗");
        seal.setTextSize(15);
        seal.setTextColor(0xFFFFF7EC);
        seal.setTypeface(UiKit.serifBold());
        seal.setGravity(Gravity.CENTER);
        GradientDrawable sealBg = new GradientDrawable();
        sealBg.setColor(UiKit.RED);
        sealBg.setCornerRadius(UiKit.dp(a, 6));
        seal.setBackground(sealBg);
        int s = UiKit.dp(a, 34);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(s, s);
        head.addView(seal, sp);

        TextView title = UiKit.serifText(a, "古 诗 令", 32, UiKit.INK);
        title.setTypeface(UiKit.serifBold());
        title.setLetterSpacing(0.18f);
        LinearLayout.LayoutParams tp = UiKit.lp(-2, -2);
        tp.topMargin = UiKit.dp(a, 12);
        head.addView(title, tp);

        TextView sub = UiKit.serifText(a, "以诗为令　与古人对答", 13, UiKit.INK2);
        sub.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams sbp = UiKit.lp(-2, -2);
        sbp.topMargin = UiKit.dp(a, 6);
        head.addView(sub, sbp);

        page.addView(head);

        ScrollView sc = new ScrollView(a);
        sc.setFillViewport(true);
        LinearLayout body = UiKit.col(a);
        body.setPadding(UiKit.dp(a, 18), UiKit.dp(a, 10), UiKit.dp(a, 18), UiKit.dp(a, 18));

        body.addView(dailyQuote());
        body.addView(spacer(14));
        body.addView(card("诗句接龙", "上一句的末字，接下一句的开头",
                "例：床前明月光 → 光风霁月…", Session.Mode.RELAY, UiKit.RED));
        body.addView(spacer(12));
        body.addView(card("飞　花　令", "说出含指定令字的诗句，不可重复",
                "例：令字「月」→ 举头望明月", Session.Mode.FEIHUA, UiKit.JADE));
        body.addView(spacer(12));
        body.addView(card("双　飞　令", "同一句诗中，必须同时出现两个令字",
                "例：令字「春」「风」→ 春风又绿江南岸", Session.Mode.SHUANGFEI, UiKit.GOLD));
        body.addView(spacer(20));

        LinearLayout diffBox = UiKit.col(a);
        TextView dl = UiKit.serifText(a, "难度", 13, UiKit.INK2);
        dl.setPadding(UiKit.dp(a, 4), 0, 0, UiKit.dp(a, 8));
        diffBox.addView(dl);
        LinearLayout chips = UiKit.row(a);
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            final Difficulty d = Difficulty.byIndex(i);
            TextView chip = new TextView(a);
            chip.setText(d.label);
            chip.setTextSize(14);
            chip.setTypeface(UiKit.serifBold());
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(0, UiKit.dp(a, 9), 0, UiKit.dp(a, 9));
            if (a.difficultyIdx == i) {
                chip.setTextColor(0xFFFFF9EE);
                chip.setBackground(UiKit.round(UiKit.INK, 10, a));
            } else {
                chip.setTextColor(UiKit.INK2);
                chip.setBackground(UiKit.roundStroke(UiKit.CARD, 10, UiKit.LINE, 1, a));
            }
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
            cp.rightMargin = UiKit.dp(a, 8);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    a.setDifficulty(idx);
                    a.showHome();
                }
            });
            chips.addView(chip, cp);
        }
        diffBox.addView(chips);
        TextView dd = UiKit.serifText(a, a.difficulty().describe(), 11.5f, UiKit.INK3);
        dd.setPadding(UiKit.dp(a, 4), UiKit.dp(a, 10), UiKit.dp(a, 4), 0);
        diffBox.addView(dd);
        body.addView(diffBox);

        body.addView(spacer(22));
        LinearLayout links = UiKit.row(a);
        links.addView(link("排行榜", new Runnable() {
            @Override
            public void run() {
                a.showLeaderboard();
            }
        }), new LinearLayout.LayoutParams(0, -2, 1));
        links.addView(link("玩法规则", new Runnable() {
            @Override
            public void run() {
                a.showRules();
            }
        }), new LinearLayout.LayoutParams(0, -2, 1));
        links.addView(link("诗库说明", new Runnable() {
            @Override
            public void run() {
                a.showLibrary();
            }
        }), new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(links);

        String stat = "收录 " + fmt(a.db.size()) + " 句 · " + fmt(a.db.authorCount()) + " 位作者 · 离线可玩";
        TextView st = UiKit.serifText(a, stat, 11, UiKit.INK3);
        st.setGravity(Gravity.CENTER);
        st.setPadding(0, UiKit.dp(a, 18), 0, UiKit.dp(a, 6));
        body.addView(st);

        sc.addView(body);
        page.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
        return page;
    }

    int authors() {
        java.util.HashSet<String> set = new java.util.HashSet<String>();
        for (int i = 0; i < a.db.size(); i += 7) {
            String au = a.db.author(i);
            if (au.length() > 0) set.add(au);
        }
        return set.size();
    }

    /** 每日一签：按日期从"人工校准名句"里选一句，天天不同。 */
    private View dailyQuote() {
        if (a.db == null || a.db.famousCount() == 0) return spacer(1);
        java.util.Calendar c = java.util.Calendar.getInstance();
        long day = c.get(java.util.Calendar.YEAR) * 10000L
                + (c.get(java.util.Calendar.MONTH) + 1) * 100L
                + c.get(java.util.Calendar.DAY_OF_MONTH);
        int n = a.db.famousCount();
        long h = day * 2654435761L; int idx = (int) ((h & 0x7fffffffffffffffL) % n);
        int id = a.db.famousSentence(idx);
        LinearLayout box = UiKit.col(a);
        box.setBackground(UiKit.round(UiKit.PAPER2, 14, a));
        box.setPadding(UiKit.dp(a, 16), UiKit.dp(a, 11), UiKit.dp(a, 16), UiKit.dp(a, 12));
        LinearLayout top = UiKit.row(a);
        TextView tag = UiKit.tv(a, "每日一签", 10.5f, UiKit.GOLD, UiKit.serifBold());
        top.addView(tag);
        TextView more = UiKit.tv(a, "· " + UiKit.tierName(a.db.tier(id)), 10.5f, UiKit.INK3, UiKit.serif());
        more.setPadding(UiKit.dp(a, 6), 0, 0, 0);
        top.addView(more);
        box.addView(top);
        TextView q = UiKit.serifText(a, "「" + a.db.text(id) + "」", 17, UiKit.INK);
        LinearLayout.LayoutParams qp = UiKit.lp(-1, -2);
        qp.topMargin = UiKit.dp(a, 5);
        box.addView(q, qp);
        TextView src = UiKit.serifText(a, a.db.source(id), 11, UiKit.INK3);
        LinearLayout.LayoutParams sp = UiKit.lp(-1, -2);
        sp.topMargin = UiKit.dp(a, 3);
        box.addView(src, sp);
        return box;
    }

    String fmt(int n) {
        if (n >= 10000) return String.format("%.0f 万", n / 10000.0);
        return String.valueOf(n);
    }

    private View spacer(int dp) {
        View v = new View(a);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, UiKit.dp(a, dp)));
        return v;
    }

    private View link(String text, final Runnable r) {
        TextView t = UiKit.serifText(a, text, 13, UiKit.INK2);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, UiKit.dp(a, 10), 0, UiKit.dp(a, 10));
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                r.run();
            }
        });
        return t;
    }

    private View card(String title, String desc, String example, final Session.Mode mode, int accent) {
        LinearLayout card = UiKit.row(a);
        card.setBackground(UiKit.roundStroke(UiKit.CARD, 16, UiKit.LINE, 1, a));
        card.setPadding(UiKit.dp(a, 16), UiKit.dp(a, 16), UiKit.dp(a, 14), UiKit.dp(a, 16));

        View bar = new View(a);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(accent);
        bg.setCornerRadius(UiKit.dp(a, 3));
        bar.setBackground(bg);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(UiKit.dp(a, 4), -1);
        bp.rightMargin = UiKit.dp(a, 14);
        card.addView(bar, bp);

        LinearLayout col = UiKit.col(a);
        String[] nums = {"壹", "贰", "叁"};
        TextView num = UiKit.tv(a, nums[mode.ordinal()], 11, accent, UiKit.serifBold());
        col.addView(num);
        TextView t = UiKit.serifText(a, title, 21, UiKit.INK);
        t.setTypeface(UiKit.serifBold());
        t.setLetterSpacing(0.04f);
        col.addView(t);
        TextView d = UiKit.serifText(a, desc, 13, UiKit.INK2);
        LinearLayout.LayoutParams dp2 = UiKit.lp(-2, -2);
        dp2.topMargin = UiKit.dp(a, 6);
        col.addView(d, dp2);
        TextView e = UiKit.serifText(a, example, 11.5f, UiKit.INK3);
        LinearLayout.LayoutParams ep = UiKit.lp(-2, -2);
        ep.topMargin = UiKit.dp(a, 8);
        col.addView(e, ep);
        card.addView(col, new LinearLayout.LayoutParams(0, -2, 1));

        int best = Leaderboard.best(a, mode);
        LinearLayout right = UiKit.col(a);
        right.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView arrow = UiKit.tv(a, "›", 24, UiKit.INK3, Typeface.DEFAULT);
        arrow.setGravity(Gravity.CENTER);
        right.addView(arrow);
        TextView bv = UiKit.tv(a, best > 0 ? "最高 " + best : "未开局", 10, best > 0 ? UiKit.GOLD : UiKit.INK3, UiKit.serif());
        right.addView(bv);
        TextView duel = UiKit.tv(a, "人机对战", 10.5f, UiKit.JADE, UiKit.serifBold());
        duel.setPadding(UiKit.dp(a, 8), UiKit.dp(a, 4), UiKit.dp(a, 8), UiKit.dp(a, 4));
        duel.setBackground(UiKit.roundStroke(UiKit.CARD, 10, UiKit.JADE, 1, a));
        duel.setClickable(true);
        duel.setFocusable(true);
        LinearLayout.LayoutParams dp3 = UiKit.lp(-2, -2);
        dp3.topMargin = UiKit.dp(a, 8);
        duel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                long now = System.currentTimeMillis();
                if (now - lastNav < 700) return;
                lastNav = now;
                a.showAutoDuel(mode);
            }
        });
        right.addView(duel, dp3);
        card.addView(right);

        final View cardV = card;
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                long now = System.currentTimeMillis();
                if (now - lastNav < 700) return;   // 防抖：避免快速双击进入两次
                lastNav = now;
                a.showGame(mode);
            }
        });
        card.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) cardV.setAlpha(0.72f);
                else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL)
                    cardV.setAlpha(1f);
                return false;
            }
        });
        LinearLayout.LayoutParams outer = new LinearLayout.LayoutParams(-1, -2);
        card.setLayoutParams(outer);
        return card;
    }
}
