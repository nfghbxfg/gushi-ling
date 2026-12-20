package com.gushi.app;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.gushi.game.Difficulty;

/** 规则说明 / 诗库说明。 */
public class InfoScreen {

    public enum Page {RULES, LIBRARY}

    private final MainActivity a;
    private final Page page;

    public InfoScreen(MainActivity a, Page p) {
        this.a = a;
        this.page = p;
    }

    public View build() {
        LinearLayout page = UiKit.col(a);
        page.setBackgroundColor(UiKit.PAPER);

        LinearLayout bar = UiKit.row(a);
        bar.setPadding(UiKit.dp(a, 6), UiKit.dp(a, 10), UiKit.dp(a, 16), UiKit.dp(a, 4));
        TextView back = UiKit.tv(a, "←", 22, UiKit.INK, Typeface.DEFAULT);
        back.setGravity(Gravity.CENTER);
        back.setPadding(UiKit.dp(a, 12), UiKit.dp(a, 2), UiKit.dp(a, 12), UiKit.dp(a, 4));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                a.showHome();
            }
        });
        bar.addView(back);
        TextView title = UiKit.serifText(a, this.page == Page.RULES ? "玩法规则" : "诗库说明", 18, UiKit.INK);
        title.setTypeface(UiKit.serifBold());
        bar.addView(title);
        page.addView(bar);

        ScrollView sc = new ScrollView(a);
        LinearLayout body = UiKit.col(a);
        body.setPadding(UiKit.dp(a, 20), UiKit.dp(a, 6), UiKit.dp(a, 20), UiKit.dp(a, 30));

        if (this.page == Page.RULES) buildRules(body);
        else buildLibrary(body);

        sc.addView(body);
        page.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
        return page;
    }

    void section(LinearLayout b, String t) {
        TextView tv = UiKit.serifText(a, t, 17, UiKit.RED);
        tv.setTypeface(UiKit.serifBold());
        LinearLayout.LayoutParams p = UiKit.lp(-1, -2);
        p.topMargin = UiKit.dp(a, 18);
        p.bottomMargin = UiKit.dp(a, 6);
        b.addView(tv, p);
        b.addView(UiKit.hline(a, 2));
    }

    void para(LinearLayout b, String t) {
        TextView tv = UiKit.serifText(a, t, 14, UiKit.INK);
        LinearLayout.LayoutParams p = UiKit.lp(-1, -2);
        p.topMargin = UiKit.dp(a, 7);
        b.addView(tv, p);
    }

    void note(LinearLayout b, String t) {
        TextView tv = UiKit.serifText(a, t, 12, UiKit.INK2);
        LinearLayout.LayoutParams p = UiKit.lp(-1, -2);
        p.topMargin = UiKit.dp(a, 6);
        b.addView(tv, p);
    }

    void buildRules(LinearLayout b) {
        para(b, "三种玩法都由应用充当对手：应用先出句，你接着答；应用接不上，你就赢了。全部离线运行，不需要联网。");
        note(b, "每个玩法在首页卡片右侧还设有「人机对战」入口：人与机双方自动轮流出招（详见第七节）。");

        section(b, "一、诗句接龙");
        para(b, "1. 应用先给出一句诗，作为「上句」。");
        para(b, "2. 你接的句子，第一个字必须与上句最后一个字完全相同。");
        para(b, "3. 只比字：同音不同字不算接上；繁简、异体视为同一个字。");
        para(b, "4. 同一句诗不能重复使用。");
        para(b, "5. 你接上后，应用必须继续接；应用找不到可接的句子时，本局你获胜。");
        note(b, "例：上句「床前明月光」，接龙字为「光」，你可以接「光风霁月…」。");

        section(b, "二、飞花令");
        para(b, "1. 开局设定一个「令字」：可以点令牌旁的「自定义令字」自行输入 1 个汉字，也可以让应用随机指定"
                + "（随机时按诗库字频，从出现频率最高的常用字中选取）。");
        para(b, "2. 每回合说出一句含有该令字的诗、词或曲。");
        para(b, "3. 令字出现在句中任何位置都可以。");
        para(b, "4. 已经用过的句子不能再说。");
        note(b, "例：令字「月」→「举头望明月」「月落乌啼霜满天」皆可。");

        section(b, "三、双飞令");
        para(b, "规则：给定两个令字，同一句诗中必须同时出现这两个令字。");
        para(b, "1. 开局同时给出两个令字，位置、先后都不限；点令牌旁的「自定义令字」可自行输入两个不同的汉字"
                + "（同一句诗中须同时出现这两个字，系统会先校验诗库中是否有足够的句子）。");
        para(b, "2. 你答的必须是「一句」诗，并且这一句里要同时出现这两个字。");
        para(b, "3. 只出现其中一个字 → 判为无效。");
        para(b, "4. 两个字分别出现在两句里（即使连在一起写）→ 判为无效。");
        para(b, "5. 已经用过的句子不能再说。应用出句同样严格按此规则筛选，不会给出只含一个令字的句子。");
        note(b, "例：令字「春」「风」→「春风又绿江南岸」有效；「春眠不觉晓」无效（缺「风」）；"
                + "「春眠不觉晓，风急天高猿啸哀」无效（两字不在同一句）。");

        section(b, "四、输入容错");
        para(b, "· 标点、空格、全半角、繁简、常见异体字都不影响判定。");
        para(b, "· 与内置版本相差 1~2 个字，按「版本差异」接受，并温和地展示内置版本。");
        para(b, "· 系统未收录、但符合规则的诗句，按有效处理（标注「库外」），不会因为库不全而罚你。");
        para(b, "· 接龙不接、令字不含、双飞令只含一字或分处两句、重复出句，都会给出具体原因。");

        section(b, "五、提示");
        para(b, "提示默认关闭，不会自动弹出，也不会自动展示答案。只有你点击「提示」按钮，才会逐级给出线索：");
        para(b, "① 出处（朝代·作者·篇名）与字数；② 首字；③ 开头三个字；④ 直接提示整句（含出处）。");
        para(b, "难度决定提示强度与次数：简单可到第④级（提示整句）且不限次数，普通到第②级、每局 3 次，挑战只到第①级、每局 1 次。");
        para(b, "提示所选的诗句来自完整诗词库（不只限于应用本局的识记样本），且不会重复提示已用过的句子。");
        para(b, "双飞令的提示只会从「同句同时含两个令字」的诗句中选取，不会提示违反规则的诗句。");

        section(b, "六、难度与抽样");
        para(b, "胜负规则：应用每局只从自己的「识记样本」里出句——把它的样本用尽，让它接不上，你就赢了（不靠高分取胜）。"
                + "你的答题不受样本限制，从完整诗库作答即可，冷门好句同样算数。");
        for (Difficulty d : Difficulty.values()) {
            para(b, "· " + d.describe());
        }
        para(b, "抽样规则：先按常见度分五层（名句·选本 / 常见 / 一般 / 冷门 / 生僻），各层按难度给定的句数随机抽取；"
                + "同一难度每局抽到的样本都不一样（不是固定题库），也不是纯随机（常见层权重更高、数量更多）。"
                + "为保底可玩，飞花令会补足极少量含令字的句子、双飞令会补足极少量同句含两字的句子，数量受难度上限约束。");
        para(b, "常见字等级：应用统计了诗库中所有汉字各出现在多少句诗中（内置字频表），据此评定常见等级，"
                + "并以此区分难度——"
                + "· 诗句接龙：应用回句时优先保证末字常见，让你下一句好接——简单只回末字在最常用前 300 字的句子，"
                + "普通前 800 字，挑战前 2000 字；末字越常见，被选中的权重越高。"
                + "· 飞花令：随机令字按字频从高频字里选——简单取最高频的 12 字，普通前 30 字，挑战避开最高频的 12 字，"
                + "保证令字在库中出现的句子足够多。"
                + "· 难度越高，应用的识记样本越大、越难让它接不上。");
        para(b, "应用每次作答前会先「沉吟」约 1 秒再落句，让你看清双方的一来一往。");

        section(b, "七、人机对战");
        para(b, "每个玩法的首页卡片右侧都有「人机对战」入口。进入后，「人」与「机」各自独立进行一次随机抽样，"
                + "得到自己的识记样本——样本按当前难度、该模式的子集抽样规则抽满全部数据（与手动对局同一套配额，互不共享），"
                + "每回合分别从自己的样本中按当前玩法规则抽取诗句轮流出招：");
        para(b, "· 诗句接龙：一方说出上一句后，另一方须以该句末字开头作答（「人」先出句）；");
        para(b, "· 飞花令：双方每句都须含同一个令字（「机」先出句）；");
        para(b, "· 双飞令：双方每句都须在同一句中同时含两个令字（「机」先出句）。");
        para(b, "两个回答之间固定间隔约 1.5 秒（先显示「沉吟中…」再落句），便于观看；"
                + "任一方在自己样本里找不到符合规则且未用过的句子即「接不上」，对答结束，不设回合上限。");
        para(b, "人机对战不受常见字约束：接龙回句不设末字常见度门槛，也不按尾字常见度加权。"
                + "保底轮次同样生效：在该难度保底轮次之前样本里没有合规句时，从完整诗库补出一句（仍符合玩法与难度权重）。");

        section(b, "八、点击诗句看全诗");
        para(b, "对局中（无论你输入的还是应用回应的）每一句诗都可点按，气泡下方有「点按查看全诗 ›」提示。");
        para(b, "点按后进入新页面，显示该诗的标题、作者（含朝代）与完整内容；点返回或「← 返回对局」即回到原来的对局界面，"
                + "进度、回合、输入内容与聊天记录都不受影响。");
        para(b, "人机对战观战过程中点开全诗时对答会暂停，返回后继续。");

        section(b, "九、关于诗句版本");
        para(b, "古典诗文在流传中常有一字之差（如《静夜思》「床前明月光」与宋刊本「牀前看月光」）。"
                + "本应用以「合理版本差异不算错」为原则，采用容错比对，并在反馈中展示内置版本。");
    }

    void buildLibrary(LinearLayout b) {
        int n = a.db.size();
        int[] tierCnt = new int[5];
        int[] dynCnt = new int[16];
        for (int i = 0; i < 5; i++) tierCnt[i] = a.db.tierCount(i);
        for (int i = 0; i < 16; i++) dynCnt[i] = a.db.dynastyCount(i);
        String[] dyns = a.db.dynastyNames();
        StringBuilder dynSb = new StringBuilder();
        for (int i = 0; i < dyns.length && i < dynCnt.length; i++) {
            if (dynCnt[i] > 0) {
                if (dynSb.length() > 0) dynSb.append("、");
                dynSb.append(dyns[i]).append(" ").append(fmt(dynCnt[i])).append(" 句");
            }
        }

        section(b, "一、规模");
        para(b, "本应用内置 " + n + " 句诗词曲句，覆盖 " + dynSb.toString() + "。");
        para(b, "按常见度分层：核心（名句·选本）" + tierCnt[0] + " 句、常见 " + tierCnt[1] + " 句、一般 "
                + tierCnt[2] + " 句、冷门 " + tierCnt[3] + " 句、生僻长尾 " + tierCnt[4] + " 句。");

        section(b, "二、来源与许可");
        para(b, "主体语料来自开源项目 chinese-poetry（GitHub，MIT License），含《全唐诗》《全宋诗》《全宋词》《元曲》"
                + "《诗经》《楚辞》等；另有人工补录的汉魏南北朝、明清及教材名篇（公共领域古典诗文）。");
        para(b, "所有诗文均为公有领域作品，不涉及现代版权；语料整理与标注由本项目完成。");
        para(b, "繁简转换使用 OpenCC 字表（Apache-2.0）。");

        section(b, "三、去重与版本");
        para(b, "同一句在不同诗题、不同总集中重复出现时，按归一化文本去重，只保留一个出处，并记录重复次数作为常见度参考。");
        para(b, "繁简、异体（如「沈舟/沉舟」「牀/床」）统一归一；同一句的一字之差会被识别为「异文」，"
                + "判定时按版本差异接受，而不是判错。");
        para(b, "已识别的异文对约 6.6 万组。");

        section(b, "四、常见程度怎么判断");
        para(b, "采用可解释的多信号打分，再按分位数切层：");
        para(b, "① 是否被权威选本收录（《唐诗三百首》《宋词三百首》《古诗三百首》及中小学教材篇目等，"
                + "语料自带 tags 标注）→ 直接进入核心层；");
        para(b, "② 是否出自一线诗人（李白、杜甫、苏轼、李清照等）；");
        para(b, "③ 句子在不同总集中的复现次数；");
        para(b, "④ 句长与生僻字比例（含低频字、过长句降级）。");
        para(b, "按总分从高到低分层后，核心层还会再做一次收紧：长诗（超过 12 句）里的普通句子、不足 5 字的碎片，"
                + "即使得分高也降到「常见」层——核心只留「短篇选本 + 人工校准名句」。");
        para(b, "最终五层：核心（名句·选本，必含）、常见、一般、冷门、生僻长尾；同分边界随机入层。");

        section(b, "五、核心常见诗句集合");
        para(b, "「核心层」共 " + tierCnt[0] + " 句，分两类：① 名句——人工校准的教材必背与千古名句（" + a.db.famousCount()
                + " 句，界面标「名句」）；② 选本——权威选本收录的短篇佳句（界面标「选本」）。"
                + "核心层是抽样时最优先被抽中的部分：各难度都会从这一层抽到可观数量，难度越低占比越高。");
        para(b, "出句时还会优先选用「名句」层，难度越低越明显，避免出现你没见过的句子。");

        section(b, "六、各难度识记样本规模（各层抽取句数）");
        for (Difficulty d : Difficulty.values()) {
            int[] rc = d.relayCounts;
            int[] lc = d.lightCounts;
            para(b, "· " + d.label + "：接龙 核心" + rc[0] + " / 常见" + rc[1] + " / 一般" + rc[2]
                    + " / 冷门" + rc[3] + " / 生僻" + rc[4] + "（共 " + Difficulty.sum(rc) + " 句）；"
                    + "飞花令与双飞令 核心" + lc[0] + " / 常见" + lc[1] + " / 一般" + lc[2]
                    + " / 冷门" + lc[3] + " / 生僻" + lc[4] + "（共 " + Difficulty.sum(lc) + " 句）。");
        }
        para(b, "抽样不是纯随机：按层配额抽取；飞花令会补入少量含令字句（上限 简单" + Difficulty.EASY.tokenGuardCount
                + " / 普通" + Difficulty.NORMAL.tokenGuardCount + " / 挑战" + Difficulty.HARD.tokenGuardCount + "），"
                + "双飞令补入少量同句含两字句（上限 简单" + Difficulty.EASY.dualGuardCount
                + " / 普通" + Difficulty.NORMAL.dualGuardCount + " / 挑战" + Difficulty.HARD.dualGuardCount + "）。"
                + "样本用尽即应用接不上，玩家获胜——因此不再做「断链兜底」。");
        para(b, "保底轮次：简单 " + Difficulty.EASY.guaranteeRounds + " / 普通 " + Difficulty.NORMAL.guaranteeRounds
                + " / 挑战 " + Difficulty.HARD.guaranteeRounds + " 回合。在该轮次之前若识记样本里找不到合规句，"
                + "会从完整诗库中补出一句（仍满足常见字门槛与难度约束）；达到保底轮次后，样本耗尽即接不上。"
                + "人机对战双方样本同样按该难度抽样规则取满全部数据，但不受常见字约束。");
        para(b, "全诗详情：另附带 " + a.db.poemCount() + " 首诗的全文索引（poems.bin，按块压缩），"
                + "对局中点击任意诗句即可查看标题、作者与完整内容。");

        para(b, "常见字统计：由诗库统计出 " + a.db.charKinds() + " 个汉字各自出现在多少句中（char_freq.txt），"
                + "用于接龙末字常见度、飞花令令字频率等难度计算；如“" 
                + "风”出现于 " + fmt(a.db.charFreq('风')) + " 句、“月”出现于 " + fmt(a.db.charFreq('月')) + " 句。");

        section(b, "七、已知缺口");
        para(b, "· 语料以唐宋为主体，宋诗占比最高；汉魏南北朝、明代诗歌依赖人工补录，规模有限。");
        para(b, "· 部分名篇因原始语料标点或版本差异，未进入核心层，但仍可通过容错匹配作答。");
        para(b, "· 散体（赋、铭、记、语录）未作为诗句收录。");

        section(b, "八、如何扩充");
        para(b, "项目内 tools/build_poemdb.py 支持重新构建诗库：把新的 JSON 语料放入源目录、在 SOURCES 中登记，"
                + "或直接编辑 tools/supplement.txt 追加，运行脚本即可重新生成 poemdb.bin。");
    }

    String fmt(int n) {
        if (n >= 10000) return String.format("%.1f 万", n / 10000.0);
        return String.valueOf(n);
    }
}
