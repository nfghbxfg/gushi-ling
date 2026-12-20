#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
构建「全诗详情」索引 poems.bin。

输入：
  app/assets/poemdb.bin      已构建的诗库（句子、出处）
  chinese-poetry 数据集目录   （MIT License，与 build_poemdb.py 同源）
输出：
  app/assets/poems.bin

poems.bin 结构（大端）：
  magic 'GSPM' | version:int=1 | nPoems:int | nSent:int | nBlocks:int | metaBytes:int
  meta[metaBytes] (UTF-8 JSON)
  blockFirstPoem:int[nBlocks]   每个压缩块的第一首诗 id
  blockOff:int[nBlocks]         相对 blockData 起点的字节偏移
  blockLen:int[nBlocks]         压缩字节数
  sentPoem:int[nSent]           句子 id -> 诗 id（-1 表示无对应全诗）
  blockData[sum(blockLen)]      每个块是 zlib 压缩的原始记录：
      每首诗: titleLen:short + title(UTF-16BE) + authorLen:short + author + dyn:byte
              + textLen:int + text(UTF-16BE)

用法: python3 build_poems.py <chinese-poetry目录> <assets目录>
"""
import json, glob, os, re, sys, zlib, struct, importlib.util
from array import array

try:
    from opencc import OpenCC
    _cc = OpenCC('t2s')
    def t2s(s):
        return _cc.convert(s)
except Exception:
    def t2s(s):
        return s
    print('[warn] opencc 不可用，跳过繁简转换')

BASE = sys.argv[1] if len(sys.argv) > 1 else '/tmp/cpsrc'
OUT = sys.argv[2] if len(sys.argv) > 2 else 'app/assets'
HERE = os.path.dirname(os.path.abspath(__file__))

DYN = ['先秦', '汉', '魏晋', '南北朝', '隋', '唐', '五代', '宋', '元', '明', '清', '近现代', '蒙学']
SPLIT = re.compile(r'[，。！？；：、,.!?;:\s（）()“”"\'‘’《》\[\]—…·　]+')
PAREN = re.compile(r'[（(][^（）()]*[）)]')

VARIANTS = [
    ('沈舟', '沉舟'), ('沈醉', '沉醉'), ('沈默', '沉默'), ('沈重', '沉重'),
    ('沈思', '沉思'), ('沈吟', '沉吟'), ('沈浮', '沉浮'), ('沈沦', '沉沦'),
    ('沈沈', '沉沉'), ('沈香', '沉香'), ('沈迷', '沉迷'), ('沈寂', '沉寂'),
    ('沈郁', '沉郁'), ('沈痛', '沉痛'), ('沈痾', '沉疴'), ('沈埋', '沉埋'),
]

# v1.4 fix_variants.py 的异体字表
_spec = importlib.util.spec_from_file_location('fix_variants', os.path.join(HERE, 'fix_variants.py'))
_fv = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(_fv)
V14 = _fv.VARIANTS
V14_TR = str.maketrans(V14)


def fix_variant_all(s):
    for a, b in VARIANTS:
        if a in s:
            s = s.replace(a, b)
    if s:
        s = s.translate(V14_TR)
    return s


def is_han(s):
    return s and all('\u4e00' <= c <= '\u9fff' for c in s)


def clean(s):
    return ''.join(c for c in s if '\u4e00' <= c <= '\u9fff' and ord(c) <= 0xFFFF)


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


BAD_WORDS = ('续补遗', '补遗', '校记', '校勘', '全唐诗', '全宋诗', '全宋词', '参见', '一作', '下同', '同上', '校注')
BAD_RE = re.compile(r'^[伯P][一二三四五六七八九十百千]+$')


def is_bad_sentence(s, dyn):
    if len(s) < 3:
        return True
    if any(w in s for w in BAD_WORDS):
        return True
    if BAD_RE.match(s):
        return True
    if dyn == 8 and len(s) < 5:
        return True
    return False


def paras(obj):
    for k in ('paragraphs', 'content', 'para'):
        v = obj.get(k)
        if isinstance(v, list):
            return v
    return []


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
        for p in sorted(glob.glob(os.path.join(BASE, pat))):
            if p.endswith('README.md'):
                continue
            out.append((p, d))
    return out


def read_ints(data, p, n):
    a = array('i')
    a.frombytes(data[p:p + 4 * n])
    if sys.byteorder == 'little':
        a.byteswap()
    return a, p + 4 * n


def read_shorts(data, p, n):
    a = array('h')
    a.frombytes(data[p:p + 2 * n])
    if sys.byteorder == 'little':
        a.byteswap()
    return a, p + 2 * n


def load_db(path):
    data = open(path, 'rb').read()
    (magic, version, n_sent, n_auth, n_title, text_chars, auth_chars,
     title_chars, n_dyn, meta_bytes) = struct.unpack_from('>10i', data, 0)
    assert magic == 0x47534442 and version == 1
    p = 40 + meta_bytes
    text = data[p:p + text_chars * 2].decode('utf-16-be')
    p += text_chars * 2
    auth_pool = data[p:p + auth_chars * 2].decode('utf-16-be')
    p += auth_chars * 2
    title_pool = data[p:p + title_chars * 2].decode('utf-16-be')
    p += title_chars * 2
    for _ in range(n_dyn):
        l = struct.unpack_from('>H', data, p)[0]
        p += 2 + l * 2
    off, p = read_ints(data, p, n_sent)
    slen, p = read_shorts(data, p, n_sent)
    p += n_sent * 3  # tier, dyn, famous
    auth, p = read_ints(data, p, n_sent)
    title, p = read_ints(data, p, n_sent)
    authOff, p = read_ints(data, p, n_auth)
    authLen, p = read_shorts(data, p, n_auth)
    titleOff, p = read_ints(data, p, n_title)
    titleLen, p = read_shorts(data, p, n_title)

    sent = {}
    for i in range(n_sent):
        s = text[off[i]:off[i] + slen[i]]
        sent[s] = i
    authors = [auth_pool[authOff[i]:authOff[i] + authLen[i]] for i in range(n_auth)]
    titles = [title_pool[titleOff[i]:titleOff[i] + titleLen[i]] for i in range(n_title)]
    return n_sent, sent, auth, title, authors, titles


def fallback_paragraphs(obj, dyn):
    out = []
    for p in paras(obj):
        if not isinstance(p, str):
            continue
        p = strip_paren(t2s(p))
        p = fix_variant_all(p).strip()
        if p:
            out.append(p)
    return '\n'.join(out)


def main():
    db_path = os.path.join(OUT, 'poemdb.bin')
    print('读取诗库', db_path)
    n_sent, sent2id, db_auth, db_title, authors, titles = load_db(db_path)
    print('句子', n_sent, '唯一文本', len(sent2id))

    sent_poem = array('i', [-1]) * n_sent
    sent_exact = bytearray(n_sent)
    poems = []  # [author, title, dyn, text]
    files = expand()
    print('源文件数', len(files))
    named = 0
    for path, dyn in files:
        try:
            data = json.load(open(path, encoding='utf-8'))
        except Exception as e:
            print('跳过', path, e)
            continue
        if isinstance(data, dict):
            data = [data]
        for obj in data:
            if not isinstance(obj, dict):
                continue
            raw_author = (obj.get('author') or obj.get('authors') or '')
            raw_title = (obj.get('title') or obj.get('rhythmic') or '')
            if not isinstance(raw_author, str):
                raw_author = ''
            if not isinstance(raw_title, str):
                raw_title = ''
            author = clean(fix_variant_all(t2s(raw_author.strip())))
            title = clean(fix_variant_all(t2s(raw_title.strip())))
            if len(title) > 40:
                title = title[:40]
            ids = []
            for p in paras(obj):
                p = strip_paren(p)
                for s in split_sent(p):
                    s = clean(fix_variant_all(t2s(s)))
                    if not is_han(s):
                        continue
                    if len(s) < 3 or len(s) > 18:
                        continue
                    if is_bad_sentence(s, dyn):
                        continue
                    sid = sent2id.get(s)
                    if sid is not None:
                        ids.append(sid)
            if not ids:
                continue
            full = fallback_paragraphs(obj, dyn)
            pid = len(poems)
            assigned = False
            for sid in ids:
                exact = 1 if (authors[db_auth[sid]] == author and titles[db_title[sid]] == title) else 0
                prev = sent_poem[sid]
                if prev == -1:
                    sent_poem[sid] = pid
                    sent_exact[sid] = exact
                    assigned = True
                elif exact and not sent_exact[sid]:
                    sent_poem[sid] = pid
                    sent_exact[sid] = 1
                    assigned = True
            if assigned:
                poems.append((author, title, dyn, full))
                named += 1
    print('命中诗篇', len(poems))
    # 只保留被句子引用的诗篇
    used = set()
    for pid in sent_poem:
        if pid >= 0:
            used.add(pid)
    order = sorted(used)
    remap = {pid: i for i, pid in enumerate(order)}
    final = [poems[pid] for pid in order]
    for i in range(n_sent):
        pid = sent_poem[i]
        if pid >= 0:
            sent_poem[i] = remap[pid]
    print('有效诗篇', len(final), '已映射句子', sum(1 for x in sent_poem if x >= 0), '/', n_sent)

    BLOCK = 64
    n_poems = len(final)
    blocks = []
    first_poem = []
    for b in range(0, n_poems, BLOCK):
        first_poem.append(b)
        raw = bytearray()
        for author, title, dyn, full in final[b:b + BLOCK]:
            ta = title.encode('utf-16-be')
            aa = author.encode('utf-16-be')
            tx = full.encode('utf-16-be')
            raw += struct.pack('>H', len(ta) // 2) + ta
            raw += struct.pack('>H', len(aa) // 2) + aa
            raw += struct.pack('>B', dyn)
            raw += struct.pack('>i', len(tx) // 2) + tx
        blocks.append(zlib.compress(bytes(raw), 9))
    n_blocks = len(blocks)
    block_len = [len(b) for b in blocks]
    block_off = []
    o = 0
    for l in block_len:
        block_off.append(o)
        o += l
    print('块数', n_blocks, '压缩后', round(o / 1e6, 2), 'MB')

    meta = json.dumps({
        'built': '2026-12',
        'sources': 'chinese-poetry (MIT)',
        'poems': n_poems,
        'sentences': n_sent,
        'mapped': int(sum(1 for x in sent_poem if x >= 0)),
        'blocks': n_blocks,
        'blockPoems': BLOCK,
    }, ensure_ascii=False).encode('utf-8')

    out_path = os.path.join(OUT, 'poems.bin')
    with open(out_path, 'wb') as f:
        f.write(b'GSPM')
        f.write(struct.pack('>5i', 1, n_poems, n_sent, n_blocks, len(meta)))
        f.write(meta)
        f.write(struct.pack('>%di' % n_blocks, *first_poem))
        f.write(struct.pack('>%di' % n_blocks, *block_off))
        f.write(struct.pack('>%di' % n_blocks, *block_len))
        sp = sent_poem
        if sys.byteorder == 'little':
            sp = array('i', sp)
            sp.byteswap()
        f.write(sp.tobytes())
        for b in blocks:
            f.write(b)
    print('写入', out_path, round(os.path.getsize(out_path) / 1e6, 2), 'MB')


if __name__ == '__main__':
    main()
