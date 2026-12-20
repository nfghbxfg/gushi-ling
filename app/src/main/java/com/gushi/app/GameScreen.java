package com.gushi.app;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.gushi.game.Normalizer;
import com.gushi.game.Session;
import com.gushi.game.Verdict;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 对局界面。
 *
 * 线程模型：所有 Session 操作（开局、判定、对手应答、提示）都在单线程 executor 里串行执行，
 * UI 线程只做渲染；每次开局有一个 generation，切换/重开后旧任务的结果会被丢弃。
 */
public class GameScreen {

    private final MainActivity a;
    private final Session.Mode mode;
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private volatile boolean active = true;
    private volatile int gen = 0;

    /** 应用应答前的"沉吟"间隔（毫秒），让对答有节奏感。 */
    static final long AI_THINK_MS = 1100;

    Session s;
    boolean ended;
    boolean recorded;
    volatile boolean busy = true;
    /** 飞花令/双飞令的自定义令字（0 表示随机）。 */
    char customT1;
    char customT2;
    TextView customBtn;

    LinearLayout feed;
    ScrollView scroll;
    EditText input;
    TextView tokenView;
    TextView tokenLabel;
    TextView tokenDesc;
    TextView statusView;
    TextView tipView;
    TextView submitBtn;
    TextView hintBtn;
    TextView thinkingView;
    LinearLayout inputBar;

    public GameScreen(MainActivity a, Session.Mode mode) {
        this.a = a;
        this.mode = mode;
    }

    /** 页面被替换时调用：停止接收回调并关闭后台线程。 */
    public void detach() {
        active = false;
        exec.shutdownNow();
    }

