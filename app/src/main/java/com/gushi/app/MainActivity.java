package com.gushi.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gushi.game.Difficulty;
import com.gushi.game.PoemDB;
import com.gushi.game.Session;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;

public class MainActivity extends Activity {

    public static final String PREFS = "gushi";
    /** 启动时后台预热的常见令字，避免第一次出句时扫描全库造成的卡顿。 */
    private static final char[] WARM_CHARS = "花月风春山水云雨雪江天日夜秋人心酒诗".toCharArray();

    PoemDB db;
    String pairs = "";
    FrameLayout root;
    int difficultyIdx = 1;
    GameScreen game;
    AutoDuelScreen duelScreen;
    /** 当前页面标识：loading / home / game / duel / rules / leaderboard / library / detail。 */
    String page = "loading";
    View gameView;
    View duelView;
    /** 保持 poems.bin 的 AssetFileDescriptor 引用，避免被回收关闭底层 FD。 */
    android.content.res.AssetFileDescriptor poemAfd;

    final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean destroyed = false;
    private boolean loading = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().setStatusBarColor(UiKit.PAPER2);
        getWindow().setNavigationBarColor(UiKit.PAPER2);
        if (Build.VERSION.SDK_INT >= 23) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        SharedPreferences sp = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        difficultyIdx = sp.getInt("difficulty", 1);

        root = new FrameLayout(this);
        root.setBackgroundColor(UiKit.PAPER);
        setContentView(root);
        showLoading();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        detachGame();
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ------------------------------------------------------------------ 启动

