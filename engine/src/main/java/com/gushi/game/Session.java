package com.gushi.game;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;

/**
 * 一局游戏的全部状态与规则。纯 Java，无 Android 依赖，可直接在 JVM 上做自动化测试。
 */
public final class Session {

    public enum Mode {
        RELAY("诗句接龙"),
        FEIHUA("飞花令"),
        SHUANGFEI("双飞令");

        public final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    public enum Turn {PLAYER, OVER}

    public static final class Round {
        public final boolean byPlayer;
        public final String text;
        public final String source;
        public final int tier;
        public final String note;
        public final boolean unverified;
        /** 是否属于"人工校准名句"（真正家喻户晓的那 1100 多句）。 */
        public final boolean famous;
        /** 诗句在诗库中的 id（-1 表示库外未收录，没有全诗可看）。 */
        public final int sentenceId;

        Round(boolean byPlayer, String text, String source, int tier, String note, boolean unverified, boolean famous, int sentenceId) {
            this.byPlayer = byPlayer;
            this.text = text;
            this.source = source;
            this.tier = tier;
            this.note = note;
            this.unverified = unverified;
            this.famous = famous;
            this.sentenceId = sentenceId;
        }
    }

    public static final class Hint {
        public final String text;
        public final String source;
        public final int level;
        /** 提示所指的诗句 id（便于测试与展示）。 */
        public final int sentenceId;

        Hint(String text, String source, int level, int sentenceId) {
            this.text = text;
            this.source = source;
            this.level = level;
            this.sentenceId = sentenceId;
        }
    }

    public final PoemDB db;
    public final Mode mode;
    public final Difficulty diff;
    public final Sampler.Sample set;
    public final long seed;

    public char token1;
    public char token2;
    /** 接龙当前要求的首字；0 表示无。 */
    public int requiredHead;
    public Turn turn = Turn.PLAYER;
    public int score;
    public int hintsUsed;
    public String endReason;
    public boolean playerWon;

    private final List<Round> rounds = new ArrayList<Round>();
    private final List<String> usedNorm = new ArrayList<String>();
    private final HashSet<Integer> usedIds = new HashSet<Integer>();
    private final Random rnd;
    private int hintStage;
    private int[] dualCache;

    private Session(PoemDB db, Mode mode, Difficulty diff, Sampler.Sample set, long seed) {
        this.db = db;
        this.mode = mode;
        this.diff = diff;
        this.set = set;
        this.seed = seed;
        this.rnd = new Random(seed * 31 + 7);
    }

    // ---------------------------------------------------------------- 开局

    public static Session create(PoemDB db, Mode mode, Difficulty diff, long seed,
                                 char t1, char t2, String dualPairs) {
        Sampler.Sample set = Sampler.sample(db, mode, diff, seed);
        Session s = new Session(db, mode, diff, set, seed);

        if (mode == Mode.RELAY) {
            int first = s.pickOpening(1);
            if (first < 0) first = s.pickOpening(4);
            if (first < 0) throw new IllegalStateException("诗库为空");
            s.addRound(false, first, null, false);
            s.requiredHead = db.tailChar(first);
        } else if (mode == Mode.FEIHUA) {
            char tk = t1;
            if (tk == 0) tk = s.pickFeihuaToken();
            s.token1 = tk;
            // 保底：样本中至少要有少量含令字的句子（自定义冷门令字时尤其需要），上限受难度约束
            Sampler.guardToken(db, set, diff, tk);
            int first = s.pickAi();
            if (first >= 0) s.addRound(false, first, null, false);
        } else {
            char a = t1, b = t2;
            if (a == 0 || b == 0) {
                char[] pair = pickDualPair(db, set, diff, dualPairs, s.rnd);
                if (pair == null) throw new IllegalStateException("无法找到可玩的双飞令组合");
                a = pair[0];
                b = pair[1];
            }
            s.token1 = a;
            s.token2 = b;
            Sampler.guardDual(db, set, diff, a, b);
            int first = s.pickAi();
            if (first >= 0) s.addRound(false, first, null, false);
        }
        return s;
    }

