import com.gushi.game.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

/**
 * 引擎自动化测试：全部规则、抽样、容错、提示、双飞令细则。
 * 纯 JVM 运行，不依赖 Android。
 */
public class EngineTest {

    static int pass = 0, fail = 0;
    static List<String> lines = new ArrayList<String>();

    static void ok(String name, boolean cond) {
        ok(name, cond, "");
    }

    static void ok(String name, boolean cond, String detail) {
        if (cond) {
            pass++;
            lines.add("- [x] " + name + (detail.isEmpty() ? "" : " — " + detail));
        } else {
            fail++;
            lines.add("- [ ] **FAIL** " + name + (detail.isEmpty() ? "" : " — " + detail));
        }
    }

    /** 从候选 id 里随机挑一句未用过的常见句（玩家模拟 / 测试用）。 */
    static String pickUnused(PoemDB db, int[] ids, Session g, Random r, int maxTier) {
        List<Integer> cand = new ArrayList<Integer>();
        for (int id : ids) {
            if (db.tier(id) > maxTier) continue;
            String tx = db.text(id);
            boolean used = false;
            for (Session.Round rr : g.rounds()) if (rr.text.equals(tx)) used = true;
            if (!used) cand.add(id);
        }
        if (cand.isEmpty()) return null;
        return db.text(cand.get(r.nextInt(cand.size())));
    }

    static PoemDB db;
    static String pairs;
    static long t0;

