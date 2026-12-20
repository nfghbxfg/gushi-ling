package com.gushi.game;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

/**
 * 人机对战（自动对答观战）：双方各自独立地进行一次随机抽样，得到各自的「识记样本」；
 * 每回合轮到的一方只从自己的样本中按玩法规则抽取诗句，双方各自独立、不共享抽样数据。
 * 轮流对答，直到某方的样本里再也找不到符合规则且未用过的诗句（接不上）——该方认负，不设回合上限。
 *
 * 规则与手动对局一致：
 *   - 诗句接龙：下一句首字 = 上一句末字（「人」先出句）；
 *   - 飞花令：每句含令字（「机」先出句）；
 *   - 双飞令：同一句同时含两个令字（「机」先出句）。
 * 双方样本 = 当前难度下该模式的「子集抽样规则」得到的全部数据（与手动对局同一套配额，各自独立随机种子）。
 * 人机对战不受常见字约束（不做接龙末字常见度门槛、也不按尾字常见度加权）。
 * 保底轮次：在达到难度保底轮次之前，若样本中找不到合规句，则从完整诗库中补出一句（仍符合玩法与难度权重）。
 * 每次 next() 只推进一步，UI 层可在两步之间加入停顿，便于观看。
 */
public final class AutoDuel {

    public static final int SIDE_HUMAN = 0;
    public static final int SIDE_MACHINE = 1;

    public static final class Step {
        public final int side;
        public final int sentenceId;
        public final String text;
        public final String source;
        public final int tier;
        public final boolean famous;
        public final char head;
        public final char tail;

        Step(int side, int sentenceId, String text, String source, int tier, boolean famous, char head, char tail) {
            this.side = side;
            this.sentenceId = sentenceId;
            this.text = text;
            this.source = source;
            this.tier = tier;
            this.famous = famous;
            this.head = head;
            this.tail = tail;
        }
    }

    public final PoemDB db;
    public final Session.Mode mode;
    public final Difficulty diff;
    public final char token1;
    public final char token2;
    public final int firstSide;
    public int requiredHead;
    public boolean over;
    public int winner = -1;
    public String endReason = "";

    private final List<Step> steps = new ArrayList<Step>();
    private final Sampler.Sample[] samples = new Sampler.Sample[2];
    private final HashSet<Integer> used = new HashSet<Integer>();
    private final HashSet<String> usedNorm = new HashSet<String>();
    private final Random rnd;
    private int[] dualPool;

    private AutoDuel(PoemDB db, Session.Mode mode, Difficulty diff, char t1, char t2,
                     int firstSide, long seed) {
        this.db = db;
        this.mode = mode;
        this.diff = diff;
        this.token1 = t1;
        this.token2 = t2;
        this.firstSide = firstSide;
        this.rnd = new Random(seed * 17 + 3);
    }

    public static AutoDuel create(PoemDB db, Session.Mode mode, Difficulty diff, long seed,
                                  char t1, char t2, String dualPairs) {
        char a = 0, b = 0;
        if (mode == Session.Mode.FEIHUA) {
            a = t1 != 0 ? t1 : Session.pickFeihuaToken(db, diff, new Random(seed * 17 + 3));
        } else if (mode == Session.Mode.SHUANGFEI) {
            a = t1;
            b = t2;
            if (a == 0 || b == 0) {
                char[] pair = Session.pickDualPair(db, null, diff, dualPairs, new Random(seed * 17 + 3));
                if (pair == null) throw new IllegalStateException("无法找到可玩的双飞令组合");
                a = pair[0];
                b = pair[1];
            }
        }
        int first = mode == Session.Mode.RELAY ? SIDE_HUMAN : SIDE_MACHINE;
        AutoDuel d = new AutoDuel(db, mode, diff, a, b, first, seed);
        // 双方各自独立随机抽样，互不共享；配额 = 当前难度该模式子集抽样规则的全部数据
        d.samples[0] = Sampler.sample(db, mode, diff, seed * 31 + 101);
        d.samples[1] = Sampler.sample(db, mode, diff, seed * 31 + 202);
        if (mode == Session.Mode.FEIHUA) {
            for (int side = 0; side < 2; side++) Sampler.guardToken(db, d.samples[side], diff, a);
        } else if (mode == Session.Mode.SHUANGFEI) {
            for (int side = 0; side < 2; side++) Sampler.guardDual(db, d.samples[side], diff, a, b);
        }
        return d;
    }

    public static String sideName(int side) {
        return side == SIDE_HUMAN ? "人" : "机";
    }

    /** 某一方的识记样本（测试与展示用）。 */
    public Sampler.Sample sampleOf(int side) {
        return samples[side];
    }

    public List<Step> steps() {
        return steps;
    }

    public int roundCount() {
        return steps.size();
    }

    /** 当前轮到哪一方（0=人，1=机）。 */
    public int nextSide() {
        return (steps.size() + firstSide) % 2;
    }

    /**
     * 推进一步：返回这一回合抽出的诗句；若已结束（轮到的一方接不上）返回 null，
     * 此时 over=true，winner 与 endReason 已就绪。不设回合上限。
     */
    public Step next() {
        if (over) return null;
        int side = nextSide();
        Sampler.Sample mine = samples[side];
        int id;
        if (mode == Session.Mode.RELAY && requiredHead == 0) {
            id = pickOpening(mine);
        } else {
            id = pickCandidate(mine);
        }
        // 保底轮次：样本中找不到合规句时，从完整诗库中补出一句（仍符合玩法与难度权重；不受常见字约束）
        if (id < 0 && steps.size() < diff.guaranteeRounds) {
            id = pickFromFullDb();
        }
        if (id < 0) {
            finish(side);
            return null;
        }
        String text = db.text(id);
        Step st = new Step(side, id, text, db.source(id), db.tier(id), db.famous(id),
                (char) db.headChar(id), (char) db.tailChar(id));
        steps.add(st);
        used.add(id);
        usedNorm.add(Normalizer.norm(text));
        if (mode == Session.Mode.RELAY) requiredHead = st.tail;
        return st;
    }