    private int pickOpening(int maxTier) {
        // 开局句：优先核心/常见，长度 5~14；接龙时要求尾字是"好接字"
        int need = diff == Difficulty.EASY ? 8 : diff == Difficulty.NORMAL ? 5 : 2;
        for (int pass = 0; pass < 3; pass++) {
            List<Integer> cand = new ArrayList<Integer>();
            for (int id : set.ids) {
                if (db.tier(id) > maxTier) continue;
                if (pass == 0 && diff != Difficulty.HARD && !db.famous(id)) continue;
                int l = db.textLen(id);
                if (l < 5 || l > 14) continue;
                if ((pass <= 1) && mode == Mode.RELAY && db.coreHeadCount((char) db.tailChar(id)) < need) continue;
                // 接龙全局约束：应用的每一句（包括开局句）末字都须落在当前难度的常见字门槛内
                if (mode == Mode.RELAY && !tailCommonOk(id)) continue;
                cand.add(id);
            }
            if (!cand.isEmpty()) return cand.get(rnd.nextInt(cand.size()));
        }
        return -1;
    }

    /** 接龙：该句末字是否属于当前难度允许的"常见尾字"（常见字排名）。 */
    private boolean tailCommonOk(int id) {
        if (!db.hasCharFreq()) return true;
        int r = db.charRank((char) db.tailChar(id));
        return r > 0 && r <= diff.tailRankMax;
    }

    private static final char[] FEIHUA_TOKENS = (
            "花月风春山水云雨雪江天日夜秋人心酒诗梦松竹梅兰柳草莺燕鹤霜露星辰"
                    + "红白青黄绿香寒暖愁别离归乡思情泪酒歌舟楼亭桥窗灯烛帘")
            .toCharArray();

    private char pickFeihuaToken() {
        return pickFeihuaToken(db, diff, rnd);
    }

    /**
     * 按诗库中的"常见字"统计给令字池排序（句子数越多越靠前），再按难度取用：
     * 简单 = 最高频的 12 字；普通 = 前 30 字；挑战 = 跳过最高频的 12 字，在其余高频字中出令。
     * 这样简单/普通难度的令字在库中出现的句子多，玩家更容易接得上。
     */
    public static char pickFeihuaToken(PoemDB db, Difficulty diff, Random rnd) {
        char[] toks = FEIHUA_TOKENS.clone();
        if (db != null && db.hasCharFreq()) {
            for (int i = 1; i < toks.length; i++) {
                char c = toks[i];
                int fi = db.charFreq(c);
                int j = i - 1;
                while (j >= 0 && db.charFreq(toks[j]) < fi) {
                    toks[j + 1] = toks[j];
                    j--;
                }
                toks[j + 1] = c;
            }
        }
        if (diff == Difficulty.HARD) {
            return toks[12 + rnd.nextInt(toks.length - 12)];
        }
        int limit = diff == Difficulty.EASY ? 12 : 30;
        return toks[rnd.nextInt(Math.min(limit, toks.length))];
    }

    /** 简单难度专用的常见意象组合（两字都是实词、同句共现的名句多，玩家最容易想到）。 */
    private static final String[] EASY_DUAL = {
            "春风", "明月", "万里", "千里", "人间", "风雨", "归来", "东风", "流水", "白云",
            "青山", "山水", "落花", "秋风", "十年", "人生", "天地", "风月", "云山", "江南",
            "长江", "落日", "江山", "西风", "秋水", "今日"
    };

    private static boolean isEasyDual(String p) {
        for (String s : EASY_DUAL) if (s.equals(p)) return true;
        return false;
    }

