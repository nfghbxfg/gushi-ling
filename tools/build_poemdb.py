#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
构建诗库二进制文件 poemdb.bin + 双字组合池 dual_pairs.txt。

输入：chinese-poetry 数据集（MIT License）解压目录
输出：
  app/assets/poemdb.bin     诗库（句子 / 出处 / 朝代 / 常见度分层）
  app/assets/dual_pairs.txt 双飞令可用双字组合池
  docs/stats.json           统计信息（用于交付说明与测试）

用法: python3 build_poemdb.py <chinese-poetry目录> <输出目录>
"""
import json, glob, os, re, sys, struct, unicodedata, math
from collections import Counter, defaultdict

try:
    from opencc import OpenCC
    cc = OpenCC('t2s')
    def t2s(s):
        return cc.convert(s)
except Exception:
    def t2s(s):
        return s
    print('[warn] opencc 不可用，跳过繁简转换')

BASE = sys.argv[1] if len(sys.argv) > 1 else '/tmp/cp'
OUT = sys.argv[2] if len(sys.argv) > 2 else 'app/assets'

DYN = ['先秦', '汉', '魏晋', '南北朝', '隋', '唐', '五代', '宋', '元', '明', '清', '近现代', '蒙学']

SPLIT = re.compile(r'[，。！？；：、,.!?;:\s（）()“”"\'‘’《》\[\]—…·　]+')

# 异体字/通假字词组归一（OpenCC 未覆盖的部分）
VARIANTS = [
    ('沈舟', '沉舟'), ('沈醉', '沉醉'), ('沈默', '沉默'), ('沈重', '沉重'),
    ('沈思', '沉思'), ('沈吟', '沉吟'), ('沈浮', '沉浮'), ('沈沦', '沉沦'),
    ('沈沈', '沉沉'), ('沈香', '沉香'), ('沈迷', '沉迷'), ('沈寂', '沉寂'),
    ('沈郁', '沉郁'), ('沈痛', '沉痛'), ('沈痾', '沉疴'), ('沈埋', '沉埋'),
]


def fix_variant(s):
    for a, b in VARIANTS:
        if a in s:
            s = s.replace(a, b)
    return s


def is_han(s):
    return s and all('\u4e00' <= c <= '\u9fff' for c in s)


def clean(s):
    return ''.join(c for c in s if '\u4e00' <= c <= '\u9fff' and ord(c) <= 0xFFFF)

PAREN = re.compile(r'[（(][^（）()]*[）)]')


def strip_paren(p):
    if not isinstance(p, str):
        return p
    prev = None
    while prev != p:
        prev = p
        p = PAREN.sub('', p)
    return p


def split_sent(p):
    if not isinstance(p, str):
        return []
    return [x for x in SPLIT.split(p) if x]


# 数据清洗：剔除元曲宾白碎片、校注文字、写本编号等非诗句文本
BAD_WORDS = ('续补遗', '补遗', '校记', '校勘', '全唐诗', '全宋诗', '全宋词', '参见', '一作', '下同', '同上', '校注')
BAD_RE = re.compile(r'^[伯P][一二三四五六七八九十百千]+$')


def is_bad_sentence(s, dyn):
    if len(s) < 3:
        return True
    if any(w in s for w in BAD_WORDS):
        return True
    if BAD_RE.match(s):
        return True
    # 元曲（dyn=8）的宾白/舞台提示多为 3~4 字口语碎片
    if dyn == 8 and len(s) < 5:
        return True
    return False

def paras(obj):
    for k in ('paragraphs', 'content', 'para'):
        v = obj.get(k)
        if isinstance(v, list):
            return v
    return []

def load(path):
    with open(path, encoding='utf-8') as f:
        return json.load(f)


def rank_path_for(path):
    """chinese-poetry 的 rank/ 与正文文件一一对应（数组下标对齐）。"""
    base = os.path.basename(path)
    parts = base.split('.')
    if not base.endswith('.json') or len(parts) < 4 or not parts[2].isdigit():
        return None
    if base.startswith('poet.tang.'):
        return os.path.join(BASE, 'rank', 'poet', 'poet.tang.rank.%s.json' % parts[2])
    if base.startswith('poet.song.'):
        return os.path.join(BASE, 'rank', 'poet', 'poet.song.rank.%s.json' % parts[2])
    if base.startswith('ci.song.'):
        return os.path.join(BASE, 'rank', 'ci', 'ci.song.rank.%s.json' % parts[2])
    return None


def heat_of(r):
    """把 4 个搜索引擎的结果数压成 0~约 40 的热度分（对数压缩，避免单个引擎主导）。"""
    if not isinstance(r, dict):
        return 0.0
    s = 0.0
    for k, w in (('baidu', 1.0), ('so360', 1.0), ('bing', 0.5), ('bing_en', 0.3), ('google', 0.5)):
        try:
            v = float(r.get(k) or 0)
        except Exception:
            v = 0.0
        if v > 0:
            s += w * math.log10(1.0 + v)
    return s


CORE_TAG_HINT = ('三百首', '年级', '课本', '教材', '必背', '名篇')


def is_core_tag(t):
    if t in ('小学古诗', '初中古诗', '高中古诗'):
        return True
    return any(h in t for h in CORE_TAG_HINT)


def ed(a, b, limit=2):
    if abs(len(a) - len(b)) > limit:
        return limit + 1
    la, lb = len(a), len(b)
    prev = list(range(lb + 1))
    for i in range(1, la + 1):
        cur = [i] + [0] * lb
        best = cur[0]
        for j in range(1, lb + 1):
            cur[j] = min(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + (a[i - 1] != b[j - 1]))
            if cur[j] < best:
                best = cur[j]
        if best > limit:
            return limit + 1
        prev = cur
    return prev[lb]

# ---------------------------------------------------------------- 来源配置
# (glob, 朝代id, 规则)
SOURCES = [
    ('全唐诗/poet.tang.*.json', 5),
    ('全唐诗/poet.song.*.json', 7),
    ('全唐诗/唐诗三百首.json', 5),
    ('全唐诗/唐诗补录.json', 5),
    ('宋词/ci.song.*.json', 7),
    ('元曲/yuanqu.json', 8),
    ('诗经/shijing.json', 0),
    ('楚辞/chuci.json', 0),
    ('五代诗词/*/*.json', 6),
    ('五代诗词/*.json', 6),
    ('曹操诗集/caocao.json', 2),
    ('纳兰性德/纳兰性德诗集.json', 10),
    ('水墨唐诗/shuimotangshi.json', 5),
    ('蒙学/*.json', 12),
]

def expand():
    out = []
    for pat, d in SOURCES:
        for p in glob.glob(os.path.join(BASE, pat)):
            if p.endswith('README.md'):
                continue
            out.append((p, d))
    return out

HERE = os.path.dirname(os.path.abspath(__file__))


def add_line(db, s, author, title, dyn):
    rec = db.get(s)
    if rec is None:
        db[s] = [author, title, dyn, 1]
    else:
        rec[3] += 1
        if not rec[0] and author:
            rec[0] = author
            rec[1] = title
        elif not rec[1] and title:
            rec[1] = title


def load_supplement(db):
    path = os.path.join(HERE, 'supplement.txt')
    if not os.path.exists(path):
        return 0
    n = 0
    with open(path, encoding='utf-8') as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith('#'):
                continue
            parts = line.split('|')
            if len(parts) < 4:
                continue
            dyn_name, author, title = parts[0], parts[1], parts[2]
            dyn = DYN.index(dyn_name) if dyn_name in DYN else 12
            for s in parts[3:]:
                s = clean(fix_variant(t2s(s.strip())))
                if len(s) < 3 or len(s) > 18:
                    continue
                if s not in db:
                    db[s] = [author, title, dyn, 3, 0.0]
                    n += 1
                else:
                    if not db[s][0]:
                        db[s][0] = author
                        db[s][1] = title
                    db[s][2] = dyn
                    db[s][3] += 2
    return n


def main():
    files = expand()
    print('源文件数', len(files))
    # text -> [author, title, dyn, count]
    db = {}
    tag_core = set()
    raw_count = 0
    for path, dyn in files:
        try:
            data = load(path)
        except Exception as e:
            print('跳过', path, e)
            continue
        if isinstance(data, dict):
            data = [data]
        ranks = None
        rp = rank_path_for(path)
        if rp and os.path.exists(rp):
            try:
                ranks = load(rp)
            except Exception:
                ranks = None
        for oi, obj in enumerate(data):
            if not isinstance(obj, dict):
                continue
            author = clean(t2s((obj.get('author') or obj.get('authors') or '').strip()))
            title = clean(t2s((obj.get('title') or obj.get('rhythmic') or '').strip()))
            if len(title) > 40:
                title = title[:40]
            heat = 0.0
            if ranks is not None:
                try:
                    r = ranks[oi]
                    ra = clean(t2s((r.get('author') or '').strip()))
                    if (not ra) or ra == author:
                        heat = heat_of(r)
                except Exception:
                    heat = 0.0
            tags = obj.get('tags') or []
            is_core = any(is_core_tag(t) for t in tags if isinstance(t, str))
            for p in paras(obj):
                p = strip_paren(p)
                for s in split_sent(p):
                    s = clean(fix_variant(t2s(s)))
                    if not is_han(s):
                        continue
                    n = len(s)
                    if n < 3 or n > 18:
                        continue
                    if is_bad_sentence(s, dyn):
                        continue
                    raw_count += 1
                    rec = db.get(s)
                    if rec is None:
                        db[s] = [author, title, dyn, 1, heat]
                    else:
                        rec[3] += 1
                        if heat > rec[4]:
                            rec[4] = heat
                        # 保留更短标题/有作者的出处
                        if not rec[0] and author:
                            rec[0] = author
                            rec[1] = title
                        elif not rec[1] and title:
                            rec[1] = title
                    if is_core:
                        tag_core.add(s)
    print('原始句数', raw_count, '去重后', len(db))
    sup = load_supplement(db)
    print('人工补充新增句', sup, '总计', len(db))

    # ------------------------------------------------------------ 核心名句
    core = set(tag_core)
    manual_core = set()   # 人工名句表命中（家喻户晓），用于"简单难度优先出句"
    tag_core_n = len(core)
    core_path = os.path.join(HERE, 'core_lines.txt')
    missing = []
    hit = 0
    fuzzy_hit = 0
    if os.path.exists(core_path):
        buckets2 = defaultdict(list)
        for s in db:
            buckets2[(len(s), s[0])].append(s)

        def best_match(n):
            best = None
            bd = 99
            multi = 0
            for L in range(len(n) - 2, len(n) + 3):
                for cand in buckets2.get((L, n[0]), ()):
                    d = ed(n, cand, 2)
                    if d < bd:
                        bd = d
                        best = cand
                        multi = 1
                    elif d == bd:
                        multi += 1
            if best is None:
                return None
            if bd <= 1:
                return best
            if bd == 2 and multi == 1:
                return best
            return None

        with open(core_path, encoding='utf-8') as f:
            for line in f:
                line = line.strip()
                if not line or line.startswith('#'):
                    continue
                n = fix_variant(t2s(line))
                n = ''.join(c for c in n if '\u4e00' <= c <= '\u9fff')
                if len(n) < 3:
                    continue
                if n in db:
                    if n not in core:
                        core.add(n)
                    manual_core.add(n)
                    hit += 1
                else:
                    m = best_match(n)
                    if m is not None:
                        core.add(m)
                        manual_core.add(m)
                        fuzzy_hit += 1
                    else:
                        missing.append(n)
    print('核心：选本标签', tag_core_n, '精确命中', hit, '异文匹配', fuzzy_hit, '未命中', len(missing))

    # 首尾字分桶，用于异文检测
    buckets = defaultdict(list)
    for s in db:
        buckets[(len(s), s[0], s[-1])].append(s)
    variant = {}
    vpairs = 0
    for k, arr in buckets.items():
        if len(arr) < 2 or len(arr) > 400:
            continue
        for i in range(len(arr)):
            for j in range(i + 1, len(arr)):
                a, b = arr[i], arr[j]
                if a == b:
                    continue
                # 快速判断：最多 1 个位置不同
                diff = 0
                for x, y in zip(a, b):
                    if x != y:
                        diff += 1
                        if diff > 1:
                            break
                if diff == 1 and a not in variant and b not in variant:
                    variant[a] = b
                    variant[b] = a
                    vpairs += 1
    print('异文对', vpairs)

    # 字频（用于生僻度）
    charfreq = Counter()
    for s, r in db.items():
        charfreq.update(set(s))
    rare = set(c for c, n in charfreq.items() if n < 60)
    print('低频字数', len(rare))

    # ------------------------------------------------------------ 分层
    # 作者作品数
    author_works = Counter()
    for s, r in db.items():
        if r[0]:
            author_works[r[0]] += 1

    TOP_AUTHORS = set("""