    private void finish(int side) {
        over = true;
        winner = 1 - side;
        endReason = "「" + sideName(side) + "」的识记样本里已没有符合规则且未用过的诗句，接不上了。「"
                + sideName(winner) + "」胜出！";
    }

    /** 接龙第一步：从自己的样本中挑一句常见、长度适中的诗开局。 */
    private int pickOpening(Sampler.Sample mine) {
        List<Integer> famousCand = new ArrayList<Integer>();
        List<Integer> commonCand = new ArrayList<Integer>();
        List<Integer> anyCand = new ArrayList<Integer>();
        for (int id : mine.ids) {
            int l = db.textLen(id);
            if (l < 5 || l > 14) continue;
            anyCand.add(id);
            if (db.tier(id) <= 1) commonCand.add(id);
            if (db.famous(id)) famousCand.add(id);
        }
        List<Integer> pick = !famousCand.isEmpty() ? famousCand
                : !commonCand.isEmpty() ? commonCand : anyCand;
        if (pick.isEmpty()) return -1;
        return pick.get(rnd.nextInt(pick.size()));
    }

    private int[] candidatePool() {
        if (mode == Session.Mode.RELAY) {
            if (requiredHead == 0) return null;
            return db.byHead((char) requiredHead);
        } else if (mode == Session.Mode.FEIHUA) {
            return db.containing(token1);
        } else {
            if (dualPool == null) dualPool = Sampler.dualIntersect(db, token1, token2);
            return dualPool;
        }
    }

    private int pickCandidate(Sampler.Sample mine) {
        return weighted(candidatePool(), mine);
    }

    /** 保底轮次内的全库兜底：从完整诗库挑一句合规且未用过的（不受常见字约束）。 */
    private int pickFromFullDb() {
        int[] pool = candidatePool();
        if (pool == null) {
            // 接龙开局：直接扫描全库常见句（极少发生，样本里一定有核心层）
            List<Integer> cand = new ArrayList<Integer>();
            for (int id = 0; id < db.size(); id++) {
                if (db.tier(id) <= 1) {
                    int l = db.textLen(id);
                    if (l >= 5 && l <= 14) cand.add(id);
                }
            }
            if (cand.isEmpty()) return -1;
            for (int tries = 0; tries < 8; tries++) {
                int id = cand.get(rnd.nextInt(cand.size()));
                if (!used.contains(id) && !usedNorm.contains(Normalizer.norm(db.text(id)))) return id;
            }
            return -1;
        }
        return weightedFull(pool);
    }

    private long weightOf(int id) {
        int t = db.tier(id);
        long w = diff.tierWeight[t];
        if (w <= 0) w = 1;
        if (db.famous(id)) {
            w *= (diff == Difficulty.EASY ? 60 : diff == Difficulty.NORMAL ? 20 : 6);
        }
        return w;
    }

    private int weighted(int[] pool, Sampler.Sample mine) {
        if (pool == null || pool.length == 0) return -1;
        int n = pool.length;
        for (int tries = 0; tries < 4; tries++) {
            long[] ws = new long[n];
            long total = 0;
            for (int i = 0; i < n; i++) {
                int id = pool[i];
                if (!mine.has(id)) continue;      // 只能从自己的识记样本中出句
                if (used.contains(id)) continue;
                int l = db.textLen(id);
                if (l < 4 || l > 20) continue;
                long w = weightOf(id);
                ws[i] = w;
                total += w;
            }
            if (total == 0) return -1;
            int pi = draw(ws, total);
            if (pi < 0) return -1;
            int pick = pool[pi];
            String norm = Normalizer.norm(db.text(pick));
            if (!usedNorm.contains(norm)) return pick;
            used.add(pick); // 同句异 id 的重复，跳过再抽
        }
        return -1;
    }

    /** 全库兜底抽取：只看玩法规则与难度权重，不受常见字与样本约束。 */
    private int weightedFull(int[] pool) {
        int n = pool.length;
        for (int tries = 0; tries < 4; tries++) {
            long[] ws = new long[n];
            long total = 0;
            for (int i = 0; i < n; i++) {
                int id = pool[i];
                if (used.contains(id)) continue;
                int l = db.textLen(id);
                if (l < 4 || l > 20) continue;
                long w = weightOf(id);
                ws[i] = w;
                total += w;
            }
            if (total == 0) return -1;
            int pi = draw(ws, total);
            if (pi < 0) return -1;
            int pick = pool[pi];
            String norm = Normalizer.norm(db.text(pick));
            if (!usedNorm.contains(norm)) return pick;
            used.add(pick);
        }
        return -1;
    }

    private int draw(long[] ws, long total) {
        long r = (long) (rnd.nextDouble() * total);
        long acc = 0;
        for (int i = 0; i < ws.length; i++) {
            if (ws[i] == 0) continue;
            acc += ws[i];
            if (r < acc) return i;
        }
        for (int i = ws.length - 1; i >= 0; i--) if (ws[i] > 0) return i;
        return -1;
    }
}