    /**
     * 从双字组合池里按难度挑一个：
     * 简单 = 常见意象组合白名单（且核心交集 >= 15）；普通 = 核心交集 >= 8；挑战 = 核心交集 >= 3。
     */
    static char[] pickDualPair(PoemDB db, Sampler.Sample set, Difficulty diff,
                               String pairs, Random rnd) {
        if (pairs == null || pairs.isEmpty()) return null;
        int needCore = diff == Difficulty.EASY ? 5 : diff == Difficulty.NORMAL ? 6 : 3;
        String[] lines = pairs.split("\n");
        List<String> easy = new ArrayList<String>();
        List<String> ok = new ArrayList<String>();
        List<String> all = new ArrayList<String>();
        for (String ln : lines) {
            ln = ln.trim();
            if (ln.length() < 2) continue;
            String[] f = ln.split(",");
            String p = f[0];
            if (p.length() != 2) continue;
            all.add(p);
            int coreCnt = 0;
            try {
                if (f.length >= 4) coreCnt = Integer.parseInt(f[2].trim());
            } catch (Exception ignored) {
            }
            if (diff == Difficulty.EASY && coreCnt >= 5 && isEasyDual(p)) easy.add(p);
            if (coreCnt >= needCore) ok.add(p);
        }
        if (!easy.isEmpty()) ok = easy;
        if (ok.isEmpty()) ok = all;
        if (ok.isEmpty()) return null;
        String p = ok.get(rnd.nextInt(ok.size()));
        return new char[]{p.charAt(0), p.charAt(1)};
    }

    private static int countDual(PoemDB db, char a, char b) {
        int n = 0;
        for (int id : db.containing(a)) {
            if (db.text(id).indexOf(b) >= 0) n++;
            if (n > 5000) break;
        }
        return n;
    }

    /** 自定义令字校验：返回 null 表示可用，否则返回给玩家看的原因。 */
    public static String validateCustom(PoemDB db, Mode mode, char t1, char t2) {
        if (mode == Mode.FEIHUA) {
            if (!Normalizer.isHan(t1)) return "请只输入 1 个汉字作为令字。";
            int n = db.containing(t1).length;
            if (n < 3) return "诗库中含「" + t1 + "」的句子太少（" + n + " 句），换一个常用字试试。";
            return null;
        }
        if (mode == Mode.SHUANGFEI) {
            if (!Normalizer.isHan(t1) || !Normalizer.isHan(t2)) return "请输入 2 个汉字作为双飞令字。";
            if (t1 == t2) return "双飞令的两个令字需要不同。";
            int n = Sampler.dualIntersect(db, t1, t2).length;
            if (n < 2) return "诗库中同一句同时含「" + t1 + "」「" + t2 + "」的句子太少（" + n + " 句），换一组试试。";
            return null;
        }
        return null;
    }

    /** 某令字在诗库中的句子数（UI 展示"该字在库中出现 N 句"）。 */
    public static int tokenLineCount(PoemDB db, Mode mode, char t1, char t2) {
        if (mode == Mode.FEIHUA) return db.containing(t1).length;
        if (mode == Mode.SHUANGFEI) return Sampler.dualIntersect(db, t1, t2).length;
        return db.byHead(t1).length;
    }

    // ---------------------------------------------------------------- 判定