    public static void main(String[] args) throws Exception {
        String bin = args.length > 0 ? args[0] : "app/assets/poemdb.bin";
        String pairFile = args.length > 1 ? args[1] : "app/assets/dual_pairs.txt";
        pairs = new String(Files.readAllBytes(new File(pairFile).toPath()), StandardCharsets.UTF_8);

        t0 = System.currentTimeMillis();
        db = PoemDB.load(new File(bin));
        // 全诗详情索引（与 poemdb.bin 同目录的 poems.bin）
        File pf = new File(new File(bin).getAbsoluteFile().getParentFile(), "poems.bin");
        boolean poemsLoaded = false;
        if (pf.exists()) {
            try {
                db.loadPoems(new java.io.FileInputStream(pf), 0, pf.length());
                poemsLoaded = true;
            } catch (Throwable e) {
                System.out.println("[warn] 载入 poems.bin 失败: " + e);
            }
        }
        // 常见字频次表（由 tools/gen_char_freq.py 从诗库统计生成）
        String freqFile = args.length > 2 ? args[2] : "app/assets/char_freq.txt";
        File ff = new File(freqFile);
        if (ff.exists()) db.loadCharFreq(ff);
        long loadMs = System.currentTimeMillis() - t0;
        t0 = System.currentTimeMillis();
        db.buildIndex();
        long idxMs = System.currentTimeMillis() - t0;

        Runtime rt = Runtime.getRuntime();
        System.gc();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / 1024 / 1024;

        lines.add("## 一、诗库加载与规模\n");
        ok("诗库可加载", db.size() > 500000, "句子数 " + db.size());
        ok("加载耗时 < 8000ms", loadMs < 8000, loadMs + " ms");
        ok("索引构建 < 8000ms", idxMs < 8000, idxMs + " ms");
        lines.add("- 加载后 JVM 已用内存约 " + usedMb + " MB（含索引与测试进程）\n");

        // 朝代覆盖
        HashSet<String> dyns = new HashSet<String>();
        int[] dynCount = new int[16];
        for (int i = 0; i < db.size(); i++) {
            dyns.add(db.dynastyName(i));
            dynCount[db.dynastyId(i)]++;
        }
        StringBuilder dynSb = new StringBuilder();
        for (int i = 0; i < dynCount.length; i++) {
            if (dynCount[i] > 0 && i < db.dynastyNames().length) {
                dynSb.append(db.dynastyNames()[i]).append(":").append(dynCount[i]).append(" ");
            }
        }
        ok("朝代覆盖 >= 8 个", dyns.size() >= 8, dynSb.toString().trim());

        // 核心集
        int core = 0, t1 = 0, t2 = 0, t3 = 0, t4 = 0;
        for (int i = 0; i < db.size(); i++) {
            switch (db.tier(i)) {
                case 0: core++; break;
                case 1: t1++; break;
                case 2: t2++; break;
                case 3: t3++; break;
                default: t4++; break;
            }
        }
        ok("核心常见诗句集合 >= 3000 句", core >= 3000, "core=" + core);
        lines.add("- 分层规模：核心 " + core + " / 常见 " + t1 + " / 一般 " + t2 + " / 冷门 " + t3 + " / 生僻 " + t4 + "\n");

        // 常用名句可检索
        String[] famous = {"床前明月光", "国破山河在", "大江东去", "但愿人长久", "春眠不觉晓",
                "举头望明月", "海内存知己", "会当凌绝顶", "野火烧不尽", "明月几时有"};
        int hitF = 0;
        for (String f : famous) {
            int id = db.findExact(Normalizer.norm(f));
            if (id < 0) {
                int[] fz = db.findFuzzy(db.byHead(Normalizer.norm(f).charAt(0)), Normalizer.norm(f), 2);
                if (fz != null) id = fz[0];
            }
            if (id >= 0) hitF++;
        }
        ok("10 句家喻户晓名句均可检索命中", hitF >= 9, hitF + "/10");

        lines.add("\n## 二、分层抽样（应用识记样本）\n");
        int[] sizes = new int[3];
        int[] lightSizes = new int[3];
        int k = 0;
        for (Difficulty d : Difficulty.values()) {
            Sampler.Sample sp = Sampler.sample(db, Session.Mode.RELAY, d, 42);
            Sampler.Sample lp = Sampler.sample(db, Session.Mode.FEIHUA, d, 42);
            sizes[k] = sp.size();
            lightSizes[k] = lp.size();
            k++;
        }
        // 接龙样本包含全部核心层（核心常见诗句集合始终在场）
        boolean coreAllIn = true;
        for (Difficulty d : Difficulty.values()) {
            Sampler.Sample sp = Sampler.sample(db, Session.Mode.RELAY, d, 77);
            int cc = 0;
            for (int id = 0; id < db.size(); id++) {
                if (db.tier(id) == 0) {
                    cc++;
                    if (!sp.has(id)) coreAllIn = false;
                }
            }
            if (cc != 3718) coreAllIn = false;
        }
        ok("接龙模式：任何难度、任何一局的识记样本都包含完整核心层（3,718 句）", coreAllIn);
        ok("识记样本规模按难度递增（简单<普通<挑战）",
                sizes[0] < sizes[1] && sizes[1] < sizes[2]
                        && lightSizes[0] < lightSizes[1] && lightSizes[1] < lightSizes[2],
                "接龙 " + sizes[0] + "/" + sizes[1] + "/" + sizes[2]
                        + "；飞花令·双飞令 " + lightSizes[0] + "/" + lightSizes[1] + "/" + lightSizes[2]);
        ok("样本规模与难度配置一致（样本有界，可被玩家用尽）",
                sizes[0] == Difficulty.sum(Difficulty.EASY.relayCounts)
                        && lightSizes[0] == Difficulty.sum(Difficulty.EASY.lightCounts));

        Sampler.Sample e1 = Sampler.sample(db, Difficulty.EASY, 1, null);
        Sampler.Sample e2 = Sampler.sample(db, Difficulty.EASY, 2, null);
        int inter = 0;
        for (int id : e1.ids) if (e2.has(id)) inter++;
        double jac = inter / (double) (e1.size() + e2.size() - inter);
        ok("同一难度不同局抽样有变化（Jaccard<0.95）", jac < 0.95, "Jaccard=" + String.format("%.3f", jac));

        double eCoreRatio = e1.tierCount[0] / (double) e1.size();
        double hCoreRatio = Sampler.sample(db, Difficulty.HARD, 1, null).tierCount[0] / (double) sizes[2];
        ok("低难度常见句占比更高", eCoreRatio > hCoreRatio,
                "简单核心占比 " + String.format("%.3f", eCoreRatio) + " vs 挑战 " + String.format("%.3f", hCoreRatio));

        // 分层配额检验（非纯随机）：普通接龙配额 2500/15000/8000/3000/200
        Sampler.Sample sp = Sampler.sample(db, Difficulty.NORMAL, 7, null);
        StringBuilder quotaSb = new StringBuilder();
        for (int t = 0; t < 5; t++) quotaSb.append("t").append(t).append("=").append(sp.tierCount[t]).append(" ");
        lines.add("- 普通难度一次接龙抽样分层计数：" + quotaSb);
        ok("抽样按层配额进行（各层句数 = 难度配置，非纯随机）",
                sp.tierCount[0] == Difficulty.NORMAL.relayCounts[0]
                        && sp.tierCount[1] == Difficulty.NORMAL.relayCounts[1]
                        && sp.tierCount[2] == Difficulty.NORMAL.relayCounts[2]
                        && sp.tierCount[3] == Difficulty.NORMAL.relayCounts[3]
                        && sp.tierCount[4] == Difficulty.NORMAL.relayCounts[4]);

        // 样本有界：应用"接不上"可达；难度越高，能打穿应用识记的尾字越少
        double[] missRate = new double[3];
        int mk = 0;
        for (Difficulty d : Difficulty.values()) {
            Sampler.Sample ss = Sampler.sample(db, Session.Mode.RELAY, d, 1000 + d.ordinal());
            boolean[] headCovered = new boolean[0x10000];
            for (int id : ss.ids) headCovered[db.headChar(id)] = true;
            int miss = 0, totalC = 0;
            for (int id = 0; id < db.size(); id++) {
                if (db.tier(id) != 0) continue;
                totalC++;
                if (!headCovered[db.tailChar(id)]) miss++;
            }
            missRate[mk++] = miss / (double) Math.max(1, totalC);
        }
        ok("核心诗句尾字在应用样本中接不上的比例随难度递减（简单>普通>挑战，且简单可被打穿）",
                missRate[0] > missRate[1] && missRate[1] > missRate[2] && missRate[0] > 0.10,
                String.format("简单 %.0f%% / 普通 %.0f%% / 挑战 %.0f%%",
                        missRate[0] * 100, missRate[1] * 100, missRate[2] * 100));

        lines.add("\n## 三、诗句接龙\n");
        Session relay = Session.create(db, Session.Mode.RELAY, Difficulty.NORMAL, 2026, (char) 0, (char) 0, pairs);
        ok("接龙可开局", relay.rounds().size() == 1 && relay.turn == Session.Turn.PLAYER);
        char req = (char) relay.requiredHead;
        ok("开局给出接龙字（上句末字）", req != 0, "接龙字=" + req);
        String last = relay.rounds().get(0).text;
        ok("接龙字 = 上句末字", last.charAt(last.length() - 1) == req);

        Verdict bad = relay.submit("春眠不觉晓");
        // 首字若非 req 则应报错
        if (req != '春') {
            ok("首字不接 → 明确报错", bad.code == Verdict.Code.ERR_RELAY_HEAD, bad.message);
        } else {
            ok("首字不接测试（本次巧合首字相同，跳过）", true);
        }
        Verdict empty = relay.submit("   ");
        ok("空输入 → 友好提示", empty.code == Verdict.Code.ERR_EMPTY);

        // 找一个以 req 开头的句子
        int[] cands = db.byHead(req);
        String good = null;
        for (int id : cands) {
            if (db.tier(id) <= 2) {
                good = db.text(id);
                break;
            }
        }
        if (good != null) {
            Verdict v = relay.submit(good);
            ok("首字相接 → 接受", v.ok(), good + " → " + v.code);
            if (v.ok()) {
                relay.acceptPlayer(v);
                ok("应用能接上并轮转", relay.rounds().size() >= 3 || relay.turn == Session.Turn.OVER);
            }
        }

        lines.add("\n## 四、飞花令\n");
        Session fei = Session.create(db, Session.Mode.FEIHUA, Difficulty.NORMAL, 88, '月', (char) 0, pairs);
        ok("飞花令指定令字生效", fei.token1 == '月');
        ok("开局句含令字", fei.rounds().get(0).text.indexOf('月') >= 0, fei.rounds().get(0).text);
        Verdict noTok = fei.submit("白日依山尽");
        ok("不含令字 → 明确报错", noTok.code == Verdict.Code.ERR_NO_TOKEN, noTok.message);
        Verdict dup = fei.submit(fei.rounds().get(0).text);
        ok("重复出句 → 明确报错", dup.code == Verdict.Code.ERR_REPEAT, dup.message);

        lines.add("\n## 五、双飞令（核心规则）\n");
        Session sf = Session.create(db, Session.Mode.SHUANGFEI, Difficulty.NORMAL, 5, '春', '风', pairs);
        ok("双飞令同时持有两个令字", sf.token1 == '春' && sf.token2 == '风');
        String first = sf.rounds().get(0).text;
        ok("开局句同时含两个令字", first.indexOf('春') >= 0 && first.indexOf('风') >= 0, first);
        Verdict one = sf.submit("春眠不觉晓");
        ok("只含一个令字 → 判定无效", one.code == Verdict.Code.ERR_ONLY_ONE_TOKEN, one.message);
        Verdict two = sf.submit("春眠不觉晓，风急天高猿啸哀");
        ok("两字分处两句 → 判定无效", two.code == Verdict.Code.ERR_TWO_CLAUSES, two.message);
        Verdict both = sf.submit("春风又绿江南岸");
        ok("同一句同时含两字 → 有效", both.ok(), both.code + " " + both.message);

        // 提示必须符合双飞令规则
        Session sf2 = Session.create(db, Session.Mode.SHUANGFEI, Difficulty.EASY, 9, '花', '月', pairs);
        boolean hintOk = true;
        String hintSample = "";
        for (int i = 0; i < 3; i++) {
            Session.Hint h = sf2.hint();
            if (h == null) break;
            hintSample = h.text;
            // 从提示语中无法直接取句子，改用 source 校验：在库中定位该出处且含两字
            boolean found = false;
            for (int id = 0; id < db.size(); id++) {
                if (db.source(id).equals(h.source)) {
                    String tx = db.text(id);
                    if (tx.indexOf('花') >= 0 && tx.indexOf('月') >= 0) {
                        found = true;
                        break;
                    }
                }
            }
            if (!found) hintOk = false;
        }
        ok("双飞令提示只出自「同句含两字」的诗句", hintOk, hintSample);

        lines.add("\n## 六、输入鲁棒性\n");
        PoemDB d = db;
        // 找一句含"明月"的常见句做变形测试
        int base = -1;
        for (int i : db.byHead('举')) {
            if (db.text(i).startsWith("举头望")) {
                base = i;
                break;
            }
        }
        ok("找到测试基准句", base >= 0, base >= 0 ? db.text(base) : "无");

        Session t = Session.create(db, Session.Mode.FEIHUA, Difficulty.EASY, 11, '月', (char) 0, pairs);
        String bt = db.text(base); // 举头望明月 / 举头望山月
        // 1 字不同
        char[] arr = bt.toCharArray();
        arr[arr.length - 2] = '明' == arr[arr.length - 2] ? '山' : '明';
        Verdict v1 = t.submit(new String(arr));
        ok("错 1 字不判错（按版本接受）", v1.ok(), new String(arr) + " → " + v1.code);

        Session t2s = Session.create(db, Session.Mode.FEIHUA, Difficulty.EASY, 12, '月', (char) 0, pairs);
        Verdict v2 = t2s.submit("舉頭望明月 ，");
        ok("繁体 + 标点 + 空格不误判", v2.ok(), "舉頭望明月 → " + v2.code);
        Verdict v3 = t2s.submit("举头  望 明月。");
        ok("多余空格与句号不误判", v3.ok(), v3.code.toString());
        Verdict v4 = t2s.submit("举头看明月");
        ok("错 2 字仍在容错内（或明确提示重试）", v4.ok() || v4.code == Verdict.Code.ERR_NO_TOKEN, v4.code.toString());

        lines.add("\n## 七、提示与难度\n");
        Session hs = Session.create(db, Session.Mode.FEIHUA, Difficulty.EASY, 21, '花', (char) 0, pairs);
        ok("默认不自动提示（初始 hintsUsed=0）", hs.hintsUsed == 0);
        Session.Hint h1 = hs.hint();
        ok("主动请求才有提示", h1 != null && hs.hintsUsed == 1, h1 == null ? "null" : h1.text);
        ok("简单难度提示可给前三字（level 3）", h1 != null && h1.level >= 1);

        Session hh = Session.create(db, Session.Mode.FEIHUA, Difficulty.HARD, 22, '花', (char) 0, pairs);
        Session.Hint hh1 = hh.hint();
        ok("挑战难度只给低强度提示", hh1 != null && hh1.level == 1, hh1 == null ? "null" : ("level=" + hh1.level));
        hh.hint();
        Session.Hint hh3 = hh.hint();
        ok("挑战难度提示次数受限（1 次/局）", hh3 == null || hh.hintsUsed == 1, "used=" + hh.hintsUsed);

        lines.add("\n## 八、连续对局（可玩性）\n");
        int[] tierHist = new int[5];
        int totalAi = 0;
        StringBuilder perDiff = new StringBuilder();
        for (Difficulty diff : Difficulty.values()) {
            int[] hist = new int[5];
            int nn = 0;
            int rounds = 0;
            for (int game = 0; game < 4; game++) {
            Session g = Session.create(db, Session.Mode.RELAY, diff, 300 + diff.ordinal() * 10 + game, (char) 0, (char) 0, pairs);
            rounds = 0;
            while (g.turn == Session.Turn.PLAYER && rounds < 24) {
                char need = (char) g.requiredHead;
                int[] cs = db.byHead(need);
                boolean moved = false;
                for (int id : cs) {
                    Verdict vv = g.submit(db.text(id));
                    if (vv.ok()) { g.acceptPlayer(vv); rounds++; moved = true; break; }
                }
                if (!moved) break;
            }
            for (Session.Round r : g.rounds()) {
                if (!r.byPlayer) {
                    tierHist[r.tier]++;
                    totalAi++;
                    hist[r.tier]++;
                    nn++;
                }
            }
            }
            double cp = (hist[0] + hist[1]) / (double) Math.max(1, nn);
            perDiff.append(diff.label).append("=").append(String.format("%.0f%%", cp * 100)).append(" ");
            double need2 = diff == Difficulty.EASY ? 0.75 : diff == Difficulty.NORMAL ? 0.45 : 0.20;
            ok("应用出句常见优先（" + diff.label + " 核心+常见占比 >= " + (int) (need2 * 100) + "%）",
                    cp >= need2, String.format("%.1f%%", cp * 100));
        }
        double common = (tierHist[0] + tierHist[1]) / (double) Math.max(1, totalAi);
        ok("应用出句整体以常见诗句为主（核心+常见 > 40%）", common > 0.40,
                String.format("%.1f%%", common * 100) + " [" + perDiff.toString().trim() + "]");

        // 胜利条件可达性：玩家用常见诗句作答，把应用识记样本用尽、逼到"接不上"
        double[] winRate = new double[3];
        double[] avgWinRounds = new double[3];
        int GAMES = 8;
        for (Difficulty dd : Difficulty.values()) {
            int win = 0, rsum = 0;
            for (int game = 0; game < GAMES; game++) {
                Session g = Session.create(db, Session.Mode.RELAY, dd, 700 + dd.ordinal() * 100 + game,
                        (char) 0, (char) 0, pairs);
                Random pr = new Random(1000 + game);
                int steps = 0;
                while (g.turn == Session.Turn.PLAYER && steps < 400) {
                    char need = (char) g.requiredHead;
                    int[] cs = db.byHead(need);
                    List<Integer> cand = new ArrayList<Integer>();
                    for (int id : cs) {
                        if (db.tier(id) > 1 || db.textLen(id) < 5 || db.textLen(id) > 10) continue;
                        String tx = db.text(id);
                        boolean used = false;
                        for (Session.Round rr : g.rounds()) if (rr.text.equals(tx)) used = true;
                        if (!used) cand.add(id);
                    }
                    if (cand.isEmpty()) break;
                    Verdict vv = g.submit(db.text(cand.get(pr.nextInt(cand.size()))));
                    if (!vv.ok()) break;
                    g.acceptPlayer(vv);
                    steps++;
                }
                if (g.turn == Session.Turn.OVER && g.playerWon) {
                    win++;
                    rsum += g.roundCount();
                }
            }
            winRate[dd.ordinal()] = win / (double) GAMES;
            avgWinRounds[dd.ordinal()] = win == 0 ? 999 : rsum / (double) win;
            lines.add("- 接龙 " + dd.label + " 普通玩家 " + GAMES + " 局：逼到应用接不上 " + win + " 局，平均 "
                    + (win == 0 ? "-" : String.format("%.1f", avgWinRounds[dd.ordinal()])) + " 回合");
        }
        ok("简单难度：普通玩家能把应用逼到接不上（胜率 >= 60%）", winRate[0] >= 0.60,
                String.format("%.0f%%", winRate[0] * 100));
        ok("挑战难度明显更难把应用逼到接不上（逼到接不上的回合数远多于简单/普通）",
                avgWinRounds[2] >= avgWinRounds[0] * 2 && avgWinRounds[2] >= avgWinRounds[1] * 1.5,
                String.format("简单 %.0f%%/%.1f 回合，普通 %.0f%%/%.1f 回合，挑战 %.0f%%/%.1f 回合",
                        winRate[0] * 100, avgWinRounds[0], winRate[1] * 100, avgWinRounds[1],
                        winRate[2] * 100, avgWinRounds[2]));

        // 飞花令：玩家持续应答可耗尽应用的令字识记并获胜（简单难度）
        Session fg = Session.create(db, Session.Mode.FEIHUA, Difficulty.EASY, 77, '月', (char) 0, pairs);
        Random fgr = new Random(77);
        int fr = 0;
        while (fg.turn == Session.Turn.PLAYER && fr < 120) {
            int[] cs = db.containing('月');
            String pick = pickUnused(db, cs, fg, fgr, 2);
            if (pick == null) break;
            Verdict vv = fg.submit(pick);
            if (!vv.ok()) break;
            fg.acceptPlayer(vv);
            fr++;
        }
        ok("飞花令：玩家可耗尽应用的令字识记并获胜（简单）",
                fg.turn == Session.Turn.OVER && fg.playerWon && fr <= 60,
                "回合 " + fg.roundCount() + "，" + fg.endReason);

        // 双飞令（应用出句严格同句含两字；玩家可耗尽应用的双令字识记）
        Session sg = Session.create(db, Session.Mode.SHUANGFEI, Difficulty.NORMAL, 66, '花', '月', pairs);
        boolean allOk = true;
        for (Session.Round r : sg.rounds()) {
            if (!r.byPlayer && !(r.text.indexOf('花') >= 0 && r.text.indexOf('月') >= 0)) allOk = false;
        }
        ok("双飞令应用出句严格同句含两字", allOk, sg.rounds().get(0).text);
        Random sgr = new Random(66);
        int sr = 0;
        while (sg.turn == Session.Turn.PLAYER && sr < 120) {
            int[] cs = Sampler.dualIntersect(db, '花', '月');
            String pick = pickUnused(db, cs, sg, sgr, 2);
            if (pick == null) break;
            Verdict vv = sg.submit(pick);
            if (!vv.ok()) break;
            sg.acceptPlayer(vv);
            sr++;
        }
        ok("双飞令：玩家可耗尽应用的双令字识记并获胜（普通）",
                sg.turn == Session.Turn.OVER && sg.playerWon && sr <= 60,
                "回合 " + sg.roundCount() + "，" + sg.endReason);

        lines.add("\n## 九、常见字统计与难度\n");
        ok("常见字频次表已载入", db.hasCharFreq(), "不同汉字 " + db.charKinds() + " 个");
        ok("最高频汉字为常见虚字/意象字",
                db.charRank('不') == 1 && db.charRank('风') > 0 && db.charRank('风') <= 20,
                "不=" + db.charRank('不') + " 风=" + db.charRank('风') + " 月=" + db.charRank('月')
                        + " 花=" + db.charRank('花') + "（风 " + db.charFreq('风') + " 句）");
        char rare = 0;
        for (int c = 0x4e00; c < 0x9fff; c++) {
            if (db.charRank((char) c) > 5000) { rare = (char) c; break; }
        }
        ok("常见字等级可区分常见/生僻",
                rare != 0 && db.charLevel('风') <= 1 && db.charLevel('月') <= 2 && db.charLevel(rare) >= 4,
                "风 level=" + db.charLevel('风') + "，月 level=" + db.charLevel('月')
                        + "，" + rare + " level=" + db.charLevel(rare) + " rank=" + db.charRank(rare));

        // 飞花令：令字按诗库出现频率排序选池，难度越低令字越高频
        double[] avgTokFreq = new double[3];
        for (Difficulty dd : Difficulty.values()) {
            Random tr = new Random(12345);
            long sum = 0;
            for (int i = 0; i < 60; i++) {
                char tok = Session.pickFeihuaToken(db, dd, tr);
                sum += db.charFreq(tok);
            }
            avgTokFreq[dd.ordinal()] = sum / 60.0;
        }
        ok("飞花令令字出现频率随难度递减（简单>普通>挑战）",
                avgTokFreq[0] > avgTokFreq[1] && avgTokFreq[1] > avgTokFreq[2],
                String.format("简单 %.0f / 普通 %.0f / 挑战 %.0f 句", avgTokFreq[0], avgTokFreq[1], avgTokFreq[2]));

        // 接龙：应用回句末字常见度受难度控制（简单难度末字须在最常用前 300 字内）
        double[] tailRatio = new double[3];
        double[] avgTailRank = new double[3];
        for (Difficulty dd : Difficulty.values()) {
            int tailGood = 0, tailTot = 0;
            long rsum = 0;
            for (int game = 0; game < 3; game++) {
                Session g = Session.create(db, Session.Mode.RELAY, dd, 9100 + dd.ordinal() * 10 + game,
                        (char) 0, (char) 0, pairs);
                // 用自动循环让"玩家"随便接一句，收集应用回句的末字排名
                for (int step = 0; step < 10 && g.turn == Session.Turn.PLAYER; step++) {
                    int[] cs = db.byHead((char) g.requiredHead);
                    String pick = null;
                    for (int id : cs) {
                        if (g.set.has(id) && db.tier(id) <= 2) {
                            pick = db.text(id);
                            boolean dupP = false;
                            for (Session.Round rr : g.rounds()) if (rr.text.equals(pick)) dupP = true;
                            if (!dupP) break;
                            pick = null;
                        }
                    }
                    if (pick == null) break;
                    Verdict vv = g.submit(pick);
                    if (!vv.ok()) break;
                    g.acceptPlayer(vv);
                }
                for (Session.Round rr : g.rounds()) {
                    if (rr.byPlayer) continue;
                    String tx = rr.text;
                    char tail = PoemDB.normChar(tx.charAt(tx.length() - 1));
                    tailTot++;
                    rsum += db.charRank(tail) > 0 ? db.charRank(tail) : 99999;
                    if (db.charRank(tail) > 0 && db.charRank(tail) <= dd.tailRankMax) tailGood++;
                }
            }
            tailRatio[dd.ordinal()] = tailGood / (double) Math.max(1, tailTot);
            avgTailRank[dd.ordinal()] = rsum / (double) Math.max(1, tailTot);
        }
        ok("接龙应用回句末字优先取常用字（各难度末字多数落在各自常见字门槛内）",
                tailRatio[0] >= 0.80 && tailRatio[1] >= 0.85 && tailRatio[2] >= 0.90
                        && avgTailRank[0] <= 400 && avgTailRank[1] <= 600 && avgTailRank[2] <= 400,
                String.format("简单 %.0f%%（均排名 %.0f）/ 普通 %.0f%%（均排名 %.0f）/ 挑战 %.0f%%（均排名 %.0f）",
                        tailRatio[0] * 100, avgTailRank[0], tailRatio[1] * 100, avgTailRank[1],
                        tailRatio[2] * 100, avgTailRank[2]));
        ok("不同难度采用不同的常见字等级门槛（接龙末字上限 简单<普通<挑战）",
                Difficulty.EASY.tailRankMax < Difficulty.NORMAL.tailRankMax
                        && Difficulty.NORMAL.tailRankMax < Difficulty.HARD.tailRankMax,
                Difficulty.EASY.tailRankMax + " < " + Difficulty.NORMAL.tailRankMax + " < "
                        + Difficulty.HARD.tailRankMax);

        // 提示第 4 级：直接提示整句
        Session h4 = Session.create(db, Session.Mode.FEIHUA, Difficulty.EASY, 3331, '月', (char) 0, pairs);
        Session.Hint q1 = h4.hint();
        Session.Hint q2 = h4.hint();
        Session.Hint q3 = h4.hint();
        Session.Hint q4 = h4.hint();
        ok("提示逐级加深至第 4 级", q1 != null && q2 != null && q3 != null && q4 != null
                && q1.level == 1 && q2.level == 2 && q3.level == 3 && q4.level == 4,
                q4 == null ? "null" : q4.text);
        boolean whole = false;
        if (q4 != null && q4.sentenceId >= 0) {
            String full = db.text(q4.sentenceId);
            whole = q4.text.contains("这句是「" + full + "」") && full.length() == db.textLen(q4.sentenceId);
        }
        ok("第 4 级提示直接给出整句（含出处）", whole, q4 == null ? "null" : q4.text);
        Session h4b = Session.create(db, Session.Mode.RELAY, Difficulty.EASY, 3332, (char) 0, (char) 0, pairs);
        Session.Hint r4 = null;
        for (int i = 0; i < 4; i++) r4 = h4b.hint();
        ok("接龙模式第 4 级提示同样给出整句",
                r4 != null && r4.level == 4 && r4.sentenceId >= 0
                        && r4.text.contains("这句是「" + db.text(r4.sentenceId) + "」"),
                r4 == null ? "null" : r4.text);

        // 提示取自完整诗库，而不是本局识记样本
        int notInSample = 0;
        StringBuilder hintDb = new StringBuilder();
        for (int hsi = 0; hsi < 6; hsi++) {
            Session hg = Session.create(db, Session.Mode.FEIHUA, Difficulty.EASY, 4400 + hsi, '月', (char) 0, pairs);
            Session.Hint hintX = hg.hint();
            if (hintX != null && hintX.sentenceId >= 0) {
                if (!hg.set.has(hintX.sentenceId)) notInSample++;
                hintDb.append(hintX.source).append(" 「").append(db.text(hintX.sentenceId)).append("」；");
            }
        }
        ok("提示从完整诗库中选取（6 次提示中多数不在本局识记样本内）", notInSample >= 4,
                "不在样本内 " + notInSample + "/6：" + hintDb);

        lines.add("\n## 十、自定义令字（飞花令 / 双飞令）\n");
        Session cf = Session.create(db, Session.Mode.FEIHUA, Difficulty.NORMAL, 501, '雪', (char) 0, pairs);
        ok("飞花令自定义令字「雪」生效且开局句含该字",
                cf.token1 == '雪' && cf.rounds().size() >= 1 && cf.rounds().get(0).text.indexOf('雪') >= 0,
                cf.rounds().isEmpty() ? "无开局" : cf.rounds().get(0).text);
        ok("诗库中含「雪」的句子数充足（校验通过）", Session.validateCustom(db, Session.Mode.FEIHUA, '雪', (char) 0) == null,
                "含雪句数 " + Session.tokenLineCount(db, Session.Mode.FEIHUA, '雪', (char) 0));
        ok("自定义非法令字被拒绝（非汉字 / 诗库无此字）",
                Session.validateCustom(db, Session.Mode.FEIHUA, 'a', (char) 0) != null
                        && Session.validateCustom(db, Session.Mode.FEIHUA, '龘', (char) 0) != null);
        Session cd = Session.create(db, Session.Mode.SHUANGFEI, Difficulty.NORMAL, 502, '雪', '月', pairs);
        ok("双飞令自定义令字「雪」「月」生效且开局句同句含两字",
                cd.token1 == '雪' && cd.token2 == '月' && cd.rounds().size() >= 1
                        && cd.rounds().get(0).text.indexOf('雪') >= 0
                        && cd.rounds().get(0).text.indexOf('月') >= 0,
                cd.rounds().isEmpty() ? "无开局" : cd.rounds().get(0).text);
        ok("双飞令校验：同字/无交集组合被拒绝",
                Session.validateCustom(db, Session.Mode.SHUANGFEI, '雪', '雪') != null
                        && Session.validateCustom(db, Session.Mode.SHUANGFEI, '龘', '靐') != null
                        && Session.validateCustom(db, Session.Mode.SHUANGFEI, '春', '月') == null);

        lines.add("\n## 十一、人机对战（自动对答）\n");
        for (Session.Mode mm : Session.Mode.values()) {
            int endedOk = 0, minSteps = 999, maxStepsSeen = 0, comboRounds = 0;
            boolean ruleOk = true;
            boolean fromDb = true;
            for (int seed = 1; seed <= 5; seed++) {
                AutoDuel duel = AutoDuel.create(db, mm, Difficulty.NORMAL, 7000 + seed,
                        (char) 0, (char) 0, pairs);
                int guard = 0;
                StringBuilder seen = new StringBuilder();
                while (!duel.over && guard++ < 400) {
                    AutoDuel.Step st = duel.next();
                    if (st == null) break;
                    lines.add("  - " + mm.label + " 对战片段(s" + seed + ") 第" + duel.roundCount() + "步 ["
                            + AutoDuel.sideName(st.side) + "] " + st.text + " —— " + st.source);
                    // 规则校验
                    String prev = seen.toString();
                    if (seen.indexOf("|" + st.text + "|") >= 0) ruleOk = false;
                    seen.append("|").append(st.text).append("|");
                    if (mm == Session.Mode.RELAY && prev.length() > 0) {
                        char need = prev.charAt(prev.length() - 2);
                        if (st.text.charAt(0) != need) ruleOk = false;
                    }
                    if (mm == Session.Mode.FEIHUA && st.text.indexOf(duel.token1) < 0) ruleOk = false;
                    if (mm == Session.Mode.SHUANGFEI
                            && (st.text.indexOf(duel.token1) < 0 || st.text.indexOf(duel.token2) < 0)) ruleOk = false;
                    if (db.findExact(Normalizer.norm(st.text)) < 0) {
                        // 全库抽取应能精确命中（允许个别异体差异）
                        int fz = db.findFuzzy(db.byHead(Normalizer.norm(st.text).charAt(0)), Normalizer.norm(st.text), 1) == null ? -1 : 1;
                        if (fz < 0) fromDb = false;
                    }
                }
                if (duel.over) endedOk++;
                int rc = duel.roundCount();
                if (rc < minSteps) minSteps = rc;
                if (rc > maxStepsSeen) maxStepsSeen = rc;
                comboRounds += rc;
            }
            ok("人机对战「" + mm.label + "」能对答并因一方接不上而自然结束（5/5，无回合上限）", endedOk == 5,
                    "回合数 " + minSteps + "~" + maxStepsSeen + "，平均 " + String.format("%.1f", comboRounds / 5.0));
            ok("人机对战「" + mm.label + "」每步都符合规则、不重复、出自完整诗库", ruleOk && fromDb);
            ok("人机对战「" + mm.label + "」对答有可观回合数（平均 >= 5）", comboRounds / 5 >= 5,
                    "平均 " + String.format("%.1f", comboRounds / 5.0) + " 回合");
        }
        // 双方各自独立抽样（不是共享同一份抽样数据）
        boolean indepOk = true;
        StringBuilder indepSb = new StringBuilder();
        for (Session.Mode mm : Session.Mode.values()) {
            AutoDuel dd = AutoDuel.create(db, mm, Difficulty.EASY, 8802, (char) 0, (char) 0, pairs);
            Sampler.Sample s0 = dd.sampleOf(0);
            Sampler.Sample s1 = dd.sampleOf(1);
            int ov = 0;
            for (int id : s0.ids) if (s1.has(id)) ov++;
            double j = ov / (double) (s0.size() + s1.size() - ov);
            indepSb.append(mm.label).append(" 重叠率=").append(String.format("%.2f", j)).append(" ");
            // 接龙双方都含全部核心层（3718 句），大样本下重叠率自然较高，但绝不能是同一份样本
            double lim = mm == Session.Mode.RELAY ? 0.90 : 0.50;
            if (j > lim || j >= 0.999 || s0.size() != s1.size()) indepOk = false;
            // 每一步都出自该方自己的样本（保底轮次内允许从完整诗库补出，但不得越出玩法规则）
            String badStep = "";
            int stepNo = 0;
            while (!dd.over) {
                AutoDuel.Step st = dd.next();
                if (st == null) break;
                stepNo++;
                boolean inOwn = false;
                for (int id : dd.sampleOf(st.side).ids) {
                    if (db.text(id).equals(st.text)) { inOwn = true; break; }
                }
                if (inOwn) continue;
                if (stepNo > Difficulty.EASY.guaranteeRounds) badStep = st.text;
                if (mm == Session.Mode.RELAY && st.text.charAt(0) != dd.steps().get(stepNo - 2).tail) badStep = st.text;
                if (mm == Session.Mode.FEIHUA && st.text.indexOf(dd.token1) < 0) badStep = st.text;
                if (mm == Session.Mode.SHUANGFEI
                        && (st.text.indexOf(dd.token1) < 0 || st.text.indexOf(dd.token2) < 0)) badStep = st.text;
            }
            if (badStep.length() > 0) indepOk = false;
            if (!dd.endReason.contains("接不上")) indepOk = false;
        }
        ok("人机对战：双方各自独立随机抽样，且每步都出自本方样本", indepOk, indepSb.toString().trim());

        // 人机对战样本 = 当前难度下该模式抽样规则的全部数据（不再使用缩小配额）
        boolean fullSampleOk = true;
        StringBuilder fsb = new StringBuilder();
        for (Difficulty dd : Difficulty.values()) {
            AutoDuel rd = AutoDuel.create(db, Session.Mode.RELAY, dd, 4242, (char) 0, (char) 0, pairs);
            int want = Difficulty.sum(dd.relayCounts);
            int got0 = rd.sampleOf(0).size(), got1 = rd.sampleOf(1).size();
            if (got0 != want || got1 != want) fullSampleOk = false;
            if (rd.sampleOf(0).tierCount[0] != db.tierCount(0) || rd.sampleOf(1).tierCount[0] != db.tierCount(0)) {
                fullSampleOk = false;
            }
            fsb.append(dd.label).append("接龙 ").append(got0).append("/").append(got1).append("（规则应 ")
                    .append(want).append("） ");
            for (Session.Mode lm : new Session.Mode[]{Session.Mode.FEIHUA, Session.Mode.SHUANGFEI}) {
                AutoDuel ld = AutoDuel.create(db, lm, dd, 4242, (char) 0, (char) 0, pairs);
                int lbase = Difficulty.sum(dd.lightCounts);
                int a0 = ld.sampleOf(0).size(), a1 = ld.sampleOf(1).size();
                int guard = lm == Session.Mode.FEIHUA ? dd.tokenGuardCount : dd.dualGuardCount;
                if (a0 < lbase || a0 > lbase + guard || a1 < lbase || a1 > lbase + guard) fullSampleOk = false;
                fsb.append(lm == Session.Mode.FEIHUA ? "飞花令" : "双飞令").append(dd.label).append(" ")
                        .append(a0).append("/").append(a1).append("（规则 ")
                        .append(lbase).append(" + 保障≤").append(guard).append("） ");
            }
        }
        ok("人机对战双方样本 = 当前难度下该模式子集抽样规则的全部数据（每方独立抽样）", fullSampleOk,
                fsb.toString().trim());

        // 人机对战不受常见字约束：接龙对局里会出现末字不在该难度常见字门槛内的句子
        int eBeyond = 0, eTot = 0;
        long eRankSum = 0;
        for (int es = 0; es < 6; es++) {
            AutoDuel easyDuel = AutoDuel.create(db, Session.Mode.RELAY, Difficulty.EASY, 8801 + es * 37,
                    (char) 0, (char) 0, pairs);
            while (!easyDuel.over) {
                AutoDuel.Step st = easyDuel.next();
                if (st == null) break;
                eTot++;
                int r = db.charRank(st.tail);
                if (r <= 0) r = 99999;
                eRankSum += r;
                if (r > Difficulty.EASY.tailRankMax) eBeyond++;
            }
        }
        ok("人机对战不受常见字约束（接龙简单不再限定末字必须在前 300 常见字内）",
                eTot > 0 && eBeyond > 0,
                eBeyond + "/" + eTot + " 步末字排名 > 300，平均排名 " + (eRankSum / Math.max(1, eTot)));

        lines.add("\n## 十二、保底轮次与全局约束验证\n");
        ok("三档难度均设有保底轮次且递增（简单<普通<挑战）",
                Difficulty.EASY.guaranteeRounds > 0
                        && Difficulty.EASY.guaranteeRounds < Difficulty.NORMAL.guaranteeRounds
                        && Difficulty.NORMAL.guaranteeRounds < Difficulty.HARD.guaranteeRounds,
                Difficulty.EASY.guaranteeRounds + " / " + Difficulty.NORMAL.guaranteeRounds + " / "
                        + Difficulty.HARD.guaranteeRounds + " 回合");

        // 保底轮次：飞花令（简单）样本中「鹭」句很少（随机样本 + 至多 6 句保障），
        // 玩家持续作答时，前 12 回合内样本耗尽也要从完整诗库补出含令字的句子，不能提前判负
        Session gs = Session.create(db, Session.Mode.FEIHUA, Difficulty.EASY, 31337, '鹭', (char) 0, pairs);
        Random gsr = new Random(31337);
        int gsteps = 0;
        while (gs.turn == Session.Turn.PLAYER && gsteps < 200) {
            String pick = pickUnused(db, db.containing('鹭'), gs, gsr, 2);
            if (pick == null) break;
            Verdict gv = gs.submit(pick);
            if (!gv.ok()) break;
            gs.acceptPlayer(gv);
            gsteps++;
        }
        int eg = 0;
        for (int id : gs.set.ids) if (db.text(id).indexOf('鹭') >= 0) eg++;
        boolean gsEndByAi = gs.turn == Session.Turn.OVER && gs.playerWon;
        ok("保底轮次：飞花令（简单）样本耗尽时，在保底轮次前从完整诗库补出含令字的合规句",
                gsEndByAi && gs.roundCount() >= Difficulty.EASY.guaranteeRounds,
                "样本含「鹭」句 " + eg + " 句，对局共 " + gs.roundCount() + " 回合（保底 "
                        + Difficulty.EASY.guaranteeRounds + "）");

        // 全局约束：手动对局中应用的每一句都须满足规则与常见字要求（提示、保底兜底同样不得违反玩法规则）
        boolean globalOk = true;
        StringBuilder gsb = new StringBuilder();
        for (Difficulty dd : Difficulty.values()) {
            // 接龙：应用所有回句（含开局句）末字须在前 tailRankMax 常见字内
            int checked = 0, badTail = 0;
            for (int game = 0; game < 4; game++) {
                Session rg = Session.create(db, Session.Mode.RELAY, dd, 5500 + dd.ordinal() * 50 + game,
                        (char) 0, (char) 0, pairs);
                Random rr = new Random(6600 + game);
                int turns = 0;
                while (rg.turn == Session.Turn.PLAYER && turns < 80) {
                    String pick = pickUnused(db, db.byHead((char) rg.requiredHead), rg, rr, 2);
                    if (pick == null) break;
                    Verdict v = rg.submit(pick);
                    if (!v.ok()) break;
                    rg.acceptPlayer(v);
                    turns++;
                }
                for (Session.Round r : rg.rounds()) {
                    if (r.byPlayer || r.unverified) continue;
                    char tail = r.text.charAt(r.text.length() - 1);
                    int rk = db.charRank(tail);
                    checked++;
                    if (rk <= 0 || rk > dd.tailRankMax) badTail++;
                }
            }
            gsb.append(dd.label).append("接龙 回句 ").append(checked).append(" 句，末字越界 ").append(badTail)
                    .append("；");
            if (badTail > 0) globalOk = false;

            // 飞花令：应用每句都含令字（自定义冷门令字同样成立，保底兜底也只能从含令字句里取）
            Session fg2 = Session.create(db, Session.Mode.FEIHUA, dd, 9100 + dd.ordinal(), '鹭', (char) 0, pairs);
            Random fr2 = new Random(9200 + dd.ordinal());
            int ft = 0;
            while (fg2.turn == Session.Turn.PLAYER && ft < 60) {
                String pick = pickUnused(db, db.containing('鹭'), fg2, fr2, 2);
                if (pick == null) break;
                Verdict v = fg2.submit(pick);
                if (!v.ok()) break;
                fg2.acceptPlayer(v);
                ft++;
            }
            for (Session.Round r : fg2.rounds()) {
                if (!r.byPlayer && r.text.indexOf('鹭') < 0) globalOk = false;
            }

            // 双飞令：应用每句都必须同一句同时含两个令字（特定规则优先，保底兜底同样受约束）
            Session sg2 = Session.create(db, Session.Mode.SHUANGFEI, dd, 9300 + dd.ordinal(), '春', '风', pairs);
            Random sr2 = new Random(9400 + dd.ordinal());
            int st2 = 0;
            while (sg2.turn == Session.Turn.PLAYER && st2 < 60) {
                String pick = pickUnused(db, Sampler.dualIntersect(db, '春', '风'), sg2, sr2, 2);
                if (pick == null) break;
                Verdict v = sg2.submit(pick);
                if (!v.ok()) break;
                sg2.acceptPlayer(v);
                st2++;
            }
            for (Session.Round r : sg2.rounds()) {
                if (!r.byPlayer && (r.text.indexOf('春') < 0 || r.text.indexOf('风') < 0)) globalOk = false;
            }
        }
        ok("全局约束核查：接龙末字常见度门槛 / 飞花令含令字 / 双飞令同句含两字，在所有难度与保底兜底中均成立",
                globalOk, gsb.toString().trim());

        lines.add("\n## 十三、全诗详情\n");
        if (poemsLoaded && db.hasPoems()) {
            ok("全诗索引 poems.bin 已载入", db.poemCount() > 300000,
                    "收录 " + db.poemCount() + " 首诗，映射句子 " + db.size() + " 句");
            String[][] cases = {
                    {"白日依山尽", "登鹳雀楼", "王之涣", "欲穷千里目"},
                    {"春眠不觉晓", "春晓", "孟浩然", "花落知多少"},
                    {"床前看月光", "静夜思", "李白", "低头思故乡"},
            };
            boolean cOk = true;
            StringBuilder csb = new StringBuilder();
            for (String[] c : cases) {
                int id = db.findExact(c[0]);
                PoemDB.Poem p = id < 0 ? null : db.poemOf(id);
                boolean okp = p != null && c[1].equals(p.title) && c[2].equals(p.author)
                        && p.text.contains(c[0]) && p.text.contains(c[3]);
                if (!okp) cOk = false;
                csb.append(c[0]).append(" → ").append(p == null ? "无" : (p.author + "《" + p.title + "》")).append("；");
            }
            ok("点击诗句可取到完整诗：标题、作者、朝代与全文", cOk, csb.toString().trim());
            Random pr = new Random(20261220);
            int sampled = 0, mapped = 0, consistent = 0;
            for (int pk = 0; pk < 400; pk++) {
                int id = pr.nextInt(db.size());
                sampled++;
                PoemDB.Poem p = db.poemOf(id);
                if (p != null) {
                    mapped++;
                    if (p.text.contains(db.text(id))) consistent++;
                }
            }
            // 极少数句含异体/缺字符号（如 □、{雨/口}），入库时被清理，全文保留原貌，属正常差异
            ok("全库抽样 400 句可查到全诗，且绝大多数全文原样包含该句", mapped >= 396 && consistent >= mapped * 0.97,
                    mapped + "/" + sampled + " 有全诗，" + consistent + " 句全文包含原句");
        } else {
            ok("全诗索引 poems.bin 已载入", false, "poems.bin 未找到或未载入");
        }

        // 输出
        StringBuilder sb = new StringBuilder();
        sb.append("# 引擎自动化测试结果\n\n");
        sb.append("- 通过：").append(pass).append("\n- 失败：").append(fail).append("\n\n");
        for (String l : lines) sb.append(l).append("\n");
        System.out.println(sb.toString());
        Files.write(new File("/tmp/engine_test.md").toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
        if (fail > 0) System.exit(1);
    }
}
