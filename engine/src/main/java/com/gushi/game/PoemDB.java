package com.gushi.game;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * 诗库（只读内存数据库）。
 *
 * 二进制格式（小端之外的固定大端，便于 Java ByteBuffer 直接读取）：
 *   magic 'G''S''D''B' | version:int | nSent:int | nAuth:int | nTitle:int
 *   | textChars:int | authChars:int | titleChars:int | nDyn:int | metaBytes:int
 *   meta[metaBytes] | textPool(char*textChars) | authPool(char*authChars) | titlePool(char*titleChars)
 *   dynNames: nDyn * (short len + char*len)
 *   off:int[nSent] | len:short[nSent] | tier:byte[nSent] | dyn:byte[nSent]
 *   auth:int[nSent] | title:int[nSent]
 *   authOff:int[nAuth] | authLen:short[nAuth] | titleOff:int[nTitle] | titleLen:short[nTitle]
 *
 * 文本池以 UTF-16BE 字节保存，句子文本按需构造 String，避免百万级 String 常驻内存。
 */
public final class PoemDB {

    private final byte[] textPool;
    private final byte[] authPool;
    private final byte[] titlePool;
    private final int[] off;
    private final short[] len;
    private final byte[] tier;
    private final byte[] dyn;
    private final byte[] famous;
    private final int[] auth;
    private final int[] title;
    private final int[] authOff;
    private final short[] authLen;
    private final int[] titleOff;
    private final short[] titleLen;
    private final String[] dynNames;
    private final String meta;
    private final int nSent;