    void showLoading() {
        if (loading) return;
        loading = true;

        LinearLayout l = UiKit.col(this);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(UiKit.PAPER);

        TextView seal = new TextView(this);
        seal.setText("诗");
        seal.setTextSize(17);
        seal.setTextColor(0xFFFFF7EC);
        seal.setTypeface(UiKit.serifBold());
        seal.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(UiKit.RED);
        bg.setCornerRadius(UiKit.dp(this, 8));
        seal.setBackground(bg);
        int sz = UiKit.dp(this, 44);
        l.addView(seal, new LinearLayout.LayoutParams(sz, sz));

        TextView t = UiKit.serifText(this, "古  诗  令", 30, UiKit.INK);
        t.setTypeface(UiKit.serifBold());
        t.setLetterSpacing(0.14f);
        LinearLayout.LayoutParams tp = UiKit.lp(-2, -2);
        tp.topMargin = UiKit.dp(this, 16);
        l.addView(t, tp);

        final TextView sub = UiKit.serifText(this, "正在铺开诗卷…", 14, UiKit.INK2);
        LinearLayout.LayoutParams sp = UiKit.lp(-2, -2);
        sp.topMargin = UiKit.dp(this, 12);
        l.addView(sub, sp);

        root.removeAllViews();
        root.addView(l, new FrameLayout.LayoutParams(-1, -1));

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    InputStream in = getAssets().open("poemdb.bin");
                    final PoemDB d = PoemDB.load(in);
                    // 全诗详情索引（按块压缩存储，按需解压，常驻内存很小；要求 asset 不压缩）
                    try {
                        android.content.res.AssetFileDescriptor afd = getAssets().openFd("poems.bin");
                        java.io.FileInputStream pf = new java.io.FileInputStream(afd.getFileDescriptor());
                        d.loadPoems(pf, afd.getStartOffset(), afd.getLength());
                        poemAfd = afd;
                    } catch (Throwable ignored) {
                    }
                    // 常见字频次表（工具预生成）：接龙尾字常见度、飞花令令字频率都基于它
                    try {
                        d.loadCharFreq(getAssets().open("char_freq.txt"));
                    } catch (Throwable ignored) {
                    }
                    d.buildIndex();
                    final String p = readAsset("dual_pairs.txt");
                    if (destroyed) return;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            db = d;
                            pairs = p;
                            showHome();
                            startWarmUp(d);
                        }
                    });
                } catch (final Throwable e) {
                    if (destroyed) return;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            showLoadError(e);
                        }
                    });
                }
            }
        }, "poem-load").start();
    }

    /** 加载失败：给出原因与重试入口，而不是卡在加载页。 */
    private void showLoadError(Throwable e) {
        LinearLayout l = UiKit.col(this);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(UiKit.PAPER);
        l.setPadding(UiKit.dp(this, 32), 0, UiKit.dp(this, 32), 0);
        TextView t = UiKit.serifText(this, "诗库加载失败", 22, UiKit.RED);
        t.setTypeface(UiKit.serifBold());
        l.addView(t);
        TextView msg = UiKit.serifText(this, String.valueOf(e.getMessage()), 13, UiKit.INK2);
        msg.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams mp = UiKit.lp(-1, -2);
        mp.topMargin = UiKit.dp(this, 10);
        l.addView(msg, mp);
        TextView retry = UiKit.button(this, "重新加载", true);
        LinearLayout.LayoutParams rp = UiKit.lp(UiKit.dp(this, 180), -2);
        rp.topMargin = UiKit.dp(this, 22);
        retry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showLoading();
            }
        });
        l.addView(retry, rp);
        root.removeAllViews();
        root.addView(l, new FrameLayout.LayoutParams(-1, -1));
    }

    private void startWarmUp(final PoemDB d) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    d.warmUp(WARM_CHARS);
                } catch (Throwable ignored) {
                }
            }
        }, "poem-warm").start();
    }

    String readAsset(String name) throws Exception {
        BufferedReader r = new BufferedReader(new InputStreamReader(getAssets().open(name), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) sb.append(line).append('\n');
        r.close();
        return sb.toString();
    }

    // ------------------------------------------------------------------ 页面

    public void setScreen(View v) {
        root.removeAllViews();
        root.addView(v, new FrameLayout.LayoutParams(-1, -1));
        UiKit.fadeIn(v);
    }

    private void detachGame() {
        if (game != null) {
            game.detach();
            game = null;
        }
        if (duelScreen != null) {
            duelScreen.detach();
            duelScreen = null;
        }
    }

    public void showHome() {
        detachGame();
        gameView = null;
        duelView = null;
        View v = new HomeScreen(this).build();
        page = "home";
        setScreen(v);
    }

    public void showGame(Session.Mode mode) {
        detachGame();
        game = new GameScreen(this, mode);
        gameView = game.build();
        duelView = null;
        page = "game";
        setScreen(gameView);
    }

    /** 人机对战（自动对答观战）：每个玩法都可进入。 */
    public void showAutoDuel(Session.Mode mode) {
        detachGame();
        duelScreen = new AutoDuelScreen(this, mode);
        duelView = duelScreen.build();
        gameView = null;
        page = "duel";
        setScreen(duelView);
    }

    public void showRules() {
        detachGame();
        gameView = null;
        duelView = null;
        page = "rules";
        setScreen(new InfoScreen(this, InfoScreen.Page.RULES).build());
    }

    public void showLeaderboard() {
        detachGame();
        gameView = null;
        duelView = null;
        page = "leaderboard";
        setScreen(new LeaderboardScreen(this).build());
    }

    public void showLibrary() {
        detachGame();
        gameView = null;
        duelView = null;
        page = "library";
        setScreen(new InfoScreen(this, InfoScreen.Page.LIBRARY).build());
    }

    /**
     * 点击诗句查看全诗详情：只切换视图，不销毁当前对局（Session / 人机对战进度与界面状态原样保留），
     * 返回时直接恢复原来的对战界面，不影响进程。
     */
    public void showPoemDetail(int sentenceId) {
        if (db == null || !db.hasPoems()) return;
        PoemDB.Poem poem = db.poemOf(sentenceId);
        if (poem == null) return;
        String cur = db.text(sentenceId);
        page = "detail";
        setScreen(new PoemDetailScreen(this, poem, cur).build());
    }

    /** 从全诗详情返回对应对局界面。 */
    public void closePoemDetail() {
        if (game != null && gameView != null) {
            page = "game";
            setScreen(gameView);
        } else if (duelScreen != null && duelView != null) {
            page = "duel";
            setScreen(duelView);
        } else {
            showHome();
        }
    }

    boolean destroyed() {
        return destroyed;
    }

    public Difficulty difficulty() {
        return Difficulty.byIndex(difficultyIdx);
    }

    public void setDifficulty(int idx) {
        difficultyIdx = idx;
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("difficulty", idx).apply();
    }

    @Override
    public void onBackPressed() {
        if ("detail".equals(page)) {
            closePoemDetail();
            return;
        }
        if ("game".equals(page) && game != null) {
            if (!game.ended && game.s != null) {
                game.confirmExit();
            } else {
                showHome();
            }
            return;
        }
        if ("duel".equals(page) && duelScreen != null) {
            showHome();
            return;
        }
        if (!"home".equals(page)) {
            // 排行榜 / 规则 / 诗库说明等次级页面：返回首页，而不是直接退出应用
            if (db != null) showHome();
            else super.onBackPressed();
            return;
        }
        super.onBackPressed();
    }
}
