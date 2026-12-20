import com.gushi.game.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** 挑战者模拟器：用"常见名句知识库"（tier0 句）作为玩家会背的诗，模拟真实玩家与三模式游玩的回合数。 */
public class PlaySim {
    static PoemDB db;
    static String pairs;
    static List<Integer> knowledge = new ArrayList<>();     // 玩家会背的句子 id
    static Map<Character, List<Integer>> kHead = new HashMap<>();
    static Map<Character, List<Integer>> kChar = new HashMap<>();

    /** 用人工名句表（core_lines）作为"普通玩家会背的诗" */
    static void initKnowledgeFromCoreLines() {
        knowledge.clear();
        try {
            List<String> lines = Files.readAllLines(new File("tools/core_lines.txt").toPath(), StandardCharsets.UTF_8);
            Set<Integer> ids = new LinkedHashSet<>();
            for (String ln : lines) {
                ln = ln.trim();
                if (ln.isEmpty() || ln.startsWith("#")) continue;
                String n = Normalizer.norm(ln);
                if (n.length() < 3) continue;
                int id = db.findExact(n);
                if (id < 0) {
                    int[] fz = db.findFuzzy(db.byHead(n.charAt(0)), n, 2);
                    if (fz != null) id = fz[0];
                }
                if (id >= 0) ids.add(id);
            }
            knowledge.addAll(ids);
        } catch (Exception e) { e.printStackTrace(); }
        kHead.clear(); kChar.clear();
        for (int id : knowledge) {
            String t = db.text(id);
            kHead.computeIfAbsent(t.charAt(0), k -> new ArrayList<>()).add(id);
            Set<Character> cs = new HashSet<>();
            for (int i = 0; i < t.length(); i++) cs.add(t.charAt(i));
            for (char c : cs) kChar.computeIfAbsent(c, k -> new ArrayList<>()).add(id);
        }
    }

    static void initKnowledge(int limit, long seed) {
        knowledge.clear();
        List<Integer> t0 = new ArrayList<>();
        for (int i = 0; i < db.size(); i++) if (db.tier(i) == 0) t0.add(i);
        Collections.shuffle(t0, new Random(seed));
        knowledge.addAll(t0.subList(0, Math.min(limit, t0.size())));
        kHead.clear(); kChar.clear();
        for (int id : knowledge) {
            String t = db.text(id);
            kHead.computeIfAbsent(t.charAt(0), k -> new ArrayList<>()).add(id);
            Set<Character> cs = new HashSet<>();
            for (int i = 0; i < t.length(); i++) cs.add(t.charAt(i));
            for (char c : cs) kChar.computeIfAbsent(c, k -> new ArrayList<>()).add(id);
        }
    }

    static String pick(Session s) {
        Set<String> used = new HashSet<>();
        for (Session.Round r : s.rounds()) used.add(Normalizer.norm(r.text));
        List<Integer> cand;
        if (s.mode == Session.Mode.RELAY) {
            cand = kHead.get((char) s.requiredHead);
        } else if (s.mode == Session.Mode.FEIHUA) {
            cand = kChar.get(s.token1);
        } else {
            List<Integer> a = kChar.get(s.token1), b = kChar.get(s.token2);
            if (a == null || b == null) return null;
            Set<Integer> sb = new HashSet<>(b);
            cand = new ArrayList<>();
            for (int id : a) if (sb.contains(id)) cand.add(id);
        }
        if (cand == null) return null;
        List<String> ok = new ArrayList<>();
        for (int id : cand) {
            String t = db.text(id);
            if (!used.contains(Normalizer.norm(t))) ok.add(t);
        }
        if (ok.isEmpty()) return null;
        return ok.get(new Random(s.seed + s.roundCount() * 31L).nextInt(ok.size()));
    }

    static int[] play(Session.Mode mode, Difficulty d, int games, int knowSize) {
        int totalRounds = 0, failFirst = 0, completed = 0, endedByAi = 0;
        for (int g = 0; g < games; g++) {
            Session s = Session.create(db, mode, d, 7000 + g * 17 + d.ordinal() * 1000, (char) 0, (char) 0, pairs);
            int r = 0;
            while (s.turn == Session.Turn.PLAYER && r < 30) {
                String ans = pick(s);
                if (ans == null) break;             // 玩家接不上
                Verdict v = s.submit(ans);
                if (!v.ok()) break;
                s.acceptPlayer(v);
                r++;
            }
            if (r == 0) failFirst++;
            if (s.playerWon) endedByAi++;
            totalRounds += r;
        }
        return new int[]{totalRounds / games, failFirst * 100 / games, endedByAi * 100 / games};
    }

    public static void main(String[] a) throws Exception {
        db = PoemDB.load(new File("app/assets/poemdb.bin"));
        db.buildIndex();
        pairs = new String(Files.readAllBytes(new File("app/assets/dual_pairs.txt").toPath()), StandardCharsets.UTF_8);
        for (int know : new int[]{9979, 0}) {
            if (know == 0) initKnowledgeFromCoreLines(); else initKnowledge(know, 42);
            System.out.println("=== 玩家知识量: " + knowledge.size() + " 句（" + (know == 9979 ? "诗词高手：核心名句全知" : "普通诗词爱好者：教材必背+常见名句") + "） ===");
            for (Session.Mode m : Session.Mode.values()) {
                StringBuilder sb = new StringBuilder(String.format("  %-9s ", m.label));
                for (Difficulty d : Difficulty.values()) {
                    int[] r = play(m, d, 6, know);
                    sb.append(String.format("| %s: 均%.1f回合 首回合卡%d%% 胜%d%% ", d.label, (double) r[0], r[1], r[2]));
                }
                System.out.println(sb);
            }
        }
    }
}