    private int[][] headIdx;   // 首字 -> 句子 id 列表
    private int[][] tailIdx;   // 尾字 -> 句子 id 列表
    private int[] coreHeadCount; // 以某字开头的"核心名句"数量（接龙可接性）
    private int[] tierCount;     // 各常见度层的句子数（UI 统计缓存）
    private int[] dynCount;      // 各朝代的句子数
    private int authorTotal;     // 有出处的作者数
    private int[] famousIds;     // "人工校准名句"的句子 id 列表（约 1100 句）
    private int[] charFreq;      // 每个汉字在多少句中出现（char_freq.txt 载入）
    private int[] charRank;      // 汉字按句子数从多到少的排名（1 起；0 = 诗库未出现）
    private int charKinds;       // 诗库中出现的不同汉字数
    private final java.util.LinkedHashMap<Character, int[]> charCache =
            new java.util.LinkedHashMap<Character, int[]>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<Character, int[]> e) {
                    return size() > 12;
                }
            };

    private PoemDB(java.io.DataInputStream b) throws IOException {
        int magic = b.readInt();
        if (magic != 0x47534442) throw new IllegalStateException("bad magic");
        int version = b.readInt();
        if (version != 1) throw new IllegalStateException("bad version " + version);
        nSent = b.readInt();
        int nAuth = b.readInt();
        int nTitle = b.readInt();
        int textChars = b.readInt();
        int authChars = b.readInt();
        int titleChars = b.readInt();
        int nDyn = b.readInt();
        int metaBytes = b.readInt();
        byte[] mb = new byte[metaBytes];
        b.readFully(mb);
        meta = new String(mb, StandardCharsets.UTF_8);

        textPool = new byte[textChars * 2];
        b.readFully(textPool);
        authPool = new byte[authChars * 2];
        b.readFully(authPool);
        titlePool = new byte[titleChars * 2];
        b.readFully(titlePool);

        dynNames = new String[nDyn];
        for (int i = 0; i < nDyn; i++) {
            int l = b.readShort() & 0xFFFF;
            char[] cs = new char[l];
            for (int j = 0; j < l; j++) cs[j] = b.readChar();
            dynNames[i] = new String(cs);
        }

        off = new int[nSent];
        readInts(b, off, nSent);
        len = new short[nSent];
        for (int i = 0; i < nSent; i++) len[i] = b.readShort();
        tier = new byte[nSent];
        b.readFully(tier);
        dyn = new byte[nSent];
        b.readFully(dyn);
        famous = new byte[nSent];
        b.readFully(famous);
        auth = new int[nSent];
        readInts(b, auth, nSent);
        title = new int[nSent];
        readInts(b, title, nSent);

        authOff = new int[nAuth];
        readInts(b, authOff, nAuth);
        authLen = new short[nAuth];
        for (int i = 0; i < nAuth; i++) authLen[i] = b.readShort();
        titleOff = new int[nTitle];
        readInts(b, titleOff, nTitle);
        titleLen = new short[nTitle];
        for (int i = 0; i < nTitle; i++) titleLen[i] = b.readShort();
    }

    private static void readInts(java.io.DataInputStream in, int[] dst, int n) throws IOException {
        byte[] buf = new byte[4 * 4096];
        int done = 0;
        while (done < n) {
            int batch = Math.min(4096, n - done);
            in.readFully(buf, 0, batch * 4);
            for (int i = 0; i < batch; i++) {
                int p = i * 4;
                dst[done + i] = ((buf[p] & 0xFF) << 24) | ((buf[p + 1] & 0xFF) << 16)
                        | ((buf[p + 2] & 0xFF) << 8) | (buf[p + 3] & 0xFF);
            }
            done += batch;
        }
    }

    public static PoemDB load(InputStream in) throws IOException {
        return new PoemDB(new java.io.DataInputStream(new java.io.BufferedInputStream(in, 1 << 16)));
    }

    public static PoemDB load(File f) throws IOException {
        return load(new FileInputStream(f));
    }

    public int size() {
        return nSent;
    }

    public String meta() {
        return meta;
    }

    public int tier(int i) {
        return tier[i];
    }

    /** 是否属于"人工校准名句"（教材必背 / 千古名句，约 1100 句，简单难度优先出句）。 */
    public boolean famous(int i) {
        return famous != null && famous[i] != 0;
    }

    public int dynastyId(int i) {
        return dyn[i] & 0xFF;
    }

    public String dynastyName(int i) {
        int d = dyn[i] & 0xFF;
        return d < dynNames.length ? dynNames[d] : "";
    }

    public String[] dynastyNames() {
        return dynNames;
    }

    public String text(int i) {
        return new String(textPool, off[i] * 2, (len[i] & 0xFFFF) * 2, StandardCharsets.UTF_16BE);
    }

    public int textLen(int i) {
        return len[i] & 0xFFFF;
    }

    public String author(int i) {
        int a = auth[i];
        if (a < 0) return "";
        return new String(authPool, authOff[a] * 2, (authLen[a] & 0xFFFF) * 2, StandardCharsets.UTF_16BE);
    }

    public String title(int i) {
        int t = title[i];
        if (t < 0) return "";
        return new String(titlePool, titleOff[t] * 2, (titleLen[t] & 0xFFFF) * 2, StandardCharsets.UTF_16BE);
    }

    /** 出处，例如 "唐·孟浩然《春晓》"。 */
    public String source(int i) {
        StringBuilder sb = new StringBuilder();
        String dy = dynastyName(i);
        if (dy.length() > 0) sb.append(dy).append('·');
        String au = author(i);
        if (au.length() > 0) sb.append(au);
        String ti = title(i);
        if (ti.length() > 0) sb.append('《').append(ti).append('》');
        return sb.toString();
    }

    private static char[] normMap;

    /** 单字归一（繁转简 + 异体归一），用于首尾字索引，避免「疎/疏」这类同字不同码导致接不上。 */
    public static char normChar(char c) {
        char[] m = normMap;
        if (m == null) {
            char[] t = new char[0x10000];
            for (int i = 0; i < 0x10000; i++) {
                char x = (char) i;
                if (x < 0x3000 || !Normalizer.isHan(x)) { t[i] = x; continue; }
                String n = Normalizer.norm(String.valueOf(x));
                t[i] = n.length() == 1 ? n.charAt(0) : x;
            }
            normMap = m = t;
        }
        return m[c];
    }

    public int headChar(int i) {
        return normChar((char) (((textPool[off[i] * 2] & 0xFF) << 8) | (textPool[off[i] * 2 + 1] & 0xFF)));
    }

    public int tailChar(int i) {
        int p = (off[i] + (len[i] & 0xFFFF) - 1) * 2;
        return normChar((char) (((textPool[p] & 0xFF) << 8) | (textPool[p + 1] & 0xFF)));
    }

    /** 构建首字/尾字倒排索引（约 200ms，放到后台线程）。 */
    public void buildIndex() {
        if (headIdx != null) return;
        int[] hc = new int[0x10000];
        int[] tc = new int[0x10000];
        for (int i = 0; i < nSent; i++) {
            hc[headChar(i)]++;
            tc[tailChar(i)]++;
        }
        int[][] h = new int[0x10000][];
        int[][] t = new int[0x10000][];
        for (int c = 0; c < 0x10000; c++) {
            if (hc[c] > 0) h[c] = new int[hc[c]];
            if (tc[c] > 0) t[c] = new int[tc[c]];
            hc[c] = 0;
            tc[c] = 0;
        }
        for (int i = 0; i < nSent; i++) {
            int hch = headChar(i);
            h[hch][hc[hch]++] = i;
            int tch = tailChar(i);
            t[tch][tc[tch]++] = i;
        }
        headIdx = h;
        tailIdx = t;
        int[] chc = new int[0x10000];
        for (int i = 0; i < nSent; i++) {
            if (tier[i] == 0) chc[headChar(i)]++;
        }
        coreHeadCount = chc;

        int[] tcnt = new int[5];
        int[] dcnt = new int[dynNames.length];
        for (int i = 0; i < nSent; i++) {
            tcnt[tier[i]]++;
            int d = dyn[i] & 0xFF;
            if (d < dcnt.length) dcnt[d]++;
        }
        boolean[] seen = new boolean[authOff.length];
        int ac = 0;
        for (int i = 0; i < nSent; i++) {
            int a = auth[i];
            if (a >= 0 && a < seen.length && !seen[a]) {
                seen[a] = true;
                ac++;
            }
        }
        tierCount = tcnt;
        dynCount = dcnt;
        authorTotal = ac;

        int fc = 0;
        for (int i = 0; i < nSent; i++) if (famous != null && famous[i] != 0) fc++;
        int[] fi = new int[fc];
        int k = 0;
        for (int i = 0; i < nSent; i++) if (famous != null && famous[i] != 0) fi[k++] = i;
        famousIds = fi;
    }

    /** 人工校准名句的数量。 */
    public int famousCount() {
        if (famousIds == null) buildIndex();
        return famousIds.length;
    }

    /** 第 i 条人工校准名句的句子 id（用于"每日一签"等展示）。 */
    public int famousSentence(int i) {
        if (famousIds == null) buildIndex();
        return famousIds[i];
    }

    public int tierCount(int t) {
        if (tierCount == null) buildIndex();
        return t >= 0 && t < tierCount.length ? tierCount[t] : 0;
    }

    public int dynastyCount(int d) {
        if (dynCount == null) buildIndex();
        return d >= 0 && d < dynCount.length ? dynCount[d] : 0;
    }

    public int authorCount() {
        if (tierCount == null) buildIndex();
        return authorTotal;
    }

    /** 以 c 开头的核心名句数量：越大说明这个接龙字越"好接"。 */
    public int coreHeadCount(char c) {
        if (coreHeadCount == null) buildIndex();
        return coreHeadCount[c];
    }

    // ---------------------------------------------------------------- 常见字统计

    /** 载入预先生成的汉字频次表（每行 "字\t句子数"，按句子数降序）。 */
    public void loadCharFreq(InputStream in) throws IOException {
        java.io.BufferedReader r = new java.io.BufferedReader(
                new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
        int[] f = new int[0x10000];
        String line;
        while ((line = r.readLine()) != null) {
            if (line.length() < 3) continue;
            int tab = line.indexOf('\t');
            if (tab <= 0) continue;
            char ch = line.charAt(0);
            try {
                int n = Integer.parseInt(line.substring(tab + 1).trim());
                if (n > f[ch]) f[ch] = n;
            } catch (NumberFormatException ignored) {
            }
        }
        r.close();
        setCharFreq(f);
    }

    public void loadCharFreq(File f) throws IOException {
        loadCharFreq(new FileInputStream(f));
    }

    /** 直接设置频次表并生成排名。 */
    public void setCharFreq(int[] freq) {
        int[] f = new int[0x10000];
        int k = 0;
        for (int i = 0; i < 0x10000 && i < freq.length; i++) {
            if (freq[i] > 0) {
                f[i] = freq[i];
                k++;
            }
        }
        final int[] fs = f;
        Integer[] order = new Integer[k];
        int w = 0;
        for (int i = 0; i < 0x10000; i++) if (f[i] > 0) order[w++] = i;
        java.util.Arrays.sort(order, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer x, Integer y) {
                int d = fs[y] - fs[x];
                return d != 0 ? d : x - y;
            }
        });
        int[] rank = new int[0x10000];
        for (int i = 0; i < k; i++) rank[order[i]] = i + 1;
        charFreq = f;
        charRank = rank;
        charKinds = k;
    }

    public boolean hasCharFreq() {
        return charFreq != null;
    }

    /** 汉字在多少句中出现过；未载入频次表时返回 0。 */
    public int charFreq(char c) {
        return charFreq == null ? 0 : charFreq[c];
    }

    /** 汉字按句子数从多到少的排名（1 起）；0 表示诗库中未出现。 */
    public int charRank(char c) {
        if (charRank == null) return 0;
        return charRank[c];
    }

    public int charKinds() {
        return charKinds;
    }

    /**
     * 汉字的"常见等级"（0 最常用 → 5 生僻）：
     * 0: 前 100 字；1: 前 300；2: 前 800；3: 前 2000；4: 前 5000；5: 其余/未见。
     * 未载入频次表时统一返回 2（中性），调用方可用 hasCharFreq() 判断。
     */
    public int charLevel(char c) {
        if (charRank == null) return 2;
        int r = charRank[c];
        if (r <= 0) return 5;
        if (r <= 100) return 0;
        if (r <= 300) return 1;
        if (r <= 800) return 2;
        if (r <= 2000) return 3;
        if (r <= 5000) return 4;
        return 5;
    }

    public static String charLevelName(int lv) {
        switch (lv) {
            case 0: return "极常见";
            case 1: return "常见";
            case 2: return "常用";
            case 3: return "一般";
            case 4: return "少见";
            default: return "生僻";
        }
    }

    public int[] byHead(char c) {
        if (headIdx == null) buildIndex();
        int[] r = headIdx[c];
        return r == null ? EMPTY : r;
    }

    public int[] byTail(char c) {
        if (tailIdx == null) buildIndex();
        int[] r = tailIdx[c];
        return r == null ? EMPTY : r;
    }

    private static final int[] EMPTY = new int[0];

    /** 含指定字的句子（按需扫描 + LRU 缓存）。百万级句子约 30~80ms。 */
    public int[] containing(char c) {
        synchronized (charCache) {
            int[] cached = charCache.get(c);
            if (cached != null) return cached;
        }
        byte hi0 = (byte) (c >> 8), lo0 = (byte) c;
        int[] tmp = new int[Math.max(64, nSent / 100)];
        int cnt = 0;
        for (int i = 0; i < nSent; i++) {
            int p = off[i] * 2;
            int e = p + (len[i] & 0xFFFF) * 2;
            for (int q = p; q < e; q += 2) {
                if (textPool[q] == hi0 && textPool[q + 1] == lo0) {
                    if (cnt == tmp.length) tmp = java.util.Arrays.copyOf(tmp, tmp.length * 2);
                    tmp[cnt++] = i;
                    break;
                }
            }
        }
        int[] res = java.util.Arrays.copyOf(tmp, cnt);
        synchronized (charCache) {
            charCache.put(c, res);
        }
        return res;
    }

    /** 预热若干常见字（令字）的含字索引，避免首次使用时的扫描卡顿。 */
    public void warmUp(char[] chars) {
        for (char c : chars) {
            containing(c);
        }
    }

    /** 精确查找归一化后的句子。 */
    public int findExact(String norm) {
        int l = norm.length();
        if (l == 0) return -1;
        int[] cand = byHead(norm.charAt(0));
        byte[] needle = toBytes(norm);
        for (int id : cand) {
            if ((len[id] & 0xFFFF) != l) continue;
            if (regionEquals(off[id] * 2, needle)) return id;
        }
        return -1;
    }

    private static byte[] toBytes(String s) {
        byte[] b = new byte[s.length() * 2];
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            b[i * 2] = (byte) (c >> 8);
            b[i * 2 + 1] = (byte) c;
        }
        return b;
    }

    private boolean regionEquals(int start, byte[] needle) {
        for (int i = 0; i < needle.length; i++) {
            if (textPool[start + i] != needle[i]) return false;
        }
        return true;
    }

    /**
     * 在候选中做容错匹配。返回 {句子id, 距离} 或 null。
     * 容错规则：长度差 <= 2 且编辑距离 <= maxDist，且首字相同（首字是最强锚点）。
     */
    public int[] findFuzzy(int[] cand, String norm, int maxDist) {
        int best = -1, bestD = Integer.MAX_VALUE;
        String bestText = null;
        int l = norm.length();
        char first = norm.charAt(0);
        for (int id : cand) {
            int sl = len[id] & 0xFFFF;
            if (Math.abs(sl - l) > 2) continue;
            if (headChar(id) != first) continue;
            String t = text(id);
            int d = Normalizer.distance(norm, t, maxDist);
            if (d <= maxDist && d < bestD) {
                bestD = d;
                best = id;
                bestText = t;
                if (d == 0) break;
            }
        }
        if (best < 0) return null;
        return new int[]{best, bestD};
    }

    public static Charset UTF16 = StandardCharsets.UTF_16BE;

    // ---------------------------------------------------------------- 全诗详情（poems.bin）

    /** 一首诗的完整信息（标题、作者、朝代、全文）。 */
    public static final class Poem {
        public final int id;
        public final String title;
        public final String author;
        public final String dynasty;
        public final String text;

        Poem(int id, String title, String author, String dynasty, String text) {
            this.id = id;
            this.title = title;
            this.author = author;
            this.dynasty = dynasty;
            this.text = text;
        }
    }

    private java.io.FileInputStream poemStream;
    private java.nio.channels.FileChannel poemChannel;
    private long poemDataBase;
    private int poemCount;
    private int[] poemBlockFirst;
    private int[] poemBlockOff;
    private int[] poemBlockLen;
    private int[] sentPoem;
    private final java.util.LinkedHashMap<Integer, Poem[]> poemCache =
            new java.util.LinkedHashMap<Integer, Poem[]>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<Integer, Poem[]> e) {
                    return size() > 8;
                }
            };

    /**
     * 载入 poems.bin（与 poemdb.bin 配套的全诗索引）。文件须为未压缩的 asset（build.sh 中 -0 bin），
     * 这样可按块随机读取并解压，常驻内存只有句子→诗 id 的映射（约 12MB）与少量缓存。
     *
     * @param fis       指向 APK 的 FileInputStream（或直接打开 poems.bin 的文件流）
     * @param assetStart poems.bin 在流中的起始偏移（APK 内为 AssetFileDescriptor.getStartOffset()，普通文件为 0）
     * @param assetLen   poems.bin 的字节长度
     */
    public void loadPoems(java.io.FileInputStream fis, long assetStart, long assetLen) throws IOException {
        java.nio.channels.FileChannel ch = fis.getChannel();
        byte[] hd = readAt(ch, assetStart, 24);
        int magic = ((hd[0] & 0xFF) << 24) | ((hd[1] & 0xFF) << 16) | ((hd[2] & 0xFF) << 8) | (hd[3] & 0xFF);
        if (magic != 0x4753504D) throw new IllegalStateException("bad poems magic");
        int version = intAt(hd, 4);
        if (version != 1) throw new IllegalStateException("bad poems version " + version);
        int nPoems = intAt(hd, 8);
        int nSent = intAt(hd, 12);
        int nBlocks = intAt(hd, 16);
        int metaBytes = intAt(hd, 20);
        if (nSent != this.nSent) throw new IllegalStateException("poems.bin 与 poemdb.bin 句数不一致");
        long p = assetStart + 24 + metaBytes;
        int[] bf = intsAt(ch, p, nBlocks);
        p += 4L * nBlocks;
        int[] bo = intsAt(ch, p, nBlocks);
        p += 4L * nBlocks;
        int[] bl = intsAt(ch, p, nBlocks);
        p += 4L * nBlocks;
        int[] sp = intsAt(ch, p, nSent);
        p += 4L * nSent;
        this.poemStream = fis;
        this.poemChannel = ch;
        this.poemDataBase = p;
        this.poemCount = nPoems;
        this.poemBlockFirst = bf;
        this.poemBlockOff = bo;
        this.poemBlockLen = bl;
        this.sentPoem = sp;
        synchronized (poemCache) {
            poemCache.clear();
        }
    }

    public boolean hasPoems() {
        return sentPoem != null;
    }

    public int poemCount() {
        return poemCount;
    }

    private static byte[] readAt(java.nio.channels.FileChannel ch, long pos, int n) throws IOException {
        java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocate(n);
        long at = pos;
        while (bb.hasRemaining()) {
            int r = ch.read(bb, at);
            if (r < 0) throw new java.io.EOFException("poems.bin 截断");
            at += r;
        }
        return bb.array();
    }

    private static int intAt(byte[] b, int p) {
        return ((b[p] & 0xFF) << 24) | ((b[p + 1] & 0xFF) << 16) | ((b[p + 2] & 0xFF) << 8) | (b[p + 3] & 0xFF);
    }

    private static int[] intsAt(java.nio.channels.FileChannel ch, long pos, int n) throws IOException {
        byte[] raw = readAt(ch, pos, n * 4);
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = intAt(raw, i * 4);
        return out;
    }

    /** 取某句对应的整首诗；库外句或没有对应全诗时返回 null。 */
    public Poem poemOf(int sentenceId) {
        if (sentPoem == null || sentenceId < 0 || sentenceId >= sentPoem.length) return null;
        int pid = sentPoem[sentenceId];
        if (pid < 0 || pid >= poemCount) return null;
        int lo = 0, hi = poemBlockFirst.length - 1, b = 0;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (poemBlockFirst[mid] <= pid) {
                b = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        Poem[] arr;
        try {
            synchronized (poemCache) {
                arr = poemCache.get(b);
                if (arr == null) {
                    arr = readPoemBlock(b);
                    poemCache.put(b, arr);
                }
            }
        } catch (IOException e) {
            return null;
        }
        int k = pid - poemBlockFirst[b];
        return (k >= 0 && k < arr.length) ? arr[k] : null;
    }

    private Poem[] readPoemBlock(int b) throws IOException {
        byte[] comp = readAt(poemChannel, poemDataBase + poemBlockOff[b], poemBlockLen[b]);
        int first = poemBlockFirst[b];
        int count = (b + 1 < poemBlockFirst.length ? poemBlockFirst[b + 1] : poemCount) - first;
        java.util.zip.InflaterInputStream iis =
                new java.util.zip.InflaterInputStream(new java.io.ByteArrayInputStream(comp));
        java.io.DataInputStream in = new java.io.DataInputStream(iis);
        Poem[] out = new Poem[count];
        for (int k = 0; k < count; k++) {
            int tl = in.readUnsignedShort();
            byte[] tb = new byte[tl * 2];
            in.readFully(tb);
            String title = new String(tb, StandardCharsets.UTF_16BE);
            int al = in.readUnsignedShort();
            byte[] ab = new byte[al * 2];
            in.readFully(ab);
            String author = new String(ab, StandardCharsets.UTF_16BE);
            int d = in.readUnsignedByte();
            int xl = in.readInt();
            byte[] xb = new byte[xl * 2];
            in.readFully(xb);
            String text = new String(xb, StandardCharsets.UTF_16BE);
            String dy = d >= 0 && d < dynNames.length ? dynNames[d] : "";
            out[k] = new Poem(first + k, title, author, dy, text);
        }
        in.close();
        return out;
    }
}
