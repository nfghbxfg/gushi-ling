package com.gushi.app;

import android.content.Context;
import android.content.SharedPreferences;

import com.gushi.game.Session;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 本地排行榜：记录每个模式的历史最高分与前 5 名成绩。
 * 纯本地 SharedPreferences 持久化，不联网、不上传。
 */
public final class Leaderboard {

    public static final int MAX = 5;

    public static final class Entry {
        public int score;
        public int rounds;
        public int difficulty;   // 0 简单 / 1 普通 / 2 挑战
        public long date;        // 毫秒时间戳
        public String token;     // 接龙字 / 令字 / 双令字

        public String diffLabel() {
            return difficulty == 0 ? "简单" : difficulty == 1 ? "普通" : "挑战";
        }
    }

    private Leaderboard() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE);
    }

    private static String key(Session.Mode m) {
        return "lb_" + m.name();
    }

    public static List<Entry> list(Context c, Session.Mode m) {
        List<Entry> out = new ArrayList<Entry>();
        String raw = prefs(c).getString(key(m), "");
        if (raw == null || raw.isEmpty()) return out;
        String[] rows = raw.split("\n");
        for (String r : rows) {
            if (r.isEmpty()) continue;
            String[] f = r.split("\t");
            if (f.length < 5) continue;
            try {
                Entry e = new Entry();
                e.score = Integer.parseInt(f[0]);
                e.rounds = Integer.parseInt(f[1]);
                e.difficulty = Integer.parseInt(f[2]);
                e.date = Long.parseLong(f[3]);
                e.token = f[4];
                out.add(e);
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    /** 该模式的历史最高分；无记录返回 0。 */
    public static int best(Context c, Session.Mode m) {
        List<Entry> l = list(c, m);
        return l.isEmpty() ? 0 : l.get(0).score;
    }

    /** 记录一局成绩（保留前 5），返回是否刷新了历史最高分。 */
    public static boolean submit(Context c, Session.Mode m, Entry e) {
        if (e == null || e.score <= 0) return false;
        if (e.token == null) e.token = "";
        e.token = e.token.replace('\t', ' ').replace('\n', ' ');
        List<Entry> l = list(c, m);
        int oldBest = l.isEmpty() ? 0 : l.get(0).score;
        boolean dup = false;
        for (Entry x : l) {
            if (x.score == e.score && x.rounds == e.rounds && x.date == e.date) {
                dup = true;
                break;
            }
        }
        if (!dup) l.add(e);
        Collections.sort(l, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                if (a.score != b.score) return b.score - a.score;
                return Long.compare(b.date, a.date);
            }
        });
        List<Entry> out = new ArrayList<Entry>();
        for (Entry x : l) {
            if (out.size() >= MAX) break;
            out.add(x);
        }
        StringBuilder sb = new StringBuilder();
        for (Entry x : out) {
            sb.append(x.score).append('\t').append(x.rounds).append('\t')
                    .append(x.difficulty).append('\t').append(x.date).append('\t')
                    .append(x.token).append('\n');
        }
        prefs(c).edit().putString(key(m), sb.toString()).apply();
        return e.score > oldBest;
    }

    public static void clear(Context c) {
        prefs(c).edit()
                .remove(key(Session.Mode.RELAY))
                .remove(key(Session.Mode.FEIHUA))
                .remove(key(Session.Mode.SHUANGFEI))
                .apply();
    }
}