    public Verdict submit(String raw) {
        if (turn != Turn.PLAYER) {
            return new Verdict(Verdict.Code.ERR_EMPTY, "本局已结束。", -1, null, null, 0, 0);
        }
        String norm = Normalizer.norm(raw);
        if (norm.length() == 0) {
            return new Verdict(Verdict.Code.ERR_EMPTY, "请输入一句诗。", -1, null, null, 0, 0);
        }

        // 双飞令：先做"同一句"的判定，这是规则核心
        String effective = norm;
        if (mode == Mode.SHUANGFEI) {
            String[] cls = Normalizer.splitClauses(raw);
            if (cls.length >= 2) {
                String both = null;
                boolean c1 = false, c2 = false;
                for (String c : cls) {
                    if (c.indexOf(token1) >= 0 && c.indexOf(token2) >= 0) {
                        both = c;
                        break;
                    }
                    if (c.indexOf(token1) >= 0) c1 = true;
                    if (c.indexOf(token2) >= 0) c2 = true;
                }
                if (both != null) {
                    effective = both;
                } else if (c1 && c2) {
                    return new Verdict(Verdict.Code.ERR_TWO_CLAUSES,
                            "双飞令要求「同一句」中同时出现「" + token1 + "」和「" + token2
                                    + "」，你把它们分在了两句里。", -1, null, null, 0, 0);
                }
            }
        } else if (mode == Mode.FEIHUA) {
            String[] cls = Normalizer.splitClauses(raw);
            if (cls.length >= 2) {
                for (String c : cls) {
                    if (c.indexOf(token1) >= 0) {
                        effective = c;
                        break;
                    }
                }
            }
        } else {
            String[] cls = Normalizer.splitClauses(raw);
            if (cls.length >= 2) effective = cls[0];
        }

        if (effective.length() < 2) {
            return new Verdict(Verdict.Code.ERR_TOO_SHORT, "句子太短，请补全后提交。", -1, null, null, 0, 0);
        }
        if (effective.length() > 40) {
            return new Verdict(Verdict.Code.ERR_TOO_LONG, "这段太长啦，请只提交一句诗。", -1, null, null, 0, 0);
        }

        // 规则约束
        if (mode == Mode.RELAY) {
            if (effective.charAt(0) != (char) requiredHead) {
                return new Verdict(Verdict.Code.ERR_RELAY_HEAD,
                        "接龙要求用上句末字「" + (char) requiredHead + "」作为你这句的第一个字，"
                                + "你这句以「" + effective.charAt(0) + "」开头。", -1, null, null, 0, 0);
            }
        } else if (mode == Mode.FEIHUA) {
            if (effective.indexOf(token1) < 0) {
                return new Verdict(Verdict.Code.ERR_NO_TOKEN,
                        "飞花令要求句中含有令字「" + token1 + "」，这句里没有哦。", -1, null, null, 0, 0);
            }
        } else {
            boolean hasA = effective.indexOf(token1) >= 0;
            boolean hasB = effective.indexOf(token2) >= 0;
            if (!hasA && !hasB) {
                return new Verdict(Verdict.Code.ERR_NO_TOKEN,
                        "双飞令要求同一句里同时出现「" + token1 + "」和「" + token2 + "」，这句两个都没有。", -1, null, null, 0, 0);
            }
            if (!hasA || !hasB) {
                char miss = hasA ? token2 : token1;
                return new Verdict(Verdict.Code.ERR_ONLY_ONE_TOKEN,
                        "双飞令要求「同一句」中同时出现两个令字，你这句只出现了「" + (hasA ? token1 : token2)
                                + "」，缺少「" + miss + "」。", -1, null, null, 0, 0);
            }
        }

        // 重复检查
        if (isRepeat(effective)) {
            return new Verdict(Verdict.Code.ERR_REPEAT, "这句之前已经用过了，换一句吧。", -1, null, null, 0, 0);
        }

        // 查库：先精确，再容错
        int id = db.findExact(effective);
        if (id >= 0) {
            return new Verdict(Verdict.Code.OK, "接得好！", id, db.text(id), db.source(id), db.tier(id), 0);
        }
        if (effective.length() >= 4) {
            int[] cand = db.byHead(effective.charAt(0));
            int[] fz = db.findFuzzy(cand, effective, 2);
            if (fz != null && fz[1] >= 1 && fz[1] <= 2) {
                int fid = fz[0];
                return new Verdict(Verdict.Code.OK_VARIANT,
                        "未找到完全一致的字句；最接近的是" + db.source(fid) + "「" + db.text(fid)
                                + "」，按版本差异接受。",
                        fid, db.text(fid), db.source(fid), db.tier(fid), fz[1]);
            }
        }
        return new Verdict(Verdict.Code.OK_UNVERIFIED,
                "系统未收录这句，已按规则判定有效（可在「诗库」中检索核对）。",
                -1, effective, null, 3, 0);
    }

