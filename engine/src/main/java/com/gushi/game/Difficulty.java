package com.gushi.game;

/**
 * 难度档位。难度同时影响：
 * 1) 应用每局的「识记样本」规模（按常见度分层抽取的句数）——玩家把应用识记的诗句用尽、让它接不上，即获胜；
 * 2) 常见字等级门槛（基于诗库字频统计）：接龙回句的末字限定在最常用前 N 字，飞花令令字按字频选取；
 * 3) 应用出句的常见度权重与名句优先程度；
 * 4) 提示强度、次数，以及双飞令/自定义令字的保障句数。
 */
public enum Difficulty {

    EASY("简单",
            // 接龙：识记样本各层抽取句数（核心 / 常见 / 一般 / 冷门 / 生僻）。
            // 接龙样本包含全部核心层（当前 3,718 句，小库时自动取全部），再按难度叠加其余各层。
            new int[]{3718, 600, 200, 50, 0},
            // 飞花令、双飞令：轻量样本（令字/双令字相关句数有限，可被玩家耗尽）
            new int[]{80, 80, 40, 10, 0},
            // 出句权重（各常见度层）
            new int[]{5000000, 2000, 80, 4, 1},
            4, -1, 300, 6, 8, 12),

    NORMAL("普通",
            new int[]{3718, 8000, 4000, 1000, 100},
            new int[]{200, 300, 180, 100, 10},
            new int[]{300000, 15000, 2000, 120, 12},
            2, 3, 800, 12, 16, 24),

    HARD("挑战",
            new int[]{3718, 80000, 60000, 80000, 8000},
            new int[]{300, 800, 500, 700, 150},
            new int[]{900, 1600, 2600, 550, 200},
            1, 1, 2000, 28, 32, 48);

    public final String label;
    /** 接龙模式的识记样本：各常见度层抽取句数。 */
    public final int[] relayCounts;
    /** 飞花令 / 双飞令模式的识记样本：各常见度层抽取句数。 */
    public final int[] lightCounts;
    /** 应用出句时各层的权重。 */
    public final int[] tierWeight;
    /** 提示强度上限：4=可提示整句，3=可给前三字，2=只给首字/字数，1=只给出处。 */
    public final int hintMaxLevel;
    /** 每局提示次数：-1 表示不限。 */
    public final int hintLimit;
    /** 接龙回句的"尾字常见度"上限：尾字须在诗库最常用的前 N 个字内（按字频统计）。 */
    public final int tailRankMax;
    /** 双飞令保障：为保底可玩，向样本补入的同句含两字句子上限（应用识记的双令字句数也受此限制）。 */
    public final int dualGuardCount;
    /** 飞花令保障：向样本补入的含令字句子上限（自定义令字 / 保底可玩）。 */
    public final int tokenGuardCount;
    /**
     * 保底轮次：在本局已进行的回合数小于该值时，若应用识记样本里找不到合规句，
     * 会从完整诗库中补出一句（仍须满足常见字要求与难度约束）；达到该值之后，样本耗尽即接不上。
     */
    public final int guaranteeRounds;

    Difficulty(String label, int[] relayCounts, int[] lightCounts, int[] tierWeight,
               int hintMaxLevel, int hintLimit, int tailRankMax,
               int dualGuardCount, int tokenGuardCount, int guaranteeRounds) {
        this.label = label;
        this.relayCounts = relayCounts;
        this.lightCounts = lightCounts;
        this.tierWeight = tierWeight;
        this.hintMaxLevel = hintMaxLevel;
        this.hintLimit = hintLimit;
        this.tailRankMax = tailRankMax;
        this.dualGuardCount = dualGuardCount;
        this.tokenGuardCount = tokenGuardCount;
        this.guaranteeRounds = guaranteeRounds;
    }

    public static final String[] TIER_NAMES = {
            "核心名句", "常见诗句", "一般诗句", "冷门诗句", "生僻长尾"
    };

    public static Difficulty byIndex(int i) {
        return values()[Math.max(0, Math.min(2, i))];
    }

    /** 某模式下本局识记样本的层配额。 */
    public int[] countsFor(Session.Mode mode) {
        return mode == Session.Mode.RELAY ? relayCounts : lightCounts;
    }

    /**
     * 人机对战时某一方识记样本的层配额：与手动对局使用同一套「该难度子集抽样规则」，
     * 即抽样规则的全部数据（不再另设一套缩小的配额）。
     */
    public int[] duelCountsFor(Session.Mode mode) {
        return countsFor(mode);
    }

    public static int sum(int[] a) {
        int s = 0;
        for (int v : a) s += v;
        return s;
    }

    /** 档位说明（应用内展示）。 */
    public String describe() {
        StringBuilder sb = new StringBuilder();
        sb.append(label).append("：应用每局从诗库分层抽取识记样本——");
        sb.append("接龙约 ").append(sum(relayCounts)).append(" 句（核心").append(relayCounts[0])
                .append(" / 常见").append(relayCounts[1]).append(" / 一般").append(relayCounts[2])
                .append(" / 冷门").append(relayCounts[3]).append(" / 生僻").append(relayCounts[4]).append("）；");
        sb.append("飞花令与双飞令约 ").append(sum(lightCounts)).append(" 句。");
        sb.append("应用只会从自己的识记样本里出句，样本用尽即接不上——但前 ").append(guaranteeRounds)
                .append(" 回合为保底轮次：样本里找不到合规句时会从完整诗库补出（仍须满足常见字与难度约束）。");
        sb.append("常见字：接龙回句末字限最常用前 ").append(tailRankMax).append(" 字；");
        sb.append("提示强度：").append(hintMaxLevel >= 4 ? "可提示整句"
                : hintMaxLevel == 3 ? "可给首字与前三字"
                : hintMaxLevel == 2 ? "可给首字与字数" : "只给作者朝代与字数");
        sb.append("；提示次数：").append(hintLimit < 0 ? "不限" : hintLimit + " 次/局").append("。");
        return sb.toString();
    }
}