    private void postUi(final int myGen, final Runnable r) {
        a.ui.post(new Runnable() {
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
                if (!ended && s != null) confirmExit();
                else a.showHome();
            }
        });
        bar.addView(back);
        TextView title = UiKit.serifText(a, mode.label, 18, UiKit.INK);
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
        if (mode == Session.Mode.FEIHUA || mode == Session.Mode.SHUANGFEI) {
            View sp2 = new View(a);
            tokenRow.addView(sp2, new LinearLayout.LayoutParams(0, 1, 1));
            customBtn = UiKit.tv(a, "自定义令字", 11.5f, UiKit.JADE, UiKit.serifBold());
            customBtn.setPadding(UiKit.dp(a, 10), UiKit.dp(a, 5), UiKit.dp(a, 10), UiKit.dp(a, 5));
            customBtn.setBackground(UiKit.roundStroke(UiKit.CARD, 14, UiKit.JADE, 1, a));
            customBtn.setClickable(true);
            customBtn.setFocusable(true);
            customBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showCustomDialog();
                }
            });
            tokenRow.addView(customBtn);
        }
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

        // ---- 底部输入
        inputBar = UiKit.col(a);
        inputBar.setPadding(UiKit.dp(a, 14), UiKit.dp(a, 8), UiKit.dp(a, 14), UiKit.dp(a, 14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(UiKit.PAPER2);
        inputBar.setBackground(bg);

        tipView = UiKit.serifText(a, "", 12, UiKit.JADE);
        tipView.setVisibility(View.GONE);
        LinearLayout.LayoutParams tipP = UiKit.lp(-1, -2);
        tipP.bottomMargin = UiKit.dp(a, 8);
        inputBar.addView(tipView, tipP);

        LinearLayout row1 = UiKit.row(a);
        input = new EditText(a);
        input.setHint("写下你的诗句…");
        input.setHintTextColor(UiKit.INK3);
        input.setTextSize(16);
        input.setTypeface(UiKit.serif());
        input.setTextColor(UiKit.INK);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setPadding(UiKit.dp(a, 14), UiKit.dp(a, 11), UiKit.dp(a, 14), UiKit.dp(a, 11));
        input.setBackground(UiKit.roundStroke(UiKit.CARD, 12, UiKit.LINE, 1, a));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, -2, 1);
        ip.rightMargin = UiKit.dp(a, 10);
        row1.addView(input, ip);
        submitBtn = UiKit.button(a, "提交", true);
        submitBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onSubmit();
            }
        });
        row1.addView(submitBtn);
        inputBar.addView(row1);

        LinearLayout row2 = UiKit.row(a);
        LinearLayout.LayoutParams r2 = UiKit.lp(-1, -2);
        r2.topMargin = UiKit.dp(a, 10);
        inputBar.addView(row2, r2);
        hintBtn = UiKit.button(a, "提示", false);
        hintBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onHint();
            }
        });
        row2.addView(hintBtn, new LinearLayout.LayoutParams(0, -2, 1));
        TextView restart = UiKit.button(a, "重开", false);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -2, 1);
        rp.leftMargin = UiKit.dp(a, 8);
        rp.rightMargin = UiKit.dp(a, 8);
        restart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startSession(customT1, customT2);
            }
        });
        row2.addView(restart, rp);
        TextView quit = UiKit.button(a, "认输", false);
        quit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (busy || ended || s == null) return;
                s.forfeit();
                ended = true;
                if (tipView != null) tipView.setVisibility(View.GONE);
                setInputEnabled(false);
                renderEnd();
            }
        });
        row2.addView(quit, new LinearLayout.LayoutParams(0, -2, 1));

        page.addView(inputBar);

        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEND
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    onSubmit();
                    return true;
                }
                return false;
            }
        });

        setInputEnabled(false);
        statusView.setText("正在铺开诗卷…");
        startSession((char) 0, (char) 0);
        return page;
    }

    // ------------------------------------------------------------------ 开局

    void startSession(final char t1, final char t2) {
        final int myGen = ++gen;
        busy = true;
        ended = false;
        recorded = false;
        s = null;
        setInputEnabled(false);
        feed.removeAllViews();
        tipView.setVisibility(View.GONE);
        statusView.setText("正在布阵…");
        tokenLabel.setText("");
        tokenView.setText("");
        tokenDesc.setText("");
        input.setHint("写下你的诗句…");
        final long seed = System.nanoTime();
        final MainActivity act = a;
        exec.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final Session ns = Session.create(act.db, mode, act.difficulty(), seed, t1, t2, act.pairs);
                    postUi(myGen, new Runnable() {
                        @Override
                        public void run() {
                            s = ns;
                            busy = false;
                            renderHeader();
                            List<Session.Round> rs = ns.rounds();
                            for (int i = 0; i < rs.size(); i++) {
                                Session.Round r = rs.get(i);
                                addBubble(r.byPlayer, r.text, r.source, r.note, r.tier, r.famous, r.unverified, r.sentenceId, true);
                            }
                            setInputEnabled(true);
                            scrollDown();
                        }
                    });
                } catch (final Throwable e) {
                    postUi(myGen, new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            statusView.setText("开局失败");
                            showTip("开局失败：" + e.getMessage() + "，请点「重开」重试。", UiKit.RED);
                        }
                    });
                }
            }
        });
    }

    void renderHeader() {
        if (s == null) return;
        StringBuilder sb = new StringBuilder();
        sb.append("回合 ").append(s.roundCount()).append("　得分 ").append(s.score);
        if (s.diff.hintLimit < 0) sb.append("　提示不限");
        else sb.append("　提示 ").append(s.hintsUsed).append("/").append(s.diff.hintLimit);
        statusView.setText(sb.toString());
        if (mode == Session.Mode.RELAY) {
            char c = (char) s.requiredHead;
            tokenLabel.setText("接龙字");
            tokenView.setText("「" + c + "」");
            String lv = "";
            if (a.db.hasCharFreq() && a.db.charRank(c) > 0) {
                lv = "（" + com.gushi.game.PoemDB.charLevelName(a.db.charLevel(c)) + "字，出现于 "
                        + a.db.charFreq(c) + " 句）";
            }
            tokenDesc.setText("下一句的第一个字必须是「" + c + "」" + lv);
            input.setHint("以「" + c + "」开头的诗句…");
        } else if (mode == Session.Mode.FEIHUA) {
            tokenLabel.setText("令字");
            tokenView.setText("「" + s.token1 + "」");
            String cnt = a.db.hasCharFreq() ? "（诗库中出现于 " + a.db.charFreq(s.token1) + " 句）" : "";
            tokenDesc.setText("说出一句含有「" + s.token1 + "」的诗句，不可重复" + cnt);
            input.setHint("含「" + s.token1 + "」字的诗句…");
        } else {
            tokenLabel.setText("双令字");
            tokenView.setText("「" + s.token1 + "」「" + s.token2 + "」");
            tokenDesc.setText("同一句诗中必须同时出现这两个令字");
            input.setHint("同一句里同时含「" + s.token1 + "」「" + s.token2 + "」…");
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

    void setInputEnabled(boolean on) {
        input.setEnabled(on);
        submitBtn.setAlpha(on ? 1f : 0.45f);
        submitBtn.setClickable(on);
        hintBtn.setAlpha(on ? 1f : 0.55f);
        inputBar.setAlpha(on ? 1f : 0.82f);
    }

    void showTip(String text, int color) {
        tipView.setText(text);
        tipView.setTextColor(color);
        tipView.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------------ 气泡

    void addBubble(boolean mine, String text, String source, String note, int tier,
                   boolean famous, boolean unverified, final int sentenceId, boolean silent) {
        LinearLayout wrap = UiKit.col(a);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, -2);
        wp.topMargin = UiKit.dp(a, 9);
        wrap.setLayoutParams(wp);
        wrap.setGravity(mine ? Gravity.END : Gravity.START);

        LinearLayout bubble = UiKit.col(a);
        bubble.setPadding(UiKit.dp(a, 14), UiKit.dp(a, 10), UiKit.dp(a, 14), UiKit.dp(a, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(mine ? 0xFFF3E3DC : UiKit.CARD);
        bg.setCornerRadius(UiKit.dp(a, 14));
        bubble.setBackground(bg);

        LinearLayout who = UiKit.row(a);
        TextView tag = UiKit.tv(a, mine ? "你" : "对手", 10.5f,
                mine ? UiKit.RED : UiKit.JADE, UiKit.serifBold());
        who.addView(tag);
        if (tier >= 0) {
            TextView lv = UiKit.tv(a, "· " + UiKit.tierLabel(tier, famous), 10.5f,
                    UiKit.tierLabelColor(tier, famous), UiKit.serif());
            lv.setPadding(UiKit.dp(a, 5), 0, 0, 0);
            who.addView(lv);
        }
        if (unverified) {
            TextView lv = UiKit.tv(a, "· 库外", 10.5f, UiKit.INK3, UiKit.serif());
            lv.setPadding(UiKit.dp(a, 5), 0, 0, 0);
            who.addView(lv);
        }
        bubble.addView(who);

        TextView tx = UiKit.serifText(a, text, 18, UiKit.INK);
        tx.setMaxWidth(UiKit.dp(a, 300));
        LinearLayout.LayoutParams tlp = UiKit.lp(-2, -2);
        tlp.topMargin = UiKit.dp(a, 3);
        bubble.addView(tx, tlp);

        if (source != null && source.length() > 0) {
            TextView src = UiKit.serifText(a, source, 11, UiKit.INK3);
            LinearLayout.LayoutParams sp2 = UiKit.lp(-2, -2);
            sp2.topMargin = UiKit.dp(a, 4);
            bubble.addView(src, sp2);
        }
        if (note != null && note.length() > 0) {
            TextView nt = UiKit.serifText(a, note, 11, 0xFF7A6A5A);
            LinearLayout.LayoutParams np = UiKit.lp(-2, -2);
            np.topMargin = UiKit.dp(a, 5);
            bubble.addView(nt, np);
        }
        final boolean hasPoem = sentenceId >= 0 && a.db != null && a.db.hasPoems();
        if (hasPoem) {
            TextView view = UiKit.serifText(a, "点按查看全诗 ›", 10.5f, UiKit.JADE);
            LinearLayout.LayoutParams vp = UiKit.lp(-2, -2);
            vp.topMargin = UiKit.dp(a, 5);
            bubble.addView(view, vp);
            bubble.setClickable(true);
            bubble.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    a.showPoemDetail(sentenceId);
                }
            });
        }
        wrap.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
        feed.addView(wrap);
        if (!silent) scrollDown();
    }

    void showThinking() {
        if (thinkingView == null) {
            thinkingView = UiKit.serifText(a, "对手沉吟中…", 11.5f, UiKit.INK3);
            thinkingView.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams p = UiKit.lp(-1, -2);
            p.topMargin = UiKit.dp(a, 8);
            thinkingView.setLayoutParams(p);
        }
        if (thinkingView.getParent() == null) feed.addView(thinkingView);
    }

    void hideThinking() {
        if (thinkingView != null && thinkingView.getParent() != null) {
            feed.removeView(thinkingView);
        }
    }

    // ------------------------------------------------------------------ 提交

    void onSubmit() {
        if (busy || ended || s == null) return;
        final String raw = input.getText().toString().trim();
        if (raw.length() == 0) return;
        final int myGen = gen;
        final Session cur = s;
        busy = true;
        setInputEnabled(false);

        exec.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final Verdict v = cur.submit(raw);
                    if (!v.ok()) {
                        postUi(myGen, new Runnable() {
                            @Override
                            public void run() {
                                busy = false;
                                setInputEnabled(true);
                                showTip(v.message, UiKit.RED);
                            }
                        });
                        return;
                    }
                    postUi(myGen, new Runnable() {
                        @Override
                        public void run() {
                            tipView.setVisibility(View.GONE);
                            input.setText("");
                            boolean vfamous = v.sentenceId >= 0 && a.db.famous(v.sentenceId);
                            addBubble(true, v.canonical != null ? v.canonical : raw,
                                    v.source, v.code == Verdict.Code.OK_VARIANT ? v.message
                                            : v.code == Verdict.Code.OK_UNVERIFIED ? "系统未收录，按规则有效" : null,
                                    v.tier, vfamous, v.code == Verdict.Code.OK_UNVERIFIED, v.sentenceId, false);
                            showThinking();
                            scrollDown();
                        }
                    });
                    if (!active || gen != myGen) return;
                    cur.acceptPlayer(v);
                    // 应用"沉吟"片刻再作答：两个回答之间留出间隔，便于观看
                    a.ui.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (!active || gen != myGen || a.destroyed()) return;
                            hideThinking();
                            List<Session.Round> rs = cur.rounds();
                            Session.Round last = rs.get(rs.size() - 1);
                            if (!last.byPlayer) {
                                addBubble(false, last.text, last.source, last.note, last.tier,
                                        last.famous, false, last.sentenceId, false);
                            }
                            busy = false;
                            renderHeader();
                            if (cur.turn == Session.Turn.OVER) {
                                ended = true;
                                setInputEnabled(false);
                                renderEnd();
                            } else {
                                setInputEnabled(true);
                            }
                        }
                    }, AI_THINK_MS);
                } catch (final Throwable e) {
                    postUi(myGen, new Runnable() {
                        @Override
                        public void run() {
                            hideThinking();
                            busy = false;
                            setInputEnabled(true);
                            showTip("处理出错，请点「重开」继续：" + e.getMessage(), UiKit.RED);
                        }
                    });
                }
            }
        });
    }

    // ------------------------------------------------------------------ 提示

    void onHint() {
        if (busy || ended || s == null) return;
        if (!s.hintAvailable()) {
            showTip("本局提示已用完。凭记忆再接一句吧。", UiKit.INK2);
            return;
        }
        final int myGen = gen;
        final Session cur = s;
        busy = true;
        setInputEnabled(false);
        exec.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final Session.Hint h = cur.hint();
                    postUi(myGen, new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            setInputEnabled(true);
                            if (h == null) {
                                showTip("暂时没有更多提示了。", UiKit.INK2);
                            } else {
                                showTip(h.text, UiKit.JADE);
                                renderHeader();
                                scrollDown();
                            }
                        }
                    });
                } catch (final Throwable e) {
                    postUi(myGen, new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            setInputEnabled(true);
                            showTip("提示生成失败：" + e.getMessage(), UiKit.RED);
                        }
                    });
                }
            }
        });
    }

    // ------------------------------------------------------------------ 自定义令字

    void showCustomDialog() {
        final EditText et = new EditText(a);
        et.setSingleLine(true);
        et.setTextSize(16);
        et.setTypeface(UiKit.serif());
        et.setTextColor(UiKit.INK);
        et.setHintTextColor(UiKit.INK3);
        et.setHint(mode == Session.Mode.FEIHUA ? "输入 1 个汉字（留空 = 随机）"
                : "输入 2 个汉字，如：春风（留空 = 随机）");
        et.setPadding(UiKit.dp(a, 14), UiKit.dp(a, 11), UiKit.dp(a, 14), UiKit.dp(a, 11));
        LinearLayout box = UiKit.col(a);
        box.setPadding(UiKit.dp(a, 18), UiKit.dp(a, 8), UiKit.dp(a, 18), 0);
        box.addView(et);
        TextView note = UiKit.serifText(a, mode == Session.Mode.FEIHUA
                ? "令字会写入本局规则：每句诗必须含有这个字。"
                : "两个令字须在同一句诗中同时出现，且不能相同。", 11.5f, UiKit.INK2);
        LinearLayout.LayoutParams np = UiKit.lp(-1, -2);
        np.topMargin = UiKit.dp(a, 8);
        box.addView(note, np);
        new AlertDialog.Builder(a)
                .setTitle(mode == Session.Mode.FEIHUA ? "自定义飞花令字" : "自定义双飞令字")
                .setView(box)
                .setPositiveButton("开始", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        applyCustom(et.getText().toString());
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    void applyCustom(String raw) {
        String norm = Normalizer.norm(raw == null ? "" : raw);
        if (norm.length() == 0) {
            customT1 = 0;
            customT2 = 0;
            startSession((char) 0, (char) 0);
            return;
        }
        final char c1;
        final char c2;
        if (mode == Session.Mode.FEIHUA) {
            if (norm.length() != 1) {
                showTip("飞花令的令字是 1 个汉字，请重新输入。", UiKit.RED);
                return;
            }
            c1 = norm.charAt(0);
            c2 = 0;
        } else {
            if (norm.length() != 2) {
                showTip("双飞令需要 2 个汉字（如「春风」），请重新输入。", UiKit.RED);
                return;
            }
            c1 = norm.charAt(0);
            c2 = norm.charAt(1);
        }
        final int myGen = gen;
        busy = true;
        setInputEnabled(false);
        showTip("正在校验令字…", UiKit.INK2);
        exec.execute(new Runnable() {
            @Override
            public void run() {
                final String err = Session.validateCustom(a.db, mode, c1, c2);
                final int cnt = err == null ? Session.tokenLineCount(a.db, mode, c1, c2) : 0;
                postUi(myGen, new Runnable() {
                    @Override
                    public void run() {
                        if (err != null) {
                            busy = false;
                            setInputEnabled(true);
                            showTip(err, UiKit.RED);
                            return;
                        }
                        customT1 = c1;
                        customT2 = c2;
                        startSession(c1, c2);
                        showTip("已设令字「" + (mode == Session.Mode.FEIHUA ? "" + c1 : "" + c1 + c2)
                                + "」：诗库中相关诗句 " + cnt + " 句。", UiKit.JADE);
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------ 结束

    void renderEnd() {
        setInputEnabled(false);
        boolean newBest = false;
        if (!recorded && s != null && s.score > 0) {
            recorded = true;
            Leaderboard.Entry e = new Leaderboard.Entry();
            e.score = s.score;
            e.rounds = s.roundCount();
            e.difficulty = a.difficultyIdx;
            e.date = System.currentTimeMillis();
            if (mode == Session.Mode.RELAY) e.token = String.valueOf((char) s.requiredHead);
            else if (mode == Session.Mode.FEIHUA) e.token = String.valueOf(s.token1);
            else e.token = "" + s.token1 + s.token2;
            newBest = Leaderboard.submit(a, mode, e);
        }
        LinearLayout box = UiKit.col(a);
        box.setPadding(UiKit.dp(a, 18), UiKit.dp(a, 16), UiKit.dp(a, 18), UiKit.dp(a, 16));
        box.setBackground(UiKit.roundStroke(UiKit.CARD, 16, UiKit.LINE, 1, a));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = UiKit.dp(a, 14);
        box.setLayoutParams(bp);

        if (newBest) {
            TextView nb = UiKit.serifText(a, "★ 新纪录 ★", 12, UiKit.GOLD);
            nb.setTypeface(UiKit.serifBold());
            nb.setGravity(Gravity.CENTER);
            box.addView(nb);
        }
        TextView t = UiKit.serifText(a, s.playerWon ? "你赢了" : "本局结束", 22,
                s.playerWon ? UiKit.RED : UiKit.INK);
        t.setTypeface(UiKit.serifBold());
        t.setGravity(Gravity.CENTER);
        box.addView(t);

        TextView r = UiKit.serifText(a, s.endReason == null ? "" : s.endReason, 12.5f, UiKit.INK2);
        r.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rp = UiKit.lp(-1, -2);
        rp.topMargin = UiKit.dp(a, 8);
        box.addView(r, rp);

        // 常见度统计
        int[] tc = new int[5];
        int mine = 0;
        for (Session.Round rr : s.rounds()) {
            if (rr.byPlayer) {
                mine++;
                if (rr.tier >= 0 && rr.tier < 5) tc[rr.tier]++;
            }
        }
        StringBuilder sb = new StringBuilder("你共说了 ").append(mine).append(" 句：");
        String[] names = {"名句", "常见", "一般", "冷门", "生僻"};
        boolean first = true;
        for (int i = 0; i < 5; i++) {
            if (tc[i] > 0) {
                if (!first) sb.append("、");
                sb.append(names[i]).append(" ").append(tc[i]);
                first = false;
            }
        }
        TextView stat = UiKit.serifText(a, sb.toString(), 11.5f, UiKit.INK3);
        stat.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stp = UiKit.lp(-1, -2);
        stp.topMargin = UiKit.dp(a, 6);
        box.addView(stat, stp);

        TextView sc = UiKit.serifText(a, "共 " + s.roundCount() + " 回合 · 得分 " + s.score, 13, UiKit.GOLD);
        sc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams scp = UiKit.lp(-1, -2);
        scp.topMargin = UiKit.dp(a, 4);
        box.addView(sc, scp);

        LinearLayout btns = UiKit.row(a);
        LinearLayout.LayoutParams btp = UiKit.lp(-1, -2);
        btp.topMargin = UiKit.dp(a, 14);
        box.addView(btns, btp);
        TextView again = UiKit.button(a, "再来一局", true);
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startSession((char) 0, (char) 0);
            }
        });
        btns.addView(again, new LinearLayout.LayoutParams(0, -2, 1));
        TextView home = UiKit.button(a, "回到首页", false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0, -2, 1);
        hp.leftMargin = UiKit.dp(a, 10);
        home.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                a.showHome();
            }
        });
        btns.addView(home, hp);
        feed.addView(box);
        scrollDown();
    }

    /** 对局中返回/退出确认。 */
    void confirmExit() {
        if (!active) return;
        new AlertDialog.Builder(a)
                .setTitle("放弃本局？")
                .setMessage("当前进度不会保留。")
                .setPositiveButton("返回首页", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        a.showHome();
                    }
                })
                .setNegativeButton("继续对局", null)
                .show();
    }
}