    private boolean isRepeat(String norm) {
        for (String u : usedNorm) {
            if (u.equals(norm)) return true;
            if (Math.abs(u.length() - norm.length()) <= 1
                    && Normalizer.distance(u, norm, 1) <= 1) return true;
        }
        return false;
    }

    /** 玩家答对后调用：记录并让应用回应。 */
    public void acceptPlayer(Verdict v) {
        if (v.sentenceId >= 0) {
            addRound(true, v.sentenceId, v.code == Verdict.Code.OK_VARIANT ? v.message : null, false);
        } else {
            rounds.add(new Round(true, v.canonical, null, v.tier, v.message, true, false, -1));
            usedNorm.add(v.canonical);
            score += 5;
        }
        if (v.sentenceId >= 0) {
            int base = scoreOf(v.tier);
            if (v.code == Verdict.Code.OK_VARIANT) base = Math.max(3, base - 2);
            score += base;
            hintStage = 0;
        }
        if (mode == Mode.RELAY) {
            String lt = Normalizer.norm(lastText());
            requiredHead = lt.length() == 0 ? 0 : lt.charAt(lt.length() - 1);
        }

        int ai = pickAi();
        if (ai < 0) {
            end("对手接不上了，你赢了！", true);
            return;
        }
        addRound(false, ai, null, false);
        if (mode == Mode.RELAY) requiredHead = db.tailChar(ai);
    }

    private int scoreOf(int tier) {
        switch (tier) {
            case 0:
                return 20;
            case 1:
                return 15;
            case 2:
                return 10;
            case 3:
                return 6;
            default:
                return 3;
        }
    }

    private String lastText() {
        Round r = rounds.get(rounds.size() - 1);
        return r.text;
    }

    private void addRound(boolean byPlayer, int id, String note, boolean unverified) {
        Round r = new Round(byPlayer, db.text(id), db.source(id), db.tier(id), note, unverified, db.famous(id), id);
        rounds.add(r);
        usedIds.add(id);
        usedNorm.add(Normalizer.norm(db.text(id)));
    }

    private void end(String reason, boolean won) {
        turn = Turn.OVER;
        endReason = reason;
        playerWon = won;
    }

    public void forfeit() {
        end("你认输了，本局结束。", false);
    }

    // ---------------------------------------------------------------- 应用出句

    /** 应用挑一句应答；返回 -1 表示接不上。 */
    private int pickAi() {
        int[] pool;
        if (mode == Mode.RELAY) {
            pool = db.byHead((char) requiredHead);
        } else if (mode == Mode.FEIHUA) {
            pool = db.containing(token1);
        } else {
            pool = dualCandidates();
        }
        // 应用只从本局识记样本（set）中出句，且必须满足规则与常见字要求：
        // 接龙回句的末字须落在当前难度的常见字门槛内（tailRankMax），且好接。
        // 若样本里找不到合规句：在「保底轮次」之前，从完整诗库中补出一句（仍满足常见字与难度约束）；
        // 达到保底轮次后样本耗尽即「接不上」，玩家获胜。
        int pick = weightedPick(pool, true, true);
        if (pick < 0 && rounds.size() < diff.guaranteeRounds) pick = pickFullDb(pool);
        return pick;
    }

