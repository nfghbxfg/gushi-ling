package com.gushi.game;

/**
 * 文本归一化：抹平"标点 / 空格 / 繁简 / 全半角 / 异体字"造成的输入差异。
 *
 * 归一化只用于"匹配与判定"，不用于展示：界面始终展示诗库原文。
 */
public final class Normalizer {
    private Normalizer() {}

    /** 判断一个字符是否属于汉字（含常见扩展区）。 */
    public static boolean isHan(char c) {
        if (c >= 0x4E00 && c <= 0x9FFF) return true;   // CJK 基本区
        if (c >= 0x3400 && c <= 0x4DBF) return true;   // 扩展 A
        if (c >= 0xF900 && c <= 0xFAFF) return true;   // 兼容汉字
        return false;
    }

    /** 异体字/通假字词组归一（与构建脚本保持一致）。 */
    private static final String[][] VARIANTS = {
            {"沈舟", "沉舟"}, {"沈醉", "沉醉"}, {"沈默", "沉默"}, {"沈重", "沉重"},
            {"沈思", "沉思"}, {"沈吟", "沉吟"}, {"沈浮", "沉浮"}, {"沈沦", "沉沦"},
            {"沈沈", "沉沉"}, {"沈香", "沉香"}, {"沈迷", "沉迷"}, {"沈寂", "沉寂"},
            {"沈郁", "沉郁"}, {"沈痛", "沉痛"}, {"沈痾", "沉疴"}, {"沈埋", "沉埋"},
            {"牀", "床"}, {"峯", "峰"}, {"羣", "群"}, {"眞", "真"},
            {"閒", "闲"}, {"捲", "卷"}, {"掛", "挂"}, {"慾", "欲"},
            {"敎", "教"}, {"卽", "即"}, {"旣", "既"}, {"儘", "尽"},
            {"歎", "叹"}, {"鷰", "燕"}, {"疎", "疏"}, {"徧", "遍"},
    };

    public static String fixVariants(String s) {
        for (String[] p : VARIANTS) {
            if (s.indexOf(p[0]) >= 0) s = s.replace(p[0], p[1]);
        }
        return s;
    }

    /**
     * 归一化：去空白与标点，繁体转简体，全角转半角，异体字归一。
     * 只保留汉字字符。
     */
    public static String norm(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0xFF01 && c <= 0xFF5E) {         // 全角 ASCII -> 半角
                c = (char) (c - 0xFEE0);
            }
            if (!isHan(c)) continue;
            sb.append(T2S.convert(c));
        }
        return fixVariants(sb.toString());
    }

    /** 归一化的同时返回"是否含标点/空白分隔"，用于识别玩家是否把两句一起提交。 */
    public static boolean hasBreak(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ("，,。.；;！!？?、\n\r|/".indexOf(c) >= 0) return true;
        }
        return false;
    }

    /** 按停顿切成若干"句"。 */
    public static String[] splitClauses(String s) {
        if (s == null) return new String[0];
        String[] raw = s.split("[,，。.；;！!？?、\\n\\r|/]+");
        java.util.List<String> out = new java.util.ArrayList<String>();
        for (String r : raw) {
            String n = norm(r);
            if (n.length() > 0) out.add(n);
        }
        return out.toArray(new String[0]);
    }

    /**
     * 受限编辑距离（Levenshtein）。超过 limit 立即返回 limit+1，避免大开销。
     */
    public static int distance(String a, String b, int limit) {
        int la = a.length(), lb = b.length();
        if (Math.abs(la - lb) > limit) return limit + 1;
        if (la == 0) return lb;
        if (lb == 0) return la;
        int[] prev = new int[lb + 1];
        int[] cur = new int[lb + 1];
        for (int j = 0; j <= lb; j++) prev[j] = j;
        for (int i = 1; i <= la; i++) {
            cur[0] = i;
            int best = cur[0];
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= lb; j++) {
                int cost = (ca == b.charAt(j - 1)) ? 0 : 1;
                int v = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
                cur[j] = v;
                if (v < best) best = v;
            }
            if (best > limit) return limit + 1;
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[lb];
    }

    /** 统计两串在相同位置上不同的字数（长度不同则取公共长度部分）。 */
    public static int diffPositions(String a, String b) {
        int n = Math.min(a.length(), b.length());
        int d = 0;
        for (int i = 0; i < n; i++) if (a.charAt(i) != b.charAt(i)) d++;
        return d + Math.abs(a.length() - b.length());
    }
}
