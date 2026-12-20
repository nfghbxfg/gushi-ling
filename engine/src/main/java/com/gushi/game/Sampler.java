package com.gushi.game;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * 分层抽样：为应用生成一局的「识记样本」。
 *
 * 1) 按常见度分 5 层，每层按难度给定的句数配额随机抽取（不是纯随机）；
 * 2) 同一难度、不同种子 → 不同样本（不是固定题库）；
 * 3) 应用只从自己的识别样本里出句：样本用尽（找不到符合规则且未用过的句子）即「接不上」，
 *    玩家由此取胜。样本规模按模式与难度设定（接龙样本较大、飞花令/双飞令样本较小）；
 * 4) 保底可玩：飞花令补足含令字的句子、双飞令补足同句含两字的句子（数量受难度上限约束）。
 */
public final class Sampler {

    public static final class Sample {
        public int[] ids;
        public final boolean[] mask;
        public final long seed;
        public final int universeSize;
        public final int[] tierCount = new int[5];
        public int guardAdded;

        Sample(int[] ids, boolean[] mask, long seed, int universeSize) {
            this.ids = ids;
            this.mask = mask;
            this.seed = seed;
            this.universeSize = universeSize;
        }

        public int size() {
            return ids.length;
        }

        public boolean has(int id) {
            return id >= 0 && id < mask.length && mask[id];
        }

        void merge(List<Integer> add) {
            int[] n = new int[ids.length + add.size()];
            System.arraycopy(ids, 0, n, 0, ids.length);
            int k = ids.length;
            for (int id : add) n[k++] = id;
            ids = n;
            for (int id : add) mask[id] = true;
        }
    }

    private static int[] mark;
    private static int stamp;

    private Sampler() {
    }

    /** 按模式与难度抽取本局识记样本。 */
    public static Sample sample(PoemDB db, Session.Mode mode, Difficulty d, long seed) {
        return sample(db, d, seed, null, d.countsFor(mode));
    }

    /** 按给定层配额抽取样本（人机对战等场景）。 */
    public static Sample sampleWithCounts(PoemDB db, int[] counts, long seed) {
        return sample(db, null, seed, null, counts);
    }

    /** 兼容旧签名：使用接龙模式的层配额。 */
    public static Sample sample(PoemDB db, Difficulty d, long seed, int[] universe) {
        return sample(db, d, seed, universe, d.relayCounts);
    }

    private static Sample sample(PoemDB db, Difficulty d, long seed, int[] universe, int[] counts) {
        Random rnd = new Random(seed);
        int n = db.size();
        int un = universe == null ? n : universe.length;

        int[][] byTier = new int[5][];
        int[] cnt = new int[5];
        for (int k = 0; k < un; k++) {
            int id = universe == null ? k : universe[k];
            cnt[db.tier(id)]++;
        }
        for (int t = 0; t < 5; t++) byTier[t] = new int[cnt[t]];
        int[] pos = new int[5];
        for (int k = 0; k < un; k++) {
            int id = universe == null ? k : universe[k];
            int t = db.tier(id);
            byTier[t][pos[t]++] = id;
        }

        List<int[]> picked = new ArrayList<int[]>();
        int total = 0;
        for (int t = 0; t < 5; t++) {
            int[] pool = byTier[t];
            int quota = Math.min(counts[t], pool.length);
            if (quota > 0) {
                int[] take = partialShuffle(pool, quota, rnd);
                picked.add(take);
                total += take.length;
            }
        }

        int[] ids = new int[total];
        boolean[] mask = new boolean[n];
        int w = 0;
        for (int[] p : picked) {
            for (int id : p) {
                ids[w++] = id;
                mask[id] = true;
            }
        }

        Sample s = new Sample(ids, mask, seed, un);
        for (int i : ids) s.tierCount[db.tier(i)]++;
        return s;
    }

    /** 层内部分洗牌：O(pool) 时间，保证前 k 个近似均匀随机。 */
    static int[] partialShuffle(int[] pool, int k, Random rnd) {
        if (k >= pool.length) {
            int[] all = pool.clone();
            for (int i = all.length - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1);
                int t = all[i];
                all[i] = all[j];
                all[j] = t;
            }
            return all;
        }
        int[] a = new int[pool.length];
        System.arraycopy(pool, 0, a, 0, pool.length);
        for (int i = 0; i < k; i++) {
            int j = i + rnd.nextInt(a.length - i);
            int t = a[i];
            a[i] = a[j];
            a[j] = t;
        }
        int[] out = new int[k];
        System.arraycopy(a, 0, out, 0, k);
        return out;
    }

    /** 飞花令保障：把含指定令字的句子补入样本（保底可玩 / 自定义令字），上限由难度决定。 */
    public static void guardToken(PoemDB db, Sample s, Difficulty d, char c) {
        int want = d.tokenGuardCount;
        int[] all = db.containing(c);
        int already = 0;
        for (int id : all) {
            if (s.has(id) && db.tier(id) <= 2 && ++already >= want) return;
        }
        List<Integer> add = new ArrayList<Integer>();
        for (int pass = 0; pass < 2 && add.size() < want; pass++) {
            for (int id : all) {
                if (s.has(id)) continue;
                int t = db.tier(id);
                if (pass == 0 && t > 2) continue;
                add.add(id);
                if (add.size() >= want) break;
            }
        }
        if (add.isEmpty()) return;
        s.merge(add);
        s.guardAdded += add.size();
    }

    /** 双飞令保障：把"同句同时含两字"的句子补入样本，上限由难度决定。 */
    public static void guardDual(PoemDB db, Sample s, Difficulty d, char c1, char c2) {
        int[] inter = dualIntersect(db, c1, c2);
        List<Integer> add = new ArrayList<Integer>();
        for (int id : inter) {
            if (!s.has(id)) add.add(id);
            if (add.size() >= d.dualGuardCount) break;
        }
        if (add.isEmpty()) return;
        s.merge(add);
        s.guardAdded += add.size();
    }

    /** 同时含两个字的句子交集，按常见度排序（常见优先）。 */
    public static int[] dualIntersect(PoemDB db, char c1, char c2) {
        int[] a = db.containing(c1);
        int[] b = db.containing(c2);
        if (a.length == 0 || b.length == 0) return new int[0];
        int[] small = a.length < b.length ? a : b;
        int[] large = a.length < b.length ? b : a;
        List<Integer> out = new ArrayList<Integer>();
        synchronized (Sampler.class) {
            if (mark == null || mark.length < db.size()) mark = new int[db.size()];
            if (++stamp == Integer.MAX_VALUE) {
                Arrays.fill(mark, 0);
                stamp = 1;
            }
            int st = stamp;
            for (int id : small) mark[id] = st;
            for (int id : large) if (mark[id] == st) out.add(id);
        }
        final PoemDB fdb = db;
        Integer[] arr = out.toArray(new Integer[0]);
        Arrays.sort(arr, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer x, Integer y) {
                int t = fdb.tier(x) - fdb.tier(y);
                if (t != 0) return t;
                return y - x;
            }
        });
        int[] r = new int[arr.length];
        for (int i = 0; i < arr.length; i++) r[i] = arr[i];
        return r;
    }
}