    /** 保底轮次内的全库兜底：从完整诗库中挑一句合规诗（仍满足规则、常见字要求与难度权重）。 */
    private int pickFullDb(int[] pool) {
        if (pool == null || pool.length == 0) return -1;
        int n = pool.length;
        int needTail = diff == Difficulty.EASY ? 8 : diff == Difficulty.NORMAL ? 5 : 2;
        long[] ws = new long[n];
        long total = 0;
        for (int i = 0; i < n; i++) {
            int id = pool[i];
            if (usedIds.contains(id)) continue;
            if (usedNorm.contains(Normalizer.norm(db.text(id)))) continue;
            int l = db.textLen(id);
            if (l < 4 || l > 20) continue;
            int t = db.tier(id);
            long w = diff.tierWeight[t];
            if (w <= 0) continue;
            if (mode == Mode.RELAY) {
                char tail = (char) db.tailChar(id);
                if (db.coreHeadCount(tail) < needTail) continue;
                if (!tailCommonOk(id)) continue;
            }
            if (db.famous(id)) {
                if (diff == Difficulty.EASY) w = w * 400;
                else if (diff == Difficulty.NORMAL) w = w * 50;
            }
            if (mode == Mode.RELAY && db.hasCharFreq()) {
                int lv = db.charLevel((char) db.tailChar(id));
                if (lv == 0) w *= 3;
                else if (lv == 1) w *= 2;
                else if (lv == 2) w = (w * 3) / 2;
            }
            ws[i] = w;
            total += w;
        }
        if (total == 0) return -1;
        long r = (long) (rnd.nextDouble() * total);
        long acc = 0;
        for (int i = 0; i < n; i++) {
            if (ws[i] == 0) continue;
            acc += ws[i];
            if (r < acc) return pool[i];
        }
        for (int i = n - 1; i >= 0; i--) if (ws[i] > 0) return pool[i];
        return -1;
    }

    private int[] dualCandidates() {
        if (dualCache == null) dualCache = Sampler.dualIntersect(db, token1, token2);
        return dualCache;
    }

    private int weightedPick(int[] pool, boolean onlySet) {
        return weightedPick(pool, onlySet, false);
    }

    private int weightedPick(int[] pool, boolean onlySet, boolean checkTail) {
        if (pool == null || pool.length == 0) return -1;
        if (mode == Mode.RELAY && !checkTail) return pickRelayByCommonTail(pool, onlySet);
        long total = 0;
        int n = pool.length;
        long[] ws = new long[n];
        for (int i = 0; i < n; i++) {
            int id = pool[i];
            if (usedIds.contains(id)) continue;
            if (onlySet && !set.has(id)) continue;
            int t = db.tier(id);
            if (checkTail && mode == Mode.RELAY) {
                char tail = (char) db.tailChar(id);
                int needTail = diff == Difficulty.EASY ? 8 : diff == Difficulty.NORMAL ? 5 : 2;
                if (db.coreHeadCount(tail) < needTail) continue;
                // 常见字难度：按难度限定"尾字常见度"，简单只回最常见的前 N 字收尾
                if (!tailCommonOk(id)) continue;
            }
            long w = diff.tierWeight[t];
            if (w <= 0) continue;
            if (db.famous(id)) {
                if (diff == Difficulty.EASY) w = w * 400;   // 简单：家喻户晓的名句绝对优先
                else if (diff == Difficulty.NORMAL) w = w * 50;
            }
            if (mode == Mode.RELAY && db.hasCharFreq()) {
                // 尾字越常见，权重越高（回句后玩家越好接）
                int lv = db.charLevel((char) db.tailChar(id));
                if (lv == 0) w *= 3;
                else if (lv == 1) w *= 2;
                else if (lv == 2) w = (w * 3) / 2;
            }
            ws[i] = w;
            total += w;
        }
        if (total == 0) return -1;
        long r = (long) (rnd.nextDouble() * total);
        long acc = 0;
        for (int i = 0; i < n; i++) {
            if (ws[i] == 0) continue;
            acc += ws[i];
            if (r < acc) return pool[i];
        }
        for (int i = n - 1; i >= 0; i--) if (ws[i] > 0) return pool[i];
        return -1;
    }