李白 杜甫 白居易 王维 李商隐 杜牧 刘禹锡 孟浩然 王昌龄 柳宗元 韩愈 岑参 高适 韦应物
王之涣 贺知章 张若虚 崔颢 王勃 陈子昂 张九龄 贾岛 李贺 温庭筠 韦庄 杜荀鹤 罗隐 皮日休
苏轼 陆游 辛弃疾 李清照 欧阳修 王安石 范仲淹 晏殊 晏几道 柳永 李煜 秦观 周邦彦 姜夔
贺铸 黄庭坚 杨万里 范成大 文天祥 岳飞 朱淑真 张孝祥 叶绍翁 林升 朱熹 志南 曾几
元好问 马致远 张养浩 关汉卿 白朴 王实甫 睢景臣 乔吉 张可久
纳兰性德 龚自珍 郑燮 于谦 王冕 唐寅 杨慎 袁枚 高鼎 查慎行 赵翼 黄景仁 林则徐 谭嗣同
陶渊明 曹操 曹植 曹丕 阮籍 嵇康 左思 陆机 谢灵运 谢朓 鲍照 庾信 江淹
屈原 宋玉 刘邦 项羽 蔡琰 班固 张衡 古诗十九首
李璟 冯延巳 韦庄 牛希济 温庭筠
""".split())

    records = []
    # 先用直方图确定各层分数阈值（同分随机分配，避免整层偏移）
    import random
    rnd = random.Random(20261213)

    def raw_score(s, author, cnt, heat):
        n = len(s)
        # 经验证：chinese-poetry 的 rank 搜索热度作为信号未通过独立验证集对比（见 docs/03-诗库说明.md），
        # 故不参与打分；heat 仅作为统计字段保留。
        sc = 0
        if author in TOP_AUTHORS:
            sc += 6
        if cnt >= 2:
            sc += 3
        if cnt >= 4:
            sc += 2
        if 5 <= n <= 9:
            sc += 2
        if any(c in rare for c in s):
            sc -= 6
        if n > 12:
            sc -= 2
        if n > 15:
            sc -= 3
        return sc

    heat_vals = [r[4] for r in db.values() if r[4] > 0]
    heat_vals.sort()
    if heat_vals:
        print('热度覆盖', len(heat_vals), '/', len(db),
              '中位数', round(heat_vals[len(heat_vals)//2], 1),
              'P90', round(heat_vals[int(len(heat_vals)*0.9)], 1),
              'max', round(heat_vals[-1], 1))
    hist = Counter()
    for s, r in db.items():
        if s in core:
            continue
        hist[raw_score(s, r[0], r[3], r[4])] += 1
    total_nc = sum(hist.values())
    # 与首版一致的分位阈值法：按分数从高到低累计，取到 3% / 16% / 93% 处分位；同分边界随机抖动
    b1 = total_nc * 0.03
    b2 = total_nc * 0.16
    b3 = total_nc * 0.93
    order = sorted(hist.keys(), reverse=True)
    cum = 0
    th1 = th2 = th3 = None
    for sc in order:
        cum += hist[sc]
        if th1 is None and cum >= b1:
            th1 = sc
        if th2 is None and cum >= b2:
            th2 = sc
        if th3 is None and cum >= b3:
            th3 = sc
    print('阈值', th1, th2, th3)

    # v3.1 收紧（与 tools/refine_tiers.py 一致）：同作者+同篇名 > 12 句的长诗普通句、
    # < 5 字的词碎片，除非是人工校准名句(manual_core)，否则不进核心层，降为 tier 1。
    piece_cnt = Counter((r[0], r[1]) for r in db.values())

    for s, r in db.items():
        author, title, dyn, cnt, heat = r
        if s in core:
            tier = 0
            if s not in manual_core and (piece_cnt[(author, title)] > 12 or len(s) < 5):
                tier = 1
        else:
            sc = raw_score(s, author, cnt, heat)
            j = rnd.random()
            if sc > th1 or (sc == th1 and j < 0.5):
                tier = 1
            elif sc > th2:
                tier = 2
            elif sc > th3:
                tier = 3
            else:
                tier = 4
        records.append((s, author, title, dyn, tier, cnt))

    tier_cnt = Counter(r[4] for r in records)
    print('分层', dict(tier_cnt))

    # ------------------------------------------------------------ 双字组合池
    topchars = [c for c, _ in charfreq.most_common(160)]
    idx = {c: i for i, c in enumerate(topchars)}
    paircnt = Counter()
    for s, r in db.items():
        cs = sorted(set(c for c in s if c in idx))
        if len(cs) < 2:
            continue
        arr = [idx[c] for c in cs]
        L = len(arr)
        if L > 9:
            arr = arr[:9]
            L = 9
        for i in range(L):
            for j in range(i + 1, L):
                paircnt[(arr[i], arr[j])] += 1
    pairs = []
    for (i, j), n in paircnt.most_common(4000):
        if n >= 6:
            pairs.append((topchars[i] + topchars[j], n))
    print('双字组合', len(pairs))

    # ------------------------------------------------------------ 输出
    os.makedirs(OUT, exist_ok=True)
    records.sort(key=lambda r: (r[4], -r[5]))
    auth_pool = {}
    title_pool = {}
    for r in records:
        if r[1] and r[1] not in auth_pool:
            auth_pool[r[1]] = len(auth_pool)
        if r[2] and r[2] not in title_pool:
            title_pool[r[2]] = len(title_pool)
    auth_list = list(auth_pool.keys())
    title_list = list(title_pool.keys())

    text = ''.join(r[0] for r in records)
    offs = []
    lens = []
    p = 0
    for r in records:
        offs.append(p)
        lens.append(len(r[0]))
        p += len(r[0])

    aoff, alen = [], []
    ap = 0
    for a in auth_list:
        aoff.append(ap)
        alen.append(len(a))
        ap += len(a)
    toff, tlen = [], []
    tp = 0
    for t in title_list:
        toff.append(tp)
        tlen.append(len(t))
        tp += len(t)

    meta = json.dumps({
        'built': '2026-12',
        'sources': 'chinese-poetry (MIT) + 人工校准名句表',
        'sentences': len(records),
        'core': tier_cnt[0],
        'variants': vpairs,
    }, ensure_ascii=False).encode('utf-8')

    buf = bytearray()
    w = buf.extend
    w(b'GSDB')
    w(struct.pack('>i', 1))
    w(struct.pack('>i', len(records)))
    w(struct.pack('>i', len(auth_list)))
    w(struct.pack('>i', len(title_list)))
    tb = text.encode('utf-16-be')
    ab = ''.join(auth_list).encode('utf-16-be')
    tib = ''.join(title_list).encode('utf-16-be')
    print('字节长度 text', len(tb), 'auth', len(ab), 'title', len(tib))
    w(struct.pack('>i', len(tb) // 2))
    w(struct.pack('>i', len(ab) // 2))
    w(struct.pack('>i', len(tib) // 2))
    w(struct.pack('>i', len(DYN)))
    w(struct.pack('>i', len(meta)))
    w(meta)
    w(tb)
    w(ab)
    w(tib)
    for d in DYN:
        w(struct.pack('>H', len(d)))
        w(d.encode('utf-16-be'))
    for o in offs:
        w(struct.pack('>i', o))
    for l in lens:
        w(struct.pack('>H', l))
    w(bytes(r[4] for r in records))
    w(bytes(r[3] for r in records))
    w(bytes(1 if r[0] in manual_core else 0 for r in records))
    print('名句标记 famous =', len(manual_core))
    for r in records:
        w(struct.pack('>i', auth_pool.get(r[1], -1)))
    for r in records:
        w(struct.pack('>i', title_pool.get(r[2], -1)))
    for o in aoff:
        w(struct.pack('>i', o))
    for l in alen:
        w(struct.pack('>H', l))
    for o in toff:
        w(struct.pack('>i', o))
    for l in tlen:
        w(struct.pack('>H', l))

    path = os.path.join(OUT, 'poemdb.bin')
    with open(path, 'wb') as f:
        f.write(buf)
    print('写入', path, round(len(buf) / 1e6, 1), 'MB')

    with open(os.path.join(OUT, 'dual_pairs.txt'), 'w', encoding='utf-8') as f:
        for p_, n in pairs:
            f.write('%s,%d\n' % (p_, n))

    stats = {
        'sentences': len(records),
        'raw': raw_count,
        'authors': len(auth_list),
        'titles': len(title_list),
        'tier': dict(tier_cnt),
        'core_hit': hit,
        'famous': len(manual_core),
        'core_missing': len(missing),
        'variants': vpairs,
        'dynasty': dict(Counter(DYN[r[3]] for r in records)),
        'dual_pairs': len(pairs),
        'heat_covered': len(heat_vals),
        'size_mb': round(len(buf) / 1e6, 1),
        'missing_all': missing,
    }
    with open(os.path.join(HERE, '..', 'docs', 'stats.json'), 'w', encoding='utf-8') as f:
        json.dump(stats, f, ensure_ascii=False, indent=2)
    print(json.dumps(stats, ensure_ascii=False)[:600])

if __name__ == '__main__':
    main()
