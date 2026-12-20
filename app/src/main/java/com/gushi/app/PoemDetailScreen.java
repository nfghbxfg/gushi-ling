package com.gushi.app;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.gushi.game.PoemDB;

/** 全诗详情页：点击对局中的诗句后进入，展示该诗的标题、作者与完整内容；返回不影响对局进度。 */
public class PoemDetailScreen {

    private final MainActivity a;
    private final PoemDB.Poem poem;
    private final String sentence;

    public PoemDetailScreen(MainActivity a, PoemDB.Poem poem, String sentence) {
        this.a = a;
        this.poem = poem;
        this.sentence = sentence == null ? "" : sentence;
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
                a.closePoemDetail();
            }
        });
        bar.addView(back);
        TextView barTitle = UiKit.serifText(a, "全诗", 18, UiKit.INK);
        barTitle.setTypeface(UiKit.serifBold());
        bar.addView(barTitle);
        page.addView(bar);

        ScrollView sc = new ScrollView(a);
        LinearLayout body = UiKit.col(a);
        body.setPadding(UiKit.dp(a, 24), UiKit.dp(a, 10), UiKit.dp(a, 24), UiKit.dp(a, 30));

        String title = poem.title == null || poem.title.isEmpty() ? "无题" : poem.title;
        TextView tvTitle = UiKit.serifText(a, title, 26, UiKit.INK);
        tvTitle.setTypeface(UiKit.serifBold());
        tvTitle.setGravity(Gravity.CENTER_HORIZONTAL);
        body.addView(tvTitle, UiKit.lp(-1, -2));

        StringBuilder who = new StringBuilder();
        if (poem.dynasty != null && poem.dynasty.length() > 0) who.append("〔").append(poem.dynasty).append("〕");
        if (poem.author != null && poem.author.length() > 0) who.append(poem.author);
        if (who.length() > 0) {
            TextView tvAuthor = UiKit.serifText(a, who.toString(), 14, UiKit.INK2);
            tvAuthor.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams ap = UiKit.lp(-1, -2);
            ap.topMargin = UiKit.dp(a, 8);
            body.addView(tvAuthor, ap);
        }

        View line = UiKit.hline(a, 2);
        LinearLayout.LayoutParams lp = UiKit.lp(-1, -2);
        lp.topMargin = UiKit.dp(a, 14);
        lp.bottomMargin = UiKit.dp(a, 6);
        body.addView(line, lp);

        String full = poem.text == null ? "" : poem.text;
        String[] paras = full.split("\n");
        for (String para : paras) {
            String p = para.trim();
            if (p.isEmpty()) continue;
            TextView tvLine = UiKit.serifText(a, p, 18, UiKit.INK);
            tvLine.setLineSpacing(UiKit.dp(a, 7), 1.0f);
            LinearLayout.LayoutParams pp = UiKit.lp(-1, -2);
            pp.topMargin = UiKit.dp(a, 9);
            body.addView(tvLine, pp);
        }

        if (sentence.length() > 0) {
            TextView tvFrom = UiKit.serifText(a, "本页由对局中的诗句「" + sentence + "」进入，返回后对局进度不变。",
                    11.5f, UiKit.INK3);
            LinearLayout.LayoutParams fp = UiKit.lp(-1, -2);
            fp.topMargin = UiKit.dp(a, 22);
            body.addView(tvFrom, fp);
        }

        TextView backBtn = UiKit.button(a, "← 返回对局", false);
        LinearLayout.LayoutParams bp = UiKit.lp(-1, -2);
        bp.topMargin = UiKit.dp(a, 18);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                a.closePoemDetail();
            }
        });
        body.addView(backBtn, bp);

        sc.addView(body);
        page.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
        return page;
    }
}
