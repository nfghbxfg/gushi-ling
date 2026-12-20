package com.gushi.app;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.gushi.game.AutoDuel;
import com.gushi.game.Session;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 人机对战（自动对答观战）界面。
 *
 * 「人」与「机」双方各自独立抽样，各自只从自己的识记样本中按当前玩法规则出句；
 * 两步之间留出固定间隔（{@link #STEP_INTERVAL_MS}），先显示"沉吟中"再落句，直到一方接不上。
 */
public class AutoDuelScreen {

    /** 两个回答之间的间隔（毫秒），保证观赏节奏。 */
    static final long STEP_INTERVAL_MS = 1500;

    private final MainActivity a;
    private final Session.Mode mode;
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean active = true;
    private volatile int gen = 0;

    AutoDuel duel;
    boolean ended;
    LinearLayout feed;
    ScrollView scroll;
    TextView statusView;
    TextView tokenLabel;
    TextView tokenView;
    TextView tokenDesc;
    TextView thinkingView;

    public AutoDuelScreen(MainActivity a, Session.Mode mode) {
        this.a = a;
        this.mode = mode;
    }

    /** 页面被替换时调用：停止接收回调并关闭后台线程。 */
    public void detach() {
        active = false;
        handler.removeCallbacksAndMessages(null);
        exec.shutdownNow();
    }

    private void postUi(final int myGen, final Runnable r) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (!active || gen != myGen || a.destroyed()) return;
                r.run();
            }
        });
    }

    public View build() {
        LinearLayout page = UiKit.col(a);
        page.setBackgroundColor(UiKit.PAPER);

        // ---- 顶栏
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
        TextView title = UiKit.serifText(a, "人机对战 · " + mode.label, 18, UiKit.INK);
        title.setTypeface(UiKit.serifBold());
        bar.addView(title);
        View sp = new View(a);
        bar.addView(sp, new LinearLayout.LayoutParams(0, 1, 1));
        TextView diff = UiKit.tv(a, a.difficulty().label, 12, UiKit.INK2, UiKit.serif());
        diff.setPadding(UiKit.dp(a, 10), UiKit.dp(a, 4), UiKit.dp(a, 10), UiKit.dp(a, 4));
        diff.setBackground(UiKit.roundStroke(UiKit.CARD, 20, UiKit.LINE, 1, a));
        bar.addView(diff);
        page.addView(bar);

        // ---- 令字条
        LinearLayout head = UiKit.col(a);
        head.setPadding(UiKit.dp(a, 18), UiKit.dp(a, 2), UiKit.dp(a, 18), UiKit.dp(a, 6));
        statusView = UiKit.serifText(a, "", 12, UiKit.INK2);
        head.addView(statusView);

        LinearLayout tokenRow = UiKit.row(a);
        LinearLayout.LayoutParams trp = UiKit.lp(-1, -2);
        trp.topMargin = UiKit.dp(a, 6);
        tokenLabel = UiKit.tv(a, "", 11, UiKit.INK3, UiKit.serif());
        tokenRow.addView(tokenLabel);
        tokenView = UiKit.serifText(a, "", 30, UiKit.RED);
        tokenView.setTypeface(UiKit.serifBold());
        LinearLayout.LayoutParams tp = UiKit.lp(-2, -2);
        tp.leftMargin = UiKit.dp(a, 10);
        tokenRow.addView(tokenView, tp);
        head.addView(tokenRow, trp);

        tokenDesc = UiKit.serifText(a, "", 11.5f, UiKit.INK2);
        LinearLayout.LayoutParams tdp = UiKit.lp(-1, -2);
        tdp.topMargin = UiKit.dp(a, 2);
        head.addView(tokenDesc, tdp);

        head.addView(UiKit.hline(a, 8));
        page.addView(head);

        // ---- 消息流
        scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        feed = UiKit.col(a);
        feed.setPadding(UiKit.dp(a, 14), UiKit.dp(a, 4), UiKit.dp(a, 14), UiKit.dp(a, 10));
        scroll.addView(feed);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        // ---- 底部操作
        LinearLayout bottom = UiKit.row(a);
        bottom.setPadding(UiKit.dp(a, 14), UiKit.dp(a, 8), UiKit.dp(a, 14), UiKit.dp(a, 14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(UiKit.PAPER2);
        bottom.setBackground(bg);
        TextView restart = UiKit.button(a, "重开", true);
        restart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startMatch();
            }
        });
        bottom.addView(restart, new LinearLayout.LayoutParams(0, -2, 1));
        TextView home = UiKit.button(a, "返回", false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0, -2, 1);
        hp.leftMargin = UiKit.dp(a, 10);
        home.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                a.showHome();
            }
        });
        bottom.addView(home, hp);
        page.addView(bottom);

        startMatch();
        return page;
    }

    // ------------------------------------------------------------------ 对局

    void startMatch() {
        final int myGen = ++gen;
        duel = null;
        ended = false;
        feed.removeAllViews();
        thinkingView = null;
        statusView.setText("双方入座，正在铺开诗卷…");
        tokenLabel.setText("");
        tokenView.setText("");
        tokenDesc.setText("");
        final long seed = System.nanoTime();
        final Session.Mode mm = mode;
        final com.gushi.game.Difficulty diff = a.difficulty();
        exec.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final AutoDuel d = AutoDuel.create(a.db, mm, diff, seed, (char) 0, (char) 0, a.pairs);
                    postUi(myGen, new Runnable() {
                        @Override
                        public void run() {
                            duel = d;
                            renderHeader();
                            scheduleStep(myGen, 300);
                        }
                    });
                } catch (final Throwable e) {
                    postUi(myGen, new Runnable() {
                        @Override
                        public void run() {
                            statusView.setText("开局失败");
                            LinearLayout box = UiKit.col(a);
                            box.setPadding(UiKit.dp(a, 18), UiKit.dp(a, 14), UiKit.dp(a, 18), UiKit.dp(a, 14));
                            box.setBackground(UiKit.roundStroke(UiKit.CARD, 16, UiKit.LINE, 1, a));
                            box.addView(UiKit.serifText(a, "开局失败：" + e.getMessage(), 13, UiKit.RED));
                            feed.addView(box);
                        }
                    });
                }
            }
        });
    }

    void scheduleStep(final int myGen, long delayMs) {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!active || gen != myGen || a.destroyed()) return;
                if ("detail".equals(a.page)) {
                    scheduleStep(myGen, 400);
                    return;
                }
                step(myGen);
            }
        }, delayMs);
    }

    void step(final int myGen) {
        final AutoDuel cur = duel;
        if (cur == null) return;
        if (cur.over) {
            renderEnd();
            return;
        }
        final int side = cur.nextSide();
        showThinking(side);
        scrollDown();
        exec.execute(new Runnable() {
            @Override
            public void run() {
                final AutoDuel.Step st;
                try {
                    st = cur.next();
                } catch (Throwable e) {
                    postUi(myGen, new Runnable() {
                        @Override
                        public void run() {
                            hideThinking();
                            renderEnd();
                        }
                    });
                    return;
                }
                if (!active || gen != myGen) return;
                // 间隔一段时间再"落句"，让两个回答之间留出观赏节奏
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (!active || gen != myGen || a.destroyed()) return;
                        if ("detail".equals(a.page)) {
                            handler.postDelayed(this, 300);
                            return;
                        }
                        hideThinking();
                        if (st == null) {
                            renderHeader();
                            renderEnd();
                            return;
                        }
                        addBubble(st);
                        renderHeader();
                        scrollDown();
                        if (cur.over) {
                            renderEnd();
                            return;
                        }
                        step(myGen);
                    }
                }, STEP_INTERVAL_MS);
            }
        });
    }

    void renderHeader() {
        if (duel == null) return;
        statusView.setText("第 " + duel.roundCount() + " 回合 · 双方各自独立抽样、只用各自的识记样本 · 每 "
                + String.format("%.1f", STEP_INTERVAL_MS / 1000.0) + " 秒应答一句");
        if (mode == Session.Mode.RELAY) {
            tokenLabel.setText("接龙字");
            int rh = duel.requiredHead;
            tokenView.setText(rh == 0 ? "…" : "「" + (char) rh + "」");
            tokenDesc.setText("下一句的第一个字，必须是上一句的末字");
        } else if (mode == Session.Mode.FEIHUA) {
            tokenLabel.setText("令字");
            tokenView.setText("「" + duel.token1 + "」");
            tokenDesc.setText("每句诗都必须含有令字「" + duel.token1 + "」");
        } else {
            tokenLabel.setText("双令字");
            tokenView.setText("「" + duel.token1 + "」「" + duel.token2 + "」");
            tokenDesc.setText("同一句诗中必须同时出现这两个令字");
        }
    }

    void scrollDown() {
        scroll.post(new Runnable() {
            @Override
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    // ------------------------------------------------------------------ 气泡

    void addBubble(AutoDuel.Step st) {
        boolean human = st.side == AutoDuel.SIDE_HUMAN;
        LinearLayout wrap = UiKit.col(a);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, -2);
        wp.topMargin = UiKit.dp(a, 9);
        wrap.setLayoutParams(wp);
        wrap.setGravity(human ? Gravity.START : Gravity.END);

        LinearLayout bubble = UiKit.col(a);
        bubble.setPadding(UiKit.dp(a, 14), UiKit.dp(a, 10), UiKit.dp(a, 14), UiKit.dp(a, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(human ? UiKit.CARD : 0xFFE8F0EC);
        bg.setCornerRadius(UiKit.dp(a, 14));
        bubble.setBackground(bg);

        LinearLayout who = UiKit.row(a);
        TextView tag = UiKit.tv(a, AutoDuel.sideName(st.side), 10.5f,
                human ? UiKit.RED : UiKit.JADE, UiKit.serifBold());
        who.addView(tag);
        if (st.tier >= 0) {
            TextView lv = UiKit.tv(a, "· " + UiKit.tierLabel(st.tier, st.famous), 10.5f,
                    UiKit.tierLabelColor(st.tier, st.famous), UiKit.serif());
            lv.setPadding(UiKit.dp(a, 5), 0, 0, 0);
            who.addView(lv);
        }
        bubble.addView(who);

        TextView tx = UiKit.serifText(a, st.text, 18, UiKit.INK);
        tx.setMaxWidth(UiKit.dp(a, 300));
        LinearLayout.LayoutParams tlp = UiKit.lp(-2, -2);
        tlp.topMargin = UiKit.dp(a, 3);
        bubble.addView(tx, tlp);

        if (st.source != null && st.source.length() > 0) {
            TextView src = UiKit.serifText(a, st.source, 11, UiKit.INK3);
            LinearLayout.LayoutParams sp2 = UiKit.lp(-2, -2);
            sp2.topMargin = UiKit.dp(a, 4);
            bubble.addView(src, sp2);
        }
        final int sid = st.sentenceId;
        if (sid >= 0 && a.db != null && a.db.hasPoems()) {
            TextView view = UiKit.serifText(a, "点按查看全诗 ›", 10.5f, UiKit.JADE);
            LinearLayout.LayoutParams vp = UiKit.lp(-2, -2);
            vp.topMargin = UiKit.dp(a, 5);
            bubble.addView(view, vp);
            bubble.setClickable(true);
            bubble.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    a.showPoemDetail(sid);
                }
            });
        }
        wrap.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
        feed.addView(wrap);
    }

    void showThinking(int side) {
        if (thinkingView == null) {
            thinkingView = UiKit.serifText(a, "", 11.5f, UiKit.INK3);
            thinkingView.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams p = UiKit.lp(-1, -2);
            p.topMargin = UiKit.dp(a, 8);
            thinkingView.setLayoutParams(p);
        }
        thinkingView.setText("「" + AutoDuel.sideName(side) + "」沉吟中…");
        if (thinkingView.getParent() == null) feed.addView(thinkingView);
    }

    void hideThinking() {
        if (thinkingView != null && thinkingView.getParent() != null) {
            feed.removeView(thinkingView);
        }
    }

    void renderEnd() {
        if (ended) return;
        ended = true;
        if (duel == null) return;
        LinearLayout box = UiKit.col(a);
        box.setPadding(UiKit.dp(a, 18), UiKit.dp(a, 16), UiKit.dp(a, 18), UiKit.dp(a, 16));
        box.setBackground(UiKit.roundStroke(UiKit.CARD, 16, UiKit.LINE, 1, a));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = UiKit.dp(a, 14);
        box.setLayoutParams(bp);

        TextView t = UiKit.serifText(a, "对答结束", 20, UiKit.RED);
        t.setTypeface(UiKit.serifBold());
        t.setGravity(Gravity.CENTER);
        box.addView(t);

        TextView r = UiKit.serifText(a, duel.endReason == null ? "" : duel.endReason, 12.5f, UiKit.INK2);
        r.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rp = UiKit.lp(-1, -2);
        rp.topMargin = UiKit.dp(a, 8);
        box.addView(r, rp);

        // 双方各自答了多少句
        int human = 0, machine = 0;
        for (AutoDuel.Step st : duel.steps()) {
            if (st.side == AutoDuel.SIDE_HUMAN) human++;
            else machine++;
        }
        TextView stat = UiKit.serifText(a, "共 " + duel.roundCount() + " 回合　「人」" + human
                + " 句　「机」" + machine + " 句", 11.5f, UiKit.INK3);
        stat.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sp = UiKit.lp(-1, -2);
        sp.topMargin = UiKit.dp(a, 6);
        box.addView(stat, sp);

        feed.addView(box);
        scrollDown();
    }
}