    /**
     * 接龙兜底：样本里没有"末字在常见阈值内"的句子时，退而求其次——
     * 先在常见句（核心/常见层）里挑末字最靠前（最常用）的那一句；常见句里也没有才放宽到其他层。
     */
    private int pickRelayByCommonTail(int[] pool, boolean onlySet) {
        for (int pass = 0; pass < 2; pass++) {
            int bestRank = Integer.MAX_VALUE;
            int best = -1;
            int ties = 0;
            for (int id : pool) {
                if (usedIds.contains(id)) continue;
                if (onlySet && !set.has(id)) continue;
                int t = db.tier(id);
                if (pass == 0 && t > 1) continue;
                if (pass == 1 && !onlySet && t > 1) continue;
                int l = db.textLen(id);
                if (l < 4 || l > 20) continue;
                int r = db.hasCharFreq() ? db.charRank((char) db.tailChar(id)) : 0;
                if (r <= 0) r = 99999;
                if (r < bestRank) {
                    bestRank = r;
                    best = id;
                    ties = 1;
                } else if (r == bestRank) {
                    ties++;
                    if (rnd.nextInt(ties) == 0) best = id;
                }
            }
            if (best >= 0) return best;
        }
        return -1;
    }

    // ---------------------------------------------------------------- 提示

    public boolean hintAvailable() {
        return diff.hintLimit < 0 || hintsUsed < diff.hintLimit;
    }

    /**
     * 主动提示。等级逐次加深，且不超过难度允许的强度。
     * 双飞令的提示只从"同句同时含两个令字"的候选里取，绝不提示违反规则的诗句。
     */
    private int pickHintCandidate(int[] pool) {
        int best = -1;
        for (int id : pool) {
            if (usedIds.contains(id)) continue;
            if (db.tier(id) > 2) continue;
            if (db.textLen(id) < 2) continue;
            if (best < 0 || db.tier(id) < db.tier(best)) best = id;
            if (db.tier(id) == 0 && rnd.nextInt(3) == 0) {
                best = id;
                break;
            }
        }
        return best;
    }

    public Hint hint() {
        if (!hintAvailable()) return null;
        int[] pool;
        if (mode == Mode.RELAY) {
            pool = db.byHead((char) requiredHead);
        } else if (mode == Mode.FEIHUA) {
            pool = db.containing(token1);
        } else {
            pool = dualCandidates();
        }
        // 提示从「完整诗库」中选取（不受本局识记样本限制），且不会提示已用过的句子
        int best = pickHintCandidate(pool);
        if (best < 0) return null;
        hintsUsed++;
        hintStage++;
        int level = Math.min(hintStage, diff.hintMaxLevel);
        String txt = db.text(best);
        String src = db.source(best);
        String body;
        if (level <= 1) {
            body = "给你一个线索：" + src + "，共 " + txt.length() + " 字。";
        } else if (level == 2) {
            body = "线索：" + src + "；这句共 " + txt.length() + " 字，首字是「" + txt.charAt(0) + "」。";
        } else if (level == 3) {
            String pre = txt.length() >= 3 ? txt.substring(0, 3) : txt;
            body = "线索：" + src + "；这句开头是「" + pre + "……」，共 " + txt.length() + " 字。";
        } else {
            // 第 4 级：直接提示整句
            body = "线索：" + src + "；这句是「" + txt + "」（共 " + txt.length() + " 字）。";
        }
        if (mode == Mode.SHUANGFEI) {
            body = body + "（该句同时含「" + token1 + "」和「" + token2 + "」）";
        }
        return new Hint(body, src, level, best);
    }

    // ---------------------------------------------------------------- 查询

    public List<Round> rounds() {
        return rounds;
    }

    public int roundCount() {
        return rounds.size();
    }

    public String tokenText() {
        if (mode == Mode.RELAY) return String.valueOf((char) requiredHead);
        if (mode == Mode.FEIHUA) return String.valueOf(token1);
        return "" + token1 + token2;
    }
}
