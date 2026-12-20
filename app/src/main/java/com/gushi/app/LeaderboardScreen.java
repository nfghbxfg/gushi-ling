package com.gushi.app;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.gushi.game.Session;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 排行榜：三个模式各自的历史最高分与前 5 名（本地存储）。 */
public class LeaderboardScreen {

    private final MainActivity a;

    public LeaderboardScreen(MainActivity a) {
        this.a = a;
    }

    public View build() {
        LinearLayout page = UiKit.col(a);
        page.setBackgroundColor(UiKit.PAPER);

        LinearLayout bar = UiKit.row(a);
        bar.setPadding(UiKit.dp(a, 6), UiKit.dp(a, 10), UiKit.dp(a, 16), UiKit.dp(a, 4));
        TextView back = UiKit.tv(a, "←", 22, UiKit.INK, Typeface.DEFAULT);
        back.setGravity(Gravity.CENTER);
        back.setPadding(UiKit.dp(a, 12), UiKit.dp(a, 2), UiKit.dp(a, 12), UiKit.dp(a, 4));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                a.showHome();
            }
        });
        bar.addView(back);
        TextView title = UiKit.serifText(a, "排行榜", 18, UiKit.INK);
        title.setTypeface(UiKit.serifBold());
        bar.addView(title);
        page.addView(bar);

        ScrollView sc = new ScrollView(a);
        LinearLayout body = UiKit.col(a);
        body.setPadding(UiKit.dp(a, 20), UiKit.dp(a, 4), UiKit.dp(a, 20), UiKit.dp(a, 28));

        TextView tip = UiKit.serifText(a, "每个模式的历史最高分与前 5 名，只保存在本机、不会上传。", 12, UiKit.INK3);
        body.addView(tip);

        Session.Mode[] modes = {Session.Mode.RELAY, Session.Mode.FEIHUA, Session.Mode.SHUANGFEI};
        int[] accents = {UiKit.RED, UiKit.JADE, UiKit.GOLD};
        for (int i = 0; i < modes.length; i++) {
            body.addView(section(modes[i], accents[i]));
        }

        TextView clear = UiKit.serifText(a, "清空全部记录", 12, UiKit.INK3);
        clear.setGravity(Gravity.CENTER);
        clear.setPadding(0, UiKit.dp(a, 22), 0, UiKit.dp(a, 8));
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(a)
                        .setTitle("清空排行榜？")
                        .setMessage("三个模式的全部历史成绩都会被删除，且无法恢复。")
                        .setPositiveButton("清空", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                Leaderboard.clear(a);
                                a.showLeaderboard();
                            }
                        })
                        .setNegativeButton("取消", null)
                        .show();
            }
        });
        body.addView(clear);

        sc.addView(body);
        page.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
        return page;
    }

    private View section(Session.Mode mode, int accent) {
        LinearLayout box = UiKit.col(a);
        box.setBackground(UiKit.roundStroke(UiKit.CARD, 16, UiKit.LINE, 1, a));
        box.setPadding(UiKit.dp(a, 16), UiKit.dp(a, 14), UiKit.dp(a, 16), UiKit.dp(a, 12));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = UiKit.dp(a, 14);
        box.setLayoutParams(bp);

        LinearLayout head = UiKit.row(a);
        View dot = new View(a);
        dot.setBackground(UiKit.round(accent, 3, a));
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(UiKit.dp(a, 4), UiKit.dp(a, 16));
        dp.rightMargin = UiKit.dp(a, 8);
        head.addView(dot, dp);
        TextView t = UiKit.serifText(a, mode.label, 17, UiKit.INK);
        t.setTypeface(UiKit.serifBold());
        head.addView(t);
        View sp = new View(a);
        head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1));
        int best = Leaderboard.best(a, mode);
        TextView b = UiKit.serifText(a, best > 0 ? "最高 " + best + " 分" : "暂无记录", 12,
                best > 0 ? accent : UiKit.INK3);
        b.setTypeface(UiKit.serifBold());
        head.addView(b);
        box.addView(head);

        box.addView(UiKit.hline(a, 6));

        List<Leaderboard.Entry> list = Leaderboard.list(a, mode);
        if (list.isEmpty()) {
            TextView empty = UiKit.serifText(a, "还没有成绩，去玩一局吧。", 12.5f, UiKit.INK3);
            empty.setPadding(0, UiKit.dp(a, 8), 0, UiKit.dp(a, 6));
            box.addView(empty);
            return box;
        }
        SimpleDateFormat f = new SimpleDateFormat("MM-dd", Locale.CHINA);
        String[] rank = {"①", "②", "③", "④", "⑤"};
        for (int i = 0; i < list.size(); i++) {
            Leaderboard.Entry e = list.get(i);
            LinearLayout row = UiKit.row(a);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.topMargin = UiKit.dp(a, 7);
            row.setLayoutParams(rp);

            TextView rk = UiKit.tv(a, rank[i], 13, i == 0 ? accent : UiKit.INK3, UiKit.serifBold());
            rk.setPadding(0, 0, UiKit.dp(a, 8), 0);
            row.addView(rk);

            TextView scv = UiKit.serifText(a, e.score + " 分", 15, i == 0 ? UiKit.INK : UiKit.INK2);
            scv.setTypeface(i == 0 ? UiKit.serifBold() : UiKit.serif());
            row.addView(scv);

            String meta = e.diffLabel() + " · " + e.rounds + " 回合 · " + f.format(new Date(e.date))
                    + (e.token != null && e.token.length() > 0 ? " · 「" + e.token + "」" : "");
            TextView mv = UiKit.serifText(a, meta, 11, UiKit.INK3);
            mv.setGravity(Gravity.END);
            row.addView(mv, new LinearLayout.LayoutParams(0, -2, 1));
            box.addView(row);
        }
        return box;
    }
}
